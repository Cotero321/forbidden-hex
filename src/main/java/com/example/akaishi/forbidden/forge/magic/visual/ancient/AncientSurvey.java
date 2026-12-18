package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientCastFx;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.smooth;
import static com.example.akaishi.forbidden.visual.api.math.VisualMath.mixRgb;

/** A private survey seal. All points are camera-relative, in blocks, including the depth-tested facets. */
public final class AncientSurvey {
    private final Vec3 center, x, y, z;
    private final int shade, body, rim, gleam;
    private final boolean chest, rich;
    private final float open, alpha, glint;

    public AncientSurvey(AncientCastFx fx, Vec3 relative, Matrix4f view, float age, float remaining, float detail) {
        // The server sends .52 for a chest and .42 for ore. Both occupy one block.
        chest = fx.size() >= .5f;
        double distance = relative.length();
        Vec3 normal = relative.scale(-1 / distance);
        Vec3 up = normal.cross(new Vec3(view.m00(), view.m10(), view.m20())).normalize();
        Vec3 right = up.cross(normal);
        // Support of the unit cube along the sight line. The block must not hide its own mark.
        double offset = .5 * (Math.abs(normal.x) + Math.abs(normal.y) + Math.abs(normal.z)) + .045;
        double scale = Math.max(0, (distance - offset) / distance);
        center = relative.add(normal.scale(offset));
        x = right.scale(scale);
        y = up.scale(scale);
        z = normal.scale(scale);
        rich = detail > .5f && distance < 19;
        open = smooth((age + .3f) / 4.5f);
        float wake = smooth((age - .6f) / 3f) * (1 - smooth((age - 3.6f) / 5f));
        float beat = (float) Math.cos(age * .163 + fx.instance() * 2.4);
        glint = Math.max(wake, .26f * (beat + 1));
        alpha = (.52f + .48f * open) * smooth(remaining / 3) * smooth((float) (distance - .85));
        shade = chest ? 0x7D351B : 0x10465F;
        body = mixRgb(shade, fx.rgb(), .68f);
        rim = mixRgb(fx.rgb(), 0xFFFFED, .13f + .37f * glint);
        gleam = chest ? 0xFFF5CA : 0xD5FFF8;
    }

    public void draw(VertexConsumer out, Matrix4f view, boolean hidden) {
        draw(EnergyGeometry.host(out), view, hidden);
    }

    public void draw(EnergyGeometry.Sink out, Matrix4f view, boolean hidden) {
        if (alpha < .01f || x.lengthSqr() < 1e-8) return;
        var mesh = new AncientFacets(out, view, Vec3.ZERO);
        float a = alpha * (hidden ? .76f : .96f);
        // Same footprint in both passes, so a moving occluder cannot split the mark into two.
        double dy = (chest ? .24 : -.24) * open;
        Vec3 at = center.add(y.scale(dy));
        double size = (.56 + .44 * open) * (rich ? 1 : 1.16);
        if (chest) clasp(mesh, at, size, a);
        else ore(mesh, at, size, a);
        if (rich) {
            // Two opposed, folded corner seats expand out of the seal, leaving the stone readable.
            double reach = .13 + .31 * open;
            for (int side = -1; side <= 1; side += 2) {
                Vec3 dx = x.scale(side), dyIn = y.scale(chest ? -1 : 1);
                Vec3 corner = center.add(dx.scale(reach)).add(dyIn.scale(reach * .91));
                Vec3 joint = corner.subtract(dx.add(dyIn).scale(.037));
                Vec3 lip = z.scale(.027);
                mesh.fold(corner.subtract(dx.scale(.21)), Vec3.ZERO, Vec3.ZERO, joint,
                        dyIn.subtract(dx).scale(.036), lip, shade, body, gleam, .25f * a, a);
                mesh.fold(joint, dyIn.subtract(dx).scale(.036), lip,
                        corner.subtract(dyIn.scale(.16)), Vec3.ZERO, Vec3.ZERO, shade, body, gleam, a, .27f * a);
            }
        }
    }

    private void ore(AncientFacets mesh, Vec3 at, double size, float a) {
        Vec3 root = at.add(y.scale(-.14 * size));
        for (int side = -1; side <= 1; side += 2) {
            double tilt = side * (.10 + .126 * open);
            Vec3 tip = at.add(x.scale(tilt * size)).add(y.scale((side > 0 ? .125 : .047) * size));
            Vec3 width = y.scale(-side * .046 * size).add(x.scale(.058 * size));
            mesh.gem(root, tip, width, z.scale(.056 * size), .65, shade, body, a);
        }
        Vec3 tip = at.add(y.scale((.15 + .082 * open) * size)).add(x.scale(-.031 * size));
        mesh.gem(root, tip, x.scale(.088 * size), z.scale(.078 * size), .74, shade, rim, a);
        if (!rich) return;
        // A slash of reflected light climbs the broad crystal rather than circling the whole vein.
        Vec3 p = root.lerp(tip, .39 + .34 * glint).add(z.scale(.052 * size));
        mesh.fold(p.subtract(x.scale(.056 * size)), Vec3.ZERO, Vec3.ZERO,
                p.add(x.scale(.058 * size)).add(y.scale(.042 * size)), y.scale(.014 * size), z.scale(.012 * size),
                body, rim, gleam, .24f * a, a);
    }

    private void clasp(AncientFacets mesh, Vec3 at, double size, float a) {
        Vec3 across = x.scale(size), up = y.scale(size), out = z.scale(size);
        // Open gold shoulders frame a raised lock. The dark keyway stays legible without bloom.
        for (int side = -1; side <= 1; side += 2) {
            Vec3 dx = across.scale(side);
            Vec3 cap = at.add(up.scale(.204));
            Vec3 hinge = at.add(dx.scale(.108)).add(up.scale(.117));
            Vec3 heel = at.add(dx.scale(.103)).add(up.scale(.006));
            Vec3 joint = dx.add(up).scale(.023);
            mesh.fold(heel, dx.scale(.032), out.scale(.024), hinge, joint, out.scale(.028),
                    shade, body, rim, a, a);
            mesh.fold(hinge, joint, out.scale(.028), cap, up.scale(.026), out.scale(.031),
                    shade, body, gleam, a, a);
            Vec3 wing = at.add(dx.scale(.18 + .145 * open)).add(up.scale(.12 * open));
            mesh.fold(at.add(dx.scale(.093)).subtract(up.scale(.063)), up.scale(.077), out.scale(.044),
                    wing, Vec3.ZERO, Vec3.ZERO, shade, body, rim, a, .66f * a);
            if (rich) mesh.gem(at.add(dx.scale(.115)).subtract(up.scale(.108)),
                    wing.subtract(up.scale(.125)), up.scale(.03), out.scale(.026), .45, shade, rim, a);
        }
        Vec3 top = at.add(up.scale(.076));
        Vec3 point = at.subtract(up.scale(.208));
        mesh.gem(point, top, across.scale(.164), out.scale(.067), .69, shade, rim, a);
        Vec3 slot = at.add(out.scale(.069)).subtract(up.scale(.024));
        int ink = 0x502331;
        mesh.fold(slot.subtract(up.scale(.095)), across.scale(.028), Vec3.ZERO, slot,
                across.scale(.012), Vec3.ZERO, ink, ink, ink, a, a);
        mesh.face(slot.subtract(up.scale(.032)), slot.add(across.scale(.04)), slot.add(up.scale(.048)),
                slot.subtract(across.scale(.04)), ink, ink, ink, ink, a, a);
    }
}
