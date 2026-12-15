package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRoyalSign;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRoyalDuel;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.geometry.VisualPulseRenderer;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;

/** Decorative layers only: all cues read the encounter's existing synchronized state. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
public final class AgaitolosRoyalVfx {
    static final int SILVER = 0xe8dff5;
    static final int VIOLET = 0x9961e5;
    static final int PLUM = 0x613d9d;
    static final int RETURN = 0xa1f1dc;
    static final int AMETHYST = 0xc09af2;
    private static final VisualPulseRenderer.Profile CROWN_SHOCK = new VisualPulseRenderer.Profile(2.68f, .32f, 15, PLUM, AMETHYST);
    private static final VisualPulseRenderer.Profile THRUST_SHOCK = new VisualPulseRenderer.Profile(.70f, .15f, 8, VIOLET, SILVER);
    private record BurstClock(String action, long start, int highAge) { }
    private static final Map<AgaitolosEntity, BurstClock> BURSTS = new WeakHashMap<>();
    private static ClientLevel world;
    private static long lastTick = Long.MIN_VALUE;

    private AgaitolosRoyalVfx() { }

    static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    static float blue(int rgb) { return (rgb & 255) / 255f; }

    static void ring(PoseStack pose, SurfaceLayers.Layers buffers, double y, float radius, float width,
                     int steps, float angle, float sweep, int rgb, float opacity) {
        if (!(radius > width && width > 0 && opacity > 0)) return;
        pose.pushPose();
        pose.translate(0, y, 0);
        pose.mulPose(Axis.XP.rotationDegrees(90));
        band(buffers.energy(), pose, radius, width, steps, angle, sweep, rgb, opacity);
        pose.popPose();
    }

    static void band(VertexConsumer ink, PoseStack pose, float radius, float width, int fullCircleSegments,
                     float start, float span, int rgb, float alpha) {
        // ringBand expects an angular span, then both alpha values, then RGB.
        EnergyGeometry.ringBand(ink, pose.last().pose(), radius - width, radius, fullCircleSegments,
                start, span, alpha, alpha * .74f, red(rgb), green(rgb), blue(rgb));
    }

    /**
     * A dim keyline on each side keeps the warning legible against sunlit ground. Keep the
     * original colored strip centered on the projected boundary. All three strips are adjacent
     * in the same material, so translucent sorting cannot put a dark underlay over the mark.
     */
    static void boundary(PoseStack pose, VertexConsumer ink, Vec3 from, Vec3 to, Vec3 origin,
                         float width, int tint, float alpha) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < .001 || alpha <= 0) return;
        Vec3 dir = delta.scale(1 / length);
        // A short projected segment can still climb a snow layer or slab.
        double horizontalSqr = dir.horizontalDistanceSqr();
        if (horizontalSqr < 1.0e-8) return;
        // Only the tangent follows the slope. All three strips share a unit lateral axis.
        double inverse = 1 / Math.sqrt(horizontalSqr);
        float sx = (float) (-dir.z * inverse), sz = (float) (dir.x * inverse);
        Vec3 center = from.lerp(to, .5).subtract(origin);
        float x = (float) dir.x, y = (float) dir.y, z = (float) dir.z;
        float halfLength = (float) length * .5f;
        float edge = .006f;
        float offset = width + edge;
        pose.pushPose();
        pose.translate(center.x, center.y, center.z);
        var matrix = pose.last().pose();
        EnergyGeometry.texturedRibbon(ink, matrix, x, y, z, sx, 0, sz,
                halfLength, width, alpha, red(tint), green(tint), blue(tint));
        matrix.translate(sx * offset, 0, sz * offset);
        for (int i = 0; i < 2; i++) {
            if (i == 1) matrix.translate(-2 * sx * offset, 0, -2 * sz * offset);
            EnergyGeometry.texturedRibbon(ink, matrix, x, y, z, sx, 0, sz,
                    halfLength, edge, alpha * .82f, .15f, .08f, .25f);
        }
        pose.popPose();
    }

    static void ribbon(PoseStack pose, SurfaceLayers.Layers buffers, Vec3 from, Vec3 to,
                       float width, int rgb, float opacity, boolean fracture) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < .001 || opacity <= 0) return;
        Vec3 dir = delta.scale(1 / length);
        Vec3 side = new Vec3(-dir.z, 0, dir.x).normalize();
        if (side.lengthSqr() < .1) return;
        var ink = fracture ? buffers.optional(ForbiddenVisualMaterials.ROYAL_FRACTURE, EnergyGeometry.WHITE)
                : buffers.energy();
        if (ink == null) return;
        Vec3 center = from.lerp(to, .5);
        pose.pushPose();
        pose.translate(center.x, center.y, center.z);
        EnergyGeometry.texturedRibbon(ink, pose.last().pose(),
                (float) dir.x, (float) dir.y, (float) dir.z, (float) side.x, 0, (float) side.z,
                (float) length / 2, width, opacity, red(rgb), green(rgb), blue(rgb));
        pose.popPose();
    }

    static VertexConsumer regalia(SurfaceLayers.Layers buffers, float detail) {
        return detail > .55f ? buffers.getBuffer(ForbiddenVisualMaterials.ROYAL_REGALIA, EnergyGeometry.WHITE)
                : buffers.energy();
    }

    static void gesture(PoseStack pose, SurfaceLayers.Layers buffers, String action, double age, float detail) {
        float tick = (float) age;
        switch (action) {
            case "q_phase2", "q_phase3" -> phaseCrown(pose, buffers, action.equals("q_phase3"), tick, detail);
            case "q_orb" -> {
                float charge = progress(tick, 0, 18);
                float light = progress(tick, 0, 5) * (1 - progress(tick, 18, 25));
                coronet(pose, buffers, tick * 13, 1.38f - .67f * charge, 1.23f, .38f, light, detail, VIOLET);
            }
            case "q_chain" -> {
                float light = progress(tick, 1, 6) * (1 - progress(tick, 20, 26));
                coronet(pose, buffers, -tick * 5, .70f + .59f * progress(tick, 4, 19), .55f, .80f,
                        light, detail, AMETHYST);
            }
            case "q_shift" -> {
                float departure = progress(tick, 1, 5) * (1 - progress(tick, 10, 15));
                float arrival = progress(tick, 15, 17) * (1 - progress(tick, 18, 25));
                if (departure > 0) coronet(pose, buffers, -tick * 14, 1.52f - .72f * progress(tick, 4, 15),
                        .93f, 1.19f, departure, detail, VIOLET);
                if (arrival > 0) coronet(pose, buffers, tick * 14, .76f + .82f * progress(tick, 16, 24),
                        .76f, 1.10f, arrival, detail, AMETHYST);
            }
            case "q_lift", "q_land" -> {
                boolean lift = action.equals("q_lift");
                float travel = progress(tick, lift ? 0 : 6, 12);
                float light = progress(tick, lift ? 0 : 6, lift ? 2 : 8) * (1 - travel);
                coronet(pose, buffers, tick * (lift ? 8 : -8), lift ? 1.16f - .52f * travel : .52f + 1.47f * travel,
                        lift ? .27f + 1.43f * travel : .18f, lift ? .70f : .36f, light, detail, AMETHYST);
            }
            case "q_stagger" -> {
                float fall = progress(tick, 0, 21);
                float light = progress(tick, 0, 2) * (1 - progress(tick, 13, 24));
                if (light > .01f) {
                    VertexConsumer ink = regalia(buffers, detail);
                    for (int i = 0; i < 6; i++) {
                        Vec3 at = polar(.57 + .85 * fall, 1.82 - 1.39 * fall + .12 * (i % 2), 30 + i * 60 - 36 * fall);
                        shard(pose, ink, at, i * 60 + tick * 11, .13f, .34f, i % 2 == 0 ? SILVER : VIOLET, light);
                    }
                }
            }
            case "q_hover_idle", "q_hover_move" -> {
                float turn = (float) (age % 120) * 3;
                coronet(pose, buffers, turn, .66f, .43f, .24f, .31f, detail, VIOLET);
            }
            case "q_notice" -> {
                float flare = progress(tick, 0, 3) * (1 - progress(tick, 5, 13));
                coronet(pose, buffers, tick * 6, 1.20f, 1.46f, .65f, flare, detail, SILVER);
            }
            default -> { }
        }
    }

    /** The cut carries energy outward along the same locked facing as its pre-strike mark. */
    static void release(AgaitolosEntity boss, Vec3 origin, PoseStack pose, SurfaceLayers.Layers buffers,
                        String action, double age, Vec3 facing, float detail) {
        int strike = AgaitolosRoyalDuel.strikeTick(action);
        if (strike < 0 || facing.horizontalDistanceSqr() < .5) return;
        float tick = (float) (age - strike);
        float growth = progress(tick, -1.8f, 2.7f);
        float alpha = progress(tick, -1.8f, -.25f) * (1 - progress(tick, 2.5f, 7f)) * .76f;
        if (alpha < .012f) return;
        Vec3 forward = new Vec3(facing.x, 0, facing.z).normalize();
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        var ink = detail > .55f ? buffers.getBuffer(ForbiddenVisualMaterials.ROYAL_BLADE, EnergyGeometry.WHITE)
                : buffers.energy();
        if (action.equals("q_thrust")) {
            Vec3 anchor = new Vec3(0, 1.15, 0);
            Vec3 start = anchor.add(forward.scale(.58)).add(side.scale(.30));
            Vec3 tip = start.add(forward.scale(1.65 + .88 * growth)).add(0, -.18, 0);
            double tipLimit = unobstructedFraction(boss, origin, anchor, tip);
            tip = anchor.lerp(tip, tipLimit);
            start = anchor.lerp(start, unobstructedFraction(boss, origin, anchor, start));
            Vec3 shoulder = start.lerp(tip, .67);
            boolean clear = tipLimit == 1;
            for (Vec3 wing : new Vec3[]{side.scale(.33), new Vec3(0, .38, 0)}) {
                Vec3 left = shoulder.add(wing), right = shoulder.subtract(wing);
                double leftLimit = unobstructedFraction(boss, origin, anchor, left);
                double rightLimit = unobstructedFraction(boss, origin, anchor, right);
                clear &= leftLimit == 1 && rightLimit == 1;
                var matrix = pose.last().pose();
                vertex(ink, matrix, start, .5f, 0, PLUM, 0);
                vertex(ink, matrix, anchor.lerp(left, leftLimit), 0, .60f, VIOLET, alpha * .72f);
                vertex(ink, matrix, tip, .5f, 1, SILVER, alpha);
                vertex(ink, matrix, anchor.lerp(right, rightLimit), 1, .60f, AMETHYST, alpha * .72f);
            }
            // Edge-on to the strike, the wave still reads from a front camera.
            if (clear) pulse(pose, buffers, start.lerp(tip, .72), forward, THRUST_SHOCK, tick + .85f, detail);
            return;
        }
        boolean chop = action.equals("q_chop"), hook = action.equals("q_hook");
        int steps = detail > .55f ? 24 : 14;
        double radius = (chop ? 1.25 : hook ? 1.58 : 1.82) + growth * (chop ? .24 : .42);
        Vec3 anchor = new Vec3(0, chop ? 1.60 : hook ? 1.48 : 1.03, 0);
        Vec3 center = anchor.add(forward.scale(chop ? .51 : hook ? .16 : .03));
        double start = chop ? 89 - 48 * growth : hook ? 118 - 92 * growth : -110 + 82 * growth;
        double sweep = chop ? -139 : hook ? -148 : 148;
        var matrix = pose.last().pose();
        var a = clipSection(boss, origin, anchor, slashSection(center, forward, side, radius, start, 0, chop, hook, alpha));
        for (int i = 0; i < steps; i++) {
            float u0 = (float) i / steps, u1 = (float) (i + 1) / steps;
            var b = clipSection(boss, origin, anchor,
                    slashSection(center, forward, side, radius, start + sweep * u1, u1, chop, hook, alpha));
            vertex(ink, matrix, a.outer(), u0, 1, SILVER, a.alpha());
            vertex(ink, matrix, b.outer(), u1, 1, SILVER, b.alpha());
            vertex(ink, matrix, b.ridge(), u1, .83f, AMETHYST, b.alpha() * .90f);
            vertex(ink, matrix, a.ridge(), u0, .83f, AMETHYST, a.alpha() * .90f);
            vertex(ink, matrix, a.ridge(), u0, .83f, AMETHYST, a.alpha() * .90f);
            vertex(ink, matrix, b.ridge(), u1, .83f, AMETHYST, b.alpha() * .90f);
            vertex(ink, matrix, b.inner(), u1, 0, PLUM, 0);
            vertex(ink, matrix, a.inner(), u0, 0, PLUM, 0);
            a = b;
        }
    }

    private static SlashSection clipSection(AgaitolosEntity boss, Vec3 origin, Vec3 anchor, SlashSection section) {
        double limit = Math.min(unobstructedFraction(boss, origin, anchor, section.outer()),
                unobstructedFraction(boss, origin, anchor, section.inner()));
        if (limit == 1) return section;
        Vec3 outer = anchor.lerp(section.outer(), limit);
        Vec3 inner = anchor.lerp(section.inner(), limit);
        return new SlashSection(outer, outer.lerp(inner, .17), inner, section.alpha() * (float) limit);
    }

    /** Ray endpoints are boss-relative. Leave a gap against collision faces to avoid depth fighting. */
    private static double unobstructedFraction(AgaitolosEntity boss, Vec3 origin, Vec3 anchor, Vec3 point) {
        double length = anchor.distanceTo(point);
        if (length < .001) return 1;
        Vec3 from = origin.add(anchor);
        var hit = boss.level().clip(new ClipContext(from, origin.add(point), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, boss));
        return hit.getType() == HitResult.Type.MISS ? 1 : Math.max(0, (from.distanceTo(hit.getLocation()) - .045) / length);
    }

    private record SlashSection(Vec3 outer, Vec3 ridge, Vec3 inner, float alpha) { }

    private static SlashSection slashSection(Vec3 center, Vec3 forward, Vec3 side, double radius,
                                             double degrees, float u, boolean chop, boolean hook, float alpha) {
        double angle = Math.toRadians(degrees);
        double sin = Math.sin(angle), cos = Math.cos(angle);
        double belly = Math.sin(Math.PI * u);
        Vec3 outward = chop ? forward.scale(cos).add(side.scale(.38 * sin)).add(0, sin * .94, 0)
                : forward.scale(cos).add(side.scale(sin)).add(0, sin * (hook ? .48 : .32), 0);
        double width = belly * (chop ? .82 : hook ? .58 : .68);
        Vec3 outer = center.add(outward.scale(radius - (hook ? .56 * u : 0)));
        Vec3 inner = outer.subtract(outward.scale(width)).add(0, chop ? 0 : -.38 * belly, 0);
        return new SlashSection(outer, outer.lerp(inner, .17), inner, alpha * (float) Math.sqrt(belly));
    }

    private static void pulse(PoseStack pose, SurfaceLayers.Layers buffers, Vec3 at, Vec3 direction,
                              VisualPulseRenderer.Profile profile, float age, float detail) {
        if (age <= 0 || age >= profile.durationTicks()) return;
        var ink = buffers.getBuffer(VisualMaterials.PULSE_FRONT, EnergyGeometry.WHITE);
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        VisualPulseRenderer.paint(ink, pose.last().pose(), direction, profile, age, detail);
        pose.popPose();
    }

    // A ring of detached, raised facets, with open space around the boss and no ground hazard outline.
    static void coronet(PoseStack pose, SurfaceLayers.Layers buffers, float angle, float radius, float y,
                        float rise, float alpha, float detail, int color) {
        if (alpha <= .01f) return;
        VertexConsumer ink = regalia(buffers, detail);
        for (int i = 0; i < 4; i++) {
            float start = angle + i * 90;
            raisedArc(pose, ink, radius, y, rise, start, 57, detail > .55f ? 8 : 5, color, alpha);
            if (detail > .55f) {
                Vec3 point = polar(radius - .07, y + rise * .73, start + 28.5);
                shard(pose, ink, point, start, .10f, .23f, i % 2 == 0 ? SILVER : color, alpha);
            }
        }
    }

    private static void raisedArc(PoseStack pose, VertexConsumer ink, float radius, float y, float rise,
                                  float angle, float sweep, int segments, int color, float alpha) {
        var matrix = pose.last().pose();
        for (int i = 0; i < segments; i++) {
            float u0 = (float) i / segments, u1 = (float) (i + 1) / segments;
            double w0 = 1 - Math.abs(2 * u0 - 1), w1 = 1 - Math.abs(2 * u1 - 1);
            float a0 = angle + sweep * u0, a1 = angle + sweep * u1;
            Vec3 bottom0 = polar(radius, y - .08 * w0, a0), bottom1 = polar(radius, y - .08 * w1, a1);
            Vec3 lip0 = polar(radius - .21 * w0, y + rise * w0, a0);
            Vec3 lip1 = polar(radius - .21 * w1, y + rise * w1, a1);
            Vec3 rib0 = bottom0.lerp(lip0, .78), rib1 = bottom1.lerp(lip1, .78);
            float light0 = alpha * (float) Math.sqrt(w0), light1 = alpha * (float) Math.sqrt(w1);
            vertex(ink, matrix, bottom0, u0, 0, PLUM, 0);
            vertex(ink, matrix, bottom1, u1, 0, PLUM, 0);
            vertex(ink, matrix, rib1, u1, .78f, color, light1 * .66f);
            vertex(ink, matrix, rib0, u0, .78f, color, light0 * .66f);
            vertex(ink, matrix, rib0, u0, .78f, color, light0 * .66f);
            vertex(ink, matrix, rib1, u1, .78f, color, light1 * .66f);
            vertex(ink, matrix, lip1, u1, 1, SILVER, light1 * .88f);
            vertex(ink, matrix, lip0, u0, 1, SILVER, light0 * .88f);
        }
    }

    private static void vertex(VertexConsumer ink, org.joml.Matrix4f matrix, Vec3 at, float u, float v, int rgb, float alpha) {
        EnergyGeometry.vertex(ink, matrix, (float) at.x, (float) at.y, (float) at.z, u, v,
                red(rgb), green(rgb), blue(rgb), alpha);
    }

    static void shard(PoseStack pose, VertexConsumer ink, Vec3 at, float angle, float width,
                      float height, int color, float alpha) {
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(angle));
        pose.mulPose(Axis.ZP.rotationDegrees(24));
        EnergyGeometry.crystal(ink, pose, width, height, alpha, red(color), green(color), blue(color));
        pose.popPose();
    }

    private static float progress(float tick, float from, float to) {
        float t = Math.max(0, Math.min(1, (tick - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    private static void phaseCrown(PoseStack pose, SurfaceLayers.Layers buffers, boolean shatter, float age, float detail) {
        if (age <= 1 || age >= (shatter ? 32 : 30)) return;
        float energy = progress(age, 1, 8) * (1 - progress(age, 22, shatter ? 32 : 30));
        float breakOut = shatter ? progress(age, 14, 27) : 0;
        if (shatter) pulse(pose, buffers, new Vec3(0, 1.08, 0), new Vec3(.24, .94, .26), CROWN_SHOCK, age - 15, detail);
        float rise = progress(age, 3, 19);
        coronet(pose, buffers, age * 5, 1.80f + 1.26f * breakOut - .41f * rise,
                .53f + .56f * rise, 1.08f - .31f * breakOut, energy, detail, shatter ? AMETHYST : VIOLET);
        if (detail > .55f) coronet(pose, buffers, 45 - age * 4, 1.10f + .97f * breakOut,
                1.22f + .57f * rise, .58f, energy * .72f, detail, shatter ? VIOLET : AMETHYST);
        for (int i = 0; i < 4; i++) {
            var q = AgaitolosRoyalChoreography.quarter(shatter, age, i);
            int metal = shatter ? SILVER : VIOLET;
            ring(pose, buffers, q.height(), q.radius(), .053f, 40, q.angle(), q.sweep(), metal, .74f * q.alpha());
            // Raised points share the rim endpoints. The four pieces never become a closed area mark.
            double tip = q.angle() + q.sweep() * .5;
            Vec3 apex = polar(q.radius() - .11, q.height() + q.rise() + .06, tip);
            for (int side = 0; side < 2; side++) {
                Vec3 foot = polar(q.radius() - .027, q.height(), q.angle() + q.sweep() * (.25 + side * .5));
                ribbon(pose, buffers, foot, apex, .017f, metal, .60f * q.alpha() * (shatter ? 1 - q.spread() : 1), false);
            }
            if (detail > .5f) ring(pose, buffers, q.height() - .045, q.radius() - .022f, .021f,
                    32, q.angle() + q.sweep() * .18f, q.sweep() * .64f, PLUM, .64f * q.alpha());
        }
        if (shatter && age > 15 && detail >= 1f) {
            for (int i = 0; i < 4; i++) {
                var q = AgaitolosRoyalChoreography.quarter(true, age, i);
                double angle = q.angle() + q.sweep() * .66;
                ribbon(pose, buffers, polar(.74, q.height() - .045, angle - 7),
                        polar(q.radius() + .10, q.height() + .025, angle), .075f, VIOLET,
                        .48f * q.alpha() * q.spread(), true);
            }
        }
    }

    private static Vec3 polar(double radius, double y, double degrees) {
        double a = Math.toRadians(degrees);
        return new Vec3(Math.cos(a) * radius, y, Math.sin(a) * radius);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level != world) {
            world = level;
            BURSTS.clear();
            lastTick = Long.MIN_VALUE;
        }
        if (level == null || client.player == null || client.isPaused() || lastTick == level.getGameTime()) return;
        lastTick = level.getGameTime();
        for (var entity : level.entitiesForRendering()) {
            if (!entity.isAlive()) continue;
            if (entity instanceof AgaitolosEntity boss) {
                String action = boss.getVisualAction();
                int strike = AgaitolosRoyalDuel.strikeTick(action);
                if (strike < 0 && !switch (action) {
                    case "q_phase2", "q_phase3", "q_stagger", "q_orb", "q_chain", "q_shift", "q_land", "q_lift" -> true;
                    default -> false;
                }) continue;
                int age = (int) boss.getVisualActionAge(0);
                long start = boss.getVisualActionStart();
                BurstClock clock = BURSTS.get(boss);
                if (clock != null && clock.start == start && clock.action.equals(action) && age <= clock.highAge) continue;
                // Consume observed time even off screen; never replay older beats after a clock correction.
                BURSTS.put(boss, new BurstClock(action, start, age));
                if (boss.isInvisible() || ClientVisualBudget.detailScale(level, boss.position()) <= .35f) continue;
                Vec3 center = boss.position();
                int previous = clock != null && clock.start == start && clock.action.equals(action) ? clock.highAge : age - 1;
                if (crossed(previous, age, strike)) {
                    burst(level, center.add(0, 1.10, 0), boss.getId(), AMETHYST, 10, .80, .092, .042);
                } else switch (action) {
                    case "q_phase2" -> {
                        if (crossed(previous, age, 8) || crossed(previous, age, 15) || crossed(previous, age, 22))
                            burst(level, center.add(0, .65 + .042 * age, 0), boss.getId(), VIOLET, 9, 1.31, -.052, .033);
                    }
                    case "q_phase3" -> {
                        if (crossed(previous, age, 16) || crossed(previous, age, 22))
                            burst(level, center.add(0, .98, 0), boss.getId(), SILVER, 16, .88, .135, .065);
                    }
                    case "q_chain", "q_orb", "q_shift", "q_land", "q_lift", "q_stagger" -> {
                        int beat = switch (action) {
                            case "q_chain" -> 20;
                            case "q_orb" -> 18;
                            case "q_shift" -> 16;
                            case "q_land" -> 8;
                            default -> 2;
                        };
                        if (crossed(previous, age, beat)) burst(level,
                                center.add(0, action.equals("q_land") || action.equals("q_lift") ? .2 : .92, 0),
                                boss.getId(), VIOLET, 10, .65, .072, .046);
                    }
                    default -> { }
                }
            } else if (entity instanceof AgaitolosRoyalSign sign && !sign.isInvisible() && sign.kind() == AgaitolosRoyalSign.ORB
                    && sign.remaining() > 0 && (lastTick + sign.getId()) % (sign.isReflected() ? 2 : 3) == 0) {
                Vec3 pos = sign.position();
                Vec3 direction = sign.line().normalize();
                Vec3 tail = pos.subtract(direction.scale(.16));
                AkaishiMagicParticles.photon(level, sign.isReflected() ? RETURN : VIOLET,
                        tail.x, tail.y, tail.z, -.023 * direction.x, -.023 * direction.y, -.023 * direction.z, .075f, .64f);
            }
        }
    }

    private static boolean crossed(int previous, int age, int beat) {
        return beat >= 0 && previous < beat && age >= beat && age <= beat + 2;
    }

    private static void burst(ClientLevel level, Vec3 center, int id, int color, int count,
                              double radius, double horizontal, double lift) {
        Random random = new Random(level.getGameTime() * 31 + id);
        double initial = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < count; i++) {
            double angle = initial + (i + random.nextDouble() * .32) * Math.PI * 2 / count;
            double x = Math.cos(angle), z = Math.sin(angle);
            // photon() applies the existing distance, configuration and per-world quota once per particle.
            AkaishiMagicParticles.photon(level, color, center.x + x * radius, center.y + random.nextDouble() * .20,
                    center.z + z * radius, x * horizontal, lift + random.nextDouble() * .025, z * horizontal,
                    i % 3 == 0 ? .69f + random.nextFloat() * .12f : .50f,
                    i % 3 == 0 ? .80f : .58f);
        }
    }
}
