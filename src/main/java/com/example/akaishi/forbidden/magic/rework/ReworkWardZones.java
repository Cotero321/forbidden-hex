package com.example.akaishi.forbidden.magic.rework;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 置护 (batch 2, 2026-11-27, Q2=A): one anchored shared absorption pool per owner. Membership is live: any legal ally
 * of the owner (or the owner) standing in the frozen cylinder when it takes damage is protected from the same pool;
 * leaving the area ends the protection. Runs after the victim's own personal ward (players: ReworkPersonalWardMixin;
 * other allies: LivingDamageEvent LOWEST). Overlapping pools are spent oldest first, then by owner UUID. No periodic
 * refill; an equal-or-weaker pool never replaces a live one. Not persisted: logout/death/dimension/stop clear it.
 */
public final class ReworkWardZones {
    public static final class Zone {
        private final UUID owner; private final ServerPlayer player; private final ResourceKey<Level> dimension; private final Vec3 center;
        private final double radius, height; private final long started;
        private final ReworkPersonalWard pool = new ReworkPersonalWard();
        /** The owner instance is held directly (cleared on logout/death/dimension/stop), never looked up by UUID. */
        private Zone(ServerPlayer player, ResourceKey<Level> dimension, Vec3 center, double radius, double height, long started) {
            this.owner = player.getUUID(); this.player = player; this.dimension = dimension; this.center = center;
            this.radius = radius; this.height = height; this.started = started;
        }
        private ReworkCastFx.Stream visual;
        private long lastRipple = Long.MIN_VALUE;
        private static final Vec3 UP = new Vec3(0, 1, 0);

        void show(ReworkCastFx.Stream source, int ticks) {
            visual = source.screen(center, UP, ticks);
        }

        private void absorbed(long now) {
            if (visual == null) return;
            boolean exhausted = !live(now);
            if (lastRipple != now || exhausted) visual.ripple(center, UP, exhausted);
            lastRipple = now;
            if (exhausted) close();
        }

        private void close() {
            if (visual != null) visual.closeScreen();
            visual = null;
        }

        public UUID owner() { return owner; }
        public Vec3 center() { return center; }
        public double radius() { return radius; }
        public double height() { return height; }
        public boolean live(long now) { return pool.snapshot(now).active(); }
        public ExactValue remaining(long now) { return pool.snapshot(now).remaining(); }
        public long expires() { return pool.peek().expiresTick(); }
        /** Same slab/disc test as an area 置 selection: vertical overlap and nearest horizontal point within radius. */
        public boolean contains(LivingEntity body) {
            AABB box = body.getBoundingBox();
            if (box.maxY < center.y || box.minY > center.y + height) return false;
            double nx = clamp(center.x, box.minX, box.maxX) - center.x, nz = clamp(center.z, box.minZ, box.maxZ) - center.z;
            return nx * nx + nz * nz <= radius * radius;
        }
    }
    private static final Map<UUID, Zone> ZONES = new LinkedHashMap<>();

    static void clearServerState() {
        ZONES.clear();
    }
    private ReworkWardZones() {}

    public static Zone zone(UUID owner) { return ZONES.get(owner); }

    /** Pure admission, before payment. */
    public static boolean canInstall(UUID owner, ExactValue capacity, int ticks, long now) {
        if (owner == null || capacity == null || capacity.signum() <= 0 || ticks < 1 || ticks > 200
                || now < 0 || now > Long.MAX_VALUE - ticks) return false;
        Zone z = ZONES.get(owner);
        return z == null || !z.live(now) || capacity.compareTo(z.remaining(now)) > 0;
    }

    public static boolean install(ServerPlayer owner, long intent, ExactValue capacity, Vec3 center, double radius,
                                  double height, int ticks, long now) {
        if (!canInstall(owner.getUUID(), capacity, ticks, now) || intent < 0 || !(radius > 0) || !(height > 0)
                || !owner.serverLevel().isLoaded(BlockPos.containing(center))) return false;
        Zone z = new Zone(owner, owner.level().dimension(), center, radius, height, now);
        if (!z.pool.install(intent, capacity, ticks, now)) return false;
        z.pool.drainVisualTransitions();
        Zone previous = ZONES.put(owner.getUUID(), z);
        if (previous != null) previous.close();
        return true;
    }

    /** Residual damage after every live pool covering this victim; input is after the victim's own ward. */
    public static float absorb(LivingEntity victim, float damage) {
        if (!Float.isFinite(damage) || !(damage > 0) || ZONES.isEmpty() || !(victim.level() instanceof ServerLevel level)
                || level.getServer() == null || !victim.isAlive()) return damage;
        long now = level.getServer().overworld().getGameTime();
        List<Zone> order = new ArrayList<>(ZONES.values());
        order.sort(Comparator.comparingLong((Zone z) -> z.started).thenComparing(z -> z.owner));
        for (Zone z : order) {
            if (!(damage > 0)) break;
            if (z.dimension != level.dimension() || !z.live(now) || !z.contains(victim)) continue;
            ServerPlayer owner = z.player;
            if (owner.isRemoved() || !owner.isAlive() || owner.level() != level) continue;
            if (victim != owner && !ReworkDirectCasts.allied(owner, victim)) continue;
            float before = damage;
            damage = z.pool.absorb(damage, now);
            if (damage < before) z.absorbed(now);
            z.pool.drainVisualTransitions();
        }

        return damage;
    }

    public static void tick(UUID owner, long now) {
        Zone zone = ZONES.get(owner);
        if (zone == null) return;
        if (!zone.live(now)) clear(owner);
        else if (zone.visual != null) zone.visual.syncScreen(zone.center);
    }

    public static void clear(UUID owner) {
        Zone previous = ZONES.remove(owner);
        if (previous != null) previous.close();
    }

    private static double clamp(double v, double min, double max) { return v < min ? min : v > max ? max : v; }
}
