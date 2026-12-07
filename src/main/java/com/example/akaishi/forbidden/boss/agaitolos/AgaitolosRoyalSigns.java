package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class AgaitolosRoyalSigns {
    private AgaitolosRoyalSigns() { }

    static final class SealSet {
        int remaining;
        boolean expired;
    }

    private record Lane(Vec3 start, Vec3 end) { }

    public static void clear(AgaitolosEntity boss) {
        for (var sign : boss.royalSigns) if (!sign.isRemoved()) sign.discard();
        boss.royalSigns.clear();
    }

    public static boolean active(AgaitolosEntity boss) {
        boss.royalSigns.removeIf(sign -> sign.isRemoved());
        return boss.royalSigns.stream().anyMatch(sign -> sign.kind() != AgaitolosRoyalSign.CROWN);
    }

    public static boolean arrival(AgaitolosEntity boss, Vec3 destination, int leadTicks) {
        return destination != null && create(boss, AgaitolosRoyalSign.CROWN,
                destination.add(0, -.80, 0), Vec3.ZERO, leadTicks, null);
    }

    public static void orb(AgaitolosEntity boss, Vec3 direction) {
        Vec3 forward = new Vec3(direction.x, 0, direction.z).normalize();
        if (active(boss) || forward.lengthSqr() < .9 || boss.getTarget() == null) return;
        Vec3 start = boss.position().add(forward.scale(.55)).add(0, .85, 0);
        Vec3 aim = boss.getTarget().getBoundingBox().getCenter().subtract(start);
        double pitch = Math.max(-.7, Math.min(.7, aim.y / Math.max(.5, aim.horizontalDistance())));
        if (create(boss, AgaitolosRoyalSign.ORB, start, forward.add(0, pitch, 0).normalize().scale(.14), 50, null)) {
            AgaitolosBattleSounds.play(boss.level(), start, AkaishiForbiddenSounds.AGAITOLOS_SFX_ORB_RELEASE);
        }
    }

    public static boolean chain(AgaitolosEntity boss, Vec3 direction, int leadTicks, boolean doubleSeal) {
        LivingEntity target = boss.getTarget();
        if (active(boss) || target == null) return false;
        Vec3 forward = new Vec3(direction.x, 0, direction.z).normalize();
        if (forward.lengthSqr() < .9) return false;
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        List<Lane> lanes = new ArrayList<>(2);
        for (double offset : doubleSeal ? new double[]{-.45, .45} : new double[]{0}) {
            Vec3 origin = boss.position().add(side.scale(offset));
            Vec3 start = floor(boss, origin.add(forward.scale(.62)), boss.getY());
            Vec3 end = floor(boss, origin.add(forward.scale(2.84)), boss.getY());
            if (start == null || end == null || Math.abs(start.y - end.y) > .30) continue;
            if (!clearRay(boss, start.add(0,.12,0), end.add(0,.12,0))) continue;
            boolean supported = true;
            for (int sample = 1; sample < 8; sample++) {
                Vec3 point = start.lerp(end, sample / 8d);
                Vec3 top = floor(boss, point, point.y);
                if (top == null || Math.abs(top.y - point.y) > .15) { supported = false; break; }
            }
            if (supported) lanes.add(new Lane(start, end));
        }
        while (!lanes.isEmpty() && !exitExists(boss, target, lanes)) lanes.remove(lanes.size()-1);
        SealSet set = new SealSet();
        for (int index = 0; index < lanes.size(); index++) {
            Lane lane = lanes.get(index);
            if (create(boss, AgaitolosRoyalSign.SEAL, lane.end, lane.start.subtract(lane.end), leadTicks + index * 12, set)) {
                if (set.remaining++ == 0) {
                    AgaitolosBattleSounds.play(boss.level(), lane.end, AkaishiForbiddenSounds.AGAITOLOS_SFX_SIGN_LOCK);
                }
            }
        }
        return set.remaining > 0;
    }

    private static boolean exitExists(AgaitolosEntity boss, LivingEntity target, List<Lane> lanes) {
        Vec3 here = target.position();
        for (int angle = 0; angle < 8; angle++) {
            Vec3 walk = new Vec3(Math.cos(angle * Math.PI/4), 0, Math.sin(angle * Math.PI/4)).scale(.20);
            Vec3 point = here;
            for (int step = 0; step < 6; step++) {
                Vec3 next = floor(boss, point.add(walk), point.y);
                if (next == null || Math.abs(next.y - point.y) > .51) break;
                AABB box = target.getBoundingBox().move(next.subtract(here)).deflate(.015);
                if (!boss.level().noCollision(target, box) || !boss.level().getWorldBorder().isWithinBounds(box)) break;
                point = next;
                boolean safe = true;
                for (Lane lane : lanes) if (lineDistanceSqr(point, lane.start, lane.end) < .55*.55) { safe = false; break; }
                if (safe) return true;
            }
        }
        return false;
    }

    static double lineDistanceSqr(Vec3 point, Vec3 begin, Vec3 end) {
        double dx = end.x - begin.x, dz = end.z - begin.z;
        double fraction = Math.max(0, Math.min(1, ((point.x-begin.x)*dx + (point.z-begin.z)*dz)/Math.max(1.e-8, dx*dx+dz*dz)));
        double ex = point.x - begin.x - fraction*dx, ez = point.z - begin.z - fraction*dz;
        return ex*ex + ez*ez;
    }

    private static Vec3 floor(AgaitolosEntity boss, Vec3 where, double nearY) {
        var hit = boss.level().clip(new ClipContext(new Vec3(where.x,nearY+.56,where.z), new Vec3(where.x,nearY-1.65,where.z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,boss));
        return hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == net.minecraft.core.Direction.UP ? hit.getLocation() : null;
    }

    static boolean clearRay(AgaitolosEntity boss, Vec3 from, Vec3 to) {
        return boss.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType() == HitResult.Type.MISS;
    }

    static boolean targetInReach(AgaitolosEntity boss, LivingEntity target) {
        return target != null && target.isAlive() && target.level() == boss.level() && !target.isSpectator()
                && (target == boss.getTarget() || target instanceof Player player && !player.isCreative())
                && AgaitolosRoyalDuel.canReach(boss,target);
    }

    private static boolean create(AgaitolosEntity boss, int kind, Vec3 position, Vec3 vector, int ticks, SealSet set) {
        if (boss.level().isClientSide || boss.getTarget() == null) return false;
        var sign = AkaishiForbiddenEntities.AGAITOLOS_SIGN.get().create(boss.level());
        if (sign == null) return false;
        sign.bind(boss, kind, position, vector, ticks, set);
        if (!boss.level().addFreshEntity(sign)) return false;
        boss.royalSigns.removeIf(existing -> existing.isRemoved());
        boss.royalSigns.add(sign);
        return true;
    }
}
