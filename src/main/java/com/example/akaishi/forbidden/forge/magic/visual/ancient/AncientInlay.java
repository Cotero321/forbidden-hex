package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/** Short-lived drawing context for a single rigid spell anchor, in blocks. No history or extra render stage. */
final class AncientInlay {
    static final Vec3 X = new Vec3(1, 0, 0), Z = new Vec3(0, 0, 1);
    static final double TURN = Math.PI * 2;
    final float detail;
    final Vec3 eye;
    private final Matrix4f view;
    private final EnergyGeometry.Sink stream;
    private AncientFacets mesh;

    AncientInlay(EnergyGeometry.Sink stream, Matrix4f view, Vec3 eye, float detail) {
        this.stream = java.util.Objects.requireNonNull(stream);
        this.view = view;
        this.eye = eye;
        this.detail = detail;
    }

    static AncientInlay at(EnergyGeometry.Sink stream, Matrix4f view, Vec3 camera, Vec3 center, float detail) {
        return new AncientInlay(stream, view, camera.subtract(center), detail);
    }

    static AncientInlay local(EnergyGeometry.Sink stream, Matrix4f pose, float detail) {
        Vector3f p = new Matrix4f(pose).invert().transformPosition(new Vector3f());
        return new AncientInlay(stream, new Matrix4f(pose).translate(p), new Vec3(p.x, p.y, p.z), detail);
    }

    static Vec3 radial(double angle) {
        return new Vec3(Math.cos(angle), 0, Math.sin(angle));
    }

    static float pulse(float t, float attack, float release, float end) {
        return smooth(t / attack) * (1 - smooth((t - release) / (end - release)));
    }

    AncientFacets solid() {
        if (mesh == null) {
            mesh = new AncientFacets(stream, view, eye);
        }
        return mesh;
    }

    void tile(AncientPrism shape, Vec3 at, Vec3 x, Vec3 y, int rgb, float opacity) {
        if (opacity <= .005f) return;
        shape.plane(stream, view, eye, at, x, y, opacity, rgb);
    }

    /** Quadratic centerline with a raised vein. The edge and the vein meet at both tips. */
    void leaf(Vec3 root, Vec3 control, Vec3 tip, Vec3 width, Vec3 vein,
              int shadow, int color, int glint, float alpha) {
        if (alpha <= .005f || width.lengthSqr() < 1e-7) return;
        Vec3 last = root, w = Vec3.ZERO, r = Vec3.ZERO;
        int steps = detail > .5f ? 5 : 3;
        AncientFacets faces = solid();
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            double k = i == steps ? 0 : 4 * t * (1 - t) * (1.2 - .46 * t);
            Vec3 p = root.lerp(control, t).lerp(control.lerp(tip, t), t);
            Vec3 nextW = width.scale(k), nextR = vein.scale(k);
            faces.fold(last, w, r, p, nextW, nextR, shadow, color, glint, alpha, alpha);
            last = p;
            w = nextW;
            r = nextR;
        }
    }

    /** A beveled link between two anchors. */
    void cut(Vec3 from, Vec3 to, Vec3 width, double waist, int dark, int light, float alpha) {
        Vec3 depth = to.subtract(from).normalize().cross(width).scale(.64);
        solid().gem(from, to, width, depth, waist, dark, light, alpha);
    }
}
