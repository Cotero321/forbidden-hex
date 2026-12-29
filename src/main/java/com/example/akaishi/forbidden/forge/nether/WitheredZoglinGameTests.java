package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.ecology.WitheredHoglinEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredZoglinEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredZoglinSpawns;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class WitheredZoglinGameTests {
    private static final Logger LOG = LoggerFactory.getLogger(WitheredZoglinGameTests.class);
    private static final BlockPos START = new BlockPos(5, 2, 5);

    @GameTest(template = "source_altar_empty", timeoutTicks = 140)
    public static void zoglinNeedsActualLightningAndClearHeight(GameTestHelper h) {
        var level = h.getLevel();
        setupArena(h);
        var at = Vec3.atBottomCenterOf(h.absolutePos(START));
        var living = AkaishiForbiddenEntities.WITHERED_HOGLIN.get().create(level);
        h.assertTrue(living != null, "Missing living type");
        living.moveTo(at);
        living.setCustomName(Component.literal("Trial Ashback"));
        living.setCustomNameVisible(true);
        living.setPersistenceRequired();
        living.setNoAi(true);
        living.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLD_INGOT));
        living.setHealth(25F);
        h.assertTrue(level.addFreshEntity(living), "Living fixture was not added");
        var box = new AABB(at, at).inflate(5.0);
        var decoration = bolt(level, at, true);
        h.runAfterDelay(4, () -> {
            h.assertTrue(living.isAlive() && living.getHealth() == 25F && count(level, box) == 0,
                    "Visual-only bolt changed living hoglin");
            decoration.discard();
            h.setBlock(START.above(3), Blocks.OBSIDIAN);
            var blocked = bolt(level, at, false);
            h.runAfterDelay(3, () -> {
                h.assertTrue(living.isAlive() && living.getHealth() < 25F && count(level, box) == 0,
                        "Three-block ceiling did not block conversion with ordinary failed-bolt damage");
                h.assertBlockPresent(Blocks.OBSIDIAN, START.above(3));
                h.setBlock(START.above(3), Blocks.AIR);
                // Exercise a repeat callback for the same still-active bolt after clearing the ceiling.
                living.thunderHit(level, blocked);
                h.assertTrue(!living.isRemoved() && count(level, box) == 0, "Spent bolt retried after clearing ceiling");
                blocked.discard();
                float ratio = living.getHealth() / living.getMaxHealth();
                var real = bolt(level, at, false);
                h.runAfterDelay(4, () -> {
                    var results = level.getEntitiesOfClass(WitheredZoglinEntity.class, box);
                    h.assertTrue(living.isRemoved() && results.size() == 1, "Effective bolt did not replace exactly one mob: " + results.size());
                    var z = results.get(0);
                    h.assertTrue(z.getMobType() == MobType.UNDEAD && z.getAttributeValue(Attributes.ATTACK_DAMAGE) == 12
                                    && z.getArmorValue() == 8 && z.getMaxHealth() == 100, "Wrong biped undead attributes");
                    h.assertTrue(z.getType().getDimensions().width == 1.95F && z.getType().getDimensions().height == 3.25F,
                            "Incorrect standing collision dimensions");
                    h.assertTrue(Math.abs(z.getHealth() - z.getMaxHealth() * ratio) < 0.05F
                                    && z.isPersistenceRequired() && z.isCustomNameVisible() && z.hasCustomName()
                                    && z.getCustomName().getString().equals("Trial Ashback")
                                    && z.getMainHandItem().is(Items.GOLD_INGOT), "Transform state was not inherited");
                    float hp = z.getHealth();
                    z.thunderHit(level, real);
                    h.assertTrue(z.getHealth() == hp, "Birth bolt damaged its own replacement on another flash");
                    LOG.info("ZOGLIN_LIGHTNING_PASS ratio={} convertedHP={} pose={} undead={} collision=1.95x3.25", ratio, hp, z.attackPoseId(), z.getMobType());
                    real.discard(); z.discard(); h.succeed();
                });
            });
        });
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 75)
    public static void rejectedEntityJoinKeepsOriginalHoglin(GameTestHelper h) {
        var level = h.getLevel();
        setupArena(h);
        var at = Vec3.atBottomCenterOf(h.absolutePos(START));
        var living = AkaishiForbiddenEntities.WITHERED_HOGLIN.get().create(level);
        h.assertTrue(living != null, "Missing hoglin");
        living.moveTo(at);
        living.setNoAi(true);
        level.addFreshEntity(living);
        var box = new AABB(at, at).inflate(5.0);
        int[] vetoes = {0};
        Consumer<net.minecraftforge.event.entity.EntityJoinLevelEvent> reject = event -> {
            if (event.getLevel() == level && event.getEntity() instanceof WitheredZoglinEntity
                    && box.contains(event.getEntity().position())) {
                event.setCanceled(true);
                vetoes[0]++;
            }
        };
        MinecraftForge.EVENT_BUS.addListener(reject);
        var real = bolt(level, at, false);
        h.runAfterDelay(5, () -> {
            MinecraftForge.EVENT_BUS.unregister(reject);
            real.discard();
            h.assertTrue(vetoes[0] == 1 && living.isAlive() && living.getHealth() < living.getMaxHealth()
                            && count(level, box) == 0, "Join veto removed the original or repeated attempt: " + vetoes[0]);
            living.discard(); h.succeed();
        });
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 125)
    public static void zoglinOverheadSlamDoesNotDamageBeforeItsHitTick(GameTestHelper h) {
        var level = h.getLevel();
        setupArena(h);
        var at = Vec3.atBottomCenterOf(h.absolutePos(START));
        var z = AkaishiForbiddenEntities.WITHERED_ZOGLIN.get().create(level);
        var cow = EntityType.COW.create(level);
        h.assertTrue(z != null && cow != null, "Missing combat fixture");
        z.moveTo(at);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40.0);
        cow.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
        cow.setHealth(40F);
        cow.moveTo(at.add(2.75, 0, 0));
        cow.setNoAi(true);
        level.addFreshEntity(cow); level.addFreshEntity(z);
        int[] attackAt = {-1}, hitAt = {-1};
        for (int t = 1; t <= 45; t++) {
            final int elapsed = t;
            h.runAfterDelay(t, () -> {
                if (z.attackPoseId() != 0 && attackAt[0] < 0) attackAt[0] = elapsed;
                if (cow.getHealth() < 40 && hitAt[0] < 0) hitAt[0] = elapsed;
            });
        }
        h.runAfterDelay(45, () -> {
            h.assertTrue(attackAt[0] > 0 && hitAt[0] - attackAt[0] == 12
                            && Math.abs(cow.getHealth() - 28.0F) < 0.01F,
                    "Single 12-tick slam expected, found pose=" + attackAt[0] + " hit=" + hitAt[0] + " hp=" + cow.getHealth());
            LOG.info("ZOGLIN_SLAM_PASS poseTick={} hitTick={} cowHP=40->{}", attackAt[0], hitAt[0], cow.getHealth());
            cow.discard(); z.discard(); h.succeed();
        });
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 1500)
    public static void zoglinSpawnRulesUseMonsterCapAndRockPlateaux(GameTestHelper h) {
        var level = h.getLevel().getServer().getLevel(EmberGate.EMBER);
        h.assertTrue(level != null, "Ember dimension missing");
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "Vanilla Nether missing");
        var type = AkaishiForbiddenEntities.WITHERED_ZOGLIN.get();
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        int n = 0;
        for (var biome : biomes.holders().toList()) {
            var entries = biome.value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap().stream()
                    .filter(e -> e.type == type).toList();
            h.assertTrue(biome.is(WitheredZoglinSpawns.HABITAT) == !entries.isEmpty(), "Spawn pool leaked outside tag");
            if (!entries.isEmpty()) {
                n++;
                h.assertTrue(entries.size() == 1 && entries.get(0).getWeight().asInt() == 1
                                && entries.get(0).minCount == 1 && entries.get(0).maxCount == 1,
                        "Not a single rare monster pool entry");
            }
        }
        h.assertTrue(n == 2 && type.getCategory() == MobCategory.MONSTER, "Biomes or monster category mismatch: " + n);
        var chunk = rockPlateauHabitat(level, 5800, 5800);
        level.getChunk(chunk.x, chunk.z);
        boolean removeTicket = !level.getForcedChunks().contains(chunk.toLong());
        if (removeTicket) level.setChunkForced(chunk.x, chunk.z, true);
        h.runAfterDelay(15, () -> {
            WitheredZoglinEntity fixture = null;
            boolean waiting = false;
            try {
                var foot = new BlockPos(chunk.getMiddleBlockX(), 240, chunk.getMiddleBlockZ());
                surface(level, foot, 1);
                long yes = seedForGate(true), no = seedForGate(false);
                h.assertTrue(allowed(type, level, foot, yes, MobSpawnType.NATURAL)
                                && !allowed(type, level, foot, no, MobSpawnType.NATURAL)
                                && !allowed(type, level, foot, yes, MobSpawnType.CHUNK_GENERATION)
                                && !allowed(type, nether, foot.atY(100), yes, MobSpawnType.NATURAL)
                                && !allowed(type, h.getLevel(), foot, yes, MobSpawnType.NATURAL), "Broken rarity/dimension gate");
                var z = type.create(level);
                fixture = z;
                h.assertTrue(z != null, "Missing zoglin spawn fixture");
                z.moveTo(Vec3.atBottomCenterOf(foot));
                h.assertTrue(ForgeEventFactory.checkSpawnPosition(z, level, MobSpawnType.NATURAL), "Forge secondary check rejected open plateau");
                level.setBlockAndUpdate(foot.east().above(3), Blocks.STONE.defaultBlockState());
                h.assertTrue(!allowed(type, level, foot, yes, MobSpawnType.NATURAL), "Accepted obstructed shoulder at head height");
                level.setBlockAndUpdate(foot.east().above(3), Blocks.AIR.defaultBlockState());
                z.moveTo(Vec3.atBottomCenterOf(foot.east(4)));
                z.setNoAi(true);
                z.setNoGravity(true);
                h.assertTrue(level.addFreshEntity(z), "Server rejected the biped fixture");
                h.runAfterDelay(1, () -> verifyNearbyBiped(h, level, type, z, foot, yes, chunk, removeTicket, 300));
                waiting = true;
            } finally {
                if (!waiting) {
                    if (fixture != null) fixture.discard();
                    if (removeTicket) level.setChunkForced(chunk.x, chunk.z, false);
                }
            }
        });
    }

    private static void verifyNearbyBiped(GameTestHelper h, ServerLevel level, EntityType<WitheredZoglinEntity> type,
                                          WitheredZoglinEntity fixture, BlockPos foot, long seed, ChunkPos chunk,
                                          boolean removeTicket, int ticksLeft) {
        if (level.getEntity(fixture.getUUID()) != fixture && ticksLeft > 0) {
            // A forced chunk can accept the entity before its section is visible to entity queries.
            h.runAfterDelay(1, () -> verifyNearbyBiped(h, level, type, fixture, foot, seed, chunk, removeTicket, ticksLeft - 1));
            return;
        }
        try {
            h.assertTrue(level.getEntity(fixture.getUUID()) == fixture, "Biped fixture never entered the visible entity store");
            h.assertTrue(!allowed(type, level, foot, seed, MobSpawnType.NATURAL), "Alive biped inside 96 blocks ignored");
            fixture.discard();
            h.assertTrue(allowed(type, level, foot, seed, MobSpawnType.NATURAL), "Removing nearby biped did not reopen gate");
            h.succeed();
        } finally {
            fixture.discard();
            if (removeTicket) level.setChunkForced(chunk.x, chunk.z, false);
        }
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 1500)
    public static void naturalSpawnerSelectsAnActualLivingZoglinOnOpenPlateau(GameTestHelper h) {
        var level = h.getLevel().getServer().getLevel(EmberGate.EMBER);
        h.assertTrue(level != null, "Ember dimension missing");
        var type = AkaishiForbiddenEntities.WITHERED_ZOGLIN.get();
        ChunkPos chunk = rockPlateauHabitat(level, 6400, 6400);
        level.getChunk(chunk.x, chunk.z);
        var site = new BlockPos(chunk.getMiddleBlockX(), 241, chunk.getMiddleBlockZ());
        boolean removeTicket = !level.getForcedChunks().contains(chunk.toLong());
        if (removeTicket) level.setChunkForced(chunk.x, chunk.z, true);
        h.runAfterDelay(15, () -> assertNaturalPlateauSpawn(h, level, type, site, removeTicket));
    }

    private static void assertNaturalPlateauSpawn(GameTestHelper h, ServerLevel level,
                                                   EntityType<WitheredZoglinEntity> type, BlockPos site, boolean removeTicket) {
        surface(level, site, 6);
        var box = new AABB(site).inflate(7, 4, 7);
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "ZoglinPlateau"));
        player.connection = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "PlateauTransport")).connection;
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.moveTo(Vec3.atBottomCenterOf(site.east(34)));
        level.addNewPlayer(player);
        var births = new java.util.LinkedHashMap<UUID, BlockPos>();
        Consumer<MobSpawnEvent.FinalizeSpawn> audit = e -> {
            if (e.getLevel() == level && e.getSpawnType() == MobSpawnType.NATURAL && e.getEntity().getType() == type
                    && box.contains(e.getX(), e.getY(), e.getZ())) {
                births.put(e.getEntity().getUUID(), BlockPos.containing(e.getX(), e.getY(), e.getZ()));
            }
        };
        var joins = new java.util.LinkedHashMap<UUID, String>();
        Consumer<EntityJoinLevelEvent> joining = e -> {
            if (e.getLevel() == level && !e.loadedFromDisk() && e.getEntity().getType() == type && box.contains(e.getEntity().position())) {
                var mob = (WitheredZoglinEntity)e.getEntity();
                joins.put(mob.getUUID(), "canceled=" + e.isCanceled() + ",spawn=" + mob.getSpawnType()
                        + ",alive=" + mob.isAlive() + ",chunk=" + mob.chunkPosition());
            }
        };
        MinecraftForge.EVENT_BUS.addListener(audit);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, joining);
        // Specimens kept by earlier runs of this persistent GameTest world are not part of this test. Remove them
        // before and while sampling, so the 96-block zoglin exclusion and the join audit only see this run.
        double staleRange = 96.0D;
        level.getEntitiesOfClass(WitheredZoglinEntity.class, new AABB(site).inflate(staleRange)).forEach(Entity::discard);
        Consumer<EntityJoinLevelEvent> stale = e -> {
            if (e.loadedFromDisk() && e.getLevel() == level && e.getEntity().getType() == type
                    && e.getEntity().distanceToSqr(Vec3.atCenterOf(site)) <= staleRange * staleRange) e.setCanceled(true);
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, stale);
        int calls = 0;
        boolean submitted = false;
        try {
            for (; calls < 6000 && births.isEmpty(); calls++) {
                // Use the real 1.20.1 runtime selection/placement chain with an authored, bounded floor.
                // Only the anchor and number of attempts are controlled; mob pool, rarity and add are unmodified.
                NaturalSpawner.spawnCategoryForPosition(MobCategory.MONSTER, level, site);
            }
            final int attempts = calls;
            h.runAfterDelay(20, () -> {
                try {
                    var visible = births.keySet().stream().map(level::getEntity)
                            .filter(WitheredZoglinEntity.class::isInstance).map(WitheredZoglinEntity.class::cast)
                            .filter(z -> z.isAlive() && z.getSpawnType() == MobSpawnType.NATURAL).toList();
                    h.assertTrue(births.size() == 1 && joins.keySet().equals(births.keySet())
                                    && joins.values().stream().allMatch(z -> z.startsWith("canceled=false,spawn=NATURAL,alive=true")),
                            "Natural selection never reached the actual entity add: attempts=" + attempts + " events=" + births + " joins=" + joins);
                    LOG.info("ZOGLIN_NATURAL_PLATEAU_PASS attempts={} births={} visible={} origins={} joins={}",
                            attempts, births.size(), visible.size(), births, joins);
                    // Preserve naturally created specimens in this isolated GameTest world. The save/reopen
                    // audit checks the exact UUID where the forced fixture being held is not yet visible.
                    h.succeed();
                } finally {
                    MinecraftForge.EVENT_BUS.unregister(audit);
                    MinecraftForge.EVENT_BUS.unregister(joining);
                    MinecraftForge.EVENT_BUS.unregister(stale);
                    level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                    if (removeTicket) level.setChunkForced(site.getX() >> 4, site.getZ() >> 4, false);
                }
            });
            submitted = true;
        } finally {
            if (!submitted) {
                MinecraftForge.EVENT_BUS.unregister(audit);
                MinecraftForge.EVENT_BUS.unregister(joining);
                MinecraftForge.EVENT_BUS.unregister(stale);
                level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                if (removeTicket) level.setChunkForced(site.getX() >> 4, site.getZ() >> 4, false);
            }
        }
    }

    private static long seedForGate(boolean allow) {
        for (long seed = 0; seed < 10000; seed++) {
            if ((RandomSource.create(seed).nextInt(WitheredZoglinSpawns.RARITY_GATE) == 0) == allow) return seed;
        }
        throw new IllegalStateException("No deterministic gate seed");
    }

    private static boolean allowed(EntityType<WitheredZoglinEntity> type, ServerLevel level, BlockPos pos, long seed, MobSpawnType why) {
        return SpawnPlacements.checkSpawnRules(type, level, why, pos, RandomSource.create(seed));
    }

    private static long count(ServerLevel level, AABB box) {
        return level.getEntitiesOfClass(WitheredZoglinEntity.class, box).size();
    }

    private static void setupArena(GameTestHelper h) {
        for (int x = 2; x <= 12; x++) for (int z = 2; z <= 9; z++) {
            h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 7; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
    }

    private static LightningBolt bolt(ServerLevel level, Vec3 point, boolean visual) {
        var bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) throw new IllegalStateException("Could not create inherited vanilla lightning type");
        bolt.moveTo(point);
        bolt.setVisualOnly(visual);
        if (!level.addFreshEntity(bolt)) throw new IllegalStateException("Could not add bolt");
        return bolt;
    }

    static ChunkPos rockPlateauHabitat(ServerLevel level, int startX, int startZ) {
        var chunkSource = level.getChunkSource();
        var biomes = chunkSource.getGenerator().getBiomeSource();
        var sampler = chunkSource.randomState().sampler();
        int[] offsets = {-8, 0, 8};
        for (int x = startX; x < startX + 64; x++) {
            for (int z = startZ; z < startZ + 64; z++) {
                boolean interior = true;
                for (int dx : offsets) {
                    for (int dz : offsets) {
                        interior &= biomes.getNoiseBiome((x * 16 + 8 + dx) >> 2, 60,
                                (z * 16 + 8 + dz) >> 2, sampler).is(WitheredZoglinSpawns.HABITAT);
                    }
                }
                if (interior) return new ChunkPos(x, z);
            }
        }
        throw new IllegalStateException("No interior plateau fixture");
    }

    private static void surface(ServerLevel level, BlockPos foot, int radius) {
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            BlockPos at = foot.offset(x, 0, z);
            level.setBlockAndUpdate(at.below(), NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState());
            for (int y = 0; y <= 4; y++) level.setBlockAndUpdate(at.above(y), Blocks.AIR.defaultBlockState());
        }
    }
}
