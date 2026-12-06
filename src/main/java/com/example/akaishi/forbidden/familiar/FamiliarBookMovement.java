package com.example.akaishi.forbidden.familiar;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class FamiliarBookMovement {
    private FamiliarBookMovement() { }

    static boolean loaded(Entity e, AABB box) {
        var level = e.level();
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        return !level.isOutsideBuildHeight(min) && !level.isOutsideBuildHeight(max)
                && level.getWorldBorder().isWithinBounds(box) && level.hasChunksAt(min, max);
    }

    static boolean clear(Entity e, Vec3 from, Vec3 to) {
        AABB box = e.getBoundingBox().move(from.subtract(e.position())).deflate(1e-5);
        Vec3 delta = to.subtract(from);
        if (!loaded(e, box.expandTowards(delta))) return false;
        int steps = Math.max(1, (int) Math.ceil(delta.length() * 8));
        for (int i = 1; i <= steps; i++) {
            if (!e.level().noCollision(e, box.move(delta.scale((double) i / steps)))) return false;
        }
        return true;
    }

    static boolean visible(Entity e, Vec3 point) {
        var eye = e.getEyePosition();
        return loaded(e, new AABB(eye, point)) && e.level().clip(new ClipContext(eye, point,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS;
    }

    static boolean standable(Entity e, BlockPos feet) {
        var level = e.level();
        Vec3 point = Vec3.atBottomCenterOf(feet);
        AABB box = e.getBoundingBox().move(point.subtract(e.position()));
        return loaded(e, box.expandTowards(0, -1, 0))
                && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                && level.noCollision(e, box) && !level.containsAnyLiquid(box);
    }

    static boolean water(Entity e, Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        return e.level().hasChunkAt(pos) && e.level().getFluidState(pos).is(FluidTags.WATER);
    }

    static Vec3 step(Vec3 from, Vec3 to, double max) {
        Vec3 delta = to.subtract(from);
        return delta.lengthSqr() <= max * max ? to : from.add(delta.normalize().scale(max));
    }

    static boolean fly(Entity e, Vec3 point, double speed) {
        Vec3 end = step(e.position(), point, speed);
        if (!clear(e, e.position(), end)) return false;
        e.move(MoverType.SELF, end.subtract(e.position()));
        e.setDeltaMovement(Vec3.ZERO);
        e.fallDistance = 0;
        return e.position().distanceToSqr(end) < .01;
    }

    static boolean displace(Entity e, Vec3 direction, double distance, boolean inWater) {
        Vec3 start = e.position();
        Vec3 end = start;
        Vec3 unit = direction.normalize();
        for (double traveled = .125; traveled < distance + .125; traveled += .125) {
            Vec3 next = start.add(unit.scale(Math.min(traveled, distance)));
            if (!clear(e, end, next) || inWater && !water(e, next)) break;
            end = next;
        }
        if (start.distanceToSqr(end) < .0025) return false;
        e.move(MoverType.SELF, end.subtract(start));
        return e.position().distanceToSqr(start) > .0025;
    }
}
