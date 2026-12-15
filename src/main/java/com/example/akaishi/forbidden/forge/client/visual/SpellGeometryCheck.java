package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.forbidden.forge.magic.visual.SpellBodyPainter;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellImpactVfx;
import com.example.akaishi.forbidden.forge.magic.visual.SpellStreamPainter;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.geometry.SigilRingGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.VolumeGeometry;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.magic.visual.SpellInkMaterial;
import com.example.akaishi.forbidden.magic.visual.SpellVisual;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

import java.nio.ByteOrder;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.emission.FxEmission;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.geometry.VisualPulseRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualSigilRenderer;

/** 显式客户端烟测的真实顶点合约；不把几何断言等同于观感验收。 */
public final class SpellGeometryCheck {
    private SpellGeometryCheck() { }

    public static void verify() {
        require(SpellInkMaterial.ALL.keySet().equals(MagicInkTable.all().keySet()), "Ink material coverage");
        Set<Long> silhouettes = new HashSet<>();
        for (MagicSource source : MagicSource.values()) {
            for (String ink : MagicInkTable.order()) {
                for (SpellBodyPainter.Stage stage : SpellBodyPainter.Stage.values()) {
                    int low = 0;
                    int high = 0;
                    for (float detail : new float[]{0.5f, 0.72f, 1f}) {
                        for (float time : new float[]{0f, 0.12f, 1.1f, 3601f}) {
                            Result result = capture((pose, buffers) -> SpellBodyPainter.paint(pose, buffers,
                                    source, ink, MagicInkTable.get(ink).rgb(), time, 1f, 0.75f, detail, stage, 0.5f));
                            require(result.count() > 0 && result.count() <= 1536, "Source geometry budget: " + source + "/" + ink);
                            require(result.depth() > 0.10f, "Source became a flat billboard");
                            require(result.normals() >= 4 && result.colors() >= 4, "Volume lost surface normals or shaded faces");
                            require(result.layers() == 3, "Volume lost depth-writing body or emissive trim");
                            if (time == 0f) {
                                if (detail == 0.5f) low = result.count();
                                if (detail == 1f) high = result.count();
                                if ("chi".equals(ink) && stage == SpellBodyPainter.Stage.FLIGHT && detail == 0.5f)
                                    silhouettes.add(result.hash());
                            }
                        }
                    }
                    require(high > low, "LOD did not remove decoration");
                }
            }
            SpellVisual visual = SpellVisual.assemble("gon", "xian", "yuan", source.id(), 8f, 1f, 1f, java.util.List.of("gon"));
            for (Vec3 line : new Vec3[]{Vec3.ZERO, new Vec3(0, 4, 0), new Vec3(3, 1, 4)}) {
                Result result = capture((pose, buffers) -> SpellStreamPainter.paint(pose, buffers, visual, line, 0.25f, 0.8f, 1f));
                require(result.count() <= 2304, "Stream geometry budget");
                require(line.lengthSqr() == 0d ? result.count() == 0 : result.count() > 0, "Stream zero-motion guard");
            }
        }
        require(silhouettes.size() == MagicSource.values().length, "Source silhouettes are identical");
        Result invalid = capture((pose, buffers) -> SpellBodyPainter.paint(pose, buffers, MagicSource.SAN,
                "chi", 0xFF6A2A, Float.NaN, 1f, 1f, 1f, SpellBodyPainter.Stage.FLIGHT, 0f));
        require(invalid.count() == 0, "Invalid animation time emitted geometry");
        Result tube = capture((pose, buffers) -> VolumeGeometry.tube(buffers.getBuffer(EnergyRenderTypes.volume(false)),
                pose, new Vec3(-1, 0, 0), new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 1, 0),
                0.1f, 0.1f, 0.5f, 0.8f, 0.8f, 0xFF6A2A, 0xFFBC64, false, true, true));
        require(tube.count() == 24 && tube.depth() > 0.09f && tube.normals() == 6,
                "Trail section lost a side wall, end cap or thickness");
        Result stationary = capture((pose, buffers) -> VolumeGeometry.tube(buffers.getBuffer(EnergyRenderTypes.volume(false)),
                pose, Vec3.ZERO, Vec3.ZERO, new Vec3(0, 1, 0), new Vec3(0, 1, 0),
                0.1f, 0.1f, 0.5f, 0.8f, 0.8f, 0xFF6A2A, 0xFFBC64, false, true, true));
        require(stationary.count() == 0, "Zero-length trail emitted geometry");
        verifySurfaceTrim();
        verifyTubeSeam();
        verifyNativeFx();
        verifySigilGeometry();
        SpellVisual impact = SpellVisual.assemble("gon", "xian", "yuan", MagicSource.LIFE.id(),
                8f, 1f, 1f, java.util.List.of("gon"));
        float before = capture((pose, buffers) -> SpellImpactVfx.paint(pose, buffers, impact,
                0.0799f, new org.joml.Quaternionf(), 1f)).depth();
        float after = capture((pose, buffers) -> SpellImpactVfx.paint(pose, buffers, impact,
                0.0801f, new org.joml.Quaternionf(), 1f)).depth();
        require(Math.abs(after - before) < 0.01f, "Impact compression still jumps at 0.08 seconds");
    }

    static void verifyNativeFx() {
        FxEmission emission = new FxEmission(4);
        require(emission.sample(0, 0.5, 0) == 0 && emission.sample(0, 1, 4) == 0
                && emission.sample(1, 0.5, 0) == 1, "Fractional emission or duplicate tick changed");
        require(emission.crosses(3, 2) && emission.sample(3, 0.5, 9) == 4
                && !emission.crosses(3, 2) && emission.sample(4, 0.5, 0) == 1,
                "Burst cap, skipped tick or carried remainder changed");
        require(emission.sample(5, Double.NaN, -2) == 0, "Invalid emission input emitted particles");

        var positions = new java.util.ArrayList<Vec3>();
        capture((pose, buffers) -> PathRibbon.emit(buffers.getBuffer(EnergyGeometry.energyType()),
                pose.last().pose(), 4, 1d, 1d, fraction -> new PathRibbon.Section(
                        new PathRibbon.Edge(new Vec3(fraction, 0d, 0d), 0x6639A0, 0.4f),
                        new PathRibbon.Edge(new Vec3(fraction, fraction, 0d), 0xFFE9FF, 0.9f))), positions);
        require(positions.size() == 16 && positions.get(0).equals(positions.get(1))
                && positions.get(2).equals(positions.get(5)) && positions.get(3).equals(positions.get(4)),
                "Ribbon changed its taper, shared edges or segment count");
        Result gap = capture((pose, buffers) -> PathRibbon.emit(buffers.getBuffer(EnergyGeometry.energyType()),
                pose.last().pose(), 4, 1d, 2d, fraction -> fraction == 0.5d ? null : new PathRibbon.Section(
                        new PathRibbon.Edge(new Vec3(fraction, 0d, 0d), 0xFFFFFF, 1f),
                        new PathRibbon.Edge(new Vec3(fraction, 1d, 0d), 0xFFFFFF, 1f))));
        require(gap.count() == 8, "Ribbon bridged a missing section");
        verifyPulseGeometry();
    }

    private static void verifyPulseGeometry() {
        var profile = new VisualPulseRenderer.Profile(3f, 0.3f, 32, 0x493279, 0xCCA3FF);
        Vec3 normal = new Vec3(2d, 3d, 4d);
        var positions = new java.util.ArrayList<Vec3>();
        Result near = capture((pose, buffers) -> VisualPulseRenderer.paint(buffers.getBuffer(EnergyGeometry.energyType()),
                pose.last().pose(), normal, profile, 12f, 1f), positions);
        require(near.count() == (48 + 32) * 4, "Pulse near tier lost a wave or exceeded its quad budget");
        require(positions.stream().allMatch(point -> Math.abs(point.dot(normal)) < 0.00001d),
                "Pulse vertices left the event plane");
        require(positions.get(0).equals(positions.get(48 * 4 - 1))
                && positions.get(1).equals(positions.get(48 * 4 - 2)), "Pulse has an open seam");
        require(positions.get(1).lengthSqr() > positions.get(48 * 4 + 1).lengthSqr(),
                "Pulse echo caught up to the primary wave");
        Result middle = capture((pose, buffers) -> VisualPulseRenderer.paint(buffers.getBuffer(EnergyGeometry.energyType()),
                pose.last().pose(), normal, profile, 12f, 0.72f));
        require(middle.count() == 32 * 4, "Pulse middle tier failed to keep only the primary wave");
        Result distant = capture((pose, buffers) -> VisualPulseRenderer.paint(buffers.getBuffer(EnergyGeometry.energyType()),
                pose.last().pose(), normal, profile, 12f, 0.5f));
        require(distant.count() == 20 * 4, "Pulse distant tier failed to keep only the primary wave");
        Result expired = capture((pose, buffers) -> VisualPulseRenderer.paint(buffers.getBuffer(EnergyGeometry.energyType()),
                pose.last().pose(), normal, profile, 32f, 1f));
        require(expired.count() == 0, "Expired pulse emitted geometry");
    }

    private static void verifySigilGeometry() {
        for (int count : new int[]{4, 8}) {
            Result result = capture((pose, buffers) -> SigilRingGeometry.paintRing(pose,
                    buffers.getBuffer(EnergyGeometry.energyType()), 1.66f, 0.19f, count,
                    0.5f, 0.82f, 0x9B7CEB, 0.12f, false));
            require(result.count() == count * 24, "Vanilla sigil fallback changed rune geometry budget");
            require(result.depth() > 0f && result.colors() == 1, "Vanilla sigil lost bounded glyph geometry");
            Result shader = capture((pose, buffers) -> SigilRingGeometry.paintRing(pose,
                    buffers.getBuffer(EnergyGeometry.energyType()), 1.66f, 0.19f, count,
                    0.5f, 0.82f, 0x9B7CEB, 0.12f, true));
            require(shader.count() == count * 4, "Shader sigil LOD changed quad budget");
            require(shader.depth() > 0f, "Shader sigil lost its bounded quad");

            boolean procedural = VisualMaterials.get(VisualMaterials.SIGIL_WEAVE).pipeline()
                    == com.example.akaishi.forbidden.visual.api.material.VisualMaterial.Pipeline.ENERGY_ADDITIVE
                    && VisualMaterials.get(VisualMaterials.SIGIL_WEAVE).shader().equals(ClientVisualShaders.SIGIL_WEAVE)
                    && ClientVisualShaders.available(ClientVisualShaders.SIGIL_WEAVE);
            Result automatic = capture((pose, buffers) -> VisualSigilRenderer.paintRing(pose,
                    buffers.getBuffer(VisualSigilRenderer.ringType()), 1.66f, 0.19f, count,
                    0.5f, 0.82f, 0x9B7CEB, 0.12f));
            require(automatic.count() == count * (procedural ? 4 : 24),
                    "Shared sigil renderer selected mismatched geometry for its material path");
        }
        Result invalid = capture((pose, buffers) -> SigilRingGeometry.paintRing(pose,
                buffers.getBuffer(EnergyGeometry.energyType()), Float.NaN, 0.19f, 8,
                0.5f, 0.82f, 0x9B7CEB, 0.12f, false));
        require(invalid.count() == 0, "Invalid ritual sigil input emitted geometry");
    }

    private static void verifySurfaceTrim() {
        for (int segments : new int[]{6, 8}) {
            for (float time : new float[]{0f, 0.5f, 1.1f}) {
                var body = new java.util.ArrayList<Vec3>();
                var trim = new java.util.ArrayList<Vec3>();
                capture((pose, buffers) -> VolumeGeometry.ellipsoid(buffers.getBuffer(EnergyRenderTypes.volume(false)),
                        pose, 0.4f, 0.5f, 0.8f, 0xFF6A2A, 0xFFBC64, segments, 4, time, false), body);
                capture((pose, buffers) -> VolumeGeometry.ellipsoid(buffers.getBuffer(EnergyRenderTypes.volume(true)),
                        pose, 0.4f, 0.5f, 0.8f, 0xFF6A2A, 0xFFBC64, segments, 4, time, true), trim);
                for (var mesh : java.util.List.of(body, trim)) {
                    for (int i = 0; i < mesh.size(); i += 4) {
                        Vec3 a = mesh.get(i), b = mesh.get(i + 1), c = mesh.get(i + 2), d = mesh.get(i + 3);
                        Vec3 normal = b.subtract(a).cross(c.subtract(a)).add(c.subtract(a).cross(d.subtract(a)));
                        require(normal.dot(a.add(b).add(c).add(d)) > 0d,
                                "Ellipsoid winding points inward or contains a collapsed face");
                    }
                }
                for (Vec3 point : trim) {
                    boolean attached = false;
                    for (int i = 0; i < body.size(); i += 4) {
                        attached |= onTriangle(point, body.get(i), body.get(i + 1), body.get(i + 2))
                                || onTriangle(point, body.get(i), body.get(i + 2), body.get(i + 3));
                    }
                    require(attached, "Ellipsoid trim floats above or crosses outside the body mesh");
                }
            }
        }
    }

    private static boolean onTriangle(Vec3 point, Vec3 a, Vec3 b, Vec3 c) {
        Vec3 ab = b.subtract(a), ac = c.subtract(a), ap = point.subtract(a);
        double aa = ab.dot(ab), bb = ac.dot(ac), cross = ab.dot(ac);
        double determinant = aa * bb - cross * cross;
        if (determinant < 1.0e-16d) return false;
        double u = (ap.dot(ab) * bb - ap.dot(ac) * cross) / determinant;
        double v = (ap.dot(ac) * aa - ap.dot(ab) * cross) / determinant;
        return u >= -0.005d && v >= -0.005d && u + v <= 1.005d
                && Math.abs(ap.dot(ab.cross(ac).normalize())) < 0.0011d;
    }

    private static void verifyTubeSeam() {
        Vec3 joint = new Vec3(0, 0, 1);
        Vec3 side = new Vec3(1, 0, 0), up = new Vec3(0, 1, 0);
        var positions = new java.util.ArrayList<Vec3>();
        capture((pose, buffers) -> {
            var consumer = buffers.getBuffer(EnergyRenderTypes.volume(false));
            VolumeGeometry.tube(consumer, pose, Vec3.ZERO, joint, side, side, up, up,
                    0.1f, 0.07f, 0.5f, 0.8f, 0.6f, 0xFF6A2A, 0xFFBC64, false, false, false);
            VolumeGeometry.tube(consumer, pose, joint, new Vec3(0.5d, 0.2d, 2), side, side, up, up,
                    0.07f, 0f, 0.5f, 0.6f, 0f, 0xFF6A2A, 0xFFBC64, false, false, false);
        }, positions);
        require(positions.size() == 32, "Connected tube changed its side-wall budget");
        for (int wall = 0; wall < 4; wall++) {
            require(positions.get(wall * 4 + 3).distanceToSqr(positions.get(16 + wall * 4)) < 1.0e-12d
                    && positions.get(wall * 4 + 2).distanceToSqr(positions.get(17 + wall * 4)) < 1.0e-12d,
                    "Connected tube has a cracked joint");
        }
    }

    private record Result(int count, float depth, long hash, int normals, int colors, int layers) { }

    private static Result capture(BiConsumer<PoseStack, MultiBufferSource> draw) {
        return capture(draw, null);
    }

    private static Result capture(BiConsumer<PoseStack, MultiBufferSource> draw, java.util.List<Vec3> positions) {
        BufferBuilder builder = new BufferBuilder(32768);
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        PoseStack pose = new PoseStack();
        int[] layers = {0};
        draw.accept(pose, type -> {
            if (type == EnergyRenderTypes.volume(false)) layers[0] |= 1;
            if (type == EnergyRenderTypes.volume(true)) layers[0] |= 2;
            return builder;
        });
        require(pose.clear(), "Unbalanced pose stack");
        var rendered = builder.end();
        try {
            int count = rendered.drawState().vertexCount();
            require(count % 4 == 0, "Incomplete quad");
            var data = rendered.vertexBuffer().order(ByteOrder.nativeOrder());
            int stride = rendered.drawState().format().getVertexSize();
            int colorOffset = -1;
            int normalOffset = -1;
            var format = rendered.drawState().format();
            for (int index = 0; index < format.getElements().size(); index++) {
                var usage = format.getElements().get(index).getUsage();
                if (usage == com.mojang.blaze3d.vertex.VertexFormatElement.Usage.COLOR) colorOffset = format.getOffset(index);
                if (usage == com.mojang.blaze3d.vertex.VertexFormatElement.Usage.NORMAL) normalOffset = format.getOffset(index);
            }
            require(colorOffset >= 0 && normalOffset >= 0, "Volume vertex format lost color or normals");
            Set<Integer> normals = new HashSet<>();
            Set<Integer> colors = new HashSet<>();
            float minZ = Float.POSITIVE_INFINITY;
            float maxZ = Float.NEGATIVE_INFINITY;
            long hash = 1L;
            for (int i = 0; i < count; i++) {
                for (int axis = 0; axis < 3; axis++) {
                    float value = data.getFloat(i * stride + axis * 4);
                    require(Float.isFinite(value) && Math.abs(value) <= 6f, "Non-finite or unbounded geometry");
                    hash = hash * 31L + Float.floatToIntBits(value);
                    if (axis == 2) {
                        minZ = Math.min(minZ, value);
                        maxZ = Math.max(maxZ, value);
                    }
                }
                if (positions != null) positions.add(new Vec3(data.getFloat(i * stride),
                        data.getFloat(i * stride + 4), data.getFloat(i * stride + 8)));
                int color = i * stride + colorOffset;
                colors.add(Byte.toUnsignedInt(data.get(color)) << 16
                        | Byte.toUnsignedInt(data.get(color + 1)) << 8 | Byte.toUnsignedInt(data.get(color + 2)));
                int normal = i * stride + normalOffset;
                int nx = data.get(normal), ny = data.get(normal + 1), nz = data.get(normal + 2);
                require(nx * nx + ny * ny + nz * nz > 10000, "Volume contains a zero or invalid normal");
                normals.add((nx & 255) << 16 | (ny & 255) << 8 | nz & 255);
            }
            return new Result(count, count == 0 ? 0f : maxZ - minZ, hash, normals.size(), colors.size(), layers[0]);
        } finally {
            rendered.release();
        }
    }

    private static void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
