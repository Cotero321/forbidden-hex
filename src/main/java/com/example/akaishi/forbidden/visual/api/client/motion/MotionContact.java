package com.example.akaishi.forbidden.visual.api.client.motion;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Tick-only swept point contact. A mark keeps the original receiving face, never the level. */
public record MotionContact(BlockPos cell, BlockState support, Vec3 point, Vec3 normal, boolean water, float radius) {
    /**
     * Test a loaded, continuous world segment of at most eight blocks. Returns null on a miss or unavailable
     * world data. The point is lifted along the world normal. Radius zero means no valid decal footprint.
     */
    public static MotionContact sweep(ClientLevel level, Vec3 from, Vec3 to) {
        if (!loaded(level, from, to)) return null;
        return sweepLoaded(level, from, to);
    }

    static boolean loaded(ClientLevel level, Vec3 from, Vec3 to) {
        if (level == null || Minecraft.getInstance().player == null || !(from.distanceToSqr(to) <= 64)) return false;
        BlockPos a = BlockPos.containing(from), b = BlockPos.containing(to);
        if (!level.hasChunkAt(a) || !level.hasChunkAt(b)) return false;
        if ((a.getX() >> 4) == (b.getX() >> 4) || (a.getZ() >> 4) == (b.getZ() >> 4)) return true;
        // A diagonal step across a chunk corner can intersect either intermediate chunk.
        return level.hasChunkAt(new BlockPos(a.getX(), a.getY(), b.getZ()))
                && level.hasChunkAt(new BlockPos(b.getX(), b.getY(), a.getZ()));
    }

    static MotionContact sweepLoaded(ClientLevel level, Vec3 from, Vec3 to) {
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY,
                Minecraft.getInstance().player) {
            @Override
            public VoxelShape getBlockShape(BlockState state, BlockGetter world, BlockPos pos) {
                // The snow collision surface is one layer below the rendered cap.
                return state.is(Blocks.SNOW) ? state.getShape(world, pos) : super.getBlockShape(state, world, pos);
            }
        });
        if (hit.getType() == HitResult.Type.MISS) return null;
        BlockPos cell = hit.getBlockPos().immutable();
        BlockState support = level.getBlockState(cell);
        Vec3 point = hit.getLocation();
        Direction face = hit.getDirection();
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
        var fluid = support.getFluidState();
        boolean water = face == Direction.UP && fluid.is(FluidTags.WATER)
                && !level.getFluidState(cell.above()).is(FluidTags.WATER)
                && Math.abs(point.y - cell.getY() - fluid.getHeight(level, cell)) < .001;
        float radius = 0;
        if (!hit.isInside() && (water || fluid.isEmpty())) {
            VoxelShape shape = water ? fluid.getShape(level, cell) : support.is(Blocks.SNOW)
                    ? support.getShape(level, cell) : support.getCollisionShape(level, cell);
            Vec3 local = point.subtract(Vec3.atLowerCornerOf(cell));
            for (AABB bounds : shape.toAabbs()) {
                radius = Math.max(radius, clearance(bounds, local, face));
            }
        }
        return new MotionContact(cell, support, point.add(normal.scale(.007)), normal, water, radius);
    }

    /** Keep the entire footprint on one coplanar part, even for stairs and thin slabs. */
    private static float clearance(AABB box, Vec3 p, Direction face) {
        Direction.Axis axis = face.getAxis();
        double surface = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(axis) : box.min(axis);
        if (Math.abs(surface - p.get(axis)) > .001) return 0;
        double dx = Math.min(p.x - box.minX, box.maxX - p.x);
        double dy = Math.min(p.y - box.minY, box.maxY - p.y);
        double dz = Math.min(p.z - box.minZ, box.maxZ - p.z);
        return (float) switch (axis) {
            case X -> Math.min(dy, dz);
            case Y -> Math.min(dx, dz);
            case Z -> Math.min(dx, dy);
        };
    }

    public boolean supported(ClientLevel level) {
        return level != null && level.hasChunkAt(cell) && level.getBlockState(cell) == support
                && (!water || !level.getFluidState(cell.above()).is(FluidTags.WATER));
    }
}
