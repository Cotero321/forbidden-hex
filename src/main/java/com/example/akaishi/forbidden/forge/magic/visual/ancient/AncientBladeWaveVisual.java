package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.ssakuracotero.umbralib.api.client.ClientVisualBudget;
import com.ssakuracotero.umbralib.api.client.render.ClientVisualShaders;
import com.ssakuracotero.umbralib.api.client.geometry.PathRibbon;
import com.ssakuracotero.umbralib.api.client.render.VisualFxRenderer;
import com.ssakuracotero.umbralib.api.client.render.VisualMaterials;
import com.ssakuracotero.umbralib.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientBladeWave;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.ssakuracotero.umbralib.api.math.FxEnvelope;

/** The detached cut ends at the same server-traced point as the damage. */
final class AncientBladeWaveVisual implements AncientFxDirector.Effect {
    private static final double FADE_TICKS = 2.5;
    private static final int VIOLET = 0xAD4AF0;
    private static final int INK = 0x6532AE;
    private static final int EDGE = 0xF4CBFF;
    // Below NEAR_FULL blocks from the camera the crescent fades out; it is gone by NEAR_GONE.
    private static final double NEAR_GONE = .9, NEAR_FULL = 2.9;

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

    @Override public void render(ClientLevel level, RenderLevelStageEvent frame, MultiBufferSource.BufferSource buffers) {
        if (cancelled || from == null || forward == null) return;
        double time = level.getGameTime() + (double) frame.getPartialTick();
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
                (center.distanceTo(frame.getCamera().getPosition()) - NEAR_GONE) / (NEAR_FULL - NEAR_GONE), 0, 1));
        if (remaining <= 0d) return;

        var matrix = frame.getPoseStack().last().pose();
        var viewCenter = center.subtract(frame.getCamera().getPosition());
        Vec3 across = forward.cross(new Vec3(0, 1, 0)).normalize();
        if (across.lengthSqr() < .5) across = new Vec3(1, 0, 0);
        boolean thrust = stroke == AncientBladeWave.Stroke.THRUST;
        Vec3 up = across.cross(forward).normalize();
        double tilt = AncientBladeWave.tilt(stroke, left);
        Vec3 normal = up.scale(Math.cos(tilt)).subtract(across.scale(Math.sin(tilt)));
        Vec3 tail = forward.scale(-1);
        int segments = detail > .72f ? 20 : 12;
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
        double width = thrust ? .58 : .43;
        double crown = thrust ? .032 : .085;
        WaveSection[] arc = new WaveSection[segments + 1];
        for (int i = 0; i <= segments; i++) {
            double span = i * 2d / segments - 1;
            double taper = thickness(span);
            Vec3 edge = viewCenter.add(AncientBladeWave.bladeOffset(forward, span, stroke, left));
            Vec3 lift = normal.scale(crown * taper);
            arc[i] = new WaveSection(edge, edge.add(tail.scale(width * .22 * taper)),
                    edge.add(tail.scale(width * .54 * taper)), edge.add(tail.scale(width * taper)),
                    lift, visibility * (float)taper);
        }
        var base = buffers.getBuffer(EnergyGeometry.energyType());
        int faces = !thrust && detail > .62f ? 2 : 1;
        for (int face = 0; face < faces; face++) {
            boolean front = face == 0;
            for (int strip = 0; strip < 3; strip++) {
                int band = strip;
                PathRibbon.emit(base, matrix, segments, 1, 1.65,
                        t -> arc[(int)Math.round(t * segments)].strip(band, front, custom));
            }
        }
        if (detail >= .72f && custom) {
            var accent = buffers.getBuffer(VisualFxRenderer.material(ForbiddenVisualMaterials.EIKALANDU_EDGE, EnergyGeometry.WHITE));
            PathRibbon.emit(accent, matrix, segments, 1, 1.65,
                    t -> arc[(int)Math.round(t * segments)].accent());
        }
    }

    private record WaveSection(Vec3 edge, Vec3 lip, Vec3 shoulder, Vec3 wake, Vec3 lift, float alpha) {
        PathRibbon.Section strip(int band, boolean front, boolean custom) {
            Vec3 ridge = front ? shoulder.add(lift) : shoulder.subtract(lift);
            Vec3 bevel = front ? lip.add(lift.scale(.26)) : lip.subtract(lift.scale(.26));
            float a = front ? alpha : alpha * (custom ? .48f : .28f);
            return switch (band) {
                case 0 -> new PathRibbon.Section(new PathRibbon.Edge(edge, custom ? EDGE : 0xc378f7,
                        a * (custom ? .92f : .80f)),
                        new PathRibbon.Edge(bevel, VIOLET, a * .86f));
                case 1 -> new PathRibbon.Section(new PathRibbon.Edge(bevel, VIOLET, a * .86f),
                        new PathRibbon.Edge(ridge, front ? VIOLET : INK, a * .59f));
                default -> new PathRibbon.Section(new PathRibbon.Edge(ridge, front ? VIOLET : INK, a * .59f),
                        new PathRibbon.Edge(wake, INK, 0));
            };
        }

        PathRibbon.Section accent() {
            return new PathRibbon.Section(new PathRibbon.Edge(lip.add(lift.scale(.36)), EDGE, alpha * .59f),
                    new PathRibbon.Edge(shoulder.add(lift.scale(1.04)), VIOLET, alpha * .38f));
        }
    }

    private static double thickness(double s) {
        return Math.pow(Math.max(0d, 1 - s * s), .7);
    }
}
