package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Pen pressure, split nib and reflected light. All positions are local to the caller's pose. */
final class InkBrush {
    private InkBrush() {}

    record Paint(int bank, int body, int silk, int light) {
        static Paint from(int ink) {
            // Cool shadow and a warm edge. Even black ink keeps a narrow readable edge.
            int shadow = VisualMath.mixRgb(ink, 0x0E0B2C, .69f);
            int silk = VisualMath.mixRgb(ink, 0xB4FFFF, .56f);
            return new Paint(shadow, ink, silk, VisualMath.mixRgb(ink, 0xFFECAD, .89f));
        }
    }

    static com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink paper(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers) {
        return buffers instanceof InkBatches batches ? batches.paper() : buffers;
    }

    static PathRibbon.Section stroke(Vec3 at, Vec3 half, int low, int high, float opacity) {
        return new PathRibbon.Section(new PathRibbon.Edge(at.subtract(half), low, opacity),
                new PathRibbon.Edge(at.add(half), high, opacity));
    }

    /** XY cubic with a pressure peak toward the tip. Width is the maximum half-width. */
    static void curve(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, int slices, int bank, int edge, float fade,
                      double width, double ax, double ay, double bx, double by,
                      double cx, double cy, double dx, double dy) {
        if (fade <= 0 || width <= 0) return;
        PathRibbon.emit(out, pose, slices, 1, 1, u -> {
            double v = 1 - u;
            double x = v*v*v*ax + 3*v*u*(v*bx + u*cx) + u*u*u*dx;
            double y = v*v*v*ay + 3*v*u*(v*by + u*cy) + u*u*u*dy;
            double tx = v*v*(bx-ax) + 2*v*u*(cx-bx) + u*u*(dx-cx);
            double ty = v*v*(by-ay) + 2*v*u*(cy-by) + u*u*(dy-cy);
            double w = width * u*v*(1.8 + 4*u) / Math.max(1e-6, Math.sqrt(tx*tx + ty*ty));
            return stroke(new Vec3(x, y, 0), new Vec3(-ty*w, tx*w, 0), bank, edge, fade);
        });
    }

    /** A tapering circular stroke in local XY. The open ends stay fine even when drawn edge-on. */
    static void crescent(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, int slices, float r, float width,
                         double angle, double span, int bank, int rim, float fade) {
        if (r <= 0 || fade <= 0 || width <= 0) return;
        PathRibbon.emit(out, pose, slices, 1, 0, t -> {
            double a = angle + span * t;
            Vec3 radial = new Vec3(Math.cos(a), Math.sin(a), 0);
            return stroke(radial.scale(r), radial.scale(width * 4*t*(1-t)), bank, rim, fade);
        });
    }

    /** The two faces meet on the same ridge. The highlight is part of the stroke, never a floating outline. */
    static PathRibbon.Section facet(boolean light, Vec3 at, Vec3 half, double ridge,
                                    int bank, int body, int silk, int gleam, float fade) {
        var seam = at.add(half.scale(ridge));
        return light
                ? new PathRibbon.Section(new PathRibbon.Edge(seam, gleam, fade),
                        new PathRibbon.Edge(at.add(half), silk, fade))
                : new PathRibbon.Section(new PathRibbon.Edge(at.subtract(half), bank, fade),
                        new PathRibbon.Edge(seam, body, fade));
    }

    /** A single arc with a hard shoulder. Both faces use exactly the same angular samples. */
    static void arc(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, int slices, float radius, float width,
                    double start, double span, Paint paint, float fade) {
        if (radius <= 0 || width <= 0 || fade <= 0) return;
        for (int side = 0; side < 2; side++) {
            boolean bright = side == 1;
            PathRibbon.emit(out, pose, slices, 1, 0, u -> {
                double a = start + u * span;
                var radial = new Vec3(Math.cos(a), Math.sin(a), 0);
                double taper = Math.min(1, Math.min(u * 3.2, (1 - u) * 4.5));
                return facet(bright, radial.scale(radius), radial.scale(width * taper), .24,
                        paint.bank(), paint.body(), paint.silk(), paint.light(), fade);
            });
        }
    }

    /** A folded stroke between two tips. The shoulder and the bevel share the silhouette. */
    static void cut(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, float fade, int bank, int body, int silk, int gleam,
                    double ax, double ay, double bx, double by, double cx, double cy, double width) {
        if (fade <= 0 || width <= 0) return;
        var tail = new Vec3(ax, ay, 0);
        var fold = new Vec3(bx, by, 0);
        var tip = new Vec3(cx, cy, 0);
        var cross = new Vec3(ay-cy, cx-ax, 0).normalize().scale(width);
        for (int i = 0; i < 2; i++) {
            boolean light = i == 1;
            PathRibbon.emit(out, pose, 3, 1, 0, u -> {
                var point = u == 0 ? tail : u == 1 ? tip : u < .5 ? fold : fold.lerp(tip, .46);
                var half = u == 0 || u == 1 ? Vec3.ZERO : u < .5 ? cross : cross.scale(.72);
                return facet(light, point, half, .24, bank, body, silk, gleam, fade);
            });
        }
    }

    static void leaf(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, float length, float width, float fade, Paint p) {
        cut(out, pose, fade, p.bank(), p.body(), p.silk(), p.light(),
                0, 0, length * .42, width * .14, length, 0, width);
    }

    /** One faceted lozenge, two quads. No camera transform is applied here. */
    static void gem(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, float x, float y, float len, float width,
                    int bank, int edge, float fade) {
        if (fade <= 0 || len <= 0 || width <= 0) return;
        PathRibbon.emit(out, pose, 2, 1, 0, u -> stroke(new Vec3(x + (2*u - 1)*len, y, 0),
                new Vec3(0, u == .5 ? width : 0, 0), bank, edge, fade));
    }

    static void glint(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, float x, float y, float size, float fade, Paint p) {
        gem(out, pose, x, y, size, size*.11f, p.silk(), p.light(), fade);
        gem(out, pose, x, y, size*.082f, size*.72f, p.light(), 0xFFFFF5, fade);
    }

    /** Keep glows last, routed into the additive halo channel so bright cores bloom cleanly. */
    static void light(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f pose, float radius, float alpha, int rgb) {
        if (alpha <= .005f || radius <= .001f) return;
        var out = buffers instanceof InkBatches batches ? batches.glow(SpellVfx.HALO) : buffers;
        EnergyGeometry.texturedQuad(out, pose,
                radius, alpha, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }

    /** X follows travel. Y lies across the viewer and the path, even at a vertical shot. */
    static Vec3 across(Vec3 along, Vec3 relative) {
        Vec3 side = along.cross(relative);
        if (side.lengthSqr() < 1e-9)
            side = along.cross(Math.abs(along.normalize().y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0));
        return side.normalize();
    }

    static Matrix4f plane(Matrix4f base, Vec3 x, Vec3 y) {
        Vec3 z = x.cross(y);
        return new Matrix4f(base).mul(new Matrix4f()
                .m00((float)x.x).m01((float)x.y).m02((float)x.z)
                .m10((float)y.x).m11((float)y.y).m12((float)y.z)
                .m20((float)z.x).m21((float)z.y).m22((float)z.z));
    }
}
