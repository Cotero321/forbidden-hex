package com.example.akaishi.forbidden.action.client.preview;

import com.example.akaishi.forbidden.action.client.cue.ActionCueDispatcher;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionCue;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.action.core.ActionTimelineProfile;
import com.example.akaishi.forbidden.action.core.ActionWindow;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRoyalDuelShape;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.preview.FxPreviewScene;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
import com.example.akaishi.forbidden.visual.api.timeline.FxCurve;
import com.example.akaishi.forbidden.weapon.ForgedWeaponActions;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;

/**
 * 动作框架开发期本地预览场景（实现 {@link FxPreviewScene}，接入 {@code FxStudio.openPreview} 与 {@code /fh_vfx_preview action}）。
 *
 * <p>严格遵守本体视觉与预览合同：
 * <ul>
 *   <li>构造时仅快照 {@link ActionSpec} 与固定世界锚点，绝不持有活动实体、世界或缓冲引用；</li>
 *   <li>{@link #draw} 严格只读，不推进游戏时间、不修改实体状态、不触发玩法事件；</li>
 *   <li>通过通用 {@link FxPreviewScene.Editor} 暴露 {@code rate} / {@code offset} / {@code scale} / {@code guides}，
 *       不触碰 {@code FxStudio.curveEdit} 对 {@code StarTide} 的专用硬编码；</li>
 *   <li>针对 ForbiddenHex 项目专项绘制：阿盖托洛丝王庭招式直接按 {@link AgaitolosRoyalDuelShape} 单一真源
 *       渲染真实扇环/矩形走廊判定区，锻造武器按剑/矛/战锤节奏渲染空间挥击弧与震地环，其余动作提供通用阶段标尺与冲击脉冲。</li>
 * </ul>
 */
public final class ActionPreviewScene implements FxPreviewScene {
    private static final int COLOR_WINDUP = 0x86ECEA;
    private static final int COLOR_ACTIVE = 0xFF7A59;
    private static final int COLOR_IMPACT = 0xFFF3C4;
    private static final int COLOR_CANCEL = 0x7CF0BD;
    private static final int COLOR_RECOVERY = 0x9B7CEB;
    private static final int COLOR_BASE_RING = 0x3D526B;
    private static final int COLOR_CUE_VFX = 0x38BDF8;
    private static final int COLOR_CUE_PARTICLE = 0xF59E0B;
    private static final int COLOR_CUE_FEEDBACK = 0xF43F5E;

    private static final FxCurve SWING_ARC_EASE = FxCurve.of(
            new FxCurve.Key(0f, 0f, FxCurve.Ease.IN),
            new FxCurve.Key(0.45f, 0.25f, FxCurve.Ease.OUT),
            new FxCurve.Key(0.75f, 1.0f, FxCurve.Ease.SMOOTH),
            new FxCurve.Key(1.0f, 1.0f, FxCurve.Ease.LINEAR));

    private final ActionSpec spec;
    private final String sceneId;
    private final Vec3 origin;
    private final Vec3 forward;
    private final Vec3 side;
    private final float yawRadians;

    private int ratePercent = ActionTimelineProfile.DEFAULT_RATE_PERCENT;
    private int offsetTicks = 0;
    private int scalePercent = ActionTimelineProfile.DEFAULT_SCALE_PERCENT;
    private int guides = 1;
    private int cuesEnabled = 1;
    private float lastSampledAge = 0f;
    private float lastCueTickAge = -1f;
    private final ArrayDeque<int[]> undoStack = new ArrayDeque<>();

    public ActionPreviewScene(ActionSpec spec, Vec3 origin, Vec3 lookDirection) {
        this.spec = Objects.requireNonNull(spec, "spec");
        this.sceneId = ActionTimelineProfile.previewSceneId(spec.id());
        this.origin = Objects.requireNonNull(origin, "origin");
        Vec3 horizontal = lookDirection == null ? new Vec3(0.0, 0.0, 1.0) : new Vec3(lookDirection.x, 0.0, lookDirection.z);
        if (horizontal.lengthSqr() < 1.0E-4) {
            horizontal = new Vec3(0.0, 0.0, 1.0);
        }
        this.forward = horizontal.normalize();
        this.side = new Vec3(this.forward.z, 0.0, -this.forward.x);
        // 局部 +Z 对齐 forward，局部 +X 对齐 side（右向），与 AgaitolosRoyalDuelShape (along, side) 同右手/平面系
        this.yawRadians = (float) Math.atan2(this.forward.x, this.forward.z);
    }

    public static ActionPreviewScene create(ActionSpec spec, Vec3 anchorPos, Vec3 lookDirection) {
        return new ActionPreviewScene(spec, anchorPos, lookDirection);
    }

    public ActionSpec spec() {
        return spec;
    }

    @Override
    public String id() {
        return sceneId;
    }

    @Override
    public int duration() {
        return spec.durationTicks();
    }

    @Override
    public void tick(ClientLevel level, int age) {
        if (level == null || cuesEnabled == 0 || ActionTimelineProfile.effectiveCues(spec).isEmpty()) {
            return;
        }
        float sampled = ActionTimelineProfile.sampleAge(age, ratePercent, offsetTicks, spec.durationTicks());
        if (sampled < lastCueTickAge) {
            lastCueTickAge = -1f;
        }
        if (sampled > lastCueTickAge) {
            float scale = scalePercent * 0.01f;
            for (ActionCue cue : ActionTimelineProfile.cuesBetween(spec, lastCueTickAge, sampled)) {
                ActionCueDispatcher.firePreviewCue(level, cue, origin, forward, scale);
            }
            lastCueTickAge = sampled;
        }
    }

    @Override
    public void clear() {
        undoStack.clear();
        lastCueTickAge = -1f;
    }

    @Override
    public String diagnostics() {
        return ActionTimelineProfile.formatDiagnostics(spec, lastSampledAge, ratePercent, offsetTicks);
    }

    @Override
    public Editor editor() {
        return new Editor() {
            @Override
            public List<Parameter> parameters() {
                return List.of(
                        new Parameter("rate", ratePercent,
                                ActionTimelineProfile.MIN_RATE_PERCENT, ActionTimelineProfile.MAX_RATE_PERCENT, 25),
                        new Parameter("offset", offsetTicks,
                                ActionTimelineProfile.MIN_OFFSET_TICKS, ActionTimelineProfile.MAX_OFFSET_TICKS, 1),
                        new Parameter("scale", scalePercent,
                                ActionTimelineProfile.MIN_SCALE_PERCENT, ActionTimelineProfile.MAX_SCALE_PERCENT, 10),
                        new Parameter("guides", guides, 0, 1, 1),
                        new Parameter("cues", cuesEnabled, 0, 1, 1));
            }

            @Override
            public boolean adjust(String id, int direction) {
                if (direction == 0) {
                    return false;
                }
                for (Parameter parameter : parameters()) {
                    if (parameter.id().equals(id)) {
                        return set(id, parameter.value() + direction * parameter.step());
                    }
                }
                return false;
            }

            @Override
            public boolean set(String id, int value) {
                int nextRate = "rate".equals(id)
                        ? Mth.clamp(value, ActionTimelineProfile.MIN_RATE_PERCENT, ActionTimelineProfile.MAX_RATE_PERCENT)
                        : ratePercent;
                int nextOffset = "offset".equals(id)
                        ? Mth.clamp(value, ActionTimelineProfile.MIN_OFFSET_TICKS, ActionTimelineProfile.MAX_OFFSET_TICKS)
                        : offsetTicks;
                int nextScale = "scale".equals(id)
                        ? Mth.clamp(value, ActionTimelineProfile.MIN_SCALE_PERCENT, ActionTimelineProfile.MAX_SCALE_PERCENT)
                        : scalePercent;
                int nextGuides = "guides".equals(id) ? Mth.clamp(value, 0, 1) : guides;
                int nextCues = "cues".equals(id) ? Mth.clamp(value, 0, 1) : cuesEnabled;
                if (nextRate == ratePercent && nextOffset == offsetTicks
                        && nextScale == scalePercent && nextGuides == guides && nextCues == cuesEnabled) {
                    return false;
                }
                pushUndo();
                ratePercent = nextRate;
                offsetTicks = nextOffset;
                scalePercent = nextScale;
                guides = nextGuides;
                cuesEnabled = nextCues;
                lastCueTickAge = -1f;
                return true;
            }

            @Override
            public boolean undo() {
                if (undoStack.isEmpty()) {
                    return false;
                }
                int[] prev = undoStack.pop();
                ratePercent = prev[0];
                offsetTicks = prev[1];
                scalePercent = prev[2];
                guides = prev[3];
                cuesEnabled = prev.length > 4 ? prev[4] : 1;
                lastCueTickAge = -1f;
                return true;
            }

            @Override
            public boolean reset() {
                if (ratePercent == ActionTimelineProfile.DEFAULT_RATE_PERCENT
                        && offsetTicks == 0
                        && scalePercent == ActionTimelineProfile.DEFAULT_SCALE_PERCENT
                        && guides == 1 && cuesEnabled == 1) {
                    return false;
                }
                pushUndo();
                ratePercent = ActionTimelineProfile.DEFAULT_RATE_PERCENT;
                offsetTicks = 0;
                scalePercent = ActionTimelineProfile.DEFAULT_SCALE_PERCENT;
                guides = 1;
                cuesEnabled = 1;
                lastCueTickAge = -1f;
                return true;
            }
        };
    }

    private void pushUndo() {
        if (undoStack.size() >= 32) {
            undoStack.removeLast();
        }
        undoStack.push(new int[]{ratePercent, offsetTicks, scalePercent, guides, cuesEnabled});
    }

    @Override
    public void draw(VisualPipelineFrame frame, MultiBufferSource.BufferSource buffer, float age) {
        if (frame == null || buffer == null || !Float.isFinite(age) || age < 0f || age > duration()) {
            return;
        }
        float detail = ClientVisualBudget.detailScale(frame.level(), origin);
        if (detail <= 0f) {
            return;
        }

        float sampled = ActionTimelineProfile.sampleAge(age, ratePercent, offsetTicks, spec.durationTicks());
        lastSampledAge = sampled;
        float progress = Mth.clamp(sampled / spec.durationTicks(), 0f, 1f);
        ActionTimelineProfile.Phase phase = ActionTimelineProfile.classifyPhase(spec, sampled);
        float impactPulse = ActionTimelineProfile.impactPulse(spec, sampled, 2.25f);
        int phaseColor = colorForPhase(phase);
        float scale = scalePercent * 0.01f;

        VertexConsumer vc = buffer.getBuffer(VisualRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
        PoseStack pose = frame.poseStack();
        Vec3 relative = origin.subtract(frame.camera().getPosition());

        pose.pushPose();
        try {
            pose.translate(relative.x, relative.y + 0.06, relative.z);
            pose.mulPose(Axis.YP.rotation(yawRadians));
            pose.scale(scale, scale, scale);

            if (guides != 0) {
                drawTimelineDial(pose, vc, sampled, progress, phaseColor, impactPulse, detail);
                drawOriginGuides(pose, vc, phaseColor);
            }
            drawSpecializedGeometry(pose, vc, sampled, progress, phaseColor, impactPulse, detail);
        } finally {
            pose.popPose();
        }
    }

    /** 地面 360° 动作时间轴标尺：底环 + Active/Cancel 窗口弧 + 实时游标 + 命中帧刻度点。 */
    private void drawTimelineDial(PoseStack pose, VertexConsumer vc, float sampled, float progress,
                                  int phaseColor, float impactPulse, float detail) {
        int segs = detail >= 0.7f ? 48 : 28;
        pose.pushPose();
        try {
            pose.mulPose(Axis.XP.rotationDegrees(90f));
            var m = pose.last().pose();
            // 底座全环
            EnergyGeometry.ringBand(vc, m, 1.02f, 1.10f, segs, 0f, 360f,
                    0.35f, 0.25f, red(COLOR_BASE_RING), green(COLOR_BASE_RING), blue(COLOR_BASE_RING));
            // ActiveWindow 高亮区
            drawWindowArc(vc, m, spec.activeWindow(), 1.12f, 1.24f, segs, COLOR_ACTIVE, 0.72f);
            // CancelWindow 高亮区
            drawWindowArc(vc, m, spec.cancelWindow(), 0.90f, 0.99f, segs, COLOR_CANCEL, 0.65f);
            // 当前已走进度弧
            if (progress > 0.002f) {
                EnergyGeometry.ringBand(vc, m, 1.03f, 1.11f, segs, -90f, 360f * progress,
                        0.92f, 0.85f, red(phaseColor), green(phaseColor), blue(phaseColor));
            }
            // 唯一命中帧刻度标记与脉冲绽放
            for (int i = 0; i < spec.impactCount(); i++) {
                float tick = spec.impactTick(i);
                float angleDeg = -90f + 360f * (tick / spec.durationTicks());
                float dist = Math.abs(sampled - tick);
                float glow = dist < 2.25f ? 1f : 0.65f;
                EnergyGeometry.ringBand(vc, m, 0.96f, 1.32f, segs, angleDeg - 2.5f, 5f,
                        glow, glow, red(COLOR_IMPACT), green(COLOR_IMPACT), blue(COLOR_IMPACT));
            }
            // 四合一 Cue 编排轨刻度标记（外环：青=VFX / 金=GPU粒子 / 绯=镜头与顿帧；即时反映 /reload 热覆盖）
            for (ActionCue cue : ActionTimelineProfile.effectiveCues(spec)) {
                float tick = cue.tick();
                float angleDeg = -90f + 360f * (tick / spec.durationTicks());
                int c = switch (cue.kind()) {
                    case VISUAL_EFFECT -> COLOR_CUE_VFX;
                    case GPU_PARTICLE -> COLOR_CUE_PARTICLE;
                    case SOUND, CAMERA_IMPULSE, HITSTOP -> COLOR_CUE_FEEDBACK;
                };
                float glow = Math.abs(sampled - tick) < 1.8f ? 1f : 0.7f;
                EnergyGeometry.ringBand(vc, m, 1.28f, 1.42f, segs, angleDeg - 1.8f, 3.6f,
                        glow, glow, red(c), green(c), blue(c));
            }
            if (impactPulse > 0.01f) {
                float r = 0.25f + (1f - impactPulse) * 1.45f;
                EnergyGeometry.ringBand(vc, m, Math.max(0.05f, r - 0.14f), r, segs, 0f, 360f,
                        impactPulse * 0.95f, 0.1f, red(COLOR_IMPACT), green(COLOR_IMPACT), blue(COLOR_IMPACT));
                EnergyGeometry.disc(vc, m, 0.42f * impactPulse, 24, impactPulse * 0.85f, 0f,
                        red(COLOR_IMPACT), green(COLOR_IMPACT), blue(COLOR_IMPACT));
            }
        } finally {
            pose.popPose();
        }
    }

    private void drawWindowArc(VertexConsumer vc, org.joml.Matrix4f m, ActionWindow window,
                               float rInner, float rOuter, int segs, int color, float alpha) {
        if (window == null || window.isEmpty()) {
            return;
        }
        float startAngle = -90f + 360f * ((float) window.startTick() / spec.durationTicks());
        float span = 360f * ((float) (window.endTick() - window.startTick()) / spec.durationTicks());
        if (span <= 0.5f) {
            return;
        }
        EnergyGeometry.ringBand(vc, m, rInner, rOuter, segs, startAngle, span,
                alpha, alpha * 0.6f, red(color), green(color), blue(color));
    }

    /** 绘制锚点中心柱与局部 +Z 前方朝向基准矢。 */
    private void drawOriginGuides(PoseStack pose, VertexConsumer vc, int phaseColor) {
        var m = pose.last().pose();
        // 锚点竖轴
        EnergyGeometry.texturedRibbon(vc, m,
                0f, 1f, 0f, 1f, 0f, 0f,
                0.75f, 0.025f, 0.45f, red(phaseColor), green(phaseColor), blue(phaseColor));
        // 前方朝向轴（沿 +Z 伸出 1.6 格）
        pose.pushPose();
        try {
            pose.translate(0f, 0.05f, 0.8f);
            EnergyGeometry.texturedRibbon(vc, pose.last().pose(),
                    0f, 0f, 1f, 1f, 0f, 0f,
                    0.8f, 0.03f, 0.55f, red(COLOR_WINDUP), green(COLOR_WINDUP), blue(COLOR_WINDUP));
        } finally {
            pose.popPose();
        }
    }

    /** 按具体动作类型绘制专项空间判定区与运动轨迹。 */
    private void drawSpecializedGeometry(PoseStack pose, VertexConsumer vc, float sampled, float progress,
                                         int phaseColor, float impactPulse, float detail) {
        String clip = spec.animationClip() == null ? "" : spec.animationClip();
        switch (clip) {
            case "q_sweep" -> drawRoyalSector(pose, vc,
                    (float) AgaitolosRoyalDuelShape.SWEEP_INNER, (float) AgaitolosRoyalDuelShape.MAX_REACH,
                    (float) -AgaitolosRoyalDuelShape.SWEEP_HALF_ANGLE, (float) AgaitolosRoyalDuelShape.SWEEP_HALF_ANGLE,
                    sampled, progress, phaseColor, impactPulse, detail);
            case "q_hook" -> drawRoyalSector(pose, vc,
                    (float) AgaitolosRoyalDuelShape.HOOK_INNER, (float) AgaitolosRoyalDuelShape.HOOK_OUTER,
                    (float) AgaitolosRoyalDuelShape.HOOK_MIN_ANGLE, (float) AgaitolosRoyalDuelShape.HOOK_MAX_ANGLE,
                    sampled, progress, phaseColor, impactPulse, detail);
            case "q_chop" -> drawRoyalCorridor(pose, vc,
                    (float) AgaitolosRoyalDuelShape.MAX_REACH, (float) AgaitolosRoyalDuelShape.CHOP_HALF_WIDTH,
                    true, sampled, progress, phaseColor, impactPulse, detail);
            case "q_thrust" -> drawRoyalCorridor(pose, vc,
                    (float) AgaitolosRoyalDuelShape.MAX_REACH, (float) AgaitolosRoyalDuelShape.THRUST_HALF_WIDTH,
                    false, sampled, progress, phaseColor, impactPulse, detail);
            default -> {
                ForgedWeaponActions.Template template = ForgedWeaponActions.template(spec);
                if (template == null) {
                    drawGenericChannelArc(pose, vc, spec.channel(), progress, phaseColor, impactPulse, detail);
                    return;
                }
                switch (template.pose()) {
                    case SLASH -> drawWeaponSlashArc(pose, vc, 2.25f, -72f, 72f, 0.35f, progress, phaseColor, impactPulse, detail);
                    case THRUST -> drawRoyalCorridor(pose, vc, 3.1f, 0.32f, false, sampled, progress, phaseColor, impactPulse, detail);
                    case SLAM -> drawWarhammerSlam(pose, vc, sampled, progress, phaseColor, impactPulse, detail);
                }
            }
        }
    }

    /** 阿盖托洛丝扇环判定区 + 扫掠镰刀轨迹（坐标系与 AgaitolosRoyalDuelShape 逐度一致）。 */
    private void drawRoyalSector(PoseStack pose, VertexConsumer vc, float rInner, float rOuter,
                                 float minBearingDeg, float maxBearingDeg, float sampled, float progress,
                                 int phaseColor, float impactPulse, float detail) {
        int segs = detail >= 0.7f ? 40 : 22;
        float alpha = guides != 0 ? (0.32f + 0.52f * impactPulse) : (0.18f + 0.55f * impactPulse);
        // 平面扇环（局部 XZ 平面：bearing=0 沿 +Z，bearing>0 沿 +X）
        pose.pushPose();
        try {
            pose.translate(0f, 0.03f, 0f);
            pose.mulPose(Axis.XP.rotationDegrees(90f));
            // XP +90° 后，原局部 XY 平面落入 XZ：(cos a, sin a) -> (cos a, 0, sin a)，所以 bearing=0 (+Z) 对应 a=90°，
            // bearing 增向 +X 时 a 递减：a = 90 - bearing
            float arcStart = 90f - maxBearingDeg;
            float arcSpan = maxBearingDeg - minBearingDeg;
            var m = pose.last().pose();
            EnergyGeometry.ringBand(vc, m, rInner, rOuter, segs, arcStart, arcSpan,
                    alpha * 0.45f, alpha, red(phaseColor), green(phaseColor), blue(phaseColor));
            // 外缘边界高亮线
            EnergyGeometry.ringBand(vc, m, rOuter - 0.05f, rOuter + 0.02f, segs, arcStart, arcSpan,
                    0.9f, 0.9f, red(COLOR_IMPACT), green(COLOR_IMPACT), blue(COLOR_IMPACT));
        } finally {
            pose.popPose();
        }
        drawWeaponSlashArc(pose, vc, (rInner + rOuter) * 0.52f, minBearingDeg, maxBearingDeg,
                0.15f, progress, phaseColor, impactPulse, detail);
    }

    /** 阿盖托洛丝纵劈/突刺长廊判定区（沿 +Z 伸出 reach，宽 ±halfWidth）。 */
    private void drawRoyalCorridor(PoseStack pose, VertexConsumer vc, float reach, float halfWidth,
                                   boolean verticalChop, float sampled, float progress,
                                   int phaseColor, float impactPulse, float detail) {
        float alpha = 0.30f + 0.58f * impactPulse;
        pose.pushPose();
        try {
            pose.translate(0f, 0.04f, reach * 0.5f);
            EnergyGeometry.texturedRibbon(vc, pose.last().pose(),
                    0f, 0f, 1f, 1f, 0f, 0f,
                    reach * 0.5f, halfWidth, alpha,
                    red(phaseColor), green(phaseColor), blue(phaseColor));
        } finally {
            pose.popPose();
        }

        float sweep = SWING_ARC_EASE.value(progress);
        if (verticalChop) {
            // 竖向高举下劈弧光（在 YZ 平面内从头顶劈向正前方）
            int segs = detail >= 0.7f ? 28 : 16;
            Vec3 pivot = new Vec3(0.0, 1.35, 0.25);
            PathRibbon.emit(vc, pose.last().pose(), segs, Math.max(0.05, sweep), 1.0, fraction -> {
                double pitch = Math.toRadians(125.0 - 145.0 * fraction);
                Vec3 dir = new Vec3(0.0, Math.sin(pitch), Math.cos(pitch));
                double taper = Math.sin(Math.PI * fraction);
                double outer = reach * 0.85;
                double inner = outer - (0.28 + 0.35 * taper);
                float a = (float) (taper * (0.45 + 0.55 * impactPulse));
                return new PathRibbon.Section(
                        new PathRibbon.Edge(pivot.add(dir.scale(inner)), phaseColor, a * 0.25f),
                        new PathRibbon.Edge(pivot.add(dir.scale(outer)), COLOR_IMPACT, a));
            });
        } else {
            // 水平贯穿突刺光矛（随进度由后拉前刺至满程）
            float tipZ = Mth.lerp(sweep, -0.35f, reach);
            float halfLen = Math.max(0.35f, reach * 0.38f * (0.5f + 0.5f * sweep));
            pose.pushPose();
            try {
                pose.translate(0f, 1.25f, tipZ - halfLen);
                var m = pose.last().pose();
                float beamAlpha = 0.45f + 0.55f * impactPulse;
                EnergyGeometry.texturedRibbon(vc, m, 0f, 0f, 1f, 1f, 0f, 0f,
                        halfLen, 0.14f + 0.10f * impactPulse, beamAlpha,
                        red(COLOR_IMPACT), green(COLOR_IMPACT), blue(COLOR_IMPACT));
                EnergyGeometry.texturedRibbon(vc, m, 0f, 0f, 1f, 0f, 1f, 0f,
                        halfLen, 0.14f + 0.10f * impactPulse, beamAlpha,
                        red(phaseColor), green(phaseColor), blue(phaseColor));
            } finally {
                pose.popPose();
            }
        }
    }

    /** 锻造战锤高举重砸轨迹 + 命中帧双层震地冲击环。 */
    private void drawWarhammerSlam(PoseStack pose, VertexConsumer vc, float sampled, float progress,
                                   int phaseColor, float impactPulse, float detail) {
        drawRoyalCorridor(pose, vc, 2.5f, 0.55f, true, sampled, progress, phaseColor, impactPulse, detail);
        if (impactPulse > 0.01f) {
            int segs = detail >= 0.7f ? 36 : 20;
            pose.pushPose();
            try {
                pose.translate(0f, 0.08f, 1.85f);
                pose.mulPose(Axis.XP.rotationDegrees(90f));
                var m = pose.last().pose();
                float rOuter = 0.55f + (1f - impactPulse) * 2.15f;
                EnergyGeometry.ringBand(vc, m, Math.max(0.05f, rOuter - 0.32f), rOuter, segs, 0f, 360f,
                        impactPulse * 0.92f, 0.05f, red(COLOR_ACTIVE), green(COLOR_ACTIVE), blue(COLOR_ACTIVE));
                EnergyGeometry.disc(vc, m, 0.65f * impactPulse, segs, impactPulse * 0.75f, 0f,
                        red(COLOR_IMPACT), green(COLOR_IMPACT), blue(COLOR_IMPACT));
            } finally {
                pose.popPose();
            }
        }
    }

    /** 水平/倾斜挥击刀光带（用于剑、王庭镰刀与通用动作）。 */
    private void drawWeaponSlashArc(PoseStack pose, VertexConsumer vc, float radius,
                                    float startBearingDeg, float endBearingDeg, float tilt,
                                    float progress, int phaseColor, float impactPulse, float detail) {
        int segs = detail >= 0.7f ? 32 : 18;
        double head = Math.max(0.05, SWING_ARC_EASE.value(progress));
        Vec3 pivot = new Vec3(0.0, 1.25, 0.0);
        PathRibbon.emit(vc, pose.last().pose(), segs, head, 1.0, fraction -> {
            double bearing = Math.toRadians(Mth.lerp((float) fraction, startBearingDeg, endBearingDeg));
            double x = Math.sin(bearing);
            double z = Math.cos(bearing);
            double y = Math.sin(bearing) * tilt;
            Vec3 radial = new Vec3(x, y, z).normalize();
            double taper = Math.sin(Math.PI * fraction);
            double width = 0.14 + 0.36 * taper;
            float alpha = (float) (taper * (0.40 + 0.58 * impactPulse));
            return new PathRibbon.Section(
                    new PathRibbon.Edge(pivot.add(radial.scale(Math.max(0.2, radius - width))), phaseColor, alpha * 0.2f),
                    new PathRibbon.Edge(pivot.add(radial.scale(radius)), COLOR_IMPACT, alpha));
        });
    }

    private void drawGenericChannelArc(PoseStack pose, VertexConsumer vc, ActionChannel channel,
                                       float progress, int phaseColor, float impactPulse, float detail) {
        float radius = switch (channel) {
            case FULL_BODY -> 2.15f;
            case UPPER_BODY -> 1.75f;
            case MAIN_HAND, OFF_HAND -> 1.55f;
            case FACE -> 1.15f;
        };
        float span = channel == ActionChannel.FACE ? 45f : 70f;
        drawWeaponSlashArc(pose, vc, radius, -span, span, 0.2f, progress, phaseColor, impactPulse, detail);
    }

    private static int colorForPhase(ActionTimelineProfile.Phase phase) {
        return switch (phase) {
            case WINDUP -> COLOR_WINDUP;
            case ACTIVE -> COLOR_ACTIVE;
            case IMPACT -> COLOR_IMPACT;
            case CANCEL -> COLOR_CANCEL;
            case RECOVERY -> COLOR_RECOVERY;
        };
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
