package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Ⅱ-A（连锁闪电 / 音爆 / 昏昏倒地）共用的内容着色器几何：条带、面向相机方片、任意法线方片。
 * 只做顶点写入，不持状态；坐标为世界坐标，写入时减去相机。所有层离相机 .5–2 格淡入。
 */
final class AncientStrokes {
    static final Vec3 UP = new Vec3(0, 1, 0);
    private static final float MIN_ANGLE = .0045f;

    private AncientStrokes() { }

    static VertexConsumer buffer(MultiBufferSource buffers, ResourceLocation material) {
        return buffers.getBuffer(EnergyRenderTypes.material(material, EnergyGeometry.WHITE));
    }

    /** 面向相机的条带，逐点 alpha 与半宽；U = 沿线米数，V = 横向 0..1；远处不细于约 1 像素。 */
    static void ribbon(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3[] points, float[] alphas, float[] widths,
                       int rgb) {
        ribbon(EnergyGeometry.host(out), view, camera, points, alphas, widths, rgb);
    }

    static void ribbon(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3[] points, float[] alphas,
                       float[] widths, int rgb) {
        int n = points.length - 1;
        if (n < 1) return;
        Vec3 previous = null, previousSide = null;
        float previousU = 0, previousAlpha = 0;
        double u = 0;
        for (int i = 0; i <= n; i++) {
            Vec3 point = points[i];
            Vec3 tangent = points[Math.min(i + 1, n)].subtract(points[Math.max(i - 1, 0)]);
            Vec3 side = tangent.cross(camera.subtract(point));
            if (side.lengthSqr() < 1e-10) side = tangent.cross(UP);
            if (side.lengthSqr() < 1e-10) side = new Vec3(1, 0, 0);
            side = side.normalize().scale(Math.max(widths[i], MIN_ANGLE * point.distanceTo(camera)) / 2);
            if (i > 0) u += point.distanceTo(points[i - 1]);
            float a = alphas[i] * near(point, camera);
            if (previous != null) {
                emit(out, view, camera, previous.subtract(previousSide), (float)previousU, 0, rgb, previousAlpha);
                emit(out, view, camera, previous.add(previousSide), (float)previousU, 1, rgb, previousAlpha);
                emit(out, view, camera, point.add(side), (float)u, 1, rgb, a);
                emit(out, view, camera, point.subtract(side), (float)u, 0, rgb, a);
            }
            previous = point; previousSide = side; previousU = (float)u; previousAlpha = a;
        }
    }

    /** 两点直条带，等宽、等 alpha，按 segments 细分（U 仍为米数）。 */
    static void line(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 from, Vec3 to, int segments, float width,
                     float alpha, int rgb) {
        line(EnergyGeometry.host(out), view, camera, from, to, segments, width, alpha, rgb);
    }

    static void line(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 from, Vec3 to, int segments,
                     float width, float alpha, int rgb) {
        if (alpha <= .005f || from.distanceToSqr(to) < 1e-6) return;
        Vec3[] points = new Vec3[segments + 1];
        float[] alphas = new float[segments + 1], widths = new float[segments + 1];
        for (int i = 0; i <= segments; i++) {
            points[i] = from.lerp(to, (double)i / segments);
            alphas[i] = alpha;
            widths[i] = width;
        }
        ribbon(out, view, camera, points, alphas, widths, rgb);
    }

    /** 面向相机的方片，UV 0..1，绕视线旋转 spin。 */
    static void facing(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, float half, float spin,
                       float alpha, int rgb) {
        facing(EnergyGeometry.host(out), view, camera, center, half, spin, alpha, rgb);
    }

    static void facing(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 center, float half, float spin,
                       float alpha, int rgb) {
        quad(out, view, camera, center, camera.subtract(center), half, spin, alpha, rgb);
    }

    /** 以 normal 为法线的方片，UV 0..1，绕法线旋转 spin。 */
    static void quad(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, Vec3 normal, float half, float spin,
                     float alpha, int rgb) {
        quad(EnergyGeometry.host(out), view, camera, center, normal, half, spin, alpha, rgb);
    }

    static void quad(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 center, Vec3 normal, float half,
                     float spin, float alpha, int rgb) {
        if (half <= .01f || alpha <= .005f || normal.lengthSqr() < 1e-8) return;
        float a = alpha * near(center, camera);
        if (a <= .005f) return;
        Vec3 n = normal.normalize();
        Vec3 right = n.cross(UP);
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(n).normalize();
        double c = Math.cos(spin), s = Math.sin(spin);
        Vec3 ex = right.scale(c).add(up.scale(s)).scale(half);
        Vec3 ey = up.scale(c).subtract(right.scale(s)).scale(half);
        emit(out, view, camera, center.subtract(ex).subtract(ey), 0, 0, rgb, a);
        emit(out, view, camera, center.add(ex).subtract(ey), 1, 0, rgb, a);
        emit(out, view, camera, center.add(ex).add(ey), 1, 1, rgb, a);
        emit(out, view, camera, center.subtract(ex).add(ey), 0, 1, rgb, a);
    }

    /** 以两条半轴 ex（U 向）、ey（V 向）张成的方片，UV 0..1：center − ex − ey 为 (0,0)。 */
    static void panel(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, Vec3 ex, Vec3 ey, float alpha,
                      int rgb) {
        if (alpha <= .005f) return;
        float a = alpha * near(center, camera);
        if (a <= .005f) return;
        emit(out, view, camera, center.subtract(ex).subtract(ey), 0, 0, rgb, a);
        emit(out, view, camera, center.add(ex).subtract(ey), 1, 0, rgb, a);
        emit(out, view, camera, center.add(ex).add(ey), 1, 1, rgb, a);
        emit(out, view, camera, center.subtract(ex).add(ey), 0, 1, rgb, a);
    }

    static void emit(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 point, float u, float v, int rgb,
                     float alpha) {
        emit(EnergyGeometry.host(out), view, camera, point, u, v, rgb, alpha);
    }

    static void emit(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 point, float u, float v, int rgb,
                     float alpha) {
        EnergyGeometry.vertex(out, view, (float) (point.x - camera.x), (float) (point.y - camera.y),
                (float) (point.z - camera.z), u, v, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f,
                (rgb & 255) / 255f, Mth.clamp(alpha, 0, 1));
    }

    /** 离相机 .5–2 格淡入。 */
    static float near(Vec3 point, Vec3 camera) {
        return smooth(((float) point.distanceTo(camera) - .5f) / 1.5f);
    }

    static float smooth(float x) {
        float t = Mth.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** 垂直于 axis 的单位向量（axis 近竖直时取 X）。 */
    static Vec3 side(Vec3 axis) {
        Vec3 s = axis.cross(UP);
        return s.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : s.normalize();
    }

    /** 确定性 [-1, 1) 伪随机。 */
    static double jitter(int seed, int index) {
        int h = seed * 0x9E3779B1 ^ index * 0x85EBCA77;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        return (h & 0xFFFF) / 32768.0 - 1;
    }
}
