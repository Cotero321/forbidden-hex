package com.example.akaishi.forbidden.action.client.render;

import com.example.akaishi.forbidden.action.core.ActionBuiltins;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionController;
import com.example.akaishi.forbidden.action.core.ActionInstance;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 锻造武器（直剑 / 长矛 / 战锤）世界空间特效绘制器，注册至唯一世界宿主 {@link ActionWorldPass}。
 *
 * <p>严格遵循本体主渲染合同：
 * <ul>
 *   <li>通过 {@link GeometryPass#drawEnergy} 提交到管线能量几何流，自动获得光影 {@code AFTER_LEVEL} 路由、
 *       后复合投影矩阵保护、{@code GL_LEQUAL} 深度测试、强制原版回退与 {@code RenderTrace} 诊断；</li>
 *   <li>直剑与战锤刀光随实时挥砍进度扫掠、跟随视线俯仰与左右连段方向；满蓄战锤震地波在首次观测时锁死世界落点。</li>
 * </ul>
 */
public final class ForgedWeaponWorldFx implements ActionWorldPass.Drawer {
    public static final ForgedWeaponWorldFx INSTANCE = new ForgedWeaponWorldFx();

    public static final String ANCHOR_SWORD = "forged_sword";
    public static final String ANCHOR_SPEAR = "forged_spear";
    public static final String ANCHOR_WARHAMMER = "forged_warhammer";

    private static final int SWORD_CORE = 0xE6F2FF;
    private static final int SWORD_EDGE = 0x86C5FF;
    private static final int SPEAR_CORE = 0xFFF3D1;
    private static final int SPEAR_EDGE = 0xE0A85C;
    private static final int HAMMER_CORE = 0xFFE3B8;
    private static final int HAMMER_EDGE = 0xE06F3A;

    private record ShockwaveLatch(long startGameTime, Vec3 impactPos) {
    }

    private static final Map<Integer, ShockwaveLatch> SHOCKWAVE_LATCHES = new HashMap<>();

    private ForgedWeaponWorldFx() {
    }

    @Override
    public boolean ready() {
        if (ActionAnchorSnapshot.hasAnchor(ANCHOR_SWORD)
                || ActionAnchorSnapshot.hasAnchor(ANCHOR_SPEAR)
                || ActionAnchorSnapshot.hasAnchor(ANCHOR_WARHAMMER)) {
            return true;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return false;
        }
        long now = level.getGameTime();
        for (Player player : level.players()) {
            ActionController ctrl = ActionNetwork.clientController(player);
            if (ctrl == null) {
                continue;
            }
            ActionInstance active = ctrl.active(ActionChannel.MAIN_HAND);
            if (active != null && !active.isExpired(now)
                    && active.spec().id().equals(ActionBuiltins.FORGED_WARHAMMER_SLAM.id())
                    && active.variant() == 1) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void draw(VisualPipelineFrame frame, VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        ClientLevel level = frame.level();
        if (level == null) {
            return;
        }
        long now = level.getGameTime();
        Vec3 camera = frame.camera().getPosition();
        PoseStack pose = frame.poseStack();

        List<ActionAnchorSnapshot.Sample> swordSamples = new ArrayList<>();
        List<ActionAnchorSnapshot.Sample> spearSamples = new ArrayList<>();
        List<ActionAnchorSnapshot.Sample> hammerSamples = new ArrayList<>();
        ActionAnchorSnapshot.drainAnchor(ANCHOR_SWORD, now, 2, (key, sample) -> swordSamples.add(sample));
        ActionAnchorSnapshot.drainAnchor(ANCHOR_SPEAR, now, 2, (key, sample) -> spearSamples.add(sample));
        ActionAnchorSnapshot.drainAnchor(ANCHOR_WARHAMMER, now, 2, (key, sample) -> hammerSamples.add(sample));

        GeometryPass.drawEnergy(pass, VisualMaterials.GLOW, EnergyGeometry.WHITE, writer -> {
            for (ActionAnchorSnapshot.Sample sample : swordSamples) {
                drawSwordArc(level, pose, writer, camera, sample);
            }
            for (ActionAnchorSnapshot.Sample sample : spearSamples) {
                drawSpearThrust(level, pose, writer, camera, sample);
            }
            for (ActionAnchorSnapshot.Sample sample : hammerSamples) {
                drawHammerArc(level, pose, writer, camera, sample);
            }
            drawConfirmedHammerShockwaves(level, pose, writer, camera, now, frame.partialTick());
        });
    }

    public static void clear() {
        ActionAnchorSnapshot.clear();
        SHOCKWAVE_LATCHES.clear();
    }

    private static void drawSwordArc(ClientLevel level, PoseStack pose, EnergyGeometry.Sink vc,
                                     Vec3 camera, ActionAnchorSnapshot.Sample sample) {
        float detail = ClientVisualBudget.detailScale(level, sample.root());
        if (detail <= 0f || sample.intensity() <= 0.01f) {
            return;
        }
        Vec3 forward = sample.tip().subtract(sample.root());
        if (forward.lengthSqr() < 1.0E-4) {
            return;
        }
        Vec3 dir = forward.normalize();
        float yaw = (float) Math.atan2(dir.x, dir.z);
        float pitch = (float) -Math.asin(Mth.clamp(dir.y, -0.98, 0.98));
        float dirSign = sample.variant() < 0 ? -1f : 1f;
        float sweepProgress = Mth.clamp((sample.progress() - 0.18f) / 0.62f, 0f, 1f);
        float headU = Mth.clamp(sweepProgress * 1.15f, 0.08f, 1.0f);
        float tailU = Mth.clamp(sweepProgress * 1.15f - 0.62f, 0.0f, headU - 0.06f);
        float alpha = Mth.clamp(sample.intensity(), 0f, 1f);
        int segs = detail >= 0.7f ? 24 : 14;
        Vec3 rel = sample.root().subtract(camera);

        pose.pushPose();
        try {
            pose.translate(rel.x, rel.y, rel.z);
            pose.mulPose(Axis.YP.rotation(yaw));
            pose.mulPose(Axis.XP.rotation(pitch));
            pose.mulPose(Axis.ZP.rotationDegrees(dirSign * 22f));
            float radius = (float) Mth.clamp(forward.length(), 1.35, 2.35);
            PathRibbon.emit(vc, pose.last().pose(), segs, 1.0, 1.0, fraction -> {
                double u = Mth.lerp(fraction, tailU, headU);
                // dirSign > 0: 右(+68°) → 左(-68°) 斜劈；dirSign < 0: 左(-68°) → 右(+68°) 反撩
                double angle = Math.toRadians(dirSign * (68.0 - 136.0 * u));
                Vec3 radial = new Vec3(Math.sin(angle), 0.0, Math.cos(angle));
                double wake = Math.pow(fraction, 1.35) * Math.sin(Math.PI * Math.min(1.0, 0.15 + 0.85 * fraction));
                double width = 0.08 + 0.28 * fraction;
                float a = (float) (wake * alpha * 0.88);
                return new PathRibbon.Section(
                        new PathRibbon.Edge(radial.scale(radius - width), SWORD_EDGE, a * 0.22f),
                        new PathRibbon.Edge(radial.scale(radius), SWORD_CORE, a));
            });
        } finally {
            pose.popPose();
        }
    }

    private static void drawSpearThrust(ClientLevel level, PoseStack pose, EnergyGeometry.Sink vc,
                                        Vec3 camera, ActionAnchorSnapshot.Sample sample) {
        float detail = ClientVisualBudget.detailScale(level, sample.root());
        if (detail <= 0f || sample.intensity() <= 0.01f) {
            return;
        }
        Vec3 span = sample.tip().subtract(sample.root());
        double fullLength = span.length();
        if (fullLength < 0.2) {
            return;
        }
        float thrustPhase = Mth.clamp((sample.progress() - 0.22f) / 0.42f, 0.15f, 1.0f);
        double activeLength = fullLength * (0.45 + 0.55 * Math.sin(Math.min(1.0f, thrustPhase) * (Math.PI * 0.5)));
        Vec3 dir = span.scale(1.0 / fullLength);
        Vec3 activeTip = sample.root().add(dir.scale(activeLength));
        Vec3 side = dir.cross(new Vec3(0.0, 1.0, 0.0));
        if (side.lengthSqr() < 1.0E-4) {
            side = new Vec3(1.0, 0.0, 0.0);
        } else {
            side = side.normalize();
        }
        Vec3 up = side.cross(dir).normalize();
        Vec3 mid = sample.root().lerp(activeTip, 0.55).subtract(camera);
        float alpha = Mth.clamp(sample.intensity(), 0f, 1f) * 0.88f;
        float halfLen = (float) (activeLength * 0.46);
        float halfWidth = 0.08f + 0.07f * alpha;

        pose.pushPose();
        try {
            pose.translate(mid.x, mid.y, mid.z);
            var m = pose.last().pose();
            EnergyGeometry.texturedRibbon(vc, m,
                    (float) dir.x, (float) dir.y, (float) dir.z,
                    (float) side.x, (float) side.y, (float) side.z,
                    halfLen, halfWidth, alpha,
                    red(SPEAR_CORE), green(SPEAR_CORE), blue(SPEAR_CORE));
            EnergyGeometry.texturedRibbon(vc, m,
                    (float) dir.x, (float) dir.y, (float) dir.z,
                    (float) up.x, (float) up.y, (float) up.z,
                    halfLen, halfWidth, alpha * 0.85f,
                    red(SPEAR_EDGE), green(SPEAR_EDGE), blue(SPEAR_EDGE));
        } finally {
            pose.popPose();
        }
    }

    private static void drawHammerArc(ClientLevel level, PoseStack pose, EnergyGeometry.Sink vc,
                                      Vec3 camera, ActionAnchorSnapshot.Sample sample) {
        float detail = ClientVisualBudget.detailScale(level, sample.root());
        if (detail <= 0f || sample.intensity() <= 0.01f) {
            return;
        }
        Vec3 forward = sample.tip().subtract(sample.root());
        if (forward.lengthSqr() < 1.0E-4) {
            return;
        }
        Vec3 norm = forward.normalize();
        Vec3 horiz = new Vec3(forward.x, 0.0, forward.z);
        if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
        } else {
            horiz = horiz.normalize();
        }
        float yaw = (float) Math.atan2(horiz.x, horiz.z);
        float aimPitch = (float) (-Math.asin(Mth.clamp(norm.y, -0.75, 0.75)) * 0.45);
        float slamSweep = Mth.clamp((sample.progress() - 0.28f) / 0.48f, 0f, 1f);
        if (slamSweep <= 0.03f) {
            return;
        }
        float headU = Mth.clamp(slamSweep * 1.12f, 0.08f, 1.0f);
        float tailU = Mth.clamp(slamSweep * 1.12f - 0.68f, 0.0f, headU - 0.06f);
        float alpha = Mth.clamp(sample.intensity(), 0f, 1f);
        int segs = detail >= 0.7f ? 22 : 12;
        Vec3 rel = sample.root().subtract(camera);

        pose.pushPose();
        try {
            pose.translate(rel.x, rel.y, rel.z);
            pose.mulPose(Axis.YP.rotation(yaw));
            pose.mulPose(Axis.XP.rotation(aimPitch));
            PathRibbon.emit(vc, pose.last().pose(), segs, 1.0, 1.0, fraction -> {
                double u = Mth.lerp(fraction, tailU, headU);
                double pitch = Math.toRadians(112.0 - 134.0 * u);
                Vec3 radial = new Vec3(0.0, Math.sin(pitch), Math.cos(pitch));
                double wake = Math.pow(fraction, 1.25) * Math.sin(Math.PI * Math.min(1.0, 0.15 + 0.85 * fraction));
                double width = 0.22 + 0.38 * fraction;
                float a = (float) (wake * alpha * 0.90);
                return new PathRibbon.Section(
                        new PathRibbon.Edge(radial.scale(2.05 - width), HAMMER_EDGE, a * 0.25f),
                        new PathRibbon.Edge(radial.scale(2.05), HAMMER_CORE, a));
            });
        } finally {
            pose.popPose();
        }
    }

    /** 服务端确认满蓄战锤重击（HEAVY_STRIKE）同步后，在首次观测锁定的世界落点绘制有界震地冲击环。 */
    private static void drawConfirmedHammerShockwaves(ClientLevel level, PoseStack pose, EnergyGeometry.Sink vc,
                                                      Vec3 camera, long now, float partialTick) {
        SHOCKWAVE_LATCHES.entrySet().removeIf(entry -> now - entry.getValue().startGameTime() > 20L);
        for (Player player : level.players()) {
            ActionController ctrl = ActionNetwork.clientController(player);
            if (ctrl == null) {
                continue;
            }
            ActionInstance active = ctrl.active(ActionChannel.MAIN_HAND);
            if (active == null || active.isExpired(now)
                    || !active.spec().id().equals(ActionBuiltins.FORGED_WARHAMMER_SLAM.id())
                    || active.variant() != 1) {
                continue;
            }
            double age = active.age(now, partialTick);
            if (age < 0.0 || age > 10.0) {
                continue;
            }
            ShockwaveLatch latch = SHOCKWAVE_LATCHES.get(player.getId());
            if (latch == null || latch.startGameTime() != active.startGameTime()) {
                Vec3 look = Vec3.directionFromRotation(0f, player.getYRot()).normalize();
                Vec3 lockedImpact = player.getPosition(partialTick).add(look.scale(1.65)).add(0.0, 0.08, 0.0);
                latch = new ShockwaveLatch(active.startGameTime(), lockedImpact);
                if (SHOCKWAVE_LATCHES.size() >= 64) {
                    SHOCKWAVE_LATCHES.clear();
                }
                SHOCKWAVE_LATCHES.put(player.getId(), latch);
            }
            Vec3 impactPos = latch.impactPos();
            float detail = ClientVisualBudget.detailScale(level, impactPos);
            if (detail <= 0f) {
                continue;
            }
            float t = (float) Mth.clamp(age / 10.0, 0.0, 1.0);
            float fade = (1f - t) * (1f - t);
            float outer = 0.55f + 2.25f * (1f - (1f - t) * (1f - t));
            float inner = Math.max(0.08f, outer - 0.36f * (1f - 0.45f * t));
            int segs = detail >= 0.7f ? 32 : 18;
            Vec3 rel = impactPos.subtract(camera);

            pose.pushPose();
            try {
                pose.translate(rel.x, rel.y, rel.z);
                pose.mulPose(Axis.XP.rotationDegrees(90f));
                var m = pose.last().pose();
                EnergyGeometry.ringBand(vc, m, inner, outer, segs, 0f, 360f,
                        fade * 0.90f, fade * 0.12f,
                        red(HAMMER_EDGE), green(HAMMER_EDGE), blue(HAMMER_EDGE));
                EnergyGeometry.ringBand(vc, m, outer * 0.42f, outer * 0.56f, segs, 0f, 360f,
                        fade * 0.78f, fade * 0.08f,
                        red(HAMMER_CORE), green(HAMMER_CORE), blue(HAMMER_CORE));
            } finally {
                pose.popPose();
            }
        }
    }

    private static float red(int rgb) {
        return ((rgb >> 16) & 0xFF) / 255f;
    }

    private static float green(int rgb) {
        return ((rgb >> 8) & 0xFF) / 255f;
    }

    private static float blue(int rgb) {
        return (rgb & 0xFF) / 255f;
    }
}
