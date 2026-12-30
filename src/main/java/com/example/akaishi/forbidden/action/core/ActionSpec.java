package com.example.akaishi.forbidden.action.core;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 不可变动作规格：统一描述玩家武器/法术动作与 BOSS/实体技能的时长、通道、优先级、唯一命中帧、取消窗口与四合一表现提示轨（{@link ActionCue}）。
 */
public final class ActionSpec {
    public static final int MIN_DURATION_TICKS = 1;
    public static final int MAX_DURATION_TICKS = 1200;
    public static final int MAX_IMPACT_MARKERS = 32;
    public static final int MAX_CUES = 32;

    private final ResourceLocation id;
    private final ActionChannel channel;
    private final int priority;
    private final int durationTicks;
    private final int[] impactTicks;
    private final ActionWindow activeWindow;
    private final ActionWindow cancelWindow;
    private final int interruptFlags;
    @Nullable
    private final String animationClip;
    private final List<ActionCue> cues;

    private ActionSpec(Builder b) {
        this.id = Objects.requireNonNull(b.id, "id");
        this.channel = Objects.requireNonNull(b.channel, "channel");
        this.priority = b.priority;
        if (b.durationTicks < MIN_DURATION_TICKS || b.durationTicks > MAX_DURATION_TICKS) {
            throw new IllegalArgumentException("Action duration out of range [1, 1200]: " + b.durationTicks);
        }
        this.durationTicks = b.durationTicks;
        if (b.impactTicks.length > MAX_IMPACT_MARKERS) {
            throw new IllegalArgumentException("Too many impact markers (max 32): " + b.impactTicks.length);
        }
        int[] sorted = Arrays.copyOf(b.impactTicks, b.impactTicks.length);
        Arrays.sort(sorted);
        for (int i = 0; i < sorted.length; i++) {
            if (sorted[i] < 0 || sorted[i] > durationTicks) {
                throw new IllegalArgumentException("Impact tick out of range [0, " + durationTicks + "]: " + sorted[i]);
            }
            if (i > 0 && sorted[i] == sorted[i - 1]) {
                throw new IllegalArgumentException("Duplicate impact tick: " + sorted[i]);
            }
        }
        this.impactTicks = sorted;
        this.activeWindow = Objects.requireNonNull(b.activeWindow, "activeWindow");
        this.cancelWindow = Objects.requireNonNull(b.cancelWindow, "cancelWindow");
        if (this.activeWindow.endTick() > durationTicks || this.cancelWindow.endTick() > durationTicks) {
            throw new IllegalArgumentException("Window exceeds action duration " + durationTicks);
        }
        this.interruptFlags = b.interruptFlags;
        this.animationClip = b.animationClip;
        if (b.cues.size() > MAX_CUES) {
            throw new IllegalArgumentException("Too many action cues (max " + MAX_CUES + "): " + b.cues.size());
        }
        List<ActionCue> sortedCues = new ArrayList<>(b.cues.size());
        for (ActionCue cue : b.cues) {
            Objects.requireNonNull(cue, "cue");
            if (cue.tick() > durationTicks) {
                throw new IllegalArgumentException("ActionCue tick " + cue.tick() + " exceeds duration " + durationTicks);
            }
            sortedCues.add(cue);
        }
        sortedCues.sort(Comparator.comparingInt(ActionCue::tick));
        this.cues = List.copyOf(sortedCues);
    }

    public static Builder builder(ResourceLocation id, ActionChannel channel, int durationTicks) {
        return new Builder(id, channel, durationTicks);
    }

    public ResourceLocation id() {
        return id;
    }

    public ActionChannel channel() {
        return channel;
    }

    public int priority() {
        return priority;
    }

    public int durationTicks() {
        return durationTicks;
    }

    public int impactCount() {
        return impactTicks.length;
    }

    public int impactTick(int index) {
        return impactTicks[index];
    }

    public int[] impactTicksCopy() {
        return Arrays.copyOf(impactTicks, impactTicks.length);
    }

    public ActionWindow activeWindow() {
        return activeWindow;
    }

    public ActionWindow cancelWindow() {
        return cancelWindow;
    }

    public int interruptFlags() {
        return interruptFlags;
    }

    @Nullable
    public String animationClip() {
        return animationClip;
    }

    public List<ActionCue> cues() {
        return cues;
    }

    public int cueCount() {
        return cues.size();
    }

    public ActionCue cue(int index) {
        return cues.get(index);
    }

    /** 仅供同源重复注册核对。运行中的实例和替换前置条件仍按对象身份判断。 */
    boolean sameDefinition(ActionSpec other) {
        return this == other || (id.equals(other.id) && channel == other.channel
                && priority == other.priority && durationTicks == other.durationTicks
                && Arrays.equals(impactTicks, other.impactTicks)
                && activeWindow.equals(other.activeWindow) && cancelWindow.equals(other.cancelWindow)
                && interruptFlags == other.interruptFlags && Objects.equals(animationClip, other.animationClip)
                && cues.equals(other.cues));
    }

    public static final class Builder {
        private final ResourceLocation id;
        private final ActionChannel channel;
        private final int durationTicks;
        private int priority = 400;
        private int[] impactTicks = new int[0];
        private ActionWindow activeWindow = ActionWindow.EMPTY;
        private ActionWindow cancelWindow = ActionWindow.EMPTY;
        private int interruptFlags = ActionInterruptPolicy.DEFAULT_COMBAT;
        @Nullable
        private String animationClip;
        private final List<ActionCue> cues = new ArrayList<>();

        private Builder(ResourceLocation id, ActionChannel channel, int durationTicks) {
            this.id = id;
            this.channel = channel;
            this.durationTicks = durationTicks;
        }

        public Builder priority(int priority) {
            this.priority = priority;
            return this;
        }

        public Builder impacts(int... ticks) {
            this.impactTicks = ticks == null ? new int[0] : Arrays.copyOf(ticks, ticks.length);
            return this;
        }

        public Builder activeWindow(int startTick, int endTick) {
            this.activeWindow = new ActionWindow(startTick, endTick);
            return this;
        }

        public Builder cancelWindow(int startTick, int endTick) {
            this.cancelWindow = new ActionWindow(startTick, endTick);
            return this;
        }

        public Builder interruptFlags(int flags) {
            this.interruptFlags = flags;
            return this;
        }

        public Builder animationClip(@Nullable String clip) {
            this.animationClip = clip;
            return this;
        }

        public Builder cue(ActionCue cue) {
            if (cue != null) {
                this.cues.add(cue);
            }
            return this;
        }

        public Builder cues(ActionCue... cues) {
            if (cues != null) {
                for (ActionCue cue : cues) {
                    if (cue != null) {
                        this.cues.add(cue);
                    }
                }
            }
            return this;
        }

        public ActionSpec build() {
            return new ActionSpec(this);
        }
    }
}
