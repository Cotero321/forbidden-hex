package com.example.akaishi.forbidden.action.core;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 动作时间轴只读采样与阶段分类工具（Common 双端安全）。
 *
 * <p>供客户端 {@code ActionPreviewScene} 与服务端 {@code ActionStage3GameTests} 共享，
 * 确保开发预览中的阶段着色、唯一命中帧高亮与 {@code FxPreviewScene} ID 规范完全一致。
 */
public final class ActionTimelineProfile {
    public enum Phase {
        WINDUP,
        ACTIVE,
        IMPACT,
        CANCEL,
        RECOVERY
    }

    public static final int MIN_RATE_PERCENT = 25;
    public static final int MAX_RATE_PERCENT = 200;
    public static final int DEFAULT_RATE_PERCENT = 100;
    public static final int MIN_OFFSET_TICKS = -10;
    public static final int MAX_OFFSET_TICKS = 10;
    public static final int MIN_SCALE_PERCENT = 50;
    public static final int MAX_SCALE_PERCENT = 200;
    public static final int DEFAULT_SCALE_PERCENT = 100;

    private static final float IMPACT_HIGHLIGHT_HALF_WINDOW = 0.75f;

    private ActionTimelineProfile() {
    }

    /** 将动作 {@link ResourceLocation} 转为满足 {@code FxStudio} {@code [a-z0-9_.-]{1,64}} 合同的稳定预览 ID。 */
    public static String previewSceneId(ResourceLocation actionId) {
        Objects.requireNonNull(actionId, "actionId");
        String raw = "action_" + actionId.getPath().toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(Math.min(64, raw.length()));
        for (int i = 0; i < raw.length() && out.length() < 64; i++) {
            char c = raw.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '.' || c == '-';
            out.append(ok ? c : '_');
        }
        return out.isEmpty() ? "action_preview" : out.toString();
    }

    /** 按编辑器倍率（百分比）与偏移（tick）计算只读采样时刻，严格夹取在 {@code [0, durationTicks]}。 */
    public static float sampleAge(float rawAge, int ratePercent, int offsetTicks, int durationTicks) {
        if (!Float.isFinite(rawAge)) {
            return 0f;
        }
        int safeDuration = Math.max(1, durationTicks);
        float rate = Mth.clamp(ratePercent, MIN_RATE_PERCENT, MAX_RATE_PERCENT) * 0.01f;
        int offset = Mth.clamp(offsetTicks, MIN_OFFSET_TICKS, MAX_OFFSET_TICKS);
        return Mth.clamp((rawAge + offset) * rate, 0f, safeDuration);
    }

    /** 判定给定采样时刻在动作规格中所处的逻辑阶段（唯一命中帧优先级最高）。 */
    public static Phase classifyPhase(ActionSpec spec, float sampledAge) {
        Objects.requireNonNull(spec, "spec");
        float age = Float.isFinite(sampledAge) ? sampledAge : 0f;
        for (int i = 0; i < spec.impactCount(); i++) {
            if (Math.abs(age - spec.impactTick(i)) <= IMPACT_HIGHLIGHT_HALF_WINDOW) {
                return Phase.IMPACT;
            }
        }
        if (spec.activeWindow().contains(age)) {
            return Phase.ACTIVE;
        }
        if (spec.cancelWindow().contains(age)) {
            return Phase.CANCEL;
        }
        if (!spec.activeWindow().isEmpty() && age < spec.activeWindow().startTick()) {
            return Phase.WINDUP;
        }
        if (spec.impactCount() > 0 && age < spec.impactTick(0)) {
            return Phase.WINDUP;
        }
        return Phase.RECOVERY;
    }

    /** 返回距离最近唯一命中帧的强度 {@code [0, 1]}，用于预览冲击脉冲闪烁。 */
    public static float impactPulse(ActionSpec spec, float sampledAge, float halfWindowTicks) {
        Objects.requireNonNull(spec, "spec");
        if (!Float.isFinite(sampledAge) || halfWindowTicks <= 0f || spec.impactCount() == 0) {
            return 0f;
        }
        float peak = 0f;
        for (int i = 0; i < spec.impactCount(); i++) {
            float dist = Math.abs(sampledAge - spec.impactTick(i));
            if (dist < halfWindowTicks) {
                float u = 1f - dist / halfWindowTicks;
                peak = Math.max(peak, u * u);
            }
        }
        return peak;
    }

    /** 返回当前生效的动作提示轨（优先数据包热重载覆盖，未覆盖时直返内置 {@link ActionSpec#cues()}）。 */
    public static List<ActionCue> effectiveCues(ActionSpec spec) {
        return ActionCueOverrides.effectiveCues(spec);
    }

    /**
     * 查询采样区间内应触发的有序 {@link ActionCue} 列表：
     * 当 {@code previousAge < 0} 时取闭区间 {@code [0, currentAge]}，否则取半开区间 {@code (previousAge, currentAge]}，
     * 保证每条提示轨在单次动作生命周期内严格触发一次。
     */
    public static List<ActionCue> cuesBetween(ActionSpec spec, float previousAge, float currentAge) {
        Objects.requireNonNull(spec, "spec");
        List<ActionCue> cues = effectiveCues(spec);
        if (cues.isEmpty() || !Float.isFinite(currentAge) || currentAge < 0f) {
            return List.of();
        }
        float prev = Float.isFinite(previousAge) ? previousAge : -1f;
        if (currentAge <= prev) {
            return List.of();
        }
        List<ActionCue> matched = null;
        for (int i = 0; i < cues.size(); i++) {
            ActionCue cue = cues.get(i);
            float t = cue.tick();
            if (t > currentAge) {
                break;
            }
            if ((prev < 0f && t >= 0f) || t > prev) {
                if (matched == null) matched = new ArrayList<>(4);
                matched.add(cue);
            }
        }
        return matched == null ? List.of() : matched;
    }

    /** 格式化紧凑单行诊断字符串，供 {@code FxStudioScreen} 与 {@code /fh_vfx_preview timeline} 展示。 */
    public static String formatDiagnostics(ActionSpec spec, float sampledAge, int ratePercent, int offsetTicks) {
        Phase phase = classifyPhase(spec, sampledAge);
        String clip = spec.animationClip() == null || spec.animationClip().isBlank() ? "-" : spec.animationClip();
        String base = String.format(Locale.ROOT,
                "%s [%s] %.1f/%dt %s x%.2f %+dt clip=%s",
                spec.id().getPath(),
                spec.channel().name(),
                sampledAge,
                spec.durationTicks(),
                phase.name(),
                ratePercent * 0.01f,
                offsetTicks,
                clip);
        int cueCount = effectiveCues(spec).size();
        boolean overridden = ActionCueOverrides.isOverridden(spec.id());
        if (cueCount > 0 || overridden) {
            return base + " cues=" + cueCount + (overridden ? "[OVR]" : "");
        }
        return base;
    }
}
