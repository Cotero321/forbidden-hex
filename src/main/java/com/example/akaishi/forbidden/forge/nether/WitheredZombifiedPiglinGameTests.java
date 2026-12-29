package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.ecology.WitheredPigEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredZoglinSpawns;
import com.example.akaishi.forbidden.nether.ecology.WitheredZombifiedPiglinEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredZombifiedPiglinSpawns;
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
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityStruckByLightningEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class WitheredZombifiedPiglinGameTests {
    private static final Logger LOG = LoggerFactory.getLogger(WitheredZombifiedPiglinGameTests.class);
    private static final BlockPos START = new BlockPos(5, 2, 5);

    @GameTest(template = "source_altar_empty", timeoutTicks = 100)
    public static void piglinBoltQualificationAndFailedRoll(GameTestHelper h) {
        var pig = fixture(h);
        var level = h.getLevel();
        var point = pig.position();
        var box = new AABB(point, point).inflate(4);
        var decorative = bolt(level, point, true);
        h.runAfterDelay(4, () -> {
            decorative.discard();
            h.assertTrue(pig.isAlive() && pig.getHealth() == 24 && count(level, box) == 0, "Decorative bolt changed pig");
            var no = bolt(level, point, false);
            seedHit(pig, no, false);
            h.runAfterDelay(4, () -> {
                h.assertTrue(pig.isAlive() && pig.getHealth() < 24 && count(level, box) == 0, "Failed roll did not leave ordinary lightning damage");
                pig.getRandom().setSeed(seedFor(4, true));
                pig.thunderHit(level, no);
                h.assertTrue(pig.isAlive() && count(level, box) == 0, "One bolt rerolled on repeat hit");
                no.discard();
                float healthRatio = pig.getHealth() / pig.getMaxHealth();
                var yes = bolt(level, point, false);
                seedHit(pig, yes, true);
                h.runAfterDelay(4, () -> {
                    yes.discard();
                    var found = level.getEntitiesOfClass(WitheredZombifiedPiglinEntity.class, box);
                    h.assertTrue(pig.isRemoved() && found.size() == 1, "Real bolt failed to replace exactly one pig");
                    var z = found.get(0);
                    h.assertTrue(z.getMobType() == MobType.UNDEAD && z.getMaxHealth() == 36 && z.getArmorValue() == 4
                            && z.getAttributeValue(Attributes.ATTACK_DAMAGE) == 7, "Wrong species stats");
                    h.assertTrue(Math.abs(z.getHealth() - 36 * healthRatio) < 0.001F && z.hasCustomName()
                            && z.getCustomName().getString().equals("Ash Runner") && z.isCustomNameVisible()
                            && z.isPersistenceRequired() && z.isNoAi() && z.getMainHandItem().is(Items.GOLD_INGOT), "Conversion lost its identity or health ratio");
                    z.discard(); h.succeed();
                });
            });
        });
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 100)
    public static void piglinConversionRequiresSpaceAndAcceptedJoin(GameTestHelper h) {
        var pig = fixture(h);
        var level = h.getLevel();
        var pos = pig.position();
        var box = new AABB(pos, pos).inflate(4);
        h.setBlock(START.above(2), Blocks.OBSIDIAN);
        var blocked = bolt(level, pos, false);
        seedHit(pig, blocked, true);
        h.runAfterDelay(4, () -> {
            h.assertBlockPresent(Blocks.OBSIDIAN, START.above(2));
            h.assertTrue(pig.isAlive() && pig.getHealth() < 24 && count(level, box) == 0, "Blocked conversion changed the pig or created replacement");
            h.setBlock(START.above(2), Blocks.AIR);
            blocked.discard();
            int[] vetoes = {0};
            Consumer<EntityJoinLevelEvent> reject = e -> {
                if (e.getLevel() == level && e.getEntity() instanceof WitheredZombifiedPiglinEntity && box.contains(e.getEntity().position())) {
                    e.setCanceled(true); vetoes[0]++;
                }
            };
            MinecraftForge.EVENT_BUS.addListener(reject);
            var denied = bolt(level, pos, false);
            seedHit(pig, denied, true);
            h.runAfterDelay(4, () -> {
                MinecraftForge.EVENT_BUS.unregister(reject);
                denied.discard();
                h.assertTrue(vetoes[0] == 1 && pig.isAlive() && count(level, box) == 0 && pig.getMainHandItem().is(Items.GOLD_INGOT), "Rejected replacement did not preserve the original, vetoes=" + vetoes[0]);
                pig.discard(); h.succeed();
            });
        });
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 100)
    public static void piglinAttacksOwnSpeciesAndHitsOnSixthTick(GameTestHelper h) {
        setupArena(h);
        var level = h.getLevel();
        var at = Vec3.atBottomCenterOf(h.absolutePos(START));
        var predator = AkaishiForbiddenEntities.WITHERED_ZOMBIFIED_PIGLIN.get().create(level);
        var target = AkaishiForbiddenEntities.WITHERED_ZOMBIFIED_PIGLIN.get().create(level);
        var immune = EntityType.PIG.create(level);
        h.assertTrue(predator != null && target != null && immune != null, "Missing combat fixture");
        predator.moveTo(at);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setNoAi(true); target.moveTo(at.add(1.5, 0, 0));
        immune.setNoAi(true); immune.setInvulnerable(true); immune.moveTo(at.add(0, 0, 1.0));
        level.addFreshEntity(target); level.addFreshEntity(immune); level.addFreshEntity(predator);
        int[] started = {-1}, hit = {-1};
        for (int t = 1; t <= 25; t++) {
            final int tick = t;
            h.runAfterDelay(t, () -> {
                if (started[0] == -1 && predator.attackPoseId() != 0) {
                    started[0] = tick;
                    h.assertTrue(predator.getTarget() == target, "Invulnerable animal intercepted targeting of same species");
                }
                if (hit[0] == -1 && target.getHealth() < 36) hit[0] = tick;
            });
        }
        h.runAfterDelay(25, () -> {
            h.assertTrue(started[0] >= 0 && hit[0] - started[0] == 6 && target.getHealth() == 29,
                    "Expected exactly one hit on tick six: pose=" + started[0] + ", hit=" + hit[0] + ", HP=" + target.getHealth());
            LOG.info("PIGLIN_LUNGE_PASS pose={} hit={} HP={}", started[0], hit[0], target.getHealth());
            predator.discard(); target.discard(); immune.discard(); h.succeed();
        });
    }

    private static WitheredPigEntity fixture(GameTestHelper h) {
        setupArena(h);
        var level = h.getLevel();
        var pig = AkaishiForbiddenEntities.WITHERED_PIG.get().create(level);
        h.assertTrue(pig != null, "Missing live withered pig");
        pig.moveTo(Vec3.atBottomCenterOf(h.absolutePos(START)));
        pig.setHealth(24F); pig.setNoAi(true); pig.setPersistenceRequired();
        pig.setCustomName(Component.literal("Ash Runner")); pig.setCustomNameVisible(true);
        pig.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLD_INGOT));
        h.assertTrue(level.addFreshEntity(pig), "Pig not added");
        return pig;
    }

    private static void seedHit(WitheredPigEntity pig, LightningBolt bolt, boolean convert) {
        // Use the real Forge bolt tick and seed only immediately before its first target hit.
        Consumer<EntityStruckByLightningEvent> hook = new Consumer<>() {
            @Override public void accept(EntityStruckByLightningEvent event) {
                if (event.getEntity() != pig || event.getLightning() != bolt) return;
                pig.getRandom().setSeed(seedFor(4, convert));
                MinecraftForge.EVENT_BUS.unregister(this);
            }
        };
        MinecraftForge.EVENT_BUS.addListener(hook);
    }

    private static long seedFor(int divisor, boolean allow) {
        for (long seed = 0; seed < 100000; seed++) {
            if ((RandomSource.create(seed).nextInt(divisor) == 0) == allow) return seed;
        }
        throw new IllegalStateException("No deterministic seed");
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 1500)
    public static void naturalSpawnerSelectsActualPiglinOnUpperRock(GameTestHelper h) {
        var level = h.getLevel().getServer().getLevel(EmberGate.EMBER);
        h.assertTrue(level != null, "Ember dimension missing");
        var type = AkaishiForbiddenEntities.WITHERED_ZOMBIFIED_PIGLIN.get();
        h.assertTrue(type.getCategory() == MobCategory.MONSTER, "Piglin bypasses the monster cap");
        int populated = 0;
        for (var biome : level.registryAccess().registryOrThrow(Registries.BIOME).holders().toList()) {
            var entries = biome.value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap().stream()
                    .filter(entry -> entry.type == type).toList();
            h.assertTrue(biome.is(WitheredZombifiedPiglinSpawns.HABITAT) == !entries.isEmpty(), "Piglin leaked outside its habitat");
            if (!entries.isEmpty()) {
                var entry = entries.get(0); populated++;
                h.assertTrue(entries.size() == 1 && entry.getWeight().asInt() == 2 && entry.minCount == 1 && entry.maxCount == 1,
                        "Piglin was not registered as a weight-two singleton");
            }
        }
        h.assertTrue(populated == 3, "Piglin biome modifier expected 3 Ember habitats, got " + populated);
        // The two species share the Ember peaks and rift biomes used by the rock fixture.
        ChunkPos chunk = WitheredZoglinGameTests.rockPlateauHabitat(level, 7200, 7200);
        level.getChunk(chunk.x, chunk.z);
        var site = new BlockPos(chunk.getMiddleBlockX(), 241, chunk.getMiddleBlockZ());
        boolean removeTicket = !level.getForcedChunks().contains(chunk.toLong());
        if (removeTicket) level.setChunkForced(chunk.x, chunk.z, true);
        h.runAfterDelay(15, () -> assertNaturalPlateauSpawn(h, level, type, site, removeTicket));
    }

    private static void assertNaturalPlateauSpawn(GameTestHelper h, ServerLevel level,
                                                   EntityType<WitheredZombifiedPiglinEntity> type, BlockPos site, boolean removeTicket) {
        surface(level, site, 6);
        var box = new AABB(site).inflate(7, 4, 7);
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "PiglinPlateau"));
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
                var mob = (WitheredZombifiedPiglinEntity)e.getEntity();
                joins.put(mob.getUUID(), "canceled=" + e.isCanceled() + ",spawn=" + mob.getSpawnType()
                        + ",alive=" + mob.isAlive() + ",chunk=" + mob.chunkPosition());
            }
        };
        MinecraftForge.EVENT_BUS.addListener(audit);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, joining);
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
                            .filter(WitheredZombifiedPiglinEntity.class::isInstance).map(WitheredZombifiedPiglinEntity.class::cast)
                            .filter(z -> z.isAlive() && z.getSpawnType() == MobSpawnType.NATURAL).toList();
                    h.assertTrue(births.size() == 1 && joins.keySet().equals(births.keySet())
                                    && joins.values().stream().allMatch(z -> z.startsWith("canceled=false,spawn=NATURAL,alive=true")),
                            "Natural selection never reached the actual entity add: attempts=" + attempts + " events=" + births + " joins=" + joins);
                    LOG.info("PIGLIN_NATURAL_PLATEAU_PASS attempts={} births={} visible={} origins={} joins={}",
                            attempts, births.size(), visible.size(), births, joins);
                    // Preserve naturally created specimens in this isolated GameTest world. The save/reopen
                    // audit checks the exact UUID where the forced fixture being held is not yet visible.
                    h.succeed();
                } finally {
                    MinecraftForge.EVENT_BUS.unregister(audit);
                    MinecraftForge.EVENT_BUS.unregister(joining);
                    level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                    if (removeTicket) level.setChunkForced(site.getX() >> 4, site.getZ() >> 4, false);
                }
            });
            submitted = true;
        } finally {
            if (!submitted) {
                MinecraftForge.EVENT_BUS.unregister(audit);
                MinecraftForge.EVENT_BUS.unregister(joining);
                level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                if (removeTicket) level.setChunkForced(site.getX() >> 4, site.getZ() >> 4, false);
            }
        }
    }

    private static long count(ServerLevel level, AABB box) {
        return level.getEntitiesOfClass(WitheredZombifiedPiglinEntity.class, box).size();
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

    private static void surface(ServerLevel level, BlockPos foot, int radius) {
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            BlockPos at = foot.offset(x, 0, z);
            level.setBlockAndUpdate(at.below(), NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState());
            for (int y = 0; y <= 4; y++) level.setBlockAndUpdate(at.above(y), Blocks.AIR.defaultBlockState());
        }
    }
}
