package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.VisualFxRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;

/** Drawn in the same centered item space as the held model, with no world state or emitters. */
final class AncientSpellbladeGeometry {
    // Blockbench: blade root -2.50, tip 31.50; inset facets keep their original UV and normalized position.
    static final float TIP_Y = (31.5f - 8) / 16;
    static final double ROOT_Y = (-2.5 - 8) / 16;
    static final float WIDTH_SCALE = .83f;
    static final double DEPTH_SCALE = .90;
    private static final double BLADE_STRETCH = 34 / 24.95;

    static double bladeY(double oldModelY) {
        return ROOT_Y + (oldModelY - 5.1) * BLADE_STRETCH / 16;
    }
    private static final double TAU = 2 * Math.PI;
    private static final int VIOLET = 0x8d42ff, LILAC = 0xcf82ff, PEARL = 0xffdcff;

    // Model units: surface stripes lie on the five raised facets, inset from their boundaries.
    private record Facet(double y0, double y1, double x0, double x1, double z) { }
    private static final Facet[] RIDGE = {
            new Facet(6.12, 10.16, 7.48, 8.06, 6.62),
            new Facet(10.65, 14.51, 7.76, 8.35, 6.76),
            new Facet(15.06, 18.39, 7.99, 8.48, 6.82),
            new Facet(18.96, 23.37, 8.09, 8.64, 6.88),
            new Facet(23.93, 25.84, 8.04, 8.49, 7.06)
    };

    private AncientSpellbladeGeometry() { }

    static void paintAura(ClientLevel level, LivingEntity holder, PoseStack pose,
                          MultiBufferSource buffers, boolean firstPerson, float charge) {
        float detail = ClientVisualBudget.detailScale(level, holder.position());
        if (detail <= 0) return;
        // All rates complete whole periods at the wrap. Frame interpolation only samples that clock.
        double cycle = (Math.floorMod(level.getGameTime(), 336L) + Minecraft.getInstance().getFrameTime()) / 336d;
        double seed = (holder.getId() & 31) / 32d;
        double phase = TAU * (seed - cycle * 4);
        double flow = cycle * 7 + seed;
        boolean custom = ClientVisualShaders.available(ForbiddenVisualShaders.EIKALANDU_EDGE);
        boolean softened = firstPerson && !custom;
        float opacity = (firstPerson ? .55f : .68f) + charge * (softened ? .10f : .22f);
        int segments = detail > .7f ? 34 : 21;
        Matrix4f matrix = pose.last().pose();

        var base = buffers.getBuffer(EnergyGeometry.energyType());
        // The outer stream stays close to the model. Facet seams are the main light at rest.
        PathRibbon.emit(base, matrix, segments, 1, 1.7,
                t -> ribbon(t, phase, flow, opacity, detail < .7f, softened));
        for (int sign : EDGE_SIGNS) {
            PathRibbon.emit(base, matrix, 22, 1, 1.65, t -> edgeLine(t, sign, flow, opacity, charge, false, softened));
        }
        if (detail > .7f) {
            litFacets(base, matrix, flow, (firstPerson ? .46f : .57f) + charge * (softened ? .12f : .24f));
            for (int i = 0; i < 3; i++) {
                double travel = cycle * 7 + i * .314 + seed;
                double t = travel - Math.floor(travel);
                float a = (float)(fadeEnds(t) * (.12 + charge * .45 + .25 * crest(flow - i * .37, 5)));
                if (a > .17f) {
                    Vec3 point = edgePoint(t, i % 2 == 0 ? 1 : -1, .015);
                    glint(base, matrix, point, .009 + a * .016, opacity * a);
                }
            }
            if (custom) {
                var accent = buffers.getBuffer(VisualFxRenderer.material(ForbiddenVisualMaterials.EIKALANDU_EDGE, EnergyGeometry.WHITE));
                for (int sign : EDGE_SIGNS) {
                    PathRibbon.emit(accent, matrix, 22, 1, 1.65,
                            t -> edgeLine(t, sign, flow, opacity, charge, true, false));
                }
            }
        }
    }

    private static final int[] EDGE_SIGNS = {-1, 1};
    // Measured from the existing Blockbench cutting-edge steps. Interpolation softens only the magic.
    private static final double[] RAIL_Y = {-.5, 3.2, 8, 12.5, 17, 21, 24.5, 27, 29, 31.2};
    private static final double[] RAIL_X = {2.95, 2.48, 2.24, 2.03, 2.53, 2.78, 2.24, 1.57, .93, .43};

    private static Vec3 edgePoint(double t, int sign, double offset) {
        double y = RAIL_Y[0] + (RAIL_Y[RAIL_Y.length - 1] - RAIL_Y[0]) * t;
        int segment = 0;
        while (segment < RAIL_Y.length - 2 && RAIL_Y[segment + 1] < y) segment++;
        double f = (y - RAIL_Y[segment]) / (RAIL_Y[segment + 1] - RAIL_Y[segment]);
        double x = (RAIL_X[segment] + (RAIL_X[segment + 1] - RAIL_X[segment]) * f) / 16;
        return new Vec3(sign * (x + offset), local(y), 0);
    }

    private static PathRibbon.Section edgeLine(double t, int sign, double flow, float opacity, float charge, boolean accent, boolean softened) {
        double crest = crest(t * 2.8 - flow + sign * .025, 5);
        float strength = (float)(fadeEnds(t) * opacity * (.29 + .57 * crest + charge * .40));
        Vec3 point = edgePoint(t, sign, .011 + charge * .006);
        double flare = .014 + .012 * crest + charge * .011;
        return new PathRibbon.Section(
                new PathRibbon.Edge(point, crest > .48 && !softened ? PEARL : LILAC, strength * (accent ? .78f : 1)),
                new PathRibbon.Edge(point.add(sign * flare, 0, 0), VIOLET, accent ? strength * .27f : 0));
    }

    private static PathRibbon.Section ribbon(double t, double phase, double flow, float opacity,
                                             boolean reduced, boolean softened) {
        double bright = crest(t * 3.4 - flow, 3);
        float strength = (float) (opacity * fadeEnds(t) * (.61 + .39 * bright));
        double angle = angle(t, phase);
        Vec3 center = coil(t, phase, 0);
        // Tilt the tape slightly out of its plane so it stays legible from a shallow grazing angle.
        Vec3 axis = new Vec3(Math.cos(angle) * .38, 1, Math.sin(angle) * .38);
        double width = (reduced ? .022 : .015) + .006 * bright;
        return new PathRibbon.Section(
                new PathRibbon.Edge(center.subtract(axis.scale(width)), VIOLET, strength * .32f),
                new PathRibbon.Edge(center.add(axis.scale(width * .64)), bright > .67 && !softened ? PEARL : LILAC, strength));
    }

    private static Vec3 coil(double t, double phase, double lift) {
        double angle = angle(t, phase);
        double taper = 1 - .66 * t * t * t;
        // The elliptical cross-section is narrow edge-on, with real occlusion by the baked blade.
        double xRadius = (.246 + .030 * Math.sin(TAU * t + .52)) * taper * WIDTH_SCALE + lift;
        double zRadius = (.106 + .015 * Math.sin(TAU * t + .89)) * taper * DEPTH_SCALE + lift;
        return new Vec3(Math.cos(angle) * xRadius, ROOT_Y + .065 + (TIP_Y - ROOT_Y - .092) * t,
                Math.sin(angle) * zRadius);
    }

    private static double angle(double t, double phase) { return phase + TAU * (1.65 * t + .048 * Math.sin(TAU * t)); }

    private static double fadeEnds(double t) { return Math.min(1, Math.min(t * 11, (1 - t) * 13)); }

    private static double crest(double phase, int power) {
        return Math.pow(.5 + .5 * Math.cos(TAU * phase), power);
    }

    private static void litFacets(VertexConsumer out, Matrix4f matrix, double flow, float opacity) {
        // The two broad faces get mirrored seams. The baked model hides the far face.
        for (int face : new int[] {-1, 1}) {
            for (Facet facet : RIDGE) {
                PathRibbon.emit(out, matrix, 6, 1, 0, t -> {
                    double y = facet.y0() + (facet.y1() - facet.y0()) * t;
                    double x = (8 - facet.x0() - (facet.x1() - facet.x0()) * t) * WIDTH_SCALE * face / 16;
                    double z = ((8 - facet.z()) * DEPTH_SCALE / 16 + .0015) * face;
                    double flare = crest((y - 6) / 11 - flow * 2, 6);
                    double width = .004 + .004 * flare;
                    float a = (float) (opacity * Math.sin(Math.PI * t) * (.38 + .62 * flare));
                    return new PathRibbon.Section(new PathRibbon.Edge(new Vec3(x - width, bladeY(y), z), LILAC, a * .32f),
                            new PathRibbon.Edge(new Vec3(x + width, bladeY(y), z), PEARL, a));
                });
            }
            // Only the raised center of the guard jewel glows. Its facets and metal surround stay visible.
            float a = (float) (opacity * (.46 + .37 * crest(flow, 4)));
            diamond(out, matrix, new Vec3(0, local(-3.7308), face * (local(10.2616) + .0015)), .026, .022, false, a);
        }
    }

    private static double local(double pixels) { return (pixels - 8) / 16; }

    private static void glint(VertexConsumer out, Matrix4f matrix, Vec3 center, double size, float alpha) {
        diamond(out, matrix, center, size, size * 1.4, false, alpha);
        diamond(out, matrix, center, size * .8, size * 1.4, true, alpha * .8f);
    }

    private static void diamond(VertexConsumer out, Matrix4f matrix, Vec3 center, double halfWidth,
                                double halfHeight, boolean yz, float alpha) {
        Vec3 sideways = yz ? new Vec3(0, 0, halfWidth) : new Vec3(halfWidth, 0, 0);
        point(out, matrix, center.subtract(sideways), LILAC, alpha * .42f);
        point(out, matrix, center.add(0, halfHeight, 0), PEARL, alpha);
        point(out, matrix, center.add(sideways), LILAC, alpha * .42f);
        point(out, matrix, center.add(0, -halfHeight, 0), VIOLET, alpha * .62f);
    }

    private static void point(VertexConsumer out, Matrix4f matrix, Vec3 p, int rgb, float alpha) {
        EnergyGeometry.vertex(out, matrix, (float) p.x, (float) p.y, (float) p.z, .5f, .5f,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }
}
