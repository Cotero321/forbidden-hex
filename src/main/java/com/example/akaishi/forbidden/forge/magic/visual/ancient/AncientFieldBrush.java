package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

final class AncientFieldBrush {
    static final Vec3 UP = new Vec3(0, 1, 0);
    static final Vec3 RIGHT = new Vec3(1, 0, 0);
    static final int CORE = 0xfaf7e6;
    final EnergyGeometry.Sink stream;
    final Matrix4f streamPose;
    final int ink, rim, shade, segments;
    final float detail;
    final org.joml.Quaternionf facing;
    AncientFieldBrush(EnergyGeometry.Sink stream, Matrix4f pose, int ink, float detail,
                      org.joml.Quaternionf facing) {
        this.stream = java.util.Objects.requireNonNull(stream);
        this.streamPose = new Matrix4f(pose);
        this.ink = ink;
        rim = AkaishiMagicParticles.photonRgb(ink);
        shade = ((int) ((ink >> 16 & 255) * .55) << 16) | ((int) ((ink >> 8 & 255) * .55) << 8)
                | (int) ((ink & 255) * .55);
        this.detail = detail;
        this.facing = new org.joml.Quaternionf(facing);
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

    void groundMark(Vec3 center, float radius, float alpha) {
        Matrix4f ground = new Matrix4f(streamPose).translate((float) center.x, (float) center.y, (float) center.z)
                .rotateX((float) (-Math.PI / 2));
        EnergyGeometry.disc(stream, ground, radius, segments, alpha, 0,
                (rim >> 16 & 255) / 255f, (rim >> 8 & 255) / 255f, (rim & 255) / 255f);
    }

    void arc(Vec3 center, Vec3 normal, float radius, float width, float start, float sweep, float alpha, int rgb) {
        if (radius <= 0 || alpha <= 0 || sweep <= 0 || normal.lengthSqr() < 1e-8) return;
        Matrix4f matrix = new Matrix4f(streamPose).translate((float) center.x, (float) center.y, (float) center.z)
                .rotate(new org.joml.Quaternionf().rotationTo(0, 0, 1,
                        (float) normal.x, (float) normal.y, (float) normal.z));
        EnergyGeometry.ringBand(stream, matrix, Math.max(0, radius - width), radius, segments, start, sweep,
                alpha, alpha * .85f, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f,
                (rgb & 255) / 255f);
    }

    void crystal(Vec3 center, float radius, float height, float yaw, int rgb, float alpha) {
        Matrix4f matrix = new Matrix4f(streamPose).translate((float) center.x, (float) center.y, (float) center.z)
                .rotateY((float) Math.toRadians(yaw));
        AncientInlay.local(stream, matrix, detail).solid().gem(new Vec3(0, -height, 0), new Vec3(0, height, 0),
                RIGHT.scale(radius), new Vec3(0, 0, radius), .45, rgb, rim, alpha);
    }

    void orb(Vec3 center, float radius, float height, float angle, float alpha, int rgb) {
        Matrix4f matrix = new Matrix4f(streamPose).translate((float) center.x, (float) center.y, (float) center.z)
                .rotateY(angle).scale(radius, height, radius);
        EnergyGeometry.disc(stream, matrix, 1f, segments, alpha, 0,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }

    void tube(Vec3 from, Vec3 to, float startWidth, float endWidth, int rgb, float alpha) {
        glowTube(from, to, startWidth, endWidth, rgb, alpha);
    }

    void glowTube(Vec3 from, Vec3 to, float startWidth, float endWidth, int rgb, float alpha) {
        Vec3 delta = to.subtract(from);
        if (alpha <= 0 || delta.lengthSqr() < 1e-8) return;
        emitTube(stream, streamPose, from, to, startWidth, endWidth, rgb, alpha);
    }

    private static Vec3 corner(Vec3 center, Vec3 side, Vec3 up, float width, int index) {
        return center.add(side.scale((index == 0 || index == 3 ? -1d : 1d) * width))
                .add(up.scale((index < 2 ? -1d : 1d) * width * .65d));
    }

    EnergyGeometry.Sink sink() {
        return stream;
    }

    Matrix4f matrix() {
        return streamPose;
    }

    private static void emitTube(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 from, Vec3 to,
                                 float startWidth, float endWidth, int rgb, float alpha) {
        Vec3 delta = to.subtract(from);
        if (delta.lengthSqr() < 1e-8) return;
        Vec3 axis = delta.normalize(), side = side(axis), up = axis.cross(side).normalize();
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        for (int i = 0; i < 4; i++) {
            Vec3 p0 = corner(from, side, up, startWidth, i), p1 = corner(from, side, up, startWidth, (i + 1) % 4);
            Vec3 p2 = corner(to, side, up, endWidth, (i + 1) % 4), p3 = corner(to, side, up, endWidth, i);
            EnergyGeometry.vertex(out, matrix, (float) p0.x, (float) p0.y, (float) p0.z, 0, 0, r, g, b, alpha);
            EnergyGeometry.vertex(out, matrix, (float) p1.x, (float) p1.y, (float) p1.z, 1, 0, r, g, b, alpha);
            EnergyGeometry.vertex(out, matrix, (float) p2.x, (float) p2.y, (float) p2.z, 1, 1, r, g, b, alpha * .9f);
            EnergyGeometry.vertex(out, matrix, (float) p3.x, (float) p3.y, (float) p3.z, 0, 1, r, g, b, alpha * .9f);
        }
    }

    void spiral(Vec3 center, float radius, int arms, float turns, float phase, float alpha) {
        Matrix4f ground = new Matrix4f(streamPose).translate((float) center.x, (float) center.y, (float) center.z)
                .rotateX((float) (-Math.PI / 2));
        float red = (rim >> 16 & 255) / 255f, green = (rim >> 8 & 255) / 255f, blue = (rim & 255) / 255f;
        int steps = Math.max(1, segments / 2);
        for (int arm = 0; arm < arms; arm++) for (int i = 0; i < steps; i++) {
            float t0 = (float) i / steps, t1 = (float) (i + 1) / steps;
            double a0 = Math.toRadians(360f / arms * arm + phase + turns * 360f * t0);
            double a1 = Math.toRadians(360f / arms * arm + phase + turns * 360f * t1);
            float r0 = .4f + (radius - .4f) * t0, r1 = .4f + (radius - .4f) * t1;
            float w0 = .1f * r0, w1 = .1f * r1;
            EnergyGeometry.vertex(stream, ground, (float)Math.cos(a0) * r0, (float)Math.sin(a0) * r0, 0,
                    0, 0, red, green, blue, alpha);
            EnergyGeometry.vertex(stream, ground, (float)Math.cos(a1) * r1, (float)Math.sin(a1) * r1, 0,
                    1, 0, red, green, blue, alpha);
            EnergyGeometry.vertex(stream, ground, (float)Math.cos(a1) * (r1 - w1), (float)Math.sin(a1) * (r1 - w1), 0,
                    1, 1, red, green, blue, alpha * .2f);
            EnergyGeometry.vertex(stream, ground, (float)Math.cos(a0) * (r0 - w0), (float)Math.sin(a0) * (r0 - w0), 0,
                    0, 1, red, green, blue, alpha * .2f);
        }
    }
}
