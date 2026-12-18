package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.math.VisualColor;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/** The cut glass, foil and translucent strokes used by the ancient spells. UVs are in design pixels. */
public enum AncientPrism {
    GATE(0, 0, 512, 512), WHEEL(512, 0, 256, 256), LANCE(768, 0, 256, 256),
    HEART(512, 256, 256, 256), FEATHER(768, 256, 256, 256), CROWN(0, 512, 512, 512),
    WAKE(512, 512, 512, 128), FLOW(512, 640, 512, 128), HALO(512, 768, 128, 128),
    STAR(640, 768, 128, 128), SHARD(768, 768, 128, 128), PETAL(896, 768, 128, 128),
    SCRIPT(512, 896, 512, 128),
    GALE(0), CROOK(1), RIME(2), SABRE(3), SPRIG(4), AEGIS(5), LID(6), FLAME(7),
    LINK(8), BARB(9), STONE(10), FORKED(11), CURL(12), FAULT(13), LATCH(14), SUN(15);

    static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath("forbidden_hex", "textures/magic/ancient_prism.png");
    private final float u0, v0, u1, v1;

    AncientPrism(int tile) {
        this(1024 + tile % 4 * 256, tile / 4 * 256, 256, 256);
    }

    AncientPrism(int x, int y, int w, int h) {
        // Two 1024 px design sheets, exported together at half size. Inset half a texel.
        u0 = (x + 1) / 2048f;
        v0 = (y + 1) / 1024f;
        u1 = (x + w - 1) / 2048f;
        v1 = (y + h - 1) / 1024f;
    }

    public static VertexConsumer glass(MultiBufferSource buffers) {
        return buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE));
    }

    public static VertexConsumer light(MultiBufferSource buffers) {
        return buffers.getBuffer(EnergyRenderTypes.glow(TEXTURE));
    }

    /** World-facing in the camera basis already encoded by the view. Does not modify the host pose. */
    static Matrix4f face(Matrix4f view, Vec3 camera, Vec3 center) {
        Vec3 p = center.subtract(camera);
        return new Matrix4f(view).translate((float) p.x, (float) p.y, (float) p.z)
                .rotate(new Quaternionf().setFromNormalized(view).conjugate());
    }

    public void stamp(VertexConsumer out, Matrix4f pose, float radius, float alpha, int tint) {
        stamp(EnergyGeometry.host(out), pose, radius, alpha, tint);
    }

    public void stamp(EnergyGeometry.Sink out, Matrix4f pose, float radius, float alpha, int tint) {
        if (alpha <= .005f || radius <= .0001f) return;
        float r = VisualColor.red(tint), g = VisualColor.green(tint), b = VisualColor.blue(tint);
        EnergyGeometry.vertex(out, pose, -radius, -radius, 0, u0, v1, r, g, b, alpha);
        EnergyGeometry.vertex(out, pose, radius, -radius, 0, u1, v1, r, g, b, alpha);
        EnergyGeometry.vertex(out, pose, radius, radius, 0, u1, v0, r, g, b, alpha);
        EnergyGeometry.vertex(out, pose, -radius, radius, 0, u0, v0, r, g, b, alpha);
    }

    /** Two facets share the sloping vein in the sprig artwork, including its texture coordinates. */
    void sprig(VertexConsumer out, Matrix4f pose, float alpha, int tint) {
        if (alpha <= .005f) return;
        float r = VisualColor.red(tint), g = VisualColor.green(tint), b = VisualColor.blue(tint);
        float left = v0 + (v1 - v0) * .661f, right = v0 + (v1 - v0) * .218f;
        EnergyGeometry.vertex(out, pose, -1, -1, -.46f, u0, v1, r, g, b, alpha);
        EnergyGeometry.vertex(out, pose, 1, -1, -.96f, u1, v1, r, g, b, alpha);
        EnergyGeometry.vertex(out, pose, 1, .564f, 0, u1, right, r, g, b, alpha);
        EnergyGeometry.vertex(out, pose, -1, -.322f, 0, u0, left, r, g, b, alpha);
        EnergyGeometry.vertex(out, pose, -1, -.322f, 0, u0, left, r, g, b, alpha);
        EnergyGeometry.vertex(out, pose, 1, .564f, 0, u1, right, r, g, b, alpha);
        EnergyGeometry.vertex(out, pose, 1, 1, -.25f, u1, v0, r, g, b, alpha);
        EnergyGeometry.vertex(out, pose, -1, 1, -.79f, u0, v0, r, g, b, alpha);
    }

    /** Local half axes, in world space. Used for hinged leaves that must turn edge-on. */
    void plane(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, Vec3 dx, Vec3 dy, float alpha, int rgb) {
        plane(EnergyGeometry.host(out), view, camera, center, dx, dy, alpha, rgb);
    }

    void plane(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 center, Vec3 dx, Vec3 dy, float alpha, int rgb) {
        float a = alpha * AncientStrokes.near(center, camera);
        if (a <= .005f) return;
        Vec3 l = center.subtract(dx), r = center.add(dx);
        AncientStrokes.emit(out, view, camera, l.subtract(dy), u0, v1, rgb, a);
        AncientStrokes.emit(out, view, camera, r.subtract(dy), u1, v1, rgb, a);
        AncientStrokes.emit(out, view, camera, r.add(dy), u1, v0, rgb, a);
        AncientStrokes.emit(out, view, camera, l.add(dy), u0, v0, rgb, a);
    }

    /** One side of a strip, shared by two adjacent quads. S runs from the oldest point to the head. */
    public void edge(VertexConsumer out, Matrix4f pose, Vec3 p, Vec3 half, float s, float alpha, int rgb, boolean start) {
        float u = u0 + (u1 - u0) * s;
        float r = VisualColor.red(rgb), g = VisualColor.green(rgb), b = VisualColor.blue(rgb);
        for (int i = 0; i < 2; i++) {
            int sign = (i == 0) == start ? -1 : 1;
            EnergyGeometry.vertex(out, pose, (float) (p.x + half.x * sign), (float) (p.y + half.y * sign),
                    (float) (p.z + half.z * sign), u, sign > 0 ? v0 : v1, r, g, b, alpha);
        }
    }
}
