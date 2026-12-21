package com.example.akaishi.forbidden.magic.rework;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 置屏 / 置+屏+笼 (batch 2, 2026-11-27, Q3=A). Each owner has at most one placed plane screen and one screen cage,
 * both separate from the caster's own 屏 (MagicState.reworkScreen). The plane stands on the anchor facing the caster's
 * frozen horizontal look and reuses {@link ReworkScreen}'s front-side crossing and IP pricing. The cage is a sphere shell
 * around the anchor that stops only registered hostile projectiles entering it from outside; one shared IP pool.
 * Neither blocks living bodies. Not persisted: logout/death/dimension/stop clear them.
 */
public final class ReworkPlacedScreens {
    private static final double SWEEP_MARGIN = 8;

    public static final class Cage {
        private ResourceKey<Level> dimension;
        private Vec3 center = Vec3.ZERO;
        private double radius;
        private ExactValue remaining = ExactValue.ZERO;
        private long until, intent;
        private boolean live;
        private int intercepted;
        private ServerPlayer soundOwner;
        private ServerLevel soundLevel;
        private ReworkCastFx.Stream visuals;
        public boolean live(long now) {
            if (live && (now >= until || remaining.signum() <= 0)) {
                if (now >= until && remaining.signum() > 0)
                    ReworkCastFx.sound(soundOwner, soundLevel, center, ReworkCastFx.Sound.SCREEN_EXPIRE);
                clear();
            }
            return live;
        }
        void show(ReworkCastFx.Stream cast, long now) {
            if (cast != null && live && visuals == null) visuals = cast.screen(center, new Vec3(0,1,0), (int)(until - now));
        }
        public void clear() {
            if (visuals != null) visuals.closeScreen();
            visuals = null;
            live = false; remaining = ExactValue.ZERO; soundOwner = null; soundLevel = null;
        }
        public ExactValue remaining() { return remaining; }
        public Vec3 center() { return center; }
        public double radius() { return radius; }
        public long until() { return until; }
        public long intent() { return intent; }
        public int intercepted() { return intercepted; }
        public boolean canInstall(ExactValue capacity, int ticks, long now) {
            if (capacity == null || capacity.signum() <= 0 || ticks < 1 || ticks > 200 || now < 0 || now > Long.MAX_VALUE - ticks)
                return false;
            return !live(now) || capacity.compareTo(remaining) > 0;
        }
        boolean install(ServerLevel level, long intent, ExactValue capacity, Vec3 center, double radius, int ticks, long now) {
            if (!canInstall(capacity, ticks, now) || !(radius > 0) || !level.isLoaded(BlockPos.containing(center))) return false;
            clear();
            dimension = level.dimension(); this.center = center; this.radius = radius; this.intent = intent;
            remaining = capacity; until = now + ticks; live = true; intercepted = 0;
            soundOwner = null; soundLevel = level;
            return true;
        }
        /** Fraction along a->b where the path enters the sphere from outside, or -1 (already inside or no entry). */
        static double entry(Vec3 a, Vec3 b, Vec3 c, double r) {
            Vec3 d = b.subtract(a), f = a.subtract(c);
            double cc = f.dot(f) - r * r;
            if (cc <= 0) return -1; // Starts inside: outbound or internal, never intercepted.
            double aa = d.dot(d);
            if (aa < 1e-12) return -1;
            double bb = 2 * f.dot(d), disc = bb * bb - 4 * aa * cc;
            if (disc < 0) return -1;
            double t = (-bb - Math.sqrt(disc)) / (2 * aa);
            return t >= 0 && t <= 1 ? t : -1;
        }
        boolean tryIntercept(ServerPlayer owner, Projectile projectile, Vec3 a, Vec3 b, long now) {
            if (!live(now) || projectile.isRemoved() || projectile.level().dimension() != dimension) return false;
            int c = ReworkScreen.cost(projectile);
            if (c <= 0 || !ReworkScreen.hostile(owner, projectile)) return false;
            double t = entry(a, b, center, radius);
            if (t < 0) return false;
            ExactValue price = ExactValue.of(c);
            if (remaining.compareTo(price) < 0) return false; // Not enough IP: it flies on, IP unchanged.
            remaining = remaining.subtract(price); intercepted++;
            Vec3 at = a.add(b.subtract(a).scale(t));
            ReworkScreen.stop(projectile, at);
            if (visuals != null) visuals.ripple(at, at.subtract(center).normalize(), remaining.signum() <= 0);
            ReworkCastFx.sound(owner, (ServerLevel) projectile.level(), at, remaining.signum() <= 0
                    ? ReworkCastFx.Sound.SCREEN_EXHAUSTED : ReworkCastFx.Sound.SCREEN_INTERCEPT);
            if (remaining.signum() <= 0) clear();
            return true;
        }
    }

    private static final Map<UUID, ReworkScreen> PLANES = new LinkedHashMap<>();
    private static final Map<UUID, Cage> CAGES = new LinkedHashMap<>();
    /** Owner instances held directly (cleared on logout/death/dimension/stop), never looked up by UUID. */
    private static final Map<UUID, ServerPlayer> OWNERS = new HashMap<>();

    static void clearServerState() {
        PLANES.clear();
        CAGES.clear();
        OWNERS.clear();
    }
    private static ServerPlayer owner(UUID id) {
        ServerPlayer p = OWNERS.get(id);
        return p == null || p.isRemoved() || !p.isAlive() ? null : p;
    }
    private ReworkPlacedScreens() {}

    public static ReworkScreen plane(UUID owner) { return PLANES.get(owner); }
    public static Cage cage(UUID owner) { return CAGES.get(owner); }

    public static boolean canInstallPlane(UUID owner, ExactValue capacity, int ticks, long now) {
        var s = PLANES.get(owner);
        return (s == null ? new ReworkScreen() : s).canInstall(capacity, ticks, now);
    }
    public static boolean canInstallCage(UUID owner, ExactValue capacity, int ticks, long now) {
        var c = CAGES.get(owner);
        return (c == null ? new Cage() : c).canInstall(capacity, ticks, now);
    }

    public static boolean installPlane(ServerPlayer owner, long intent, ExactValue capacity, Vec3 center, Vec3 normal,
                                       double halfWidth, double height, int ticks, long now) {
        OWNERS.put(owner.getUUID(), owner);
        var s = PLANES.computeIfAbsent(owner.getUUID(), k -> new ReworkScreen());
        boolean installed = s.installAt(owner.serverLevel(), intent, capacity, center, normal, halfWidth, height, ticks, now);
        if (installed) s.soundOwner(owner);
        return installed;
    }
    public static boolean installCage(ServerPlayer owner, long intent, ExactValue capacity, Vec3 center, double radius,
                                      int ticks, long now) {
        OWNERS.put(owner.getUUID(), owner);
        var c = CAGES.computeIfAbsent(owner.getUUID(), k -> new Cage());
        boolean installed = c.install(owner.serverLevel(), intent, capacity, center, radius, ticks, now);
        if (installed) c.soundOwner = owner;
        return installed;
    }

    /** Impact path: only a crossing before the hit point counts (same contract as {@link ReworkScreen#interceptImpact}). */
    public static boolean interceptImpact(Projectile projectile, Vec3 hit) {
        if (!(projectile.level() instanceof ServerLevel level) || level.getServer() == null) return false;
        if (PLANES.isEmpty() && CAGES.isEmpty()) return false;
        Vec3 a = projectile.position(), b = hit != null ? hit : a.add(projectile.getDeltaMovement());
        for (var e : List.copyOf(PLANES.entrySet())) {
            ServerPlayer owner = owner(e.getKey());
            if (owner != null && e.getValue().tryIntercept(owner, projectile, a, b, ReworkServerSessions.clock(owner))) return true;
        }
        for (var e : List.copyOf(CAGES.entrySet())) {
            ServerPlayer owner = owner(e.getKey());
            if (owner != null && e.getValue().tryIntercept(owner, projectile, a, b, ReworkServerSessions.clock(owner))) return true;
        }
        return false;
    }

    /** Tick path (level tick END): projectiles that crossed a live placed screen or entered a cage this tick. */
    public static void tickLevel(ServerLevel level) {
        if (level.getServer() == null || PLANES.isEmpty() && CAGES.isEmpty()) return;
        for (var e : List.copyOf(PLANES.entrySet())) {
            ServerPlayer owner = owner(e.getKey());
            var s = e.getValue();
            if (owner == null) { s.clear(); PLANES.remove(e.getKey()); continue; }
            if (owner.serverLevel() != level) continue;
            long now = ReworkServerSessions.clock(owner);
            if (!s.live(now) || !level.isLoaded(BlockPos.containing(s.center()))) continue;
            s.syncViewers(s.center());
            double r = s.halfWidth() + SWEEP_MARGIN;
            Vec3 c = s.center();
            var box = new AABB(c.x - r, c.y - SWEEP_MARGIN, c.z - r, c.x + r, c.y + s.height() + SWEEP_MARGIN, c.z + r);
            for (Projectile p : level.getEntitiesOfClass(Projectile.class, box)) {
                if (!s.live(now)) break;
                s.tryIntercept(owner, p, new Vec3(p.xo, p.yo, p.zo), p.position(), now);
            }
        }
        for (var e : List.copyOf(CAGES.entrySet())) {
            ServerPlayer owner = owner(e.getKey());
            var cage = e.getValue();
            if (owner == null) { cage.clear(); CAGES.remove(e.getKey()); continue; }
            if (owner.serverLevel() != level) continue;
            long now = ReworkServerSessions.clock(owner);
            if (!cage.live(now) || cage.dimension != level.dimension() || !level.isLoaded(BlockPos.containing(cage.center))) continue;
            if (cage.visuals != null) cage.visuals.syncScreen(cage.center);
            var box = new AABB(cage.center, cage.center).inflate(cage.radius + SWEEP_MARGIN);
            for (Projectile p : level.getEntitiesOfClass(Projectile.class, box)) {
                if (!cage.live(now)) break;
                cage.tryIntercept(owner, p, new Vec3(p.xo, p.yo, p.zo), p.position(), now);
            }
        }
    }

    public static void clear(UUID owner) {
        var plane = PLANES.remove(owner);
        var cage = CAGES.remove(owner);
        if (plane != null) plane.clear();
        if (cage != null) cage.clear();
        OWNERS.remove(owner);
    }
}
