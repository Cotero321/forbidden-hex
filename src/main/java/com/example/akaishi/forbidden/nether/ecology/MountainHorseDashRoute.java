package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Constant-size collision and support checks for each server dash step; no chunk tickets. */
final class MountainHorseDashRoute {
    private static final double EPSILON = 1.0E-5;
    private static final double MAX_DROP = 1.05;
    private MountainHorseDashRoute() { }

    /** Returns the landing height delta, or null for a wall, crowded path, hazard or drop. */
    static Double probe(WitheredMountainHorseEntity horse, Vec3 step) {
        Level world = horse.level();
        var feet = horse.getBoundingBox().deflate(EPSILON, 0, EPSILON);
        // Keep clearance for the seated player's head before performing any motion.
        double carriageHeight = horse.getPassengersRidingOffset() + 1.51;
        var body = feet.expandTowards(0, Math.max(0, carriageHeight - feet.getYsize()), 0);
        var sweep = body.expandTowards(step).inflate(EPSILON, 0, EPSILON).expandTowards(0, 1, 0);
        var low = BlockPos.containing(sweep.minX, sweep.minY - MAX_DROP - 1, sweep.minZ);
        var high = BlockPos.containing(sweep.maxX, sweep.maxY, sweep.maxZ);
        if (world.isOutsideBuildHeight(low) || world.isOutsideBuildHeight(high)
                || !world.hasChunksAt(low, high) || !world.getWorldBorder().isWithinBounds(sweep)) return null;
        // No mob hits or pushing: stop on the first independent living or solid entity in the path.
        if (!world.getEntities(horse, sweep, other -> !horse.isPassengerOfSameVehicle(other)
                && !other.isSpectator() && (other instanceof net.minecraft.world.entity.LivingEntity || other.canBeCollidedWith())).isEmpty()) return null;

        for (int lift = 0; lift <= 1; lift++) {
            if (lift > 0 && obstruction(horse, body.expandTowards(0, lift, 0))) break;
            var path = body.move(0, lift, 0).expandTowards(step);
            if (obstruction(horse, path)) continue;
            var landing = feet.move(step).move(0, lift, 0);
            // Independent front hoof probes: a trailing corner alone must not allow a leap over a ledge.
            var direction = step.normalize();
            var lateral = new Vec3(direction.z, 0, -direction.x).scale(0.37);
            var center = landing.getCenter().add(direction.scale(0.45));
            double left = support(horse, center.add(lateral), landing.minY);
            double right = support(horse, center.subtract(lateral), landing.minY);
            if (left <= -MAX_DROP || right <= -MAX_DROP || Math.abs(left-right) > 1.0) return null;
            // Drop the whole footprint against actual collision shapes (stairs, slabs and full blocks).
            double down = Entity.collideBoundingBox(horse, new Vec3(0, -MAX_DROP, 0), landing, world, List.of()).y;
            if (down <= -MAX_DROP || lift + down < -1.001) return null;
            // Only the landing footprint is sampled at the lower height; the origin may still be one block higher.
            var destination = body.move(step).move(0, lift + down, 0);
            if (obstruction(horse, destination) || !drySafe(world, destination)) return null;
            return lift + down;
        }
        return null;
    }

    private static boolean obstruction(Entity horse, AABB box) {
        return horse.level().getBlockCollisions(horse, box.deflate(EPSILON)).iterator().hasNext();
    }

    private static double support(Entity horse, Vec3 point, double y) {
        var hoof = new AABB(point.x - 0.08, y, point.z - 0.08, point.x + 0.08, y + 0.12, point.z + 0.08);
        return Entity.collideBoundingBox(horse, new Vec3(0, -MAX_DROP, 0), hoof, horse.level(), List.of()).y;
    }

    private static boolean drySafe(Level world, AABB body) {
        if (world.containsAnyLiquid(body)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.minY - 0.01, body.minZ),
                BlockPos.containing(body.maxX, body.minY + 0.25, body.maxZ))) {
            var state = world.getBlockState(pos);
            if (state.is(BlockTags.FIRE) || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)) return false;
        }
        return true;
    }
}