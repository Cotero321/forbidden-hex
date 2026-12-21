package com.example.akaishi.forbidden.action.entity;

import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionHost;
import com.example.akaishi.forbidden.action.core.ActionInstance;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animatable.model.CoreGeoModel;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.DataTicket;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.core.state.BoneSnapshot;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 通用 GeckoLib 权威时钟动作控制器（抽离自 {@code AgaitolosAnimations.ServerClockController}）。
 *
 * <p>核心能力与优先级固定为：
 * <ol>
 *   <li>过场 {@link CinematicPose}（{@link DataTicket} 覆写）；</li>
 *   <li>死亡 clip（或覆盖通道自动 STOP）；</li>
 *   <li>外部条件抑制（{@link Builder#suppressWhen}，例如阶段转场停面部通道、奇美拉残头停头通道）；</li>
 *   <li>高优阶段切换 / 外部覆写 clip；</li>
 *   <li>绑定 {@link ActionChannel} 中 {@link ActionHost#actionController()} 的活跃动作 clip；</li>
 *   <li>可选的遗留/状态轮询活跃 clip 桥接；</li>
 *   <li>基础 locomotion 循环（地面/悬停 + 待机/移动；返回 {@code null} 则停止该通道控制器）。</li>
 * </ol>
 *
 * <p>内置 {@code resetClock} 标记与 {@code forceAnimationReset()}，并在 {@link #process} 入口先刷新
 * {@code partialTick}，彻底避免 GeckoLib 在 {@code handleAnimationState} 之前调用 {@code adjustTick}
 * 导致的首帧跳变与 1 帧插值滞后；非循环 clip 封顶 {@code length - 0.001}，渲染回调严格只读不改实体状态。
 */
public class ActionGeoController<T extends LivingEntity & GeoEntity & ActionHost> extends AnimationController<T> {
    /** 哨兵起点：表示该 clip 由 SynchedEntityData 状态轮询驱动，首次切入时自动锁存本地游戏时钟。 */
    public static final long STATE_POLLED_START = Long.MIN_VALUE + 1L;

    public record CinematicPose(UUID session, String clip, double tick, int duration) {
    }

    public static final DataTicket<CinematicPose> CINEMATIC_POSE =
            new DataTicket<>("forbidden_hex_action_cinematic", CinematicPose.class);

    /** 接收当帧实时 {@code partialTick} 的只读动作年龄采样器。 */
    @FunctionalInterface
    public interface AgeSampler {
        double sample(float partialTick);
    }

    /** 已解析的待播 clip 描述，包含时钟源与循环语义。 */
    public record ClipSelection(
            String clip,
            double lengthTicks,
            long startGameTime,
            double rate,
            boolean loop,
            @Nullable AgeSampler customAge
    ) {
        public ClipSelection {
            Objects.requireNonNull(clip, "clip");
            if (!Double.isFinite(lengthTicks) || lengthTicks < 0.0) {
                lengthTicks = 0.0;
            }
            if (!loop && lengthTicks < 1.0) {
                lengthTicks = 1.0;
            }
            rate = ActionInstance.sanitizeRate(rate);
        }

        public boolean isStatePolled() {
            return !loop && startGameTime == STATE_POLLED_START && customAge == null;
        }

        public boolean usesNativeLoopClock() {
            return loop && lengthTicks <= 0.0 && customAge == null;
        }

        public static ClipSelection looping(String clip, int lengthTicks) {
            return new ClipSelection(clip, Math.max(1, lengthTicks), 0L, 1.0, true, null);
        }

        public static ClipSelection looping(String clip, double lengthTicks) {
            return new ClipSelection(clip, Math.max(1.0, lengthTicks), 0L, 1.0, true, null);
        }

        /** 交由 GeckoLib 原生烘焙时长循环（适用于模板间动画时长不同的实体，如使魔 0.68s/3.2s/3.8s）。 */
        public static ClipSelection loopingAuto(String clip) {
            return new ClipSelection(clip, 0.0, 0L, 1.0, true, null);
        }

        public static ClipSelection oneShot(String clip, int lengthTicks, long startGameTime, double rate) {
            return new ClipSelection(clip, Math.max(1, lengthTicks), startGameTime, rate, false, null);
        }

        /** 状态轮询式单次动作：切入 clip 时锁存一次本地时钟起点，保持同一状态期间平滑推进不回弹第 0 帧。 */
        public static ClipSelection statePolled(String clip, int lengthTicks, double rate) {
            return new ClipSelection(clip, Math.max(1, lengthTicks), STATE_POLLED_START, rate, false, null);
        }

        public static ClipSelection oneShotWithAge(String clip, int lengthTicks, long startGameTime,
                                                   AgeSampler ageSampler) {
            return new ClipSelection(clip, Math.max(1, lengthTicks), startGameTime, 1.0, false,
                    Objects.requireNonNull(ageSampler, "ageSampler"));
        }

        public static ClipSelection oneShotWithAge(String clip, int lengthTicks, long startGameTime,
                                                   DoubleSupplier ageSupplier) {
            Objects.requireNonNull(ageSupplier, "ageSupplier");
            return new ClipSelection(clip, Math.max(1, lengthTicks), startGameTime, 1.0, false,
                    ignored -> ageSupplier.getAsDouble());
        }
    }

    @FunctionalInterface
    public interface ClipResolver<T> {
        @Nullable
        ClipSelection resolve(T entity, float partialTick);
    }

    private final T entity;
    private final ActionChannel channel;
    private final Map<String, Integer> clipLengths;
    @Nullable
    private final BiPredicate<T, String> clipValidator;
    private final boolean stopDuringCinematic;
    private final boolean stopWhenDead;
    @Nullable
    private final Predicate<T> suppressPredicate;
    private final Function<AnimationState<T>, @Nullable CinematicPose> cinematicExtractor;
    @Nullable
    private final ClipResolver<T> deathResolver;
    @Nullable
    private final ClipResolver<T> overrideResolver;
    @Nullable
    private final ClipResolver<T> fallbackResolver;
    @Nullable
    private final ClipResolver<T> locomotionResolver;

    private String currentClip = "";
    private long currentStart = Long.MIN_VALUE;
    @Nullable
    private ClipSelection currentSelection;
    private float partialTick;
    private boolean resetClock;
    @Nullable
    private CinematicPose cinematicPose;
    @Nullable
    private CoreGeoModel<T> activeModel;

    private ActionGeoController(Builder<T> b) {
        super(b.entity, b.controllerName, b.transitionTicks, state -> PlayState.CONTINUE);
        this.entity = b.entity;
        this.channel = b.channel;
        this.clipLengths = b.clipLengths.isEmpty() ? Map.of() : Collections.unmodifiableMap(new HashMap<>(b.clipLengths));
        this.clipValidator = b.clipValidator;
        this.stopDuringCinematic = b.stopDuringCinematic;
        this.stopWhenDead = b.stopWhenDead;
        this.suppressPredicate = b.suppressPredicate;
        this.cinematicExtractor = b.cinematicExtractor;
        this.deathResolver = b.deathResolver;
        this.overrideResolver = b.overrideResolver;
        this.fallbackResolver = b.fallbackResolver;
        this.locomotionResolver = b.locomotionResolver;
    }

    public static <T extends LivingEntity & GeoEntity & ActionHost> Builder<T> builder(
            T entity, String controllerName, ActionChannel channel) {
        return new Builder<>(entity, controllerName, channel);
    }

    public ActionChannel channel() {
        return channel;
    }

    public boolean isRegisteredClip(@Nullable String clip) {
        if (clip == null || clip.isBlank()) {
            return false;
        }
        return clipLengths.isEmpty() || clipLengths.containsKey(clip);
    }

    public boolean acceptsClip(T target, @Nullable String clip) {
        if (!isRegisteredClip(clip)) {
            return false;
        }
        if (clipValidator != null && !clipValidator.test(target, clip)) {
            return false;
        }
        return activeModel == null || activeModel.getAnimation(target, clip) != null;
    }

    public int clipLength(String clip, int fallback) {
        return clipLengths.getOrDefault(clip, Math.max(1, fallback));
    }

    /** 统一时钟封顶/循环取模公式，供客户端渲染与服务端单测共用。 */
    public static double computeSampledTick(double age, double lengthTicks, boolean loop) {
        double safeLength = (!Double.isFinite(lengthTicks) || lengthTicks < 1.0) ? 1.0 : lengthTicks;
        double safeAge = (!Double.isFinite(age) || age < 0.0) ? 0.0 : age;
        return loop ? (safeAge % safeLength) : Math.min(safeAge, safeLength - 0.001);
    }

    /** 只读解析当前帧应播放的 clip（不含过场 DataTicket 覆盖）。 */
    @Nullable
    public ClipSelection resolveSelection(T target, float samplePartialTick) {
        if (target.isDeadOrDying()) {
            if (stopWhenDead) {
                return null;
            }
            if (deathResolver != null) {
                ClipSelection death = deathResolver.resolve(target, samplePartialTick);
                if (death != null) {
                    return death;
                }
            }
        }
        if (suppressPredicate != null && suppressPredicate.test(target)) {
            return null;
        }
        if (overrideResolver != null) {
            ClipSelection override = overrideResolver.resolve(target, samplePartialTick);
            if (override != null) {
                return override;
            }
        }
        ClipSelection fromController = resolveFromActionController(target);
        if (fromController != null) {
            return fromController;
        }
        if (fallbackResolver != null) {
            ClipSelection fallback = fallbackResolver.resolve(target, samplePartialTick);
            if (fallback != null) {
                return fallback;
            }
        }
        return locomotionResolver == null ? null : locomotionResolver.resolve(target, samplePartialTick);
    }

    @Nullable
    private ClipSelection resolveFromActionController(T target) {
        ActionInstance active = target.actionController().active(channel);
        if (active == null || active.isCancelled()) {
            return null;
        }
        long now = target.level().getGameTime();
        if (active.isExpired(now)) {
            return null;
        }
        String clip = active.spec().animationClip();
        if (!acceptsClip(target, clip)) {
            return null;
        }
        int length = clipLengths.getOrDefault(clip, active.spec().durationTicks());
        return ClipSelection.oneShot(clip, length, active.startGameTime(), active.rate());
    }

    @Override
    public void process(CoreGeoModel<T> model, AnimationState<T> state,
                        Map<String, CoreGeoBone> bones, Map<String, BoneSnapshot> snapshots,
                        double tick, boolean crashIfBoneMissing) {
        // 先同步当帧 partialTick 与当前 GeoModel，防止 adjustTick 滞后并自动兜底未烘焙动画回退
        this.partialTick = state.getPartialTick();
        this.activeModel = model;
        try {
            CinematicPose next = cinematicExtractor.apply(state);
            if (next == null ? cinematicPose != null : cinematicPose == null
                    || !Objects.equals(next.session(), cinematicPose.session())
                    || !Objects.equals(next.clip(), cinematicPose.clip())) {
                currentClip = "";
                currentStart = Long.MIN_VALUE;
                currentSelection = null;
                resetClock = false;
                forceAnimationReset();
            }
            cinematicPose = next;
            super.process(model, state, bones, snapshots, tick, crashIfBoneMissing);
        } finally {
            this.activeModel = null;
        }
    }

    @Override
    protected PlayState handleAnimationState(AnimationState<T> state) {
        if (cinematicPose != null) {
            if (stopDuringCinematic) {
                return PlayState.STOP;
            }
            setAnimation(RawAnimation.begin().thenPlayAndHold(cinematicPose.clip()));
            return PlayState.CONTINUE;
        }

        partialTick = state.getPartialTick();
        ClipSelection next = resolveSelection(entity, partialTick);
        if (next == null) {
            if (!currentClip.isEmpty()) {
                currentClip = "";
                currentStart = Long.MIN_VALUE;
                currentSelection = null;
                resetClock = false;
            }
            return PlayState.STOP;
        }

        boolean clipChanged = !next.clip().equals(currentClip);
        boolean restartedOneShot = !next.loop() && !next.isStatePolled() && next.startGameTime() != currentStart;
        if (clipChanged || restartedOneShot) {
            currentClip = next.clip();
            currentStart = next.isStatePolled() ? entity.level().getGameTime() : next.startGameTime();
            currentSelection = next;
            resetClock = true;
            forceAnimationReset();
        } else {
            currentSelection = next;
        }

        setAnimation(next.loop()
                ? RawAnimation.begin().thenLoop(next.clip())
                : RawAnimation.begin().thenPlayAndHold(next.clip()));
        return PlayState.CONTINUE;
    }

    @Override
    protected double adjustTick(double tick) {
        double nativeTick = super.adjustTick(tick);
        // GeckoLib 会在执行状态回调之前先评估 adjustTick（包含刚切入 clip 的过渡帧）
        if (cinematicPose != null) {
            if (stopDuringCinematic || getAnimationState() == State.TRANSITIONING) {
                return 0.0;
            }
            return computeSampledTick(cinematicPose.tick(), cinematicPose.duration(), false);
        }
        if (resetClock) {
            resetClock = false;
            return 0.0;
        }
        if (getAnimationState() == State.TRANSITIONING || currentSelection == null) {
            return 0.0;
        }
        if (currentSelection.usesNativeLoopClock()) {
            return nativeTick;
        }
        double age;
        if (currentSelection.customAge() != null) {
            age = currentSelection.customAge().sample(partialTick);
        } else if (currentSelection.loop()) {
            age = entity.level().getGameTime() + partialTick;
        } else {
            long start = currentSelection.isStatePolled() ? currentStart : currentSelection.startGameTime();
            double raw = (entity.level().getGameTime() - start) + partialTick;
            age = Math.max(0.0, raw) * currentSelection.rate();
        }
        return computeSampledTick(age, currentSelection.lengthTicks(), currentSelection.loop());
    }

    public static final class Builder<T extends LivingEntity & GeoEntity & ActionHost> {
        private final T entity;
        private final String controllerName;
        private final ActionChannel channel;
        private int transitionTicks;
        private final Map<String, Integer> clipLengths = new HashMap<>();
        @Nullable
        private BiPredicate<T, String> clipValidator;
        private boolean stopDuringCinematic;
        private boolean stopWhenDead;
        @Nullable
        private Predicate<T> suppressPredicate;
        private Function<AnimationState<T>, @Nullable CinematicPose> cinematicExtractor =
                state -> state.getData(CINEMATIC_POSE);
        @Nullable
        private ClipResolver<T> deathResolver;
        @Nullable
        private ClipResolver<T> overrideResolver;
        @Nullable
        private ClipResolver<T> fallbackResolver;
        @Nullable
        private ClipResolver<T> locomotionResolver;

        private Builder(T entity, String controllerName, ActionChannel channel) {
            this.entity = Objects.requireNonNull(entity, "entity");
            this.controllerName = Objects.requireNonNull(controllerName, "controllerName");
            this.channel = Objects.requireNonNull(channel, "channel");
        }

        public Builder<T> transitionTicks(int ticks) {
            this.transitionTicks = Math.max(0, ticks);
            return this;
        }

        /** 声明合法 clip 名及其长度（tick）；非空时同时充当防未知 clip 崩溃的白名单。 */
        public Builder<T> clipLengths(Map<String, Integer> lengths) {
            if (lengths != null) {
                this.clipLengths.putAll(lengths);
            }
            return this;
        }

        public Builder<T> clipLength(String clip, int lengthTicks) {
            if (clip != null && !clip.isBlank()) {
                this.clipLengths.put(clip, Math.max(1, lengthTicks));
            }
            return this;
        }

        /** 按实体模板动态校验目标 clip 是否已烘焙，防止未烘焙模板触发 GeckoLib 缺动画异常。 */
        public Builder<T> clipValidator(@Nullable BiPredicate<T, String> validator) {
            this.clipValidator = validator;
            return this;
        }

        public Builder<T> stopDuringCinematic(boolean stop) {
            this.stopDuringCinematic = stop;
            return this;
        }

        public Builder<T> stopWhenDead(boolean stop) {
            this.stopWhenDead = stop;
            return this;
        }

        /** 满足条件时立刻停播该通道（返回 {@code PlayState.STOP}），优先于动作与 locomotion。 */
        public Builder<T> suppressWhen(@Nullable Predicate<T> predicate) {
            this.suppressPredicate = predicate;
            return this;
        }

        public Builder<T> cinematicExtractor(Function<AnimationState<T>, @Nullable CinematicPose> extractor) {
            this.cinematicExtractor = Objects.requireNonNull(extractor, "extractor");
            return this;
        }

        public Builder<T> deathResolver(@Nullable ClipResolver<T> resolver) {
            this.deathResolver = resolver;
            return this;
        }

        public Builder<T> overrideResolver(@Nullable ClipResolver<T> resolver) {
            this.overrideResolver = resolver;
            return this;
        }

        public Builder<T> fallbackResolver(@Nullable ClipResolver<T> resolver) {
            this.fallbackResolver = resolver;
            return this;
        }

        public Builder<T> locomotionResolver(@Nullable ClipResolver<T> resolver) {
            this.locomotionResolver = resolver;
            return this;
        }

        public ActionGeoController<T> build() {
            return new ActionGeoController<>(this);
        }
    }
}
