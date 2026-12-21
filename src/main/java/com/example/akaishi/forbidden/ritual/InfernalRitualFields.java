package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.boss.guard.GuardedBoss;
import com.example.akaishi.forbidden.boss.guard.GuardedBossPart;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.soul.SoulContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class InfernalRitualFields {
    private record Field(String type, long paid, RitualCoreBlockEntity block, RitualRun run, boolean finalSecond) {}
    private record Ember(BlockPos core, RitualCoreBlockEntity block, RitualRun run, UUID actor, UUID target,
                         Vec3 ground, long impact, boolean finalSecond) {}
    private static final Map<ServerLevel, Map<BlockPos, Field>> FIELDS = new ConcurrentHashMap<>();
    private static final Map<ServerLevel, List<Ember>> EMBERS = new java.util.WeakHashMap<>();

    static void clearServerState() {
        FIELDS.clear();
        EMBERS.clear();
    }

    private InfernalRitualFields() {}

    static boolean protectedCreature(LivingEntity entity) {
        return entity instanceof GuardedBoss || entity instanceof GuardedBossPart || entity.getType().is(Tags.EntityTypes.BOSSES)
                || entity.getType() == EntityType.WITHER || entity.getType() == EntityType.ENDER_DRAGON
                || entity instanceof FamiliarEntity || entity instanceof OwnableEntity own && own.getOwnerUUID() != null
                || entity instanceof AbstractHorse horse && horse.getOwnerUUID() != null
                || entity instanceof Mob mob && InfernalRitualFollowers.bound(mob);
    }

    static boolean hostile(Mob mob) {
        return mob.isAlive() && mob instanceof Enemy && !protectedCreature(mob);
    }

    static void paid(ServerLevel level, BlockPos core, Player actor, String type) {
        if (!(level.getBlockEntity(core) instanceof RitualCoreBlockEntity block) || block.run() == null) return;
        if (type.equals(InfernalRituals.HARVEST) || type.equals(InfernalRituals.SCORCH)) {
            var fields = FIELDS.computeIfAbsent(level, key -> new ConcurrentHashMap<>());
            fields.values().removeIf(field -> level.getGameTime() - field.paid >= 20);
            RitualRun run = block.run();
            boolean finalSecond = run.sustain != null && run.second() >= run.sustain.duration();
            fields.put(core.immutable(), new Field(type, level.getGameTime(), block, run, finalSecond));
            return;
        }
        boolean rain = type.equals(InfernalRituals.RAIN);
        if (!rain && !type.equals(InfernalRituals.WARD)) return;
        int radius = rain ? 12 : 8;
        Vec3 origin = Vec3.atCenterOf(core);
        var targets = level.getEntitiesOfClass(Mob.class, new AABB(core).inflate(radius),
                mob -> hostile(mob) && !mob.isAlliedTo(actor) && mob.distanceToSqr(origin) <= radius * radius);
        if (rain) {
            targets.removeIf(mob -> level.players().stream().anyMatch(player -> !player.isSpectator() && mob.distanceToSqr(player) <= 16));
            if (targets.isEmpty()) return;
            Mob chosen = targets.get(level.random.nextInt(targets.size()));
            Vec3 ground = chosen.getBoundingBox().getCenter();
            var glow = AkaishiMagicParticles.glowOptions(0, 0xff8b37, .24f, 7, 1, 0, 0);
            // A purely visual projectile cannot ignite blocks. Its six-tick flight ends at the quoted point.
            level.sendParticles(glow, ground.x, ground.y + 2.4, ground.z, 0, 0, -.4, 0, 1);
            level.sendParticles(ParticleTypes.FLAME, ground.x, ground.y + 2.4, ground.z, 0, 0, -.4, 0, 1);
            RitualRun run = block.run();
            EMBERS.computeIfAbsent(level, key -> new ArrayList<>()).add(new Ember(core.immutable(), block, run,
                    actor.getUUID(), chosen.getUUID(), ground, level.getGameTime() + 6,
                    run.sustain != null && run.second() >= run.sustain.duration()));
        } else {
            targets.forEach(mob -> burn(level, mob, false));
        }
    }

    @SubscribeEvent public static void landEmbers(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        var pending = EMBERS.get(level);
        if (pending == null || pending.isEmpty()) return;
        var ready = new ArrayList<Ember>();
        pending.removeIf(ember -> {
            if (level.getGameTime() < ember.impact) return false;
            ready.add(ember);
            return true;
        });
        if (pending.isEmpty()) EMBERS.remove(level);
        for (var ember : ready) {
            if (!level.hasChunkAt(ember.core) || level.getBlockEntity(ember.core) != ember.block
                    || ember.block.run() != ember.run && !(ember.finalSecond && ember.block.run() == null)
                    || !(level.getEntity(ember.target) instanceof Mob mob) || !hostile(mob)) continue;
            Player actor = level.getPlayerByUUID(ember.actor);
            if (actor == null || mob.isAlliedTo(actor) || mob.distanceToSqr(Vec3.atCenterOf(ember.core)) > 144
                    || ember.ground.distanceToSqr(mob.getBoundingBox().getCenter()) > 2.25
                    || level.players().stream().anyMatch(player -> !player.isSpectator()
                        && (player.distanceToSqr(ember.ground) <= 16 || player.distanceToSqr(mob) <= 16))) continue;
            level.sendParticles(ParticleTypes.SMALL_FLAME, ember.ground.x, ember.ground.y, ember.ground.z,
                    5, .16, .12, .16, .025);
            burn(level, mob, true);
        }
    }

    private static void burn(ServerLevel level, Mob mob, boolean rain) {
        String key = rain ? "ForbiddenHexLastEmberRain" : "ForbiddenHexLastFlameWard";
        long now = level.getGameTime();
        var data = mob.getPersistentData();
        if (data.contains(key) && now - data.getLong(key) < 20) return;
        data.putLong(key, now);
        if (mob.fireImmune()) return;
        mob.setSecondsOnFire(4);
        mob.hurt(level.damageSources().inFire(), rain ? 5 : 1);
    }

    private static boolean covers(ServerLevel level, Vec3 target, String type, int radius) {
        var all = FIELDS.get(level);
        if (all == null) return false;
        long now = level.getGameTime();
        var entries = all.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            Field field = entry.getValue();
            BlockPos core = entry.getKey();
            // World generation can query PositionCheck off-thread. Only the server thread may read the altar.
            if (now - field.paid >= 20 || level.getServer().isSameThread() && (!level.hasChunkAt(core)
                    || level.getBlockEntity(core) != field.block
                    || field.block.run() != field.run && !(field.finalSecond && field.block.run() == null)
                    || field.run.isHolding())) {
                all.remove(core, field);
                continue;
            }
            if (field.type.equals(type) && target.distanceToSqr(Vec3.atCenterOf(core)) <= radius * radius) return true;
        }
        return false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void harvest(LivingDropsEvent event) {
        var mob = event.getEntity();
        if (!(mob.level() instanceof ServerLevel level) || !(mob instanceof Mob)
                || !(mob instanceof Animal || mob instanceof Enemy) || protectedCreature(mob)
                || !covers(level, mob.position(), InfernalRituals.HARVEST, 8)) return;
        ItemStack fragments = new ItemStack(SoulContent.SOUL_FRAGMENT.get(), mob instanceof Enemy ? 2 : 1);
        event.getDrops().add(new ItemEntity(level, mob.getX(), mob.getY(), mob.getZ(), fragments));
    }

    @SubscribeEvent
    public static void spawn(MobSpawnEvent.PositionCheck event) {
        if (event.getSpawnType() != MobSpawnType.NATURAL && event.getSpawnType() != MobSpawnType.CHUNK_GENERATION) return;
        if (event.getEntity() instanceof Enemy && !protectedCreature(event.getEntity())
                && covers(event.getLevel().getLevel(), new Vec3(event.getX(), event.getY(), event.getZ()), InfernalRituals.SCORCH, 16)) {
            event.setResult(Event.Result.DENY);
        }
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            FIELDS.remove(level);
            EMBERS.remove(level);
        }
    }

    static void stopped(ServerLevel level, BlockPos core) {
        var fields = FIELDS.get(level);
        if (fields != null) fields.computeIfPresent(core, (pos, field) -> field.finalSecond ? field : null);
    }
}
