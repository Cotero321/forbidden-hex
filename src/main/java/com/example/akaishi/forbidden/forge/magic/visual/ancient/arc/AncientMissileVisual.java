package com.example.akaishi.forbidden.forge.magic.visual.ancient.arc;

import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientBoltClock;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFxDirector;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientPrism;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.FxFeedback;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualColor;
import com.example.akaishi.forbidden.visual.api.trail.VisualTrail;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientBoltClock.terminal;

public final class AncientMissileVisual implements AncientFxDirector.GraphEffect {
    private static final int TRAIL_TICKS = 8;
    private static final int HIT_TICKS = 12;
    private static final int INK = 0xC64BC6;
    private static final Vec3 UP = new Vec3(0, 1, 0), RIGHT = new Vec3(1, 0, 0);
    private VisualTrail trail = new VisualTrail();
    private final AncientBoltClock clock = new AncientBoltClock(this::beginSegment);
    private AncientSpellFx event;
    private long born, received, lastTick = Long.MIN_VALUE, lastSample = Long.MIN_VALUE;
    private Vec3 start, end, outlet, direction = UP, normal = UP;
    private Vec3 firstSegmentStart;
    private Vec3 oldBank = Vec3.ZERO, bank = Vec3.ZERO;
    private Vec3 right = RIGHT, up = UP;
    private int lane;
    private boolean launched, leftHand, sampled;
    private final Wake wake = new Wake();

    @Override public void onEvent(ClientLevel level, AncientSpellFx next) {
        clock.accept(level, next);
    }

    private void beginSegment(ClientLevel level, AncientSpellFx next) {
        if (event == null) {
            born = next.worldTick() - (long) next.p0();
            launched = next.phase() == AncientSpellFx.Phase.BEGIN && (next.flags() & 1) == 0;
            if (launched && level.getEntity(next.casterId()) instanceof LivingEntity caster) {
                Vec3 look = caster.getViewVector(1);
                leftHand = (next.hand() == InteractionHand.MAIN_HAND) != (caster.getMainArm() == HumanoidArm.RIGHT);
                up = caster.getUpVector(1);
                right = look.cross(up).normalize();
                // Read the spread from this BEGIN. Instance numbers are not lanes.
                double spread = next.b().subtract(next.a()).dot(right);
                lane = spread < -.11 ? -1 : spread > .11 ? 1 : 0;
            }
        }
        boolean linked = AncientBoltClock.continues(event, next);
        boolean continuous = linked && event.phase() == AncientSpellFx.Phase.UPDATE;
        if (!continuous) oldBank = bank = Vec3.ZERO;
        // BEGIN may not have been ticked. Retain the first confirmed start for drawing,
        // without backfilling VisualTrail or connecting over a lost or reflected leg.
        if (launched && linked && !continuous) {
            firstSegmentStart = next.a();
            born = next.worldTick() - 1;
        }
        if (event != null && !linked) {
            // A contact reports a point and normal rather than a full movement segment.
            boolean adjacent = terminal(next) && next.flags() == event.flags()
                    && next.hand() == event.hand() && next.casterId() == event.casterId()
                    && next.worldTick() == event.worldTick() + 1 && next.p0() == event.p0() + 1
                    && end.distanceToSqr(next.a()) <= 1;
            if (!adjacent) {
                launched = false;
                sampled = true;
                firstSegmentStart = null;
                outlet = null;
                trail = new VisualTrail();
            }
        }
        received = level.getGameTime();
        event = next;
        start = next.a();
        end = next.phase() == AncientSpellFx.Phase.UPDATE ? next.b() : start;
        // Only a confirmed UPDATE has a travelled endpoint. BEGIN can share its tick
        // and must not occupy the single sample slot for that update.
        if (next.phase() == AncientSpellFx.Phase.UPDATE && received - next.worldTick() <= 1)
            trail.add(end, next.worldTick(), TRAIL_TICKS);
        Vec3 axis = next.b().subtract(start);
        if (axis.lengthSqr() <= 1e-8) oldBank = bank = Vec3.ZERO;
        else {
            if (contact()) normal = axis.normalize();
            else {
                Vec3 heading = axis.normalize();
                if (continuous && next.phase() == AncientSpellFx.Phase.UPDATE) {
                    double cosine = Mth.clamp(direction.dot(heading), -1.0, 1.0);
                    Vec3 outside = direction.subtract(heading.scale(cosine));
                    if (cosine < -.98) oldBank = bank = Vec3.ZERO;
                    else {
                        oldBank = bank;
                        Vec3 target = outside.normalize().scale(Math.min(1, Math.atan2(outside.length(), cosine) / .27));
                        bank = bank.subtract(heading.scale(bank.dot(heading))).lerp(target, .70);
                    }
                }
                direction = heading;
            }
        }
    }

    private boolean contact() {
        return event.phase() == AncientSpellFx.Phase.HIT || event.phase() == AncientSpellFx.Phase.RESIST;
    }

    private boolean missed() {
        return event.phase() == AncientSpellFx.Phase.FAIL || event.phase() == AncientSpellFx.Phase.END;
    }

    private int lifeAfterEvent() {
        return switch (event.phase()) {
            case HIT -> HIT_TICKS;
            case STOP -> 0;
            case RESIST, FAIL, END -> TRAIL_TICKS;
            default -> 4 + TRAIL_TICKS;
        };
    }

    @Override public boolean tick(ClientLevel level) {
        long now = level.getGameTime();
        clock.promote(level);
        if (event == null) return clock.waiting();
        if (event.phase() == AncientSpellFx.Phase.STOP) return false;
        if (now - event.worldTick() >= lifeAfterEvent()) return clock.waiting();
        if (lastTick == now) return true;
        lastTick = now;
        trail.prune(now, TRAIL_TICKS);
        if (terminal(event) || now < event.worldTick() || now - event.worldTick() > 1 || lastSample == event.worldTick()) return true;
        lastSample = event.worldTick();
        float detail = ClientVisualBudget.detailScale(level, end);
        if (detail > .5f && (detail > .72f || ((now ^ event.instance()) & 1) == 0) && now - born >= 3
                && !com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientDeclarativeFx.hasAsset(
                        com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientDeclarativeFx.FX_IMPACT_BLOOM)) {
            AkaishiMagicParticles.trail(level, MagicSource.DARK, AncientSpell.HOMING_MISSILES.ink(),
                    SpellCarrierForm.ORB, INK, end.x, end.y, end.z, 1, 0);
        }
        return true;
    }

    /** Render-space takeoff only. Every point, including past samples, uses its own passage time. */
    private Vec3 bridged(Vec3 point, float age) {
        if (outlet == null || age >= 5.5f) return point;
        float flare = FxEnvelope.smooth((age - 1) / 1.26f) * (1 - FxEnvelope.smooth((age - 2.26f) / 3.24f));
        float curl = FxEnvelope.smooth((age - 2.06f) / 1.7f);
        Vec3 base = FxAnchor.bridge(outlet, point, (age - 1) * 1.39f);
        if (leftHand ? lane < 0 : lane > 0) {
            // Clear the metal crown on the sight side before diving. Use the frozen cast basis,
            // even when reconstructing a past section after a turn or a hand swap.
            float sweep = FxEnvelope.smooth((age - 1) / 1.16f) * (1 - FxEnvelope.smooth((age - 2.08f) / 2.76f));
            float dive = FxEnvelope.smooth((age - 1.53f) / 1.07f) * (1 - FxEnvelope.smooth((age - 2.6f) / 2.9f));
            return base.add(right.scale(-lane * .205f * sweep))
                    .add(up.scale(.058f * sweep - (.27f + .055f * curl) * dive));
        }
        float height = lane == 0 ? .257f + .18f * curl : .135f - .305f * curl;
        return base.add(up.scale(flare * height)).add(right.scale(flare * lane * .043f));
    }

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientPass pass) {
        if (event == null) return;
        long now = level.getGameTime();
        float partial = frame.partialTick();
        float elapsed = (now - event.worldTick()) + partial, age = (now - born) + partial;
        if (elapsed < 0 || elapsed >= lifeAfterEvent()) return;
        float detail = ClientVisualBudget.detailScale(level, end);
        if (detail <= 0) return;
        var pose = frame.poseStack();
        var camera = frame.camera().getPosition();
        // Capture once. A later swap, camera turn or hidden hand cannot drag a flying missile back.
        if (launched && !sampled && !terminal(event) && age < 2) {
            sampled = true;
            outlet = FxFeedback.launchOutlet(level, event, frame);
        }
        float progress = elapsed >= 2 ? 1 : Mth.clamp((now - received) + partial, 0, 1);
        float passage = event.worldTick() - born + progress;
        Vec3 head = contact() ? FxAnchor.hit(end, normal) : bridged(start.lerp(end, progress), passage);
        pass.glass(out -> {
            pose.pushPose();
            try {
                drawWake(pose.last().pose(), out, camera, frame.camera().rotation(), age, head, passage, detail);
                Vec3 local = head.subtract(camera);
                pose.translate(local.x, local.y, local.z);
                if (contact()) {
                    float near = Math.min(1f, (float) local.length() * .133f);
                    if (near < .001f) return;
                    pose.scale(near, near, near);
                    impact(pose, out, frame.camera().rotation(), elapsed, detail);
                    return;
                }
                float decay = missed() ? elapsed : Math.max(0, elapsed - 4);
                float alpha = 1 - FxEnvelope.smooth(decay / 4);
                if (alpha <= .01f) return;
                float launch = launched ? FxEnvelope.smooth((age - .76f) / .98f) : 1;
                float size = Math.min(.42f, (float) local.length() * .069f) * launch * alpha;
                if (size > .001f)
                    crystal(pose, out, frame.camera().rotation(), local.normalize().scale(-1),
                            oldBank.lerp(bank, progress), size, age, alpha, detail);
            } finally {
                pose.popPose();
            }
        });
    }

    private float wingAngle(float age) {
        return .77f - lane * 2.0943952f + .42f * (float) Math.sin(age * .6f);
    }

    private void crystal(PoseStack pose, EnergyGeometry.Sink out,
                         Quaternionf camera, Vec3 eye, Vec3 lean, float radius, float age, float alpha, float detail) {
        float axial = axialView(eye);
        float roll = (float) lean.dot(side(direction)) * .62f;
        float turn = wingAngle(age) + roll;
        float gather = launched ? FxEnvelope.smooth((age - 3.25f) / 4.3f) : 0;
        int hue = lane < 0 ? 0xA6A5FF : lane > 0 ? 0xFF87D9 : 0xFFD287;
        int glass = VisualColor.mix(0xFFFFFF, hue, .32f + .59f * gather);
        float core = 1 - .49f * gather;
        if (axial < .99f) {
            // The spine stays parallel to the actual heading. Bank into the bend on its long axis.
            Vec3 vertical = eye.cross(direction).normalize();
            Vec3 front = direction.cross(vertical);
            pose.pushPose();
            pose.mulPose(new Quaternionf().lookAlong((float) -front.x, (float) -front.y, (float) -front.z,
                    (float) vertical.x, (float) vertical.y, (float) vertical.z).conjugate().rotateX(roll));
            // Hinge the two outer facets at the nose. The rear of each facet joins its own ribbon.
            float fan = spread(age);
            pose.mulPose(Axis.ZP.rotation(lane * .49f * fan));
            pose.scale(1.33f + .34f * fan, .97f - .13f * gather, 1);
            pose.translate(-radius * (.33f + .58f * fan), 0, 0);
            AncientPrism.LANCE.stamp(out, pose.last().pose(), radius, (1 - axial) * alpha, glass);
            pose.popPose();
        }
        pose.mulPose(camera);
        if (axial > .01f) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotation(turn));
            if (detail > .5f) {
                float flare = .71f + .29f * (float) Math.sin(age * .93f + lane);
                pose.pushPose();
                pose.translate(radius * .83f, radius * .76f, -radius * .12f);
                pose.mulPose(Axis.XP.rotation(.2f + flare * .56f));
                AncientPrism.FEATHER.stamp(out, pose.last().pose(), radius * (.74f + flare * .24f),
                        axial * alpha * .91f, glass);
                pose.popPose();
            }
            AncientPrism.HEART.stamp(out, pose.last().pose(), radius * .81f * core, axial * alpha, glass);
            pose.popPose();
        }
        AncientPrism.HALO.stamp(out, pose.last().pose(), radius * 1.7f * core, alpha * (.26f - .14f * gather), 0xD063FF);
        if (detail > .5f) {
            pose.mulPose(Axis.ZP.rotation(-turn * .65f));
            float shimmer = .5f + .5f * (float) Math.sin(age * 1.21f + lane);
            AncientPrism.STAR.stamp(out, pose.last().pose(), radius * (.31f + .35f * shimmer) * core, alpha * .28f * core, 0xFFDEA8);
        }
    }

    private float axialView(Vec3 eye) {
        return FxEnvelope.smooth((float) (Math.abs(eye.dot(direction)) - .71) / .24f);
    }

    private float spread(float age) {
        return launched ? FxEnvelope.smooth((age - 2.24f) / 2.9f) : 0;
    }

    private void impact(PoseStack pose, EnergyGeometry.Sink out,
                        Quaternionf camera, float elapsed, float detail) {
        Quaternionf facing = new Quaternionf().rotationTo(0, 0, 1, (float) normal.x, (float) normal.y, (float) normal.z);
        if (event.phase() == AncientSpellFx.Phase.RESIST) {
            pose.mulPose(facing);
            float alpha = .63f * (1 - FxEnvelope.smooth(elapsed / TRAIL_TICKS));
            for (int i = 0; i < 2; i++) EnergyGeometry.ringBand(out, pose.last().pose(),
                    .18f, .24f, 8, 180 * i + 17, 76, alpha, alpha, .62f, .64f, .68f);
            return;
        }
        float time = elapsed / HIT_TICKS;
        float spread = 1 - (1 - time) * (1 - time) * (1 - time);
        float alpha = 1 - FxEnvelope.smooth((elapsed - 3) / (HIT_TICKS - 3));
        float flash = FxEnvelope.pop(elapsed + .13f, .76f, 1.65f);
        float radius = .16f + 1.2f * FxEnvelope.smooth((elapsed + .31f) / 2.9f) + .43f * spread;
        // Impacts sharing a plane line up their open centre, while each fan peels back separately.
        pose.pushPose();
        pose.mulPose(facing);
        pose.mulPose(Axis.ZP.rotation(.46f * spread));
        AncientPrism.CROWN.stamp(out, pose.last().pose(), radius, .73f * alpha, 0xFFFFFF);
        pose.popPose();
        float phase = (event.instance() & 31) * 2.39996f;
        int fragments = detail > .5f ? 5 : 2;
        for (int i = 0; i < fragments; i++) {
            float angle = phase + i * (6.2831855f / fragments) + .77f * spread;
            float distance = (.75f + .24f * i) * spread;
            float depth = (.49f + .23f * (i % 3)) * spread;
            pose.pushPose();
            pose.mulPose(facing);
            pose.translate(Math.cos(angle) * distance, Math.sin(angle) * distance, depth);
            pose.mulPose(Axis.ZP.rotation(angle + .36f * time));
            pose.mulPose(Axis.XP.rotation(.43f + 2.3f * time + i));
            AncientPrism.SHARD.stamp(out, pose.last().pose(), (.16f + .062f * (i % 3)) * (1 - time),
                    alpha, (i & 1) == 0 ? 0xFFCE80 : 0xF4B7FF);
            pose.popPose();
        }
        pose.mulPose(camera);
        if (elapsed < 5.5f) {
            float peel = 1 - (1 - elapsed / 5.5f) * (1 - elapsed / 5.5f);
            float turn = wingAngle(event.worldTick() - born) + 1.46f * peel;
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotation(turn));
            pose.translate(.26f + 1.02f * peel, .21f + .97f * peel, .02f);
            pose.mulPose(Axis.XP.rotation(.33f + 1.42f * peel));
            AncientPrism.FEATHER.stamp(out, pose.last().pose(), .39f + .37f * peel,
                    .89f * (1 - FxEnvelope.smooth(elapsed / 5.5f)), 0xFFE7FF);
            pose.popPose();
        }
        if (flash > .02f) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotation(.22f * elapsed));
            pose.scale(.73f, 1.21f, 1);
            AncientPrism.STAR.stamp(out, pose.last().pose(), .25f + .94f * flash, flash, 0xFFF6BD);
            pose.popPose();
        }
        if (flash > .02f || detail > .5f) {
            AncientPrism.HALO.stamp(out, pose.last().pose(), 1.98f * radius, .31f * flash, 0xD052FF);
            if (detail > .5f) {
                for (int i = 0; i < 3; i++) {
                    float angle = phase + i * 2.0943952f + 1.1f * spread;
                    float reach = (1.1f + .41f * i) * spread;
                    pose.pushPose();
                    pose.translate(Math.cos(angle) * reach, Math.sin(angle) * reach - .54f * time * time, .12f);
                    pose.mulPose(Axis.ZP.rotation(angle));
                    AncientPrism.STAR.stamp(out, pose.last().pose(), .24f * alpha, alpha * .71f, 0xFFD88C);
                    pose.popPose();
                }
            }
        }
    }

    private void drawWake(Matrix4f pose, EnergyGeometry.Sink out, Vec3 camera, Quaternionf facing, float age, Vec3 head,
                          float passage, float detail) {
        wake.clear();
        Vec3 last = null;
        float then = 0;
        if (firstSegmentStart != null && outlet != null && age < TRAIL_TICKS + 1) {
            last = firstSegmentStart;
            then = 1;
            wake.point(outlet.subtract(camera), then);
        }
        for (VisualTrail.Sample sample : trail.samples()) {
            if (sample.tick() >= event.worldTick()) continue;
            float at = sample.tick() + 1 - born;
            if (last != null && at <= then) continue;
            if (last != null && at - then > 1) {
                wake.clear();
                last = null;
            }
            if (last != null) curve(last, sample.position(), camera, then, at, detail);
            wake.point(bridged(sample.position(), at).subtract(camera), at);
            then = at;
            last = sample.position();
        }
        if (last == null || then != event.worldTick() - born) return;
        if (!terminal(event)) curve(last, start.lerp(end, passage - then), camera, then, passage, detail);
        Vec3 tip = head.subtract(camera);
        if (contact() && then <= 5 && outlet != null) wake.turnInto(tip);
        wake.point(tip, terminal(event) ? then : passage);
        float release = contact() ? (age - then) * (then <= 3 ? 1.35f : 1) : 0;
        // Bend only the foil behind the nose. Side-on, parallel paths to one target otherwise
        // collapse into a single line. Along the axis the three rotating vanes carry the silhouette.
        Vec3 fan = Vec3.ZERO;
        if (lane != 0 && launched) {
            Vec3 eye = tip.normalize().scale(-1);
            float size = Math.min(.62f, (float) tip.length() * .102f);
            fan = eye.cross(direction).normalize().scale(-lane * size * spread(passage)
                    * (1 - axialView(eye)));
        }
        wake.paint(out, pose, facing, age, detail, lane, release, fan);
    }

    // Subdivide only inside an observed segment. These points never enter the gameplay trail.
    private void curve(Vec3 from, Vec3 to, Vec3 camera, float begin, float finish, float detail) {
        if (outlet == null || begin >= 5.5f) return;
        int slices = detail > .5f ? (begin < 3 ? 10 : 5) : (begin < 3 ? 5 : 2);
        for (int i = 1; i < slices; i++) {
            float at = begin + (float) i / slices;
            if (at >= finish) return;
            Vec3 p = from.lerp(to, (at - begin) / (finish - begin));
            wake.point(bridged(p, at).subtract(camera), at);
        }
    }

    private static Vec3 side(Vec3 tangent) {
        return tangent.cross(Math.abs(tangent.y) < .96 ? UP : RIGHT).normalize();
    }

    /** Bounded, reusable sections for a faceted glass shaft following the observed path. */
    private static final class Wake {
        private static final int LIMIT = TRAIL_TICKS + 2 + 2 * 9 + 3 * 4 + 5;
        private static final float TRIANGLE_Y = .8660254f;
        private static final float[] FACE_LIGHT = {.58f, .72f, .90f};
        private final Vec3[] points = new Vec3[LIMIT];
        private final float[] passed = new float[LIMIT], length = new float[LIMIT];
        private final Vec3[] section = new Vec3[3], centers = new Vec3[3], halves = new Vec3[3];
        private final Vec3[] previousCenters = new Vec3[3], previousHalves = new Vec3[3];
        private final float[] previousAlpha = new float[3];
        private final int[] faceTint = new int[3];
        private int count;

        void clear() { count = 0; }

        void point(Vec3 p, float at) {
            float distance = count == 0 ? 0 : (float) p.distanceTo(points[count - 1]);
            if (count > 0 && distance < .0001f) return;
            if (distance > 8 || p.lengthSqr() < .0064) clear();
            if (count >= LIMIT || p.lengthSqr() < .0064) return;
            points[count] = p;
            passed[count] = at;
            length[count] = count == 0 ? 0 : length[count - 1] + distance;
            count++;
        }

        void turnInto(Vec3 hit) {
            // A point-blank hit can interrupt the lift. Round just the last bend at contact.
            if (count < 2) return;
            Vec3 corner = points[count - 1];
            Vec3 entry = points[count - 2];
            double gap = corner.distanceTo(hit);
            if (gap < .01 || gap > 2.5) return;
            float at = passed[--count];
            Vec3 exit = corner.lerp(hit, .32);
            for (int i = 1; i <= 5; i++) {
                double u = i * .2;
                point(entry.lerp(corner, u).lerp(corner.lerp(exit, u), u), at - .1f * (1 - (float) u));
            }
        }

        void paint(EnergyGeometry.Sink out, Matrix4f pose, Quaternionf facing, float age, float detail, int lane,
                   float sinceContact, Vec3 fan) {
            if (count < 2 || sinceContact >= 4) return;
            float span = length[count - 1];
            if (fan.lengthSqr() > 1e-6) {
                for (int i = 0; i < count - 1; i++) {
                    float back = span - length[i];
                    // A finite slope from the nose follows the lance's cut, then eases into the wake.
                    float wing = (float) Math.sin(Math.min(1, back / 1.78f) * Math.PI * .5)
                            * (1 - FxEnvelope.smooth((back - 1.78f) / 3.63f));
                    points[i] = points[i].add(fan.scale(wing * FxEnvelope.smooth((passed[i] - 1) / 2)));
                }
            }
            // The crest opens from its centre. Release the last stretch first, then the remote silk.
            float delay = 1.03f + 1.21f * FxEnvelope.smooth((span - 2) / 4);
            int tint = lane < 0 ? 0xBEB5FF : lane > 0 ? 0xFFB1E2 : 0xFFF1E0;
            faceTint[0] = VisualColor.mix(tint, 0x7657C6, .38f);
            faceTint[1] = VisualColor.mix(tint, 0xE47CDA, .29f);
            faceTint[2] = lane < 0 ? 0xC4B6FF : lane > 0 ? 0xFFC0EA : 0xFFF2D9;
            boolean hasPrevious = false;
            Vec3 previousFlow = null, previousFlowHalf = null;
            // The broad cut at the crystal narrows to the normal trailing point as it peels away.
            float root = passed[0] == 1 ? .28f * (1 - FxEnvelope.smooth((age - 2.25f) / 2.25f)) : 0;
            float oldS = 0, oldA = 0, oldFlow = 0;
            Vec3 previousAcross = null;
            for (int i = 0; i < count; i++) {
                Vec3 p = points[i];
                Vec3 tangent = points[Math.min(count - 1, i + 1)].subtract(points[Math.max(0, i - 1)]);
                if (tangent.lengthSqr() < 1e-8) continue;
                tangent = tangent.normalize();
                Vec3 across = p.cross(tangent).normalize();
                if (across.lengthSqr() < .001) across = previousAcross == null ? side(tangent) : previousAcross;
                if (previousAcross != null && across.dot(previousAcross) < 0) across = across.scale(-1);
                Vec3 depth = tangent.cross(across).normalize();
                float s = length[i] / span;
                float release = sinceContact - .12f - delay * (1 - s);
                float silk = 1 - FxEnvelope.smooth(release / 1.55f);
                float a = silk * (1 - FxEnvelope.smooth((age - passed[i]) / TRAIL_TICKS));
                float gather = FxEnvelope.smooth((passed[i] - 3.2f) / 4);
                // A triangular section gives the wake a readable body at distance and turns into
                // three separate cuts as the camera moves around its actual path.
                float radius = Math.min(.27f, .038f * (float) p.length())
                        * (float) Math.sqrt(Mth.clamp(a, 0, 1)) * (1 - .16f * gather);
                Vec3 lateral = across.scale(radius);
                Vec3 rear = across.scale(-.5f * radius);
                Vec3 depthHalf = depth.scale(TRIANGLE_Y * radius);
                section[0] = lateral;
                section[1] = rear.add(depthHalf);
                section[2] = rear.subtract(depthHalf);
                for (int face = 0; face < 3; face++) {
                    Vec3 first = section[face];
                    Vec3 second = section[(face + 1) % 3];
                    centers[face] = p.add(first.add(second).scale(.5));
                    halves[face] = second.subtract(first).scale(.5);
                }
                float beat = .5f + .5f * (float) Math.sin(age * .84f - 7.5f * s + lane);
                float along = root + (1 - root) * s;
                float flow = s + .09f * (float) Math.sin(s * Math.PI) * (beat * 2 - 1);
                if (hasPrevious && (a > .01f || oldA > .01f)) {
                    for (int face = 0; face < 3; face++) {
                        AncientPrism.WAKE.edge(out, pose, previousCenters[face], previousHalves[face], oldS,
                                previousAlpha[face], faceTint[face], true);
                        AncientPrism.WAKE.edge(out, pose, centers[face], halves[face], along,
                                a * FACE_LIGHT[face], faceTint[face], false);
                    }
                    if (detail > .5f) {
                        int strand = lane == 0 ? 0xFFE1A2 : 0xFFE1FF;
                        Vec3 frontHalf = halves[2].scale(.31 + .035 * beat);
                        Vec3 frontFlow = centers[2].add(depth.scale(-.004));
                        Vec3 oldFrontFlow = previousFlow == null ? previousCenters[2] : previousFlow;
                        Vec3 oldFrontHalf = previousFlowHalf == null ? previousHalves[2].scale(.31) : previousFlowHalf;
                        AncientPrism.FLOW.edge(out, pose, oldFrontFlow, oldFrontHalf, oldFlow,
                                .48f * oldA, strand, true);
                        AncientPrism.FLOW.edge(out, pose, frontFlow, frontHalf, flow, .48f * a, strand, false);
                        previousFlow = frontFlow;
                        previousFlowHalf = frontHalf;
                    }
                }
                if (detail > .5f && passed[i] == (int) passed[i] && a > .13f) {
                    // Chipped foil separates from an observed section, not from the current head.
                    float phase = lane * 3.87f + passed[i] * 2.4f + age * .19f;
                    float distance = radius * (1.23f + (1 - a) * 1.55f);
                    float twinkle = .45f + .55f * (float) Math.pow(Math.sin(phase * 3), 2);
                    var glint = new Matrix4f(pose).translate((float) p.x, (float) p.y, (float) p.z)
                            .rotate(facing).rotateZ(phase).translate(distance, 0, 0).rotateZ(-phase * .36f);
                    AncientPrism.STAR.stamp(out, glint, radius * .36f * twinkle, .72f * a, 0xFFDB96);
                }
                for (int face = 0; face < 3; face++) {
                    previousCenters[face] = centers[face];
                    previousHalves[face] = halves[face];
                    previousAlpha[face] = a * FACE_LIGHT[face];
                }
                previousAcross = across;
                hasPrevious = true;
                oldA = a;
                oldS = along;
                oldFlow = flow;
            }
        }
    }
}
