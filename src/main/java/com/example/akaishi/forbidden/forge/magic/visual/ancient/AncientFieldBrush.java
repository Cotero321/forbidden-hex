package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.geometry.VolumeGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

final class AncientFieldBrush {
    static final Vec3 UP = new Vec3(0, 1, 0);
    static final Vec3 RIGHT = new Vec3(1, 0, 0);
    static final int CORE = 0xfaf7e6;
    final PoseStack pose;
    final MultiBufferSource buffers;
    final int ink, rim, shade, segments;
    final float detail;
    final org.joml.Quaternionf facing;
    /** 光影包启用（自定义着色器不可用、走本回退）时为 true；目前只有 II01/II06 试点读取。 */
    final boolean shaded;

    AncientFieldBrush(PoseStack pose, MultiBufferSource buffers, int ink, float detail) {
        this(pose, buffers, ink, detail, net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
    }

    AncientFieldBrush(PoseStack pose, MultiBufferSource buffers, int ink, float detail, org.joml.Quaternionf facing) {
        this.pose = pose;
        this.buffers = buffers;
        this.ink = ink;
        rim = AkaishiMagicParticles.photonRgb(ink);
        shade = ((int) ((ink >> 16 & 255) * .55) << 16) | ((int) ((ink >> 8 & 255) * .55) << 8) | (int) ((ink & 255) * .55);
        this.detail = detail;
        this.facing = facing;
        shaded = !PostComposite.inScope() && ClientShaderCompatibility.state() == ShaderCompatibility.State.ACTIVE;
        segments = detail <= .5f ? 12 : detail <= .72f ? 20 : 32;
    }

    static Vec3 radial(double angle, double radius, double height) {
        return new Vec3(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
    }

    static Vec3 side(Vec3 axis) {
        return axis.cross(Math.abs(axis.y) > .97 ? RIGHT : UP).normalize();
    }

    void ring(Vec3 center, float radius, float width, float alpha, int rgb) {
        arc(center, UP, radius, width, 0, 360, alpha, rgb);
    }

    void cloud(Vec3 center, float radius) {
        pose.pushPose();
        pose.translate(center.x, center.y, center.z);
        SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.BREWING_MIST, facing, radius, .35f, shade);
        pose.popPose();
    }

    void groundMark(Vec3 center, float radius, int code, float alpha) {
        Matrix4f ground = new Matrix4f(pose.last().pose()).translate((float) center.x, (float) center.y, (float) center.z)
                .rotateX((float) (-Math.PI / 2));
        EnergyGeometry.runeMark(buffers.getBuffer(EnergyGeometry.energyType()), ground, code, radius, alpha,
                (rim >> 16 & 255) / 255f, (rim >> 8 & 255) / 255f, (rim & 255) / 255f);
    }

    void arc(Vec3 center, Vec3 normal, float radius, float width, float start, float sweep, float alpha, int rgb) {
        if (radius <= 0 || alpha <= 0 || sweep <= 0 || normal.lengthSqr() < 1e-8) return;
        Matrix4f matrix = new Matrix4f(pose.last().pose()).translate((float) center.x, (float) center.y, (float) center.z)
                .rotate(new org.joml.Quaternionf().rotationTo(0, 0, 1, (float) normal.x, (float) normal.y, (float) normal.z));
        EnergyGeometry.ringBand(buffers.getBuffer(EnergyGeometry.energyType()), matrix, Math.max(0, radius - width), radius,
                segments, start, sweep, alpha, alpha * .85f,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }

    void crystal(Vec3 center, float radius, float height, float yaw, int rgb, float alpha) {
        pose.pushPose();
        pose.translate(center.x, center.y, center.z);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        VolumeGeometry.crystal(buffers.getBuffer(EnergyRenderTypes.volume(false)), pose, radius, height, alpha, rgb, rim, false);
        VolumeGeometry.crystal(buffers.getBuffer(EnergyRenderTypes.volume(true)), pose, radius, height, alpha * .8f, rgb, rim, true);
        pose.popPose();
    }

    void orb(Vec3 center, float radius, float height, float angle, float alpha, int rgb) {
        pose.pushPose();
        pose.translate(center.x, center.y, center.z);
        int sides = detail > .72f ? 10 : 6;
        // The vanilla emissive type tests the world depth but writes only color after composite.
        VolumeGeometry.ellipsoid(buffers.getBuffer(EnergyRenderTypes.volume(false)), pose, radius, height, alpha, rgb, rim, sides, 4, angle, false);
        VolumeGeometry.ellipsoid(buffers.getBuffer(EnergyRenderTypes.volume(true)), pose, radius, height, alpha * .8f, rgb, rim, sides, 4, angle, true);
        pose.popPose();
    }

    void tube(Vec3 from, Vec3 to, float startWidth, float endWidth, int rgb, float alpha) {
        Vec3 axis = to.subtract(from).normalize();
        Vec3 side = side(axis);
        VolumeGeometry.tube(buffers.getBuffer(EnergyRenderTypes.volume(false)), pose, from, to, side, side,
                startWidth, endWidth, .65f, alpha, alpha * .9f, rgb, AkaishiMagicParticles.photonRgb(rgb), false, false, false);
    }

    /** 光影启用时替代 {@link #tube}：同截面四面管，但走 energyType + 全亮度原色，不与近黑色混合，不吃方向光。 */
    void glowTube(Vec3 from, Vec3 to, float startWidth, float endWidth, int rgb, float alpha) {
        Vec3 delta = to.subtract(from);
        if (alpha <= 0 || delta.lengthSqr() < 1e-8) return;
        Vec3 axis = delta.normalize(), side = side(axis), up = axis.cross(side).normalize();
        var consumer = buffers.getBuffer(EnergyGeometry.energyType());
        Matrix4f matrix = pose.last().pose();
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        for (int i = 0; i < 4; i++) {
            Vec3 p0 = corner(from, side, up, startWidth, i), p1 = corner(from, side, up, startWidth, (i + 1) % 4);
            Vec3 p2 = corner(to, side, up, endWidth, (i + 1) % 4), p3 = corner(to, side, up, endWidth, i);
            EnergyGeometry.vertex(consumer, matrix, (float) p0.x, (float) p0.y, (float) p0.z, 0f, 0f, r, g, b, alpha);
            EnergyGeometry.vertex(consumer, matrix, (float) p1.x, (float) p1.y, (float) p1.z, 1f, 0f, r, g, b, alpha);
            EnergyGeometry.vertex(consumer, matrix, (float) p2.x, (float) p2.y, (float) p2.z, 1f, 1f, r, g, b, alpha * .9f);
            EnergyGeometry.vertex(consumer, matrix, (float) p3.x, (float) p3.y, (float) p3.z, 0f, 1f, r, g, b, alpha * .9f);
        }
    }

    /** 光影启用时替代 {@link #crystal}：库现有的发光八面晶体。 */
    void glowCrystal(Vec3 center, float radius, float height, float yaw, int rgb, float alpha) {
        if (alpha <= 0 || height <= 0) return;
        pose.pushPose();
        pose.translate(center.x, center.y, center.z);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        EnergyGeometry.crystal(buffers.getBuffer(EnergyGeometry.energyType()), pose, radius, height, alpha,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
        pose.popPose();
    }

    private static Vec3 corner(Vec3 center, Vec3 side, Vec3 up, float width, int index) {
        return center.add(side.scale((index == 0 || index == 3 ? -1d : 1d) * width))
                .add(up.scale((index < 2 ? -1d : 1d) * width * .65d));
    }

    void spiral(Vec3 center, float radius, int arms, float turns, float phase, float alpha) {
        Matrix4f ground = new Matrix4f(pose.last().pose()).translate((float) center.x, (float) center.y, (float) center.z)
                .rotateX((float) (-Math.PI / 2));
        EnergyGeometry.spiralArms(buffers.getBuffer(EnergyGeometry.energyType()), ground, .4f, radius, arms, turns,
                segments / 2, phase, alpha, (rim >> 16 & 255) / 255f, (rim >> 8 & 255) / 255f, (rim & 255) / 255f);
    }
}
