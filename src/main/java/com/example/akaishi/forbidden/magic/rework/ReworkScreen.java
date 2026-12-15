package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.brewing.BrewingPotionProjectile;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.exec.resolve.MagicResolvers;
import com.example.akaishi.forbidden.mixin.ReworkArrowPickupAccess;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 屏 (2026-11-27, user Q1=A, Q2=A): one world-fixed, front-facing intercept plane per player.
 *
 * <p>Placed at cast commit {@link #OFFSET} blocks in front of the caster's feet along the horizontal look, facing that
 * direction; it does not turn with the caster afterwards. Half-width is the compiled radius, height the compiled
 * {@code height}. Only a registered projectile whose path this tick crosses the plane from the front side, fired by
 * a non-allied shooter, is stopped, for its fixed IP price ({@link #cost}). When the remaining IP is below that price
 * the projectile passes and IP is unchanged. The screen ends when IP reaches 0, at expiry, when the caster dies /
 * changes dimension / logs out (lifecycle), or when its chunk unloads. Unregistered projectiles (other mods,
 * IncinerationBomb, chimera skills, ender pearls, fireworks, ...) are never intercepted. Transient, never saved.
 * Each interception costs at least 1 IP, so the number of handled events is bounded by the paid capacity.
 */
public final class ReworkScreen {
    public static final double OFFSET = 1.5;
    /** How far outside the plane a projectile may be at tick end and still be checked (covers fast arrows). */
    private static final double SWEEP_MARGIN = 8;
    private static final Map<EntityType<?>, Integer> COST = Map.ofEntries(
            Map.entry(EntityType.ARROW, 2), Map.entry(EntityType.SPECTRAL_ARROW, 2), Map.entry(EntityType.TRIDENT, 4),
            Map.entry(EntityType.SMALL_FIREBALL, 3), Map.entry(EntityType.FIREBALL, 6), Map.entry(EntityType.WITHER_SKULL, 6),
            Map.entry(EntityType.POTION, 2), Map.entry(EntityType.SNOWBALL, 1), Map.entry(EntityType.EGG, 1),
            Map.entry(EntityType.SHULKER_BULLET, 1), Map.entry(EntityType.LLAMA_SPIT, 1));

    /** 绕+屏 (2026-11-27, Q4=A): one revolution every ORBIT_PERIOD ticks; each carrier is a small outward-facing screen. */
    public static final int ORBIT_PERIOD = 40;
    public static final double ORBIT_HALF_WIDTH = .5;

    private long intent;
    private ResourceKey<Level> dimension;
    private Vec3 center = Vec3.ZERO, normal = Vec3.ZERO;
    private double halfWidth, height;
    private ExactValue remaining = ExactValue.ZERO;
    private long until;
    private boolean live;
    private int intercepted;
    /** Orbit mode: carriers > 0, centred on the owner's feet each check; phase 0 = the horizontal look at commit. */
    private int carriers;
    private double orbitRadius, orbitYaw;
    private long orbitStart;
    private ServerPlayer soundOwner;
    private ServerLevel soundLevel;
    private ReworkCastFx.Stream visuals;

    /** Fixed IP price of one registered projectile; 0 means "not supported, never intercepted". */
    public static int cost(Entity projectile) {
        if (projectile instanceof BrewingPotionProjectile) return 1;
        Integer c = COST.get(projectile.getType());
        return c == null ? 0 : c;
    }

    public boolean live(long now) {
        if (live && (now >= until || remaining.signum() <= 0)) {
            if (now >= until && remaining.signum() > 0) {
                Vec3 at = carriers > 0 && soundOwner != null ? soundOwner.position() : center;
                ReworkCastFx.sound(soundOwner, soundLevel, at, ReworkCastFx.Sound.SCREEN_EXPIRE);
            }
            clear();
        }
        return live;
    }
    public ExactValue remaining() { return remaining; }
    public long until() { return until; }
    public long intent() { return intent; }
    public Vec3 center() { return center; }
    public Vec3 normal() { return normal; }
    public double halfWidth() { return halfWidth; }
    public double height() { return height; }
    /** Interceptions since the last install (kept after the screen ends, for receipts/tests). */
    public int intercepted() { return intercepted; }

    /** Pure admission. Like the ward: an equal-or-weaker screen never replaces a live one. */
    public boolean canInstall(ExactValue capacity, int ticks, long now) {
        if (capacity == null || capacity.signum() <= 0 || ticks < 1 || ticks > 200 || now < 0 || now > Long.MAX_VALUE - ticks)
            return false;
        return !live(now) || capacity.compareTo(remaining) > 0;
    }

    public static Vec3 facing(ServerPlayer caster) {
        Vec3 look = Vec3.directionFromRotation(0, caster.getYRot());
        return new Vec3(look.x, 0, look.z).normalize();
    }

    public boolean install(ServerPlayer caster, long intent, ExactValue capacity, double halfWidth, double height, int ticks, long now) {
        if (!canInstall(capacity, ticks, now) || !(halfWidth > 0) || !(height > 0)) return false;
        Vec3 n = facing(caster);
        Vec3 c = caster.position().add(n.scale(OFFSET));
        if (!caster.serverLevel().isLoaded(BlockPos.containing(c))) return false;
        closeVisuals();
        this.intent = intent; dimension = caster.level().dimension(); center = c; normal = n;
        this.halfWidth = halfWidth; this.height = height;
        remaining = capacity; until = now + ticks; live = true; intercepted = 0; carriers = 0;
        soundOwner(caster);
        return true;
    }

    /**
     * 绕+屏 (Q4=A): {@code carriers} small screens circling the caster's feet at {@code radius}, each facing outward,
     * {@link #ORBIT_HALF_WIDTH} wide each side and {@code height} tall; all of them spend this one IP pool.
     */
    public boolean installOrbit(ServerPlayer caster, long intent, ExactValue capacity, int carriers, double radius,
                                double height, int ticks, long now) {
        if (!canInstall(capacity, ticks, now) || carriers < 1 || carriers > 3 || !(radius > 0) || !(height > 0)) return false;
        if (!caster.serverLevel().isLoaded(caster.blockPosition())) return false;
        Vec3 n = facing(caster);
        closeVisuals();
        this.intent = intent; dimension = caster.level().dimension(); center = caster.position(); normal = n;
        halfWidth = ORBIT_HALF_WIDTH; this.height = height;
        this.carriers = carriers; orbitRadius = radius; orbitYaw = Math.atan2(n.z, n.x); orbitStart = now;
        remaining = capacity; until = now + ticks; live = true; intercepted = 0;
        soundOwner(caster);
        return true;
    }

    /** 置屏 (batch 2, Q3=A): a world-fixed plane at {@code center} facing {@code normal}'s horizontal part. */
    public boolean installAt(ServerLevel level, long intent, ExactValue capacity, Vec3 center, Vec3 normal,
                             double halfWidth, double height, int ticks, long now) {
        if (!canInstall(capacity, ticks, now) || !(halfWidth > 0) || !(height > 0) || normal == null
                || normal.horizontalDistanceSqr() < 1e-12 || !level.isLoaded(BlockPos.containing(center))) return false;
        closeVisuals();
        this.intent = intent; dimension = level.dimension(); this.center = center; this.normal = new Vec3(normal.x, 0, normal.z).normalize();
        this.halfWidth = halfWidth; this.height = height;
        remaining = capacity; until = now + ticks; live = true; intercepted = 0; carriers = 0;
        soundOwner = null; soundLevel = level;
        return true;
    }

    public int carriers() { return carriers; }

    /** Outward direction of orbit carrier {@code i} at {@code now}: phase 0 is the commit look, evenly spaced. */
    Vec3 orbitDirection(int i, long now) {
        double angle = orbitYaw + 2 * Math.PI * ((double) Math.floorMod(now - orbitStart, ORBIT_PERIOD) / ORBIT_PERIOD
                + (double) i / carriers);
        return new Vec3(Math.cos(angle), 0, Math.sin(angle));
    }

    void soundOwner(ServerPlayer owner) { soundOwner = owner; soundLevel = owner.serverLevel(); }

    void show(ReworkCastFx.Stream cast, long now) {
        if (cast != null && live && visuals == null) visuals = cast.screen(center, normal, (int)(until - now));
    }

    void syncViewers(Vec3 at) {
        if (visuals != null) visuals.syncScreen(at);
    }

    private void closeVisuals() {
        if (visuals != null) visuals.closeScreen();
        visuals = null;
    }

    public void clear() {
        closeVisuals();
        live = false; remaining = ExactValue.ZERO; carriers = 0; soundOwner = null; soundLevel = null;
    }

    /** Fraction along a->b where the path enters the face from the front side, or -1. */
    double crossing(Vec3 a, Vec3 b) { return crossing(a, b, center, normal); }

    private double crossing(Vec3 a, Vec3 b, Vec3 c, Vec3 n) {
        double d0 = a.subtract(c).dot(n), d1 = b.subtract(c).dot(n);
        if (!(d0 > 0 && d1 <= 0)) return -1;
        double t = d0 / (d0 - d1);
        Vec3 q = a.add(b.subtract(a).scale(t));
        Vec3 right = new Vec3(-n.z, 0, n.x);
        double lateral = q.subtract(c).dot(right), up = q.y - c.y;
        return Math.abs(lateral) <= halfWidth && up >= 0 && up <= height ? t : -1;
    }

    /** Earliest crossing over every orbit carrier around the owner's current feet; a carrier inside a wall is skipped. */
    private record Crossing(double fraction, Vec3 normal) {}

    private Crossing orbitCrossing(ServerPlayer owner, Vec3 a, Vec3 b, long now) {
        double best = -1;
        Vec3 face = normal;
        Vec3 feet = owner.position();
        for (int i = 0; i < carriers; i++) {
            Vec3 n = orbitDirection(i, now);
            Vec3 c = feet.add(n.scale(orbitRadius));
            BlockPos mid = BlockPos.containing(c.add(0, height / 2, 0));
            var level = owner.serverLevel();
            if (!level.isLoaded(mid) || !level.getBlockState(mid).getCollisionShape(level, mid).isEmpty()) continue;
            double t = crossing(a, b, c, n);
            if (t >= 0 && (best < 0 || t < best)) {
                best = t;
                face = n;
            }
        }
        return best < 0 ? null : new Crossing(best, face);
    }

    /** Owner, allies and pets of allies pass. A projectile with no loaded shooter (dispenser) is not friendly evidence. */
    static boolean hostile(ServerPlayer owner, Projectile projectile) {
        Entity shooter = projectile.getOwner();
        if (shooter == null) return true;
        if (shooter == owner) return false;
        if (shooter instanceof LivingEntity living) return !ReworkDirectCasts.allied(owner, living);
        return !MagicResolvers.allied(owner, shooter);
    }

    /** True when this screen stopped the projectile: IP debited by its price and the projectile removed. */
    boolean tryIntercept(ServerPlayer owner, Projectile projectile, Vec3 a, Vec3 b, long now) {
        if (!live(now) || projectile.isRemoved() || projectile.level().dimension() != dimension) return false;
        int c = cost(projectile);
        if (c <= 0 || !hostile(owner, projectile)) return false;
        var hit = carriers > 0 ? orbitCrossing(owner, a, b, now) : null;
        double t = carriers == 0 ? crossing(a, b) : hit != null ? hit.fraction() : -1;
        if (t < 0) return false;
        ExactValue price = ExactValue.of(c);
        if (remaining.compareTo(price) < 0) return false; // Not enough IP: it flies on, IP unchanged.
        remaining = remaining.subtract(price); intercepted++;
        Vec3 at = a.add(b.subtract(a).scale(t));
        stop(projectile, at);
        if (visuals != null) visuals.ripple(at, hit == null ? normal : hit.normal(), remaining.signum() <= 0);
        ReworkCastFx.sound(owner, (ServerLevel) projectile.level(), at, remaining.signum() <= 0
                ? ReworkCastFx.Sound.SCREEN_EXHAUSTED : ReworkCastFx.Sound.SCREEN_INTERCEPT);
        if (remaining.signum() <= 0) clear();
        return true;
    }

    /** A pick-up-able arrow/trident drops as its item at the crossing point instead of being destroyed. */
    static void stop(Projectile projectile, Vec3 at) {
        if (projectile instanceof AbstractArrow arrow && arrow.pickup == AbstractArrow.Pickup.ALLOWED) {
            var stack = ((ReworkArrowPickupAccess) arrow).forbiddenHex$pickupItem();
            if (!stack.isEmpty()) {
                var item = new ItemEntity(projectile.level(), at.x, at.y, at.z, stack.copy());
                item.setDeltaMovement(Vec3.ZERO);
                projectile.level().addFreshEntity(item);
            }
        }
        projectile.discard();
    }

    /** Impact path: the projectile would hit something at {@code hit} during this tick's move. Only a crossing
     * before that hit point counts, so a wall or target in front of the screen is still hit normally. */
    public static boolean interceptImpact(Projectile projectile, Vec3 hit) {
        if (!(projectile.level() instanceof ServerLevel level)) return false;
        Vec3 a = projectile.position(), b = hit != null ? hit : a.add(projectile.getDeltaMovement());
        for (ServerPlayer player : List.copyOf(level.players())) {
            var state = MagicStates.state(player);
            if (state != null && state.reworkScreen().tryIntercept(player, projectile, a, b, ReworkServerSessions.clock(player))) return true;
        }
        // 置屏 / 屏笼 (batch 2): placed screens after every owner's own screen.
        return ReworkPlacedScreens.interceptImpact(projectile, hit);
    }

    /** Tick path (level tick END): projectiles that crossed a live screen this tick without hitting anything. */
    public static void tickLevel(ServerLevel level) {
        ReworkPlacedScreens.tickLevel(level); // 置屏 / 屏笼 (batch 2).
        if (level.players().isEmpty()) return;
        for (ServerPlayer player : List.copyOf(level.players())) {
            var state = MagicStates.state(player);
            if (state == null) continue;
            var screen = state.reworkScreen();
            long now = ReworkServerSessions.clock(player);
            if (!screen.live(now)) continue;
            // An orbit follows its owner: it is centred on the owner's current feet, a fixed screen on its frozen centre.
            Vec3 at = screen.carriers > 0 ? player.position() : screen.center;
            if (screen.dimension != level.dimension() || !level.isLoaded(BlockPos.containing(at))) { screen.clear(); continue; }
            screen.syncViewers(at);
            double r = (screen.carriers > 0 ? screen.orbitRadius : 0) + screen.halfWidth + SWEEP_MARGIN;
            var box = new AABB(at.x - r, at.y - SWEEP_MARGIN, at.z - r,
                    at.x + r, at.y + screen.height + SWEEP_MARGIN, at.z + r);
            for (Projectile p : level.getEntitiesOfClass(Projectile.class, box)) {
                if (!screen.live(now)) break;
                screen.tryIntercept(player, p, new Vec3(p.xo, p.yo, p.zo), p.position(), now);
            }
        }
    }
}
