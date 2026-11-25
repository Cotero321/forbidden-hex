package com.example.akaishi.forbidden.forge.magic.visual.ancient.arc;

import com.example.akaishi.forbidden.forge.client.visual.ClientVisualBudget;
import com.example.akaishi.forbidden.forge.magic.visual.SpellGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.FxEnvelope;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToDoubleFunction;

final class AncientFlashLight {
    private static final double FLOOR_REACH = 16;
    private static final double FALL_HEIGHT = 3.6;
    private static final float FACE_OFFSET = .502f;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 RIGHT = new Vec3(1, 0, 0);

    record Face(BlockPos block, Direction face, float shade) { }

    private AncientFlashLight() { }

    static List<Face> floor(ClientLevel level, AncientSpellFx beam) {
        if (ClientVisualBudget.detailScale(level, beam.a()) <= 0) return List.of();
        Vec3 delta = beam.b().subtract(beam.a());
        double reach = Math.min(FLOOR_REACH, delta.length());
        Vec3 axis = delta.normalize();
        Vec3 side = axis.cross(UP).normalize();
        if (reach < .1 || side.lengthSqr() < .5) return List.of();

        Set<BlockPos> visited = new HashSet<>();
        List<Face> result = new ArrayList<>();
        int rows = Mth.ceil(reach / .75);
        for (int row = 0; row < rows; row++) {
            Vec3 center = beam.a().add(axis.scale((row + .5) * reach / rows));
            for (int lane = -3; lane <= 3; lane++) {
                Vec3 from = center.add(side.scale(lane * .84));
                if (!level.hasChunkAt(BlockPos.containing(from))) continue;
                BlockHitResult hit = clip(level, from, from.add(0, -FALL_HEIGHT, 0));
                if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != Direction.UP) continue;
                BlockPos block = hit.getBlockPos();
                if (!visited.add(block)) continue;
                Vec3 faceCenter = Vec3.atCenterOf(block).add(0, FACE_OFFSET, 0);
                double axial = Mth.clamp(faceCenter.subtract(beam.a()).dot(axis), 0, reach);
                Vec3 source = beam.a().add(axis.scale(axial));
                if (faceCenter.y >= source.y || clip(level, source, faceCenter).getType() != HitResult.Type.MISS) continue;
                collect(level, result, block, Direction.UP);
            }
        }
        return result;
    }

    static List<Face> wall(ClientLevel level, AncientSpellFx hit) {
        if (ClientVisualBudget.detailScale(level, hit.a()) <= 0) return List.of();
        Vec3 normal = hit.b().subtract(hit.a());
        if (normal.lengthSqr() < .5) return List.of();
        Direction face = Direction.getNearest(normal.x, normal.y, normal.z);
        Vec3 axis = Vec3.atLowerCornerOf(face.getNormal());
        Vec3 side = basis(axis);
        Vec3 up = axis.cross(side);
        Vec3 inside = Vec3.atCenterOf(BlockPos.containing(hit.a().subtract(axis.scale(.01))));
        List<Face> result = new ArrayList<>();
        for (int column = -2; column <= 2; column++) for (int row = -2; row <= 2; row++) {
            BlockPos block = BlockPos.containing(inside.add(side.scale(column)).add(up.scale(row)));
            collect(level, result, block, face);
        }
        return result;
    }

    static void paintFloor(List<Face> faces, VertexConsumer surface, Matrix4f view, Vec3 camera, Vec3 origin, Vec3 axis,
                           double length, float width, float intensity) {
        double reach = Math.min(FLOOR_REACH, length);
        double spread = 1.35 + width;
        paint(faces, surface, view, camera, intensity, point -> {
            double axial = point.subtract(origin).dot(axis);
            if (axial < 0 || axial > reach) return 0;
            Vec3 delta = point.subtract(origin.add(axis.scale(axial)));
            if (delta.y >= 0) return 0;
            float lateral = (float)(Math.sqrt(delta.horizontalDistanceSqr()) / spread);
            float height = (float)(-delta.y / FALL_HEIGHT);
            float tail = FxEnvelope.smooth((float)((reach - axial) / Math.min(4, reach)));
            return (1 - FxEnvelope.smooth(lateral)) * (1 - FxEnvelope.smooth(height)) * tail;
        });
    }

    static void paintWall(List<Face> faces, VertexConsumer surface, Matrix4f view, Vec3 camera, Vec3 point,
                          float width, float intensity) {
        double spread = 1.1 + width;
        paint(faces, surface, view, camera, intensity,
                vertex -> 1 - FxEnvelope.smooth((float)(vertex.distanceTo(point) / spread)));
    }

    private static void collect(ClientLevel level, List<Face> result, BlockPos block, Direction face) {
        BlockPos outer = block.relative(face);
        if (!level.hasChunkAt(block) || !level.hasChunkAt(outer)
                || !level.getBlockState(block).isSolidRender(level, block)
                || level.getBlockState(outer).isSolidRender(level, outer)) return;
        float light = Mth.clamp(level.getMaxLocalRawBrightness(outer) / 15f, 0, 1);
        result.add(new Face(block, face, Mth.lerp(light, 1f, .26f)));
    }

    private static BlockHitResult clip(ClientLevel level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
    }

    private static Vec3 basis(Vec3 normal) {
        return normal.cross(Math.abs(normal.y) > .5 ? RIGHT : UP).normalize();
    }

    private static void paint(List<Face> faces, VertexConsumer surface, Matrix4f view, Vec3 camera, float intensity,
                              ToDoubleFunction<Vec3> falloff) {
        for (Face face : faces) {
            Vec3 normal = Vec3.atLowerCornerOf(face.face().getNormal());
            Vec3 side = basis(normal).scale(.5);
            Vec3 up = normal.cross(side);
            Vec3 center = Vec3.atCenterOf(face.block()).add(normal.scale(FACE_OFFSET));
            Vec3 lowerLeft = center.subtract(side).subtract(up);
            Vec3 lowerRight = center.add(side).subtract(up);
            Vec3 upperRight = center.add(side).add(up);
            Vec3 upperLeft = center.subtract(side).add(up);
            float strength = intensity * face.shade();
            corner(surface, view, camera, lowerLeft, strength, falloff);
            corner(surface, view, camera, lowerRight, strength, falloff);
            corner(surface, view, camera, upperRight, strength, falloff);
            corner(surface, view, camera, upperLeft, strength, falloff);
        }
    }

    private static void corner(VertexConsumer surface, Matrix4f view, Vec3 camera, Vec3 vertex, float strength,
                               ToDoubleFunction<Vec3> falloff) {
        float weight = (float)falloff.applyAsDouble(vertex);
        Vec3 local = vertex.subtract(camera);
        SpellGeometry.vertex(surface, view, (float)local.x, (float)local.y, (float)local.z, .5f, .5f,
                1, Mth.lerp(weight, .57f, .90f), Mth.lerp(weight, .24f, .65f), weight * strength);
    }
}
