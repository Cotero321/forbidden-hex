package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.magic.MagicStates;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 影 (2026-11-27, user Q3=A / Q4=A): at most one live decoy per owner across every cast.
 *
 * <p>A second 置影/附影 is refused before payment while one lives (it never replaces the old one). Lifetime is the
 * compiled one: 60 ticks, at most {@link #MAX_TICKS}. On install, every goal-driven, non-boss mob within
 * {@link #RADIUS} blocks of the decoy whose current target is the owner turns to the decoy; while it lives, such a mob
 * newly locking the owner turns to it as well ({@link #redirect}). Mobs that were not locked on the owner are untouched.
 * When the decoy ends (expiry, removal, chunk unload, owner death/logout/dimension change) each mob still locked on it
 * returns to the owner if the owner is still a valid target, otherwise its target is cleared. Brain-driven mobs
 * (piglins, wardens, ...) are left alone in this batch. Transient: owned by {@code MagicState}, never saved.
 */
public final class ReworkDecoys {
    public static final int MAX_TICKS = 200;
    public static final double RADIUS = 16;
    private static final double HALF_WIDTH = .3, HEIGHT = 1.8, EPSILON = 1e-3;

    private ReworkDecoyEntity decoy;
    private final Set<UUID> redirected = new LinkedHashSet<>();

    /** The live decoy or null; an ended one (expired, removed, owner gone or in another level) is settled first. */
    public ReworkDecoyEntity live(ServerPlayer owner, long now) {
        var d = decoy;
        if (d != null && (d.isRemoved() || !d.isAlive() || now >= d.until() || owner == null
                || owner.isRemoved() || !owner.isAlive() || owner.level() != d.level())) end(owner);
        return decoy;
    }

    /** Pure-admission view used before payment: true when no decoy of this owner is alive. */
    public boolean canInstall(ServerPlayer owner, long now) { return owner != null && live(owner, now) == null; }

    /** 0.6 x 1.8 standing room with its feet on {@code feet}, in loaded chunks. */
    public static boolean space(ServerLevel level, Vec3 feet) {
        BlockPos base = BlockPos.containing(feet);
        if (!level.hasChunkAt(base) || !level.hasChunkAt(base.above(2))) return false;
        return level.noCollision(new AABB(feet.x - HALF_WIDTH, feet.y + EPSILON, feet.z - HALF_WIDTH,
                feet.x + HALF_WIDTH, feet.y + HEIGHT, feet.z + HALF_WIDTH));
    }

    public boolean install(ServerPlayer owner, Vec3 feet, int ticks, long now) {
        if (ticks < 1 || ticks > MAX_TICKS || now > Long.MAX_VALUE - ticks || !canInstall(owner, now)) return false;
        ServerLevel level = owner.serverLevel();
        if (!space(level, feet)) return false;
        var entity = AkaishiForbiddenEntities.REWORK_DECOY.get().create(level);
        if (entity == null) return false;
        entity.moveTo(feet.x, feet.y, feet.z, owner.getYRot(), 0);
        entity.setYHeadRot(owner.getYRot()); entity.yBodyRot = owner.getYRot();
        entity.bind(owner, now + ticks);
        if (!level.addFreshEntity(entity)) return false;
        decoy = entity; redirected.clear();
        double r2 = RADIUS * RADIUS;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, entity.getBoundingBox().inflate(RADIUS),
                m -> m.getTarget() == owner && redirectable(m) && m.distanceToSqr(entity) <= r2)) {
            redirected.add(mob.getUUID());
            mob.setTarget(entity);
        }
        return true;
    }

    /** Target-change hook: the decoy a mob newly locking {@code newTarget} should take instead, or null. */
    public static LivingEntity redirect(Mob mob, LivingEntity newTarget) {
        if (!(newTarget instanceof ServerPlayer owner) || owner.getServer() == null || !redirectable(mob)) return null;
        var state = MagicStates.state(owner);
        if (state == null) return null;
        var self = state.reworkDecoys();
        var d = self.live(owner, ReworkServerSessions.clock(owner));
        if (d == null || d.level() != mob.level() || mob.distanceToSqr(d) > RADIUS * RADIUS) return null;
        self.redirected.add(mob.getUUID());
        return d;
    }

    static boolean redirectable(Mob mob) {
        return mob.isAlive() && !ReworkControl.boss(mob) && !mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET);
    }

    /** Server tick of the decoy entity: orphans are discarded, the owner state settles expiry. */
    static void tick(ReworkDecoyEntity entity) {
        var owner = entity.owner();
        var state = owner == null ? null : MagicStates.state(owner);
        if (state == null || state.reworkDecoys().decoy != entity) { entity.discard(); return; }
        state.reworkDecoys().live(owner, ReworkServerSessions.clock(owner));
    }

    boolean consume(ServerPlayer owner, ReworkDecoyEntity expected, long now) {
        if (expected == null || live(owner, now) != expected) return false;
        end(owner);
        return true;
    }

    /** Owner invalidated (death/logout/dimension/stop): the decoy goes and its mobs lose their target. */
    public void clear() { end(null); }

    private void end(ServerPlayer owner) {
        var d = decoy; decoy = null;
        var mobs = List.copyOf(redirected); redirected.clear();
        if (d == null) return;
        if (!d.isRemoved()) d.discard();
        if (!(d.level() instanceof ServerLevel level)) return;
        boolean ownerValid = owner != null && owner.isAlive() && !owner.isRemoved() && owner.level() == level;
        for (UUID id : mobs)
            if (level.getEntity(id) instanceof Mob mob && mob.isAlive() && mob.getTarget() == d)
                mob.setTarget(ownerValid && mob.canAttack(owner) ? owner : null);
    }
}
