package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.SpellLightNodes;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter;
import com.example.akaishi.forbidden.visual.api.client.geometry.VolumeGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.WandTipEffects;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Quaternionf;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

/** A low, flexible tether and short packets that travel only from a confirmed drain to the wand. */
final class AncientSiphonVisual implements AncientFxDirector.Effect {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final int TETHER = 0x78BE68, SEAM = 0x91D468, SIPHON = 0xC3F56F, RETURN = 0xB1F4B5;
    private static final int FADE = 4;
    private AncientSpellFx pulse;
    private long start;
    private long stop = Long.MAX_VALUE;

    @Override public boolean fadeOnStop() { return true; }

    @Override public void onEvent(ClientLevel level, AncientSpellFx event) {
        if (event.phase() == AncientSpellFx.Phase.STOP || event.phase() == AncientSpellFx.Phase.END) {
            stop = Math.min(stop, event.worldTick());
        } else if (stop == Long.MAX_VALUE && event.phase() == AncientSpellFx.Phase.PULSE) {
            if (pulse == null) start = event.worldTick();
            pulse = event;
        }
    }

    private long expiry() {
        return Math.min(stop, pulse.worldTick() + Mth.clamp((int) pulse.p0(), 1, 20) + 2);
    }

    @Override public boolean tick(ClientLevel level) {
        return pulse != null && level.getGameTime() < expiry() + FADE;
    }

    @Override public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (pulse == null || !(level.getEntity(pulse.casterId()) instanceof LivingEntity caster)
                || !(level.getEntity(pulse.targetId()) instanceof LivingEntity victim)) return;
        float partial = frame.partialTick();
        long now = level.getGameTime();
        float clock = now - start + partial;
        float age = now - pulse.worldTick() + partial;
        float closing = FxEnvelope.smooth((now - expiry() + partial) / FADE);
        float alpha = FxEnvelope.smooth((clock + .75f) / 3) * (1 - closing);
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, pulse.nearest(camera));
        if (age < 0 || alpha < .02f || detail <= 0 || !caster.isAlive() || victim.isRemoved()) return;

        Vec3 center = victim.getPosition(partial).add(0, victim.getBbHeight() * .5, 0);
        Vec3 eye = caster.getEyePosition(partial);
        if (!level.hasChunkAt(BlockPos.containing(center)) || caster.position().distanceToSqr(victim.position()) > 10.25 * 10.25
                || !clear(level, caster, eye, center)) return;
        PoseStack pose = frame.poseStack();
        Vec3 tip = WandTipEffects.worldCrystalTip(level, caster.getUUID(), pulse.hand(),
                pose, frame.projection(), camera, partial);
        if (tip == null) {
            var mc = Minecraft.getInstance();
            if (mc.getCameraEntity() == caster && mc.options.getCameraType().isFirstPerson()) return;
            tip = FxAnchor.outlet(level, caster, pulse.hand(), pose, frame.projection(), camera, partial);
        }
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
        Vec3 offset = extract.subtract(camera);
        pose.translate(offset.x, offset.y, offset.z);
        VertexConsumer geometry = buffers.getBuffer(EnergyGeometry.energyType());
        int slices = Math.min(detail <= .5f ? 12 : 24, Math.max(6, Mth.ceil(length / .43)));
        Vec3 prev = Vec3.ZERO;
        for (int i = 1; i <= slices; i++) {
            double u0 = (i - 1d) / slices, u = (double) i / slices;
            Vec3 position = path(span, side, normal, sag, clock, u);
            band(geometry, pose, prev, position, side, normal,
                    width(u0), width(u), alpha * .58f, TETHER);
            if (detail > .5f) {
                Vec3 p0 = prev.add(helix(side, normal, clock, u0));
                Vec3 p1 = position.add(helix(side, normal, clock, u));
                band(geometry, pose, p0, p1, side, normal, .013f, .013f, alpha * .40f, SEAM);
            }
            prev = position;
        }
        if ((pulse.flags() & 1) == 0) return;
        float trip = Mth.clamp((float) (pulse.a().distanceTo(pulse.b()) / .76), 4.6f, 12f);
        float travel = age - 1;
        float gathering = FxEnvelope.env(age, .8f, .35f, 3f) * alpha;
        if (gathering > .02f) {
            float radius = Mth.lerp(FxEnvelope.smooth(age / 4), .28f, .09f);
            arcs(geometry, pose, axis, Vec3.ZERO, radius, 18 + age * 8, SIPHON, gathering * .85f);
        }
        Vec3 head = null;
        float packetAlpha = alpha * (.65f + .35f * FxEnvelope.smooth(travel / 1.6f));
        if (travel >= 0 && travel < trip) {
            double u = .025 + .975 * travel / trip;
            int samples = detail <= .5f ? 2 : 3;
            for (int i = 0; i < samples; i++) {
                double at = u - i * .18 / length;
                if (at <= 0) break;
                float tail = 1 - i * .25f;
                Vec3 p = path(span, side, normal, sag, clock, at);
                if (i == 0) {
                    head = p;
                    continue;
                }
                Vec3 direction = path(span, side, normal, sag, clock, Math.min(1, at + .03)).subtract(p).normalize();
                gem(geometry, pose, p, direction, (.071f - i * .017f) * tail,
                        (.185f - i * .045f) * Mth.clamp((float) length / 2, .58f, 1),
                        packetAlpha * tail);
            }
        }
        // A receiving glint means health actually increased; full health and cancelled healing get the drain alone.
        float received = travel - trip;
        if (pulse.p1() > 0 && received >= 0 && now < expiry()) {
            float recover = FxEnvelope.env(received, .5f, .85f, 3.1f) * alpha;
            if (recover > .02f) arcs(geometry, pose, axis, span.subtract(axis.scale(.07)),
                    Mth.lerp(FxEnvelope.smooth(received / 4), .065f, .14f), received * 14, RETURN, recover * .8f);
        }
        if (head != null) SpellLightNodes.paint(this, SpellLightNodes.Style.NODE, pose, buffers,
                head, frame.camera().rotation(), .14f, 1f, packetAlpha, SIPHON);
    }

    private static boolean clear(ClientLevel level, LivingEntity caster, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster)).getType()
                == HitResult.Type.MISS;
    }

    private static Vec3 path(Vec3 span, Vec3 side, Vec3 normal, double sag, float clock, double u) {
        double envelope = Math.sin(Math.PI * u);
        return span.scale(u).add(0, -sag * envelope, 0)
                .add(side.scale(.06 * envelope * Math.sin(u * 7 - clock * .20)))
                .add(normal.scale(.035 * envelope * Math.cos(u * 7 - clock * .20)));
    }

    private static float width(double u) {
        return (float) (.015 + .029 * Math.sin(Math.PI * u)) * (float) (1 - u * .32);
    }

    private static Vec3 helix(Vec3 side, Vec3 normal, float clock, double u) {
        double radius = .077 * Math.sin(Math.PI * u);
        double angle = u * 17 - clock * .28;
        return side.scale(radius * Math.cos(angle)).add(normal.scale(radius * Math.sin(angle)));
    }

    private static void band(VertexConsumer render, PoseStack pose, Vec3 from, Vec3 to, Vec3 side, Vec3 up,
                             float w0, float w1, float alpha, int color) {
        // Feathered cross sections keep the link readable at shallow angles without a solid dark strap.
        feather(render, pose, from, to, side.scale(w0), side.scale(w1), alpha, color);
        feather(render, pose, from, to, up.scale(w0 * .8), up.scale(w1 * .8), alpha * .76f, color);
    }

    private static void feather(VertexConsumer render, PoseStack pose, Vec3 from, Vec3 to,
                                Vec3 width0, Vec3 width1, float alpha, int color) {
        for (int sign = -1; sign <= 1; sign += 2) {
            threadVertex(render, pose, from, color, alpha);
            threadVertex(render, pose, from.add(width0.scale(sign)), color, alpha * .055f);
            threadVertex(render, pose, to.add(width1.scale(sign)), color, alpha * .055f);
            threadVertex(render, pose, to, color, alpha);
        }
    }

    private static void threadVertex(VertexConsumer render, PoseStack pose, Vec3 point, int color, float alpha) {
        EnergyGeometry.vertex(render, pose.last().pose(), (float) point.x, (float) point.y, (float) point.z, .5f, .5f,
                SpellVisualPainter.red(color), SpellVisualPainter.green(color), SpellVisualPainter.blue(color), alpha);
    }

    private static void gem(VertexConsumer render, PoseStack pose, Vec3 point, Vec3 axis,
                            float radius, float length, float alpha) {
        if (axis.lengthSqr() < .5) return;
        pose.pushPose();
        pose.translate(point.x, point.y, point.z);
        pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float) axis.x, (float) axis.y, (float) axis.z));
        VolumeGeometry.crystal(render, pose, radius, length, alpha, SIPHON, 0xECFFBC, false);
        VolumeGeometry.crystal(render, pose, radius, length, alpha, SIPHON, 0xECFFBC, true);
        pose.popPose();
    }

    private static void arcs(VertexConsumer render, PoseStack pose, Vec3 axis, Vec3 point,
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
