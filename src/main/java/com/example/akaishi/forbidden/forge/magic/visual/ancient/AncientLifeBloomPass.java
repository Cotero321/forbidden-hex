package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientInlay.*;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/** Native-pass facets and atlas pieces shared by healing effects. */
final class AncientLifeBloomPass {
    private AncientLifeBloomPass() { }

    static void mendFacets(AncientInlay v, float age, float height, float width, float alpha) {
        float heal = smooth((age - 1) / 8), glow = pulse(age, 2, 7, 11) * alpha;
        for (int i = 0; i < 5; i++) {
            Vec3 x = radial(i * TURN / 5 + heal * 1.8), y = x.cross(UP);
            double r = width * .56 + .68 * (1 - heal);
            Vec3 base = x.scale(r).add(0, .09 + height * .44 * heal, 0);
            Vec3 tip = x.scale(r * .69).add(y.scale(.56 * (1 - heal)))
                    .add(0, .79 + height * .37 * heal, 0);
            v.leaf(base, x.scale(r + .27).add(0, .54 + height * .53 * heal, 0), tip,
                    y.scale(.12 + .067 * heal), x.scale(.081), 0x155B54, 0x98ED79, 0xDCFFA2, glow);
        }
    }

    static void mendFoil(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 feet,
                         float age, float height, float width, float alpha) {
        float beat = pulse(age - 5, 3, 4, 7) * alpha;
        Vec3 heart = feet.add(0, height * .57, 0);
        for (int i = 0; i < 4; i++) {
            Vec3 x = radial(i * Math.PI / 2 + .83);
            AncientPrism.SPRIG.plane(out, view, camera, heart.add(x.scale(width * .55 + .06)),
                    x.cross(UP).scale(.25), UP.scale(.21), beat, 0xFFFFDE);
        }
    }

    static void antidoteFacets(AncientInlay v, float age, float height, float width, float alpha) {
        float open = smooth(age / 5), release = smooth((age - 4) / 8);
        float env = alpha * pulse(age, 2, 7, 14);
        int n = v.detail > .5f ? 7 : 4;
        for (int i = 0; i < n; i++) {
            double angle = i * TURN / n + .63 * release;
            Vec3 x = radial(angle), y = x.cross(UP);
            Vec3 base = x.scale(width * .48 + .05).add(0, .055 + .37 * release, 0);
            Vec3 bend = base.add(x.scale(.46 * open)).add(y.scale(.16)).add(0, .39 * open, 0);
            Vec3 top = base.add(x.scale(.22 + .36 * open)).add(y.scale(.28 * release))
                    .add(0, (.47 + .12 * (i % 3)) * open + height * .62 * release, 0);
            v.leaf(base, bend, top, y.scale(.177 * open), x.scale(.012 * open).add(0, -.015 * open, 0),
                    0x155B54, 0x67D8A1, 0xDCFFA2, env);
        }
    }

    static void antidoteFoil(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 feet,
                             float age, float height, float width, float alpha, boolean expelled,
                             double seedAngle, float detail) {
        if (!expelled) return;
        int count = detail > .5f ? 4 : 2;
        float s = smooth(age / 6);
        float opacity = alpha * pulse(age, 1, 5, 10);
        for (int i = 0; i < count; i++) {
            Vec3 x = radial(seedAngle + i * TURN / count);
            Vec3 p = feet.add(x.scale(width * .5 + .9 * s)).add(0, height * .57 - .25 * s * s, 0);
            AncientPrism.FAULT.plane(out, view, camera, p, x.cross(UP).scale(.205), UP.scale(.175),
                    opacity, 0xACEA67);
        }
    }
}
