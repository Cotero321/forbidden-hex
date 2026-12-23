package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualClock;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import net.minecraft.client.multiplayer.ClientLevel;
import com.mojang.math.Axis;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;

import java.util.Collections;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

final class AncientVitalVisual implements AncientFxDirector.GraphEffect {
    private static final AncientSpell OATH = AncientSpell.REBIRTH;
    private static final java.util.List<String> OATH_WORDS = Collections.nCopies(8, "ward");
    private AncientSpellFx packet;
    private boolean emitted;

    @Override public void onEvent(ClientLevel level, AncientSpellFx event) { packet = event; }

    @Override public boolean tick(ClientLevel level) {
        long age = level.getGameTime() - packet.worldTick();
        if (age >= packet.p0()) return false;
        if (emitted || age < 0 || age > 2 || packet.phase() != AncientSpellFx.Phase.HIT || packet.spell() == OATH) return true;
        emitted = true;
        if (packet.spell() == AncientSpell.GREATER_HEAL
                && AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_BLESSING_BLOOM)) return true;
        float detail = ClientVisualBudget.detailScale(level, packet.a());
        if (detail <= .5f) return true;
        LivingEntity target = level.getEntity(packet.targetId()) instanceof LivingEntity living ? living : null;
        if (target == null) return false;
        Vec3 chest = target.getBoundingBox().getCenter();
        boolean antidote = packet.spell() == AncientSpell.ANTIDOTE;
        int count = antidote ? 6 : Math.max(2, Math.min(12, Math.round(2 * packet.p1())));
        if (detail < 1) count = Math.max(1, count / 2);
        int ink = MagicInkTable.get(packet.spell().ink()).rgb();
        for (int index = 0; index < count; index++) {
            double angle = (packet.instance() * .618 + index * 2.4) % (2 * Math.PI);
            Vec3 from = target.position().add(Math.cos(angle) * 1.1, .2 + 1.4 * (index + .5) / count, Math.sin(angle) * 1.1);
            if (antidote) AkaishiMagicParticles.photon(level, 0xA6D7A8, from.x, from.y, from.z, 0, .075, 0, .65f, 1);
            else AkaishiMagicParticles.converge(level, packet.spell().source(), packet.spell().ink(), SpellCarrierForm.ORB, ink,
                    from.x, from.y, from.z, chest.x, chest.y, chest.z, from.distanceTo(chest) / 10);
        }
        if (antidote && packet.p1() > 0) {
            for (int index = 0; index < (detail < 1 ? 2 : 4); index++) {
                double angle = index * Math.PI / 2;
                AkaishiMagicParticles.photon(level, 0x244325, chest.x, chest.y, chest.z, Math.cos(angle) * .12, .02, Math.sin(angle) * .12, .65f, 1);
            }
        }
        return true;
    }

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        float age = level.getGameTime() - packet.worldTick() + frame.partialTick();
        if (age < 0 || age >= packet.p0()) return;
        LivingEntity target = level.getEntity(packet.targetId()) instanceof LivingEntity living ? living : null;
        if (target == null) return;
        Vec3 feet = target.getPosition(frame.partialTick());
        float detail = ClientVisualBudget.detailScale(level, feet);
        if (detail <= 0) return;
        Vec3 relative = feet.subtract(frame.camera().getPosition());
        var pose = frame.poseStack();
        pose.translate(relative.x, relative.y + .06, relative.z);
        if (packet.spell() == AncientSpell.GREATER_HEAL && packet.phase() == AncientSpellFx.Phase.HIT) {
            haloFall(pose, pass, target, relative, age, detail);
            return;
        }
        float rise = age / packet.p0();
        float height = 1.8f * rise, radius = .5f, alpha = .7f * (1 - rise);
        if (packet.spell() == OATH) {
            boolean warded = packet.p1() > 0;
            height = target.getBbHeight() * (warded ? .52f : 1f) + (warded ? 0 : .30f);
            radius = warded ? .53f : .30f;
            alpha = warded ? .52f + .18f * (float)Math.cos(ClientVisualClock.worldSeconds() * Math.PI * 2) : .4f;
        } else if (packet.spell() == AncientSpell.ANTIDOTE) {
            height = 0;
            radius = .62f + .38f * FxEnvelope.smooth(rise);
        }
        int ink = MagicInkTable.get(packet.spell().ink()).rgb();
        int segments = detail <= .5f ? 12 : detail < 1 ? 20 : 32;
        pose.translate(0, height, 0);
        final float ringRadius = radius, ringAlpha = alpha;
        final boolean oath = packet.spell() == OATH;
        pass.material(ForbiddenVisualMaterials.VERDANT_RING, out -> {
            EnergyGeometry.ringBand(out, pose.last().pose(), ringRadius - .04f, ringRadius, segments, 0, 360, ringAlpha, ringAlpha * .8f,
                    (ink >> 16 & 255) / 255f, (ink >> 8 & 255) / 255f, (ink & 255) / 255f);
            if (!oath && detail > .5f) EnergyGeometry.ringBand(out, pose.last().pose(), ringRadius, ringRadius + .034f,
                    segments, 0, 360, ringAlpha * .34f, 0, .25f, .75f, .44f);
        });
    }

    /**
     * IV06 大治愈术的 ARC-H：光环从头顶上方落到脚下，内侧一道淡光束，落地时外扩并在地面亮一下。
     * 只在服务端确认实际回血（HIT）后出现；与共鸣疗阵的叶片/绶带造型区分。
     */
    private void haloFall(com.mojang.blaze3d.vertex.PoseStack pose, AncientPass pass, LivingEntity target,
                          Vec3 relative, float age, float detail) {
        float duration = Math.max(1, packet.p0());
        float t = net.minecraft.util.Mth.clamp(age / duration, 0f, 1f);
        float fall = FxEnvelope.smooth(Math.min(1, t / .7f));
        float land = net.minecraft.util.Mth.clamp((t - .7f) / .3f, 0f, 1f);
        float top = target.getBbHeight() + .45f;
        float y = top * (1 - fall);
        float base = Math.max(.45f, target.getBbWidth() * .75f);
        float radius = base * (1 + .5f * FxEnvelope.smooth(land));
        float alpha = .78f * Math.min(1, age / 2f) * (1 - land);
        int ink = MagicInkTable.get(packet.spell().ink()).rgb();
        int rim = AkaishiMagicParticles.photonRgb(ink);
        int core = AncientFieldBrush.CORE;
        int segments = detail <= .5f ? 12 : detail < 1 ? 20 : 32;
        pass.material(ForbiddenVisualMaterials.VERDANT_RING, out -> {
            ring(pose, out, y, radius, .07f, segments, alpha, ink);
            ring(pose, out, y + .02f, radius - .07f, .025f, segments, alpha * .9f, core);
            if (detail > .5f) ring(pose, out, y + .28f * (1 - fall), radius * .9f, .03f, segments, alpha * .4f, rim);
            float flash = FxEnvelope.pop(age - duration * .7f, 1, duration * .3f + 2);
            if (flash > 0) EnergyGeometry.disc(out, pose.last().pose(), radius * 1.1f, segments,
                    .45f * flash, 0, red(rim), green(rim), blue(rim));
        });
    }

    private static void ring(com.mojang.blaze3d.vertex.PoseStack pose, EnergyGeometry.Sink consumer, float y,
                             float radius, float width, int segments, float alpha, int rgb) {
        if (alpha <= 0 || radius <= 0) return;
        pose.pushPose();
        pose.translate(0, y, 0);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        EnergyGeometry.ringBand(consumer, pose.last().pose(), Math.max(0, radius - width), radius, segments, 0, 360,
                alpha, alpha * .8f, red(rgb), green(rgb), blue(rgb));
        pose.popPose();
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
