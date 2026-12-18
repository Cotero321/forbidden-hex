package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;
import static com.example.akaishi.forbidden.visual.api.math.VisualMath.mixRgb;

/** World-space cut surfaces. Finish the solid pass before switching to foil or light. */
final class AncientFacets {
    private final EnergyGeometry.Sink out;
    private final Matrix4f view;
    private final Vec3 camera;

    AncientFacets(MultiBufferSource buffers, Matrix4f view, Vec3 camera) {
        this(buffers.getBuffer(EnergyGeometry.energyType()), view, camera);
    }

    AncientFacets(VertexConsumer out, Matrix4f view, Vec3 camera) {
        this(EnergyGeometry.host(out), view, camera);
    }

    AncientFacets(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera) {
        this.out = out;
        this.view = view;
        this.camera = camera;
    }

    /** A long point and a darker heel. Width and depth are half axes. */
    void gem(Vec3 heel, Vec3 point, Vec3 width, Vec3 depth, double waist, int shade, int light, float alpha) {
        if (alpha <= .005f || heel.distanceToSqr(point) < 1e-6) return;
        Vec3 at = heel.lerp(point, waist);
        Vec3 a = at.add(width), b = at.add(depth), c = at.subtract(width), d = at.subtract(depth);
        int mid = mixRgb(shade, light, .51f);
        int sun = mixRgb(light, 0xFFFFFF, .72f);
        face(a, b, point, point, mid, light, sun, sun, alpha, alpha);
        face(b, c, point, point, sun, light, light, light, alpha, alpha);
        face(c, d, point, point, mid, shade, light, light, alpha, alpha);
        face(d, a, point, point, shade, shade, mid, mid, alpha, alpha);
        face(b, a, heel, heel, mid, shade, shade, shade, alpha, alpha);
        face(c, b, heel, heel, light, light, mid, mid, alpha, alpha);
        face(d, c, heel, heel, shade, mid, shade, shade, alpha, alpha);
        face(a, d, heel, heel, mid, mid, light, light, alpha, alpha);
    }

    void frost(Vec3 heel, Vec3 point, double radius, double roll, int ink, float alpha) {
        if (radius < .002 || alpha <= .005f) return;
        Vec3 axis = point.subtract(heel).normalize(), x = side(axis), y = axis.cross(x);
        Vec3 edge = x.scale(Math.cos(roll)).add(y.scale(Math.sin(roll))).scale(radius);
        gem(heel, point, edge, axis.cross(edge).scale(.78), .31,
                mixRgb(ink, 0x337ABF, .54f), 0xA6F4FF, alpha);
    }

    /** Two panels meet along a raised fold. */
    void fold(Vec3 a, Vec3 aw, Vec3 ridgeA, Vec3 b, Vec3 bw, Vec3 ridgeB,
              int dark, int body, int lip, float alphaA, float alphaB) {
        if (alphaA <= .005f && alphaB <= .005f) return;
        Vec3 p = a.add(ridgeA), q = b.add(ridgeB);
        face(a.subtract(aw), p, q, b.subtract(bw), dark, body, body, dark, alphaA, alphaB);
        face(p, a.add(aw), b.add(bw), q, lip, body, body, lip, alphaA, alphaB);
    }

    void face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int ca, int cb, int cc, int cd, float start, float end) {
        emit(out, view, camera, a, 0, 0, ca, start * near(a, camera));
        emit(out, view, camera, b, 0, 1, cb, start * near(b, camera));
        emit(out, view, camera, c, 1, 1, cc, end * near(c, camera));
        emit(out, view, camera, d, 1, 0, cd, end * near(d, camera));
    }
}
