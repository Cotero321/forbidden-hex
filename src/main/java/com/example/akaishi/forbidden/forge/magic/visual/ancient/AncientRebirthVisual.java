package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.math.Axis;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;


/**
 * IV16 复生誓约（第01轮重做）。
 *
 * <p>服务端两路事件：
 * <ul>
 *   <li>UPDATE（同一实例，每 20 tick 刷新，p0 = min(24, 剩余)）：p1 = 0 为誓约窗口，画头顶光环；
 *       p1 = 1 为触发后 60t 无敌，光环淡出、腰带按 1Hz 闪烁。STOP 或过期后 6 tick 淡出。</li>
 *   <li>HIT（新实例，24t）：触发复生，脚下 4 层法环由内向外依次反向成形（从外侧收拢到位），一道光柱升起。</li>
 * </ul>
 * 视觉只读事件，不推算保护窗、无敌或伤害。
 *
 * <p>复生视觉统一提交到本 Mod 的材质管线，头顶环、腰环、法阵和复生翼使用独立材质批次。
 *
 * <p>预算：细节 ≤ .5 只留光环/腰带，触发只画 2 层法环、无光柱与粒子；&lt; 1 粒子减半。
 */
final class AncientRebirthVisual implements AncientFxDirector.GraphEffect {
    private static final AncientSpell OATH = AncientSpell.REBIRTH;
    private static final int GOLD = 0xFFE3A6;
    private static final double TAU = Math.PI * 2;
    private static final float CLOSE_TICKS = 6f;
    private static final float HALO_RADIUS = .30f;
    private static final float HALO_LIFT = .30f;
    private static final float WAIST_RADIUS = .53f;
    /** 着色器光环主环在 UV 半径 .72 处，法环在 .80 处 */
    private static final float HALO_UV = .72f, SIGIL_UV = .80f;

    private AncientSpellFx packet;
    private boolean trigger;
    private long first = Long.MIN_VALUE;
    private long stop = Long.MAX_VALUE;
    private boolean burst;
    private long lastMote = Long.MIN_VALUE;
    private float ward, previousWard;

    @Override
    public boolean fadeOnStop() { return true; }

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx event) {
        if (event.phase() == AncientSpellFx.Phase.STOP || event.phase() == AncientSpellFx.Phase.END) {
            stop = Math.min(stop, event.worldTick());
            return;
        }
        boolean hit = event.phase() == AncientSpellFx.Phase.HIT;
        if (packet == null) {
            trigger = hit;
            first = event.worldTick();
        } else if (trigger != hit) {
            return;
        }
        packet = event;
    }

    private long end() {
        return Math.min(stop, packet.worldTick() + (long) Math.max(1, packet.p0()));
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (packet == null) return false;
        long now = level.getGameTime();
        long end = end();
        if (now >= end + (trigger ? 0 : (long) CLOSE_TICKS)) return false;
        previousWard = ward;
        ward = Mth.approach(ward, !trigger && packet.p1() > 0 && now < end ? 1f : 0f, .25f);
        if (!(level.getEntity(packet.targetId()) instanceof LivingEntity target)) return now < end;
        Vec3 feet = target.position();
        float detail = ClientVisualBudget.detailScale(level, feet);
        int ink = MagicInkTable.get(OATH.ink()).rgb();
        if (trigger) {
            if (!burst && now >= packet.worldTick()) {
                burst = true;
                if (AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_SOLAR_JUDGEMENT)) return true;
                int count = detail <= .5f ? 0 : detail < 1 ? 4 : 8;
                int rgb = AkaishiMagicParticles.photonRgb(mix(ink, GOLD, .5f));
                for (int index = 0; index < count; index++) {
                    double angle = TAU * index / count + packet.instance() * .618;
                    double x = feet.x + Math.cos(angle) * .7, z = feet.z + Math.sin(angle) * .7;
                    AkaishiMagicParticles.photon(level, rgb, x, feet.y + .15, z,
                            Math.cos(angle) * .02, .16, Math.sin(angle) * .02, .9f, 1);
                }
            }
        } else if (packet.p1() <= 0 && detail >= 1 && now < end && now % 10 == 0 && lastMote != now) {
            // 光环边沿落下的光尘：位置按实例与 tick 确定，不在渲染帧里抽随机数。
            lastMote = now;
            double angle = (packet.instance() * .618 + now * .37) * TAU;
            double y = feet.y + target.getBbHeight() + HALO_LIFT;
            AkaishiMagicParticles.photon(level, GOLD, feet.x + Math.cos(angle) * HALO_RADIUS, y,
                    feet.z + Math.sin(angle) * HALO_RADIUS, 0, -.02, 0, .5f, 1);
        }
        return true;
    }

    @Override
    public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (packet == null) return;
        if (!(level.getEntity(packet.targetId()) instanceof LivingEntity target)) return;
        float partial = frame.partialTick();
        double now = level.getGameTime() + partial;
        float age = (float) (now - packet.worldTick());
        if (age < 0) return;
        Vec3 feet = target.getPosition(partial);
        float detail = ClientVisualBudget.detailScale(level, feet);
        if (detail <= 0) return;
        Vec3 relative = feet.subtract(frame.camera().getPosition());
        Matrix4f pose = new Matrix4f(frame.poseStack().last().pose())
                .translate((float) relative.x, (float) relative.y, (float) relative.z);
        int tint = mix(MagicInkTable.get(OATH.ink()).rgb(), GOLD, .45f);
        int segments = detail <= .5f ? 12 : detail < 1 ? 20 : 32;

        if (trigger) {
            if (age >= packet.p0()) return;
            if (target != Minecraft.getInstance().player || !Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
                double yaw = Math.toRadians(target.getViewYRot(partial));
                pass.facets(out -> AncientBloom.rise(AncientInlay.local(out, pose, detail), age,
                        target.getBbHeight(), AncientInlay.radial(yaw), 1 - FxEnvelope.smooth((age - 16) / 8)));
            }
            pass.material(ForbiddenVisualMaterials.REBIRTH_SIGIL,
                    out -> renderTrigger(out, pose, age, now, detail, segments, tint));
            return;
        }

        float fade = 1 - FxEnvelope.smooth((float) (now - end()) / CLOSE_TICKS);
        if (fade <= 0) return;
        float open = FxEnvelope.smooth((float) (now - first) / 6f);
        float warded = Mth.lerp(partial, previousWard, ward);
        var minecraft = Minecraft.getInstance();
        boolean firstPerson = target == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        float flicker = .52f + .18f * (float) Math.cos(now / 20d * TAU);

        if (warded < 1) {
            float alpha = fade * open * (1 - warded) * (firstPerson ? .5f : 1f);
            pass.material(ForbiddenVisualMaterials.REBIRTH_HALO,
                    out -> halo(out, pose, target, now, alpha, tint));
        }
        if (warded > 0) {
            float alpha = fade * warded * flicker;
            float waist = target.getBbHeight() * .52f;
            Matrix4f bandPose = new Matrix4f(pose).translate(0, waist - .2f, 0)
                    .rotate(Axis.YP.rotation((float) (now * .05)));
            pass.material(ForbiddenVisualMaterials.REBIRTH_BAND,
                    out -> band(out, bandPose, WAIST_RADIUS, .4f, segments, alpha / .7f, tint));
        }
    }

    // ==================== 窗口：头顶光环 ====================

    private static void halo(EnergyGeometry.Sink out, Matrix4f pose, LivingEntity target, double now, float alpha, int rgb) {
        if (alpha <= .01f) return;
        Matrix4f at = new Matrix4f(pose)
                .translate(0, target.getBbHeight() + HALO_LIFT + .03f * (float) Math.sin(now * .1), 0)
                .rotate(Axis.XP.rotationDegrees(-90))
                .rotate(Axis.ZP.rotation((float) (now * .04)));
        EnergyGeometry.texturedQuad(out, at, HALO_RADIUS / HALO_UV, alpha, red(rgb), green(rgb), blue(rgb));
    }

    // ==================== 触发：反向成形法环 + 光柱 ====================

    private void renderTrigger(EnergyGeometry.Sink out, Matrix4f pose, float age, double now, float detail,
                               int segments, int rgb) {
        float fade = 1 - FxEnvelope.smooth((age - 16) / 8f);
        int layers = detail <= .5f ? 2 : 4;
        Matrix4f root = new Matrix4f(pose).translate(0, .06f, 0).rotate(Axis.XP.rotationDegrees(-90));
        for (int layer = 0; layer < layers; layer++) {
            // 内层先成形；每层从外侧 1.6 倍处收拢到位。
            float formed = FxEnvelope.smooth((age - 3 * layer) / 6f);
            if (formed <= 0) continue;
            float radius = (.55f + .45f * layer) * (1 + .6f * (1 - formed));
            float alpha = .85f * formed * fade;
            if (alpha <= .01f) continue;
            Matrix4f at = new Matrix4f(root).rotate(Axis.ZP.rotation(
                    (float) ((layer % 2 == 0 ? 1 : -1) * (now * .05 + layer))));
            EnergyGeometry.texturedQuad(out, at, radius / SIGIL_UV, alpha, red(rgb), green(rgb), blue(rgb));
        }
        if (detail > .5f) {
            float alpha = .7f * FxEnvelope.pop(age, 3, 18);
            float height = 2.6f * FxEnvelope.smooth(age / 6f);
            if (alpha > .01f && height > .05f) {
                band(out, pose, .62f, height, segments, alpha, rgb);
            }
        }
    }

    // ==================== 几何与工具 ====================

    /** 竖直圆筒光带：U 绕圈 0..6（整数周期，接缝连续），V 为高度 0..1。材质不剔除背面，单面即可双面可见。 */
    private static void band(EnergyGeometry.Sink out, Matrix4f matrix, float radius, float height, int segments, float alpha,
                             int rgb) {
        float r = red(rgb), g = green(rgb), b = blue(rgb);
        float a = Mth.clamp(alpha, 0, 1);
        for (int index = 0; index < segments; index++) {
            double a0 = TAU * index / segments, a1 = TAU * (index + 1) / segments;
            float x0 = (float) Math.cos(a0) * radius, z0 = (float) Math.sin(a0) * radius;
            float x1 = (float) Math.cos(a1) * radius, z1 = (float) Math.sin(a1) * radius;
            float u0 = 6f * index / segments, u1 = 6f * (index + 1) / segments;
            EnergyGeometry.vertex(out, matrix, x0, 0, z0, u0, 0, r, g, b, a);
            EnergyGeometry.vertex(out, matrix, x1, 0, z1, u1, 0, r, g, b, a);
            EnergyGeometry.vertex(out, matrix, x1, height, z1, u1, 1, r, g, b, a);
            EnergyGeometry.vertex(out, matrix, x0, height, z0, u0, 1, r, g, b, a);
        }
    }

    private static int mix(int from, int to, float amount) {
        float t = Mth.clamp(amount, 0, 1);
        int r = Math.round(Mth.lerp(t, from >> 16 & 255, to >> 16 & 255));
        int g = Math.round(Mth.lerp(t, from >> 8 & 255, to >> 8 & 255));
        int b = Math.round(Mth.lerp(t, from & 255, to & 255));
        return r << 16 | g << 8 | b;
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
