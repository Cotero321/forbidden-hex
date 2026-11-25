package com.example.akaishi.forbidden.boss.agaitolos;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Moves the feet relative to an actual collision surface. The duel owns any scripted step or slide. */
public final class AgaitolosMoveControl extends MoveControl {
    public static final double HOVER_HEIGHT = .9D, PERCH_HEIGHT = 0D;
    private static final int SCAN_DEPTH = 16;
    public AgaitolosMoveControl(Mob mob) { super(mob); }
    public static double airborneHeight(AgaitolosPhase phase) { return HOVER_HEIGHT; }

    @Override public void tick() {
        if (!(mob instanceof AgaitolosEntity boss)) { super.tick(); return; }
        if (boss.isIntroPlaying()) return;
        boolean changing = AgaitolosPerchMachine.changing(boss);
        boolean rooted = changing || AgaitolosPhaseMachine.transitioning(boss) || boss.isRespawning() || boss.royalDuel().busy();
        Vec3 old = boss.getDeltaMovement();
        double vx = 0, vz = 0;
        if (!rooted) {
            var target = boss.getTarget();
            boolean see = target != null && boss.hasLineOfSight(target);
            double dx = wantedX - mob.getX(), dz = wantedZ - mob.getZ();
            double dist = Math.hypot(dx, dz);
            if (target != null || hasWanted()) {
                double aimX = target != null ? target.getX() - mob.getX() : dx;
                double aimZ = target != null ? target.getZ() - mob.getZ() : dz;
                if (aimX * aimX + aimZ * aimZ > .0001) {
                    float yaw = (float) (Mth.atan2(aimZ, aimX) * 180D / Math.PI) - 90;
                    mob.setYRot(rotlerp(mob.getYRot(), yaw, 12));
                }
            }
            double room = target != null && see && Math.abs(target.getY()-mob.getY()) <= 1.75
                    ? Math.hypot(target.getX()-mob.getX(), target.getZ()-mob.getZ()) - 2.65 : dist;
            if (operation == Operation.MOVE_TO && speedModifier > 0 && dist > .08 && room > .02) {
                double max = Math.min(Math.min(.23 * speedModifier, room), dist);
                vx = old.x * .55 + dx / dist * max * .45;
                vz = old.z * .55 + dz / dist * max * .45;
                double length = Math.hypot(vx, vz);
                if (length > max && length > 0) { vx *= max/length; vz *= max/length; }
            }
        }
        // Scripted attacks displace via the duel director; navigation must not damp or add motion during them.
        double floor = support(boss), vy = 0;
        if (Double.isFinite(floor)) {
            double target = floor + (boss.isPerched() ? PERCH_HEIGHT : HOVER_HEIGHT);
            if (!boss.isPerched() && !fitsAt(boss, target)) target = floor;
            double dy = target - boss.getY();
            int ticks = boss.getPerchTransitionTicks();
            vy = Mth.clamp(ticks > 0 ? dy / ticks : dy, -.24, .24);
        }
        boss.setDeltaMovement(vx, vy, vz);
    }

    static boolean fitsAt(Mob mob, double feet) {
        AABB box = mob.getBoundingBox().move(0, feet - mob.getY(), 0).deflate(.001);
        return !mob.level().getBlockCollisions(mob, box).iterator().hasNext();
    }
    /** Includes supporting corners on steps/ledges, excluding only the extreme edge of the footprint. */
    static double support(Mob mob) {
        var box = mob.getBoundingBox();
        double center = groundTopY(mob.level(), mob.getX(), mob.getY(), mob.getZ());
        double top = Double.isFinite(center) ? center : Double.NEGATIVE_INFINITY;
        for (int i=0; i<4; i++) {
            double x = (i & 1) == 0 ? box.minX + .002 : box.maxX - .002;
            double z = (i & 2) == 0 ? box.minZ + .002 : box.maxZ - .002;
            double next = groundTopY(mob.level(), x, mob.getY(), z);
            if (Double.isFinite(next)) top = Math.max(top, next);
        }
        return Double.isFinite(top) ? top : Double.NaN;
    }
    public static double hoverY(Level level, double x, double y, double z, double heightOffset) {
        return groundTopY(level, x, y, z) + heightOffset;
    }
    private static double groundTopY(Level level, double x, double y, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z), first = Mth.floor(y + .60);
        double lx = x - bx, lz = z - bz;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        double top = Double.NEGATIVE_INFINITY;
        for (int by = first; by >= Math.max(level.getMinBuildHeight(), first - SCAN_DEPTH); by--) {
            pos.set(bx, by, bz);
            var shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty()) for (var part : shape.toAabbs()) {
                double surface = by + part.maxY;
                if (lx >= part.minX && lx <= part.maxX && lz >= part.minZ && lz <= part.maxZ && surface <= y + .601)
                    top = Math.max(top, surface);
            }
            // Collision shapes such as fence posts may extend above their block.
            if (top >= by + .5) break;
        }
        return Double.isFinite(top) ? top : Double.NaN;
    }
}
