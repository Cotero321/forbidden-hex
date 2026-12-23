package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.SpellLightNodes;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter;
import com.example.akaishi.forbidden.visual.api.client.geometry.VolumeGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.WandTipEffects;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Quaternionf;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

/** A low, flexible tether and short packets that travel only from a confirmed drain to the wand. */
final class AncientSiphonVisual implements AncientFxDirector.GraphEffect {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final int TETHER = 0x78BE68, SEAM = 0x91D468, SIPHON = 0xC3F56F, RETURN = 0xB1F4B5;
    private static final int FADE = 4;
    private AncientSpellFx pulse;
    private ItemStack held;
    private FxFeedback.Assembly assembly;
    private long start;
    private long stop = Long.MAX_VALUE;

    @Override public boolean fadeOnStop() { return true; }

    @Override public void onEvent(ClientLevel level, AncientSpellFx event) {
        if (event.phase() == AncientSpellFx.Phase.STOP || event.phase() == AncientSpellFx.Phase.END) {
            stop = Math.min(stop, Math.min(event.worldTick(), level.getGameTime()));
        } else if (stop == Long.MAX_VALUE && event.phase() == AncientSpellFx.Phase.PULSE) {
            if (pulse == null) {
                start = event.worldTick();
                if (level.getEntity(event.casterId()) instanceof LivingEntity caster)
                    assembly = FxFeedback.Assembly.capture(caster.getItemInHand(event.hand()), event);
            }
            pulse = event;
            bindHand(level);
        }
    }

    private long expiry() {
        return Math.min(stop, pulse.worldTick() + Mth.clamp((int) pulse.p0(), 1, 20) + 2);
    }

    private void bindHand(ClientLevel level) {
        held = level.getEntity(pulse.casterId()) instanceof LivingEntity caster && caster.isAlive()
                ? caster.getItemInHand(pulse.hand()) : null;
        if (assembly == null || held != null && !assembly.matches(held, pulse)) held = null;
    }

    @Override public boolean tick(ClientLevel level) {
        if (pulse == null || level.getGameTime() >= expiry() + FADE) return false;
        bindHand(level);
        return held != null;
    }

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        NodeCapture node = new NodeCapture();
        pass.facets(out -> render(level, frame, out, node));
        if (node.ready) {
            var style = SpellLightNodes.Style.NODE;
            pass.material(style.material(), style.texture(), out ->
                    SpellLightNodes.emit(out, frame.poseStack(),
                            node.offset, frame.camera().rotation(), node.size, .72f, node.alpha, SIPHON));
        }
    }

    private static final class NodeCapture {
        boolean ready;
        Vec3 offset;
        float size;
        float alpha;
    }

    private void render(ClientLevel level, VisualPipelineFrame frame, EnergyGeometry.Sink out, NodeCapture node) {
        if (pulse == null || held == null || !(level.getEntity(pulse.casterId()) instanceof LivingEntity caster)
                || caster.getItemInHand(pulse.hand()) != held
                || !(level.getEntity(pulse.targetId()) instanceof LivingEntity victim)) return;
        float partial = frame.partialTick();
        long now = level.getGameTime();
        float clock = now - start + partial;
        float age = now - pulse.worldTick() + partial;
        float closing = FxEnvelope.smooth((now - expiry() + partial) / FADE);
        float alpha = FxEnvelope.smooth((clock + .75f) / 3) * (1 - closing);
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, pulse.nearest(camera));
        if (clock < 0 || alpha < .02f || detail <= 0 || !caster.isAlive() || victim.isRemoved()) return;

        Vec3 center = victim.getPosition(partial).add(0, victim.getBbHeight() * .5, 0);
        Vec3 eye = caster.getEyePosition(partial);
        if (!level.hasChunkAt(BlockPos.containing(center)) || caster.position().distanceToSqr(victim.position()) > 10.25 * 10.25
                || !clear(level, caster, eye, center)) return;
        PoseStack pose = frame.poseStack();
        Vec3 tip = WandTipEffects.worldCrystalTip(level, caster.getUUID(), pulse.hand(),
                pose, frame.projection(), camera, partial);
        if (tip == null) return;
        // Move the extract point out to the near face; a center hidden inside the mob swallowed the contact cue.
        Vec3 toward = tip.subtract(center).normalize();
        double inside = Math.max(Math.max(Math.abs(toward.x), Math.abs(toward.z)) / Math.max(.1, victim.getBbWidth() * .5),
                Math.abs(toward.y) / Math.max(.1, victim.getBbHeight() * .5));
        Vec3 extract = center.add(toward.scale(Math.min(center.distanceTo(tip) * .45, 1 / Math.max(1e-3, inside) + .045)));
        Vec3 span = tip.subtract(extract);
        double length = span.length();
        if (length < .06 || !clear(level, caster, tip, extract)) return;
        Vec3 axis = span.scale(1 / length);
        Vec3 side = axis.cross(Math.abs(axis.y) < .93 ? UP : EAST).normalize();
        Vec3 normal = side.cross(axis);
        double sag = Math.min(.22, length * .048);
        double bend = Math.min(1, length * .52);
        Vec3 offset = extract.subtract(camera);
        pose.pushPose();
        try {
            pose.translate(offset.x, offset.y, offset.z);
            EnergyGeometry.Sink geometry = out;
            int slices = Math.min(detail <= .5f ? 12 : 24, Math.max(detail <= .5f ? 6 : 12, Mth.ceil(length / .43)));
            Vec3 prev = Vec3.ZERO;
            for (int i = 1; i <= slices; i++) {
                double u0 = (i - 1d) / slices, u = (double) i / slices;
                Vec3 position = path(span, side, normal, sag, bend, clock, u);
                band(geometry, pose, prev, position, side, normal,
                        width(u0), width(u), alpha * .58f, TETHER);
                if (detail > .5f && bend > .24) {
                    Vec3 p0 = prev.add(helix(side, normal, clock, u0, bend));
                    Vec3 p1 = position.add(helix(side, normal, clock, u, bend));
                    band(geometry, pose, p0, p1, side, normal, .013f, .013f, alpha * .40f, SEAM);
                }
                prev = position;
            }
            // Only the neutral tether survives a stop, an early renewal, or a pulse absorbed in full.
            boolean drained = stop == Long.MAX_VALUE && age >= 0 && now < expiry() && (pulse.flags() & 1) != 0;
            float reach = Mth.clamp((float) length / 1.35f, .28f, 1);
            float gathering = drained ? FxEnvelope.env(age, .8f, .35f, 3f) * alpha : 0;
            AncientInlay inlay = AncientInlay.local(out, pose.last().pose(), detail);
            AncientSplinters.calyx(inlay, axis, side, normal, clock, reach, alpha, gathering);
            if (!drained) return;
            float trip = Mth.clamp((float) (pulse.a().distanceTo(pulse.b()) / .76), 4.6f, 12f);
            float travel = age - 1;
            if (gathering > .02f) {
                float radius = Mth.lerp(FxEnvelope.smooth(age / 4), .28f, .09f) * reach;
                arcs(geometry, pose, axis, Vec3.ZERO, radius, 18 + age * 8, SIPHON, gathering * .85f);
            }
            Vec3 head = null;
            Vec3 heading = axis;
            float headScale = 0;
            // Extinguish the travelling light before the tip, leaving the receipt to the heal event.
            float arrival = FxEnvelope.smooth((trip - travel) / 1.45f);
            float packetAlpha = alpha * (.65f + .35f * FxEnvelope.smooth(travel / 1.6f)) * arrival;
            if (travel >= 0 && travel < trip) {
                double u = .025 + .975 * travel / trip;
                int samples = detail <= .5f ? 2 : 3;
                for (int i = 0; i < samples; i++) {
                    double at = u - i * .21 * reach / length;
                    if (at <= 0) break;
                    float tail = 1 - i * .25f;
                    Vec3 p = path(span, side, normal, sag, bend, clock, at);
                    Vec3 direction = path(span, side, normal, sag, bend, clock, Math.min(1, at + .02))
                            .subtract(path(span, side, normal, sag, bend, clock, Math.max(0, at - .02))).normalize();
                    if (i == 0) {
                        head = p;
                        heading = direction;
                        headScale = reach * (.56f + .44f * FxEnvelope.smooth(travel / 1.4f))
                                * (.26f + .74f * arrival);
                        continue;
                    }
                    gem(geometry, pose, p, direction, (.079f - i * .017f) * tail * reach,
                            (.185f - i * .045f) * reach,
                            packetAlpha * tail);
                }
            }
            // A receiving glint means health actually increased; full health and cancelled healing get the drain alone.
            float received = travel - trip;
            if (pulse.p1() > 0 && received >= 0) {
                float recover = FxEnvelope.env(received, .5f, .85f, 3.1f) * alpha;
                if (recover > .02f) {
                    float close = FxEnvelope.smooth(received / 3.5f);
                    Vec3 clasp = span.subtract(axis.scale((.16 - .13 * close) * reach));
                    float distance = (float) offset.add(clasp).length();
                    float size = Math.min(.28f * reach, distance * .117f);
                    float unfold = FxEnvelope.smooth(received / 1.6f);
                    AncientSplinters.bloom(inlay, clasp, size, unfold, recover);
                    var sprout = out;
                    pose.pushPose();
                    pose.translate(clasp.x, clasp.y, clasp.z);
                    pose.mulPose(frame.camera().rotation());
                    for (int sign = -1; sign <= 1; sign += 2) {
                        pose.pushPose();
                        pose.translate(sign * size * (.18 + .48 * unfold), size * (.11 + .47 * close), 0);
                        pose.mulPose(new Quaternionf().rotateZ(1.5708f - sign * (.38f + 1.02f * unfold)));
                        pose.scale(1, sign * (.45f + .46f * unfold), 1);
                        AncientPrism.SPRIG.stamp(sprout, pose.last().pose(), size, recover, RETURN);
                        pose.popPose();
                    }
                    AncientPrism.STAR.stamp(sprout, pose.last().pose(), size * (1 - .71f * close), recover, 0xFFF299);
                    pose.popPose();
                }
            }
            if (head != null && packetAlpha > .02f) {
                float size = Math.min(.214f * headScale, (float) offset.add(head).length() * .092f);
                AncientSplinters.seed(inlay, head, heading, size, packetAlpha, travel);
                // Project the actual path tangent for the drop. End-on it becomes a compact seed.
                pose.pushPose();
                pose.translate(head.x, head.y, head.z);
                var at = pose.last().pose();
                float dx = (float) (heading.x * at.m00() + heading.y * at.m10() + heading.z * at.m20());
                float dy = (float) (heading.x * at.m01() + heading.y * at.m11() + heading.z * at.m21());
                float sideOn = FxEnvelope.smooth((dx * dx + dy * dy) * 3);
                pose.mulPose(frame.camera().rotation());
                pose.mulPose(new Quaternionf().rotateZ((float) Math.atan2(dy, dx)));
                pose.scale(.62f + .63f * sideOn, 1, 1);
                var drop = out;
                AncientPrism.PETAL.stamp(drop, pose.last().pose(), size, packetAlpha, SIPHON);
                AncientPrism.STAR.stamp(drop, pose.last().pose(), size * (.74f - .39f * sideOn), packetAlpha, 0xFFFFB4);
                pose.popPose();
                node.ready = true;
                node.offset = offset.add(head);
                node.size = size * .62f;
                node.alpha = packetAlpha;
            }
        } finally {
            pose.popPose();
        }
    }

    private static boolean clear(ClientLevel level, LivingEntity caster, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster)).getType()
                == HitResult.Type.MISS;
    }

    private static Vec3 path(Vec3 span, Vec3 side, Vec3 normal, double sag, double bend, float clock, double u) {
        double envelope = Math.sin(Math.PI * u);
        return span.scale(u).add(0, -sag * envelope, 0)
                .add(side.scale(.06 * bend * envelope * Math.sin(u * 7 - clock * .20)))
                .add(normal.scale(.035 * bend * envelope * Math.cos(u * 7 - clock * .20)));
    }

    private static float width(double u) {
        return (float) (.015 + .029 * Math.sin(Math.PI * u)) * (float) (1 - u * .32);
    }

    private static Vec3 helix(Vec3 side, Vec3 normal, float clock, double u, double bend) {
        double radius = .077 * bend * Math.sin(Math.PI * u);
        double angle = u * (5 + 10 * bend) - clock * .28;
        return side.scale(radius * Math.cos(angle)).add(normal.scale(radius * Math.sin(angle)));
    }

    private static void band(EnergyGeometry.Sink render, PoseStack pose, Vec3 from, Vec3 to, Vec3 side, Vec3 up,
                             float w0, float w1, float alpha, int color) {
        // Feathered cross sections keep the link readable at shallow angles without a solid dark strap.
        feather(render, pose, from, to, side.scale(w0), side.scale(w1), alpha, color);
        feather(render, pose, from, to, up.scale(w0 * .8), up.scale(w1 * .8), alpha * .76f, color);
    }

    private static void feather(EnergyGeometry.Sink render, PoseStack pose, Vec3 from, Vec3 to,
                                Vec3 width0, Vec3 width1, float alpha, int color) {
        for (int sign = -1; sign <= 1; sign += 2) {
            threadVertex(render, pose, from, color, alpha);
            threadVertex(render, pose, from.add(width0.scale(sign)), color, alpha * .055f);
            threadVertex(render, pose, to.add(width1.scale(sign)), color, alpha * .055f);
            threadVertex(render, pose, to, color, alpha);
        }
    }

    private static void threadVertex(EnergyGeometry.Sink render, PoseStack pose, Vec3 point, int color, float alpha) {
        EnergyGeometry.vertex(render, pose.last().pose(), (float) point.x, (float) point.y, (float) point.z, .5f, .5f,
                SpellVisualPainter.red(color), SpellVisualPainter.green(color), SpellVisualPainter.blue(color), alpha);
    }

    private static void gem(EnergyGeometry.Sink render, PoseStack pose, Vec3 point, Vec3 axis,
                            float radius, float length, float alpha) {
        if (axis.lengthSqr() < .5) return;
        pose.pushPose();
        pose.translate(point.x, point.y, point.z);
        pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float) axis.x, (float) axis.y, (float) axis.z));
        VolumeGeometry.crystal(render, pose, radius, length, alpha, SIPHON, 0xECFFBC, false);
        VolumeGeometry.crystal(render, pose, radius, length, alpha, SIPHON, 0xECFFBC, true);
        pose.popPose();
    }

    private static void arcs(EnergyGeometry.Sink render, PoseStack pose, Vec3 axis, Vec3 point,
                             float radius, float rotation, int color, float alpha) {
        pose.pushPose();
        pose.translate(point.x, point.y, point.z);
        pose.mulPose(new Quaternionf().rotationTo(0, 0, 1, (float) axis.x, (float) axis.y, (float) axis.z));
        for (int i = 0; i < 3; i++) EnergyGeometry.ringBand(render, pose.last().pose(), radius * .78f, radius,
                20, rotation + 120 * i, 57, alpha, alpha * .24f,
                SpellVisualPainter.red(color), SpellVisualPainter.green(color), SpellVisualPainter.blue(color));
        pose.popPose();
    }
}
