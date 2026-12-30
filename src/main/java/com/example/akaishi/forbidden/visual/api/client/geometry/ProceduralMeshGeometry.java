package com.example.akaishi.forbidden.visual.api.client.geometry;

import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * Procedural 3D volumetric effect meshes emitting textured quads with smooth UVs into
 * {@link EnergyGeometry.Sink}.
 *
 * <p>Designed to pair directly with {@code ASTRAL_FLOW} (UV scrolling, noise dissolve, Fresnel rim,
 * flipbook energy overlay, soft depth intersection, and local scene lighting) so declarative visual
 * assets can author true 3D columns, shockwave cones, dome shields, tori, and curved slash arcs.</p>
 */
public final class ProceduralMeshGeometry {
    public enum Primitive {
        CYLINDER,
        CONE,
        HEMISPHERE,
        TORUS,
        ARC_BLADE
    }

    private ProceduralMeshGeometry() {
    }

    /** Returns the exact quad vertex count emitted for budget estimation. */
    public static int vertexCount(Primitive primitive, int segments, int rings) {
        int seg = Math.max(6, Math.min(64, segments));
        int r = Math.max(1, Math.min(24, rings));
        return switch (primitive) {
            case CYLINDER, CONE -> seg * r * 4;
            case HEMISPHERE, TORUS -> seg * Math.max(3, r) * 4;
            case ARC_BLADE -> seg * 4;
        };
    }

    /** Emits the chosen 3D volumetric primitive in local space centered at the origin. */
    public static void emit(EnergyGeometry.Sink sink, Matrix4f pose, Primitive primitive,
                            float radius, float height, float thickness,
                            int segments, int rings, float arcDegrees,
                            float alpha, float r, float g, float b) {
        if (sink == null || pose == null || primitive == null || alpha <= 0.002f) return;
        int seg = Math.max(6, Math.min(64, segments));
        int rowCount = Math.max(1, Math.min(24, rings));
        float rad = Math.max(0.02f, radius);
        float h = Math.max(0.02f, height);
        float thick = Math.max(0.01f, thickness);
        switch (primitive) {
            case CYLINDER -> cylinder(sink, pose, rad, h, seg, rowCount, alpha, r, g, b);
            case CONE -> cone(sink, pose, rad, h, seg, rowCount, alpha, r, g, b);
            case HEMISPHERE -> hemisphere(sink, pose, rad, h, seg, Math.max(3, rowCount), alpha, r, g, b);
            case TORUS -> torus(sink, pose, rad, thick, seg, Math.max(4, rowCount), alpha, r, g, b);
            case ARC_BLADE -> arcBlade(sink, pose, rad, thick, seg, arcDegrees, alpha, r, g, b);
        }
    }

    private static void cylinder(EnergyGeometry.Sink sink, Matrix4f pose, float radius, float height,
                                 int segments, int rings, float alpha, float r, float g, float b) {
        for (int row = 0; row < rings; row++) {
            float v0 = (float) row / rings;
            float v1 = (float) (row + 1) / rings;
            float y0 = (v0 - 0.5f) * height;
            float y1 = (v1 - 0.5f) * height;
            float a0 = alpha * edgeFade(v0);
            float a1 = alpha * edgeFade(v1);
            for (int i = 0; i < segments; i++) {
                float u0 = (float) i / segments;
                float u1 = (float) (i + 1) / segments;
                float ang0 = u0 * Mth.TWO_PI;
                float ang1 = u1 * Mth.TWO_PI;
                float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
                float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);
                sink.vertex(pose, c0 * radius, y0, s0 * radius, u0, v0, r, g, b, a0);
                sink.vertex(pose, c0 * radius, y1, s0 * radius, u0, v1, r, g, b, a1);
                sink.vertex(pose, c1 * radius, y1, s1 * radius, u1, v1, r, g, b, a1);
                sink.vertex(pose, c1 * radius, y0, s1 * radius, u1, v0, r, g, b, a0);
            }
        }
    }

    private static void cone(EnergyGeometry.Sink sink, Matrix4f pose, float baseRadius, float height,
                             int segments, int rings, float alpha, float r, float g, float b) {
        for (int row = 0; row < rings; row++) {
            float v0 = (float) row / rings;
            float v1 = (float) (row + 1) / rings;
            float y0 = v0 * height;
            float y1 = v1 * height;
            float rad0 = baseRadius * (1f - v0 * 0.92f);
            float rad1 = baseRadius * (1f - v1 * 0.92f);
            float a0 = alpha * (1f - v0 * 0.25f);
            float a1 = alpha * (1f - v1 * 0.85f);
            for (int i = 0; i < segments; i++) {
                float u0 = (float) i / segments;
                float u1 = (float) (i + 1) / segments;
                float ang0 = u0 * Mth.TWO_PI;
                float ang1 = u1 * Mth.TWO_PI;
                float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
                float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);
                sink.vertex(pose, c0 * rad0, y0, s0 * rad0, u0, v0, r, g, b, a0);
                sink.vertex(pose, c0 * rad1, y1, s0 * rad1, u0, v1, r, g, b, a1);
                sink.vertex(pose, c1 * rad1, y1, s1 * rad1, u1, v1, r, g, b, a1);
                sink.vertex(pose, c1 * rad0, y0, s1 * rad0, u1, v0, r, g, b, a0);
            }
        }
    }

    private static void hemisphere(EnergyGeometry.Sink sink, Matrix4f pose, float radius, float height,
                                   int segments, int rings, float alpha, float r, float g, float b) {
        for (int row = 0; row < rings; row++) {
            float v0 = (float) row / rings;
            float v1 = (float) (row + 1) / rings;
            float phi0 = v0 * Mth.HALF_PI;
            float phi1 = v1 * Mth.HALF_PI;
            float y0 = Mth.sin(phi0) * height;
            float y1 = Mth.sin(phi1) * height;
            float rad0 = Mth.cos(phi0) * radius;
            float rad1 = Mth.cos(phi1) * radius;
            float a0 = alpha * (0.45f + 0.55f * (1f - v0));
            float a1 = alpha * (0.45f + 0.55f * (1f - v1));
            for (int i = 0; i < segments; i++) {
                float u0 = (float) i / segments;
                float u1 = (float) (i + 1) / segments;
                float ang0 = u0 * Mth.TWO_PI;
                float ang1 = u1 * Mth.TWO_PI;
                float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
                float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);
                sink.vertex(pose, c0 * rad0, y0, s0 * rad0, u0, v0, r, g, b, a0);
                sink.vertex(pose, c0 * rad1, y1, s0 * rad1, u0, v1, r, g, b, a1);
                sink.vertex(pose, c1 * rad1, y1, s1 * rad1, u1, v1, r, g, b, a1);
                sink.vertex(pose, c1 * rad0, y0, s1 * rad0, u1, v0, r, g, b, a0);
            }
        }
    }

    private static void torus(EnergyGeometry.Sink sink, Matrix4f pose, float majorRadius, float tubeRadius,
                              int segments, int rings, float alpha, float r, float g, float b) {
        float tube = Math.min(tubeRadius, majorRadius * 0.65f);
        for (int row = 0; row < rings; row++) {
            float v0 = (float) row / rings;
            float v1 = (float) (row + 1) / rings;
            float phi0 = v0 * Mth.TWO_PI;
            float phi1 = v1 * Mth.TWO_PI;
            float r0 = majorRadius + Mth.cos(phi0) * tube;
            float y0 = Mth.sin(phi0) * tube;
            float r1 = majorRadius + Mth.cos(phi1) * tube;
            float y1 = Mth.sin(phi1) * tube;
            for (int i = 0; i < segments; i++) {
                float u0 = (float) i / segments;
                float u1 = (float) (i + 1) / segments;
                float ang0 = u0 * Mth.TWO_PI;
                float ang1 = u1 * Mth.TWO_PI;
                float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
                float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);
                sink.vertex(pose, c0 * r0, y0, s0 * r0, u0, v0, r, g, b, alpha);
                sink.vertex(pose, c0 * r1, y1, s0 * r1, u0, v1, r, g, b, alpha);
                sink.vertex(pose, c1 * r1, y1, s1 * r1, u1, v1, r, g, b, alpha);
                sink.vertex(pose, c1 * r0, y0, s1 * r0, u1, v0, r, g, b, alpha);
            }
        }
    }

    private static void arcBlade(EnergyGeometry.Sink sink, Matrix4f pose, float radius, float width,
                                 int segments, float arcDegrees, float alpha, float r, float g, float b) {
        float sweep = Math.max(15f, Math.min(360f, arcDegrees)) * Mth.DEG_TO_RAD;
        float start = -sweep * 0.5f;
        float innerBase = Math.max(0.02f, radius - width);
        for (int i = 0; i < segments; i++) {
            float u0 = (float) i / segments;
            float u1 = (float) (i + 1) / segments;
            float ang0 = start + u0 * sweep;
            float ang1 = start + u1 * sweep;
            float taper0 = Mth.sin(u0 * Mth.PI);
            float taper1 = Mth.sin(u1 * Mth.PI);
            float rIn0 = Mth.lerp(taper0, radius, innerBase);
            float rIn1 = Mth.lerp(taper1, radius, innerBase);
            float lift0 = taper0 * width * 0.14f;
            float lift1 = taper1 * width * 0.14f;
            float aOut0 = alpha * (0.15f + 0.85f * taper0);
            float aOut1 = alpha * (0.15f + 0.85f * taper1);
            float aIn0 = aOut0 * 0.18f;
            float aIn1 = aOut1 * 0.18f;
            float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
            float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);
            sink.vertex(pose, c0 * rIn0, -lift0, s0 * rIn0, u0, 0f, r, g, b, aIn0);
            sink.vertex(pose, c0 * radius, lift0, s0 * radius, u0, 1f, r, g, b, aOut0);
            sink.vertex(pose, c1 * radius, lift1, s1 * radius, u1, 1f, r, g, b, aOut1);
            sink.vertex(pose, c1 * rIn1, -lift1, s1 * rIn1, u1, 0f, r, g, b, aIn1);
        }
    }

    private static float edgeFade(float v) {
        float bottom = Math.min(1f, v / 0.16f);
        float top = Math.min(1f, (1f - v) / 0.22f);
        return Math.max(0.05f, Math.min(bottom, top));
    }
}
