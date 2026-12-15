package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.geometry.CrescentGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.VisualFxRenderer;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientBladeWave;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientBladeTrail.CUT_EDGE;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientBladeTrail.FALLBACK_EDGE;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientBladeTrail.INK;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientBladeTrail.LILAC;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientBladeTrail.PEARL;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientBladeTrail.PURPLE;

/**
 * The detached cut ends at the same server-traced point as the damage.
 *
 * <p>Look: a closed crescent blade with a diamond section (edge, raised shoulder, spine) drawn along the shared
 * {@link AncientBladeWave#bladeOffset} curve, and a wake leaving the spine. Everything follows the near swing
 * wake in {@link AncientBladeTrail} so the two read as one blade: the same palette and band order
 * (cut edge, lilac lip, purple crest, ink), the same alpha ratios, a quadratic fade with no time shimmer,
 * stepped colour bands, the pearl hairline and the carved 5x7 runes. The crescent layering was adapted from an
 * external reference; geometry, palette, timing and budget are this project's own.</p>
 */
final class AncientBladeWaveVisual implements AncientFxDirector.Effect {
    private static final double FADE_TICKS = 2.5;
    // Below NEAR_FULL blocks from the camera the crescent fades out; it is gone by NEAR_GONE.
    private static final double NEAR_GONE = .9, NEAR_FULL = 2.9;
    private static final int RUNES = 3;

    private Vec3 from;
    private Vec3 to;
    private Vec3 forward;
    private long received;
    private long born = Long.MIN_VALUE;
    private long endedAt = Long.MAX_VALUE;
    private boolean cancelled;
    private AncientBladeWave.Stroke stroke = AncientBladeWave.Stroke.FORWARD_CUT;
    private boolean left;
    private int caster = -1;

    @Override public boolean fadeOnStop() { return true; }

    @Override public void onEvent(ClientLevel level, AncientSpellFx event) {
        long now = level.getGameTime();
        switch (event.phase()) {
            case BEGIN, UPDATE -> {
                Vec3 heading = event.b().subtract(event.a());
                if (heading.lengthSqr() <= 1e-10) return;
                stroke = AncientBladeWave.Stroke.fromFlags(event.flags());
                left = AncientBladeWave.left(event.flags());
                caster = event.casterId();
                forward = heading.normalize();
                from = event.a();
                to = event.phase() == AncientSpellFx.Phase.BEGIN ? from : event.b();
                received = now;
                if (born == Long.MIN_VALUE) born = now;
            }
            case END -> endedAt = Math.min(endedAt, now);
            case STOP -> cancelled = true;
            default -> { }
        }
    }

    @Override public boolean tick(ClientLevel level) {
        long now = level.getGameTime();
        return !cancelled && from != null && now - received < 6
                && (endedAt == Long.MAX_VALUE || now - endedAt < FADE_TICKS + 1);
    }

    @Override public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (cancelled || from == null || forward == null) return;
        double time = level.getGameTime() + (double) frame.partialTick();
        Vec3 center = from.lerp(to, Mth.clamp(time - received, 0, 1));
        float detail = ClientVisualBudget.detailScale(level, center);
        if (detail <= 0f) return;
        double remaining = endedAt == Long.MAX_VALUE ? 1 : 1 - Mth.clamp((time - endedAt - 1) / FADE_TICKS, 0, 1);
        // A camera ahead of the caster (front third person, or another player in the lane) sits on the flight
        // path: the crescent flew through the lens and smeared over the legs and floor. The caster's own eye
        // in first person launches it, so that view keeps the full wave.
        var mc = net.minecraft.client.Minecraft.getInstance();
        boolean ownEye = mc.options.getCameraType().isFirstPerson() && mc.getCameraEntity() != null
                && mc.getCameraEntity().getId() == caster;
        if (!ownEye) remaining *= FxEnvelope.smooth((float)Mth.clamp(
                (center.distanceTo(frame.camera().getPosition()) - NEAR_GONE) / (NEAR_FULL - NEAR_GONE), 0, 1));
        if (remaining <= 0d) return;

        var matrix = frame.poseStack().last().pose();
        var viewCenter = center.subtract(frame.camera().getPosition());
        Vec3 across = forward.cross(new Vec3(0, 1, 0)).normalize();
        if (across.lengthSqr() < .5) across = new Vec3(1, 0, 0);
        boolean thrust = stroke == AncientBladeWave.Stroke.THRUST;
        Vec3 up = across.cross(forward).normalize();
        double tilt = AncientBladeWave.tilt(stroke, left);
        Vec3 normal = up.scale(Math.cos(tilt)).subtract(across.scale(Math.sin(tilt)));
        Vec3 tail = forward.scale(-1);
        boolean high = detail > .72f;
        int segments = high ? 24 : 14;
        boolean custom = ClientVisualShaders.available(ForbiddenVisualShaders.EIKALANDU_EDGE);
        // Let the near blade wake finish the cut before the detached crescent takes over.
        // Keep a visible leading edge even for a thrust or a wave stopped by a nearby wall.
        double age = time - born;
        double rise = thrust ? .90 : 2.65;
        double delay = thrust ? 0 : 1.05;
        boolean shortTravel = endedAt != Long.MAX_VALUE && endedAt - born <= 2;
        double floor = thrust ? .26 : shortTravel ? .19 : .065;
        float visibility = (float)(remaining * remaining * (floor + (1 - floor)
                * FxEnvelope.smooth((float)((age - delay) / rise))));
        if (visibility <= .01f) return;
        double width = thrust ? .58 : .43;
        double halfThick = thrust ? .034 : .052;
        // The near wake's band is ~.46 of the blade reach; this keeps the detached wake at the same proportion.
        double wakeLength = thrust ? .40 : .82;
        int edgeRgb = custom ? CUT_EDGE : FALLBACK_EDGE;
        float edgeRatio = custom ? 1f : .77f;
        float lipRatio = custom ? .84f : .68f;

        double[] tapers = new double[segments + 1];
        float[] envelopes = new float[segments + 1];
        CrescentGeometry.Station[] stations = new CrescentGeometry.Station[segments + 1];
        for (int i = 0; i <= segments; i++) {
            double span = i * 2d / segments - 1;
            double taper = thickness(span);
            float env = visibility * (float)(.42 + .58 * taper);
            tapers[i] = taper;
            envelopes[i] = env;
            Vec3 edge = viewCenter.add(AncientBladeWave.bladeOffset(forward, span, stroke, left));
            stations[i] = new CrescentGeometry.Station(edge, tail, normal,
                    width * (.28 + .72 * taper), halfThick * (.18 + .82 * taper), .42,
                    new CrescentGeometry.Tint(edgeRgb, env * edgeRatio),
                    new CrescentGeometry.Tint(custom ? LILAC : PURPLE, env * lipRatio),
                    new CrescentGeometry.Tint(PURPLE, env * .75f));
        }

        var base = buffers.getBuffer(EnergyGeometry.energyType());
        CrescentGeometry.blade(base, matrix, stations);
        int bands = high ? 4 : 3;
        CrescentGeometry.wake(base, matrix, stations, bands, new CrescentGeometry.Wake() {
            @Override public double length(int index) {
                return wakeLength * (.58 + .42 * tapers[index]);
            }

            @Override public CrescentGeometry.Tint tint(int index, double along) {
                return bandTint(index, Math.min(bands - 1, (int)(along * bands)), bands, along);
            }

            // Colour is flat per band (limited steps); opacity follows the near wake's quadratic fade.
            @Override public CrescentGeometry.Tint bandTint(int index, int band, int count, double along) {
                double fade = 1 - Mth.clamp(along, 0, 1);
                return new CrescentGeometry.Tint(bandColor(band, count), envelopes[index] * .75f * (float)(fade * fade));
            }

            @Override public double halfThickness(int index) {
                return high && !thrust ? halfThick * .45 * tapers[index] : 0d;
            }
        });

        // Carved staves ride the crescent like the near wake's runes; glyphs are fixed per wave.
        if (!thrust && detail > .3f) {
            long seed = (long) caster * 1103515245L + born * 12345L;
            double pixel = Math.min(.30, width * .48) / 7;
            for (int k = 0; k < RUNES; k++) {
                double span = (k + .5) / RUNES * 1.6 - .8;
                double taper = thickness(span);
                float alpha = visibility * (float)(.42 + .58 * taper) * .95f;
                if (alpha < .04f) continue;
                Vec3 edge = viewCenter.add(AncientBladeWave.bladeOffset(forward, span, stroke, left));
                Vec3 tangent = AncientBladeWave.bladeOffset(forward, span + .03, stroke, left)
                        .subtract(AncientBladeWave.bladeOffset(forward, span - .03, stroke, left));
                Vec3 sweep = tangent.subtract(tail.scale(tangent.dot(tail)));
                if (sweep.lengthSqr() < 1e-10) continue;
                Vec3 runeAcross = sweep.normalize();
                double reach = width * (.28 + .72 * taper);
                Vec3 origin = edge.add(tail.scale(reach * .36))
                        .add(normal.scale(halfThick * (.18 + .82 * taper) * .55))
                        .subtract(runeAcross.scale(pixel * 2));
                AncientBladeTrail.stampRune(base, matrix, origin, runeAcross, tail, pixel, seed + k, alpha);
            }
        }

        if (high && custom) {
            var accent = buffers.getBuffer(VisualFxRenderer.material(ForbiddenVisualMaterials.EIKALANDU_EDGE, EnergyGeometry.WHITE));
            // Same two accent layers as the near wake: a soft bevel glint and a pearl hairline on the edge.
            PathRibbon.emit(accent, matrix, segments, 1, 1.85, t -> {
                CrescentGeometry.Station s = stations[(int) Math.round(t * segments)];
                float a = s.edgeTint().alpha();
                return new PathRibbon.Section(
                        new PathRibbon.Edge(s.shoulderPoint(1).add(s.back().scale(s.width() * .2)), PURPLE, a * .24f),
                        new PathRibbon.Edge(s.edge().add(s.back().scale(s.width() * .086)).add(s.normal().scale(s.halfThickness() * .36)), PEARL, a * .60f));
            });
            PathRibbon.emit(accent, matrix, segments, 1, 2.6, t -> {
                CrescentGeometry.Station s = stations[(int) Math.round(t * segments)];
                float a = s.edgeTint().alpha();
                return new PathRibbon.Section(
                        new PathRibbon.Edge(s.edge().add(s.back().scale(s.width() * .05)).add(s.normal().scale(s.halfThickness() * .12)), CUT_EDGE, a * .35f),
                        new PathRibbon.Edge(s.edge(), PEARL, a * .80f));
            });
        }
    }

    /** Lilac lip, purple body, ink tip; one flat colour per band. */
    private static int bandColor(int band, int bands) {
        double t = bands <= 1 ? 0 : (double) band / (bands - 1);
        return t < .25 ? LILAC : t < .75 ? PURPLE : INK;
    }

    private static double thickness(double s) {
        return Math.pow(Math.max(0d, 1 - s * s), .7);
    }
}
