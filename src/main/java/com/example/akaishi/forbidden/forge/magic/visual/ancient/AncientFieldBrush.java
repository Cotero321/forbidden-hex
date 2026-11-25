package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.magic.visual.SpellGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellRenderTypes;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVolumeGeometry;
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
        SpellGeometry.runeMark(buffers.getBuffer(SpellGeometry.energyType()), ground, code, radius, alpha,
                (rim >> 16 & 255) / 255f, (rim >> 8 & 255) / 255f, (rim & 255) / 255f);
    }

    void arc(Vec3 center, Vec3 normal, float radius, float width, float start, float sweep, float alpha, int rgb) {
        if (radius <= 0 || alpha <= 0 || sweep <= 0 || normal.lengthSqr() < 1e-8) return;
        Matrix4f matrix = new Matrix4f(pose.last().pose()).translate((float) center.x, (float) center.y, (float) center.z)
                .rotate(new org.joml.Quaternionf().rotationTo(0, 0, 1, (float) normal.x, (float) normal.y, (float) normal.z));
        SpellGeometry.ringBand(buffers.getBuffer(SpellGeometry.energyType()), matrix, Math.max(0, radius - width), radius,
                segments, start, sweep, alpha, alpha * .85f,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }

    void crystal(Vec3 center, float radius, float height, float yaw, int rgb, float alpha) {
        pose.pushPose();
        pose.translate(center.x, center.y, center.z);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        SpellVolumeGeometry.crystal(buffers.getBuffer(SpellRenderTypes.volume(false)), pose, radius, height, alpha, rgb, rim, false);
        SpellVolumeGeometry.crystal(buffers.getBuffer(SpellRenderTypes.volume(true)), pose, radius, height, alpha * .8f, rgb, rim, true);
        pose.popPose();
    }

    void orb(Vec3 center, float radius, float height, float angle, float alpha, int rgb) {
        pose.pushPose();
        pose.translate(center.x, center.y, center.z);
        int sides = detail > .72f ? 10 : 6;
        SpellVolumeGeometry.ellipsoid(buffers.getBuffer(SpellRenderTypes.volume(false)), pose, radius, height, alpha, rgb, rim, sides, 4, angle, false);
        SpellVolumeGeometry.ellipsoid(buffers.getBuffer(SpellRenderTypes.volume(true)), pose, radius, height, alpha * .8f, rgb, rim, sides, 4, angle, true);
        pose.popPose();
    }

    void tube(Vec3 from, Vec3 to, float startWidth, float endWidth, int rgb, float alpha) {
        Vec3 axis = to.subtract(from).normalize();
        Vec3 side = side(axis);
        SpellVolumeGeometry.tube(buffers.getBuffer(SpellRenderTypes.volume(false)), pose, from, to, side, side,
                startWidth, endWidth, .65f, alpha, alpha * .9f, rgb, AkaishiMagicParticles.photonRgb(rgb), false, false, false);
    }

    void spiral(Vec3 center, float radius, int arms, float turns, float phase, float alpha) {
        Matrix4f ground = new Matrix4f(pose.last().pose()).translate((float) center.x, (float) center.y, (float) center.z)
                .rotateX((float) (-Math.PI / 2));
        SpellGeometry.spiralArms(buffers.getBuffer(SpellGeometry.energyType()), ground, .4f, radius, arms, turns,
                segments / 2, phase, alpha, (rim >> 16 & 255) / 255f, (rim >> 8 & 255) / 255f, (rim & 255) / 255f);
    }
}
