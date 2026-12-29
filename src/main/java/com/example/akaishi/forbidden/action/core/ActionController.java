package com.example.akaishi.forbidden.action.core;

import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * 实体级多通道动作仲裁器。
 *
 * <p>核心职责：
 * <ul>
 *   <li>按 {@link ActionChannel} 维护当前活跃 {@link ActionInstance}，并处理通道压制与优先级抢占。</li>
 *   <li>在 {@link #tick(long, ImpactListener)} 中按权威时钟触发唯一命中帧（{@link ActionInstance#tryMarkImpact(int)}）。</li>
 *   <li>支持有界输入缓冲（{@link #requestOrBuffer(ActionSpec, long, double, int, int)}），在进入 {@code cancelWindow} 或当前动作结束时自动衔接。</li>
 *   <li>仅在状态实际变化时通过 {@link SyncListener} 通知网络层广播。</li>
 * </ul>
 */
public final class ActionController {
    public static final int DEFAULT_BUFFER_TICKS = 4;

    @FunctionalInterface
    public interface ImpactListener {
        void onImpact(ActionInstance instance, int impactIndex, int impactTick);
    }

    @FunctionalInterface
    public interface SyncListener {
        void onStateChanged(ActionChannel channel, @Nullable ActionInstance active);
    }

    private record BufferedAction(ActionSpec spec, double rate, int variant, long expireGameTime,
                                  BooleanSupplier stillValid) {
    }

    private final Map<ActionChannel, ActionInstance> active = new EnumMap<>(ActionChannel.class);
    private final Map<ActionChannel, BufferedAction> buffered = new EnumMap<>(ActionChannel.class);
    private final Function<ActionSpec, BooleanSupplier> bufferGuard;
    private SyncListener syncListener = (channel, instance) -> { };

    public ActionController() {
        this(spec -> () -> true);
    }

    /** 宿主只在输入真正入队时捕获条件。每份候补独立复核，不依赖同通道有无活跃动作。 */
    public ActionController(Function<ActionSpec, BooleanSupplier> bufferGuard) {
        this.bufferGuard = Objects.requireNonNull(bufferGuard, "bufferGuard");
    }

    public void setSyncListener(@Nullable SyncListener listener) {
        this.syncListener = listener == null ? (channel, instance) -> { } : listener;
    }

    @Nullable
    public ActionInstance active(ActionChannel channel) {
        return channel == null ? null : active.get(channel);
    }

    public boolean isBusy(ActionChannel channel) {
        return active(channel) != null;
    }

    public boolean isAnyBusy() {
        return !active.isEmpty();
    }

    /** 返回当前是否存在至少一个未过期且声明了指定打断标志的活跃动作（空闲或无匹配时零开销）。 */
    public boolean hasActiveWithInterrupt(int interruptMask, long gameTime) {
        if (active.isEmpty() || interruptMask == 0) {
            return false;
        }
        for (ActionInstance instance : active.values()) {
            if (instance != null && !instance.isExpired(gameTime)
                    && ActionInterruptPolicy.has(instance.spec().interruptFlags(), interruptMask)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 尝试启动一个动作。若被更高优先级动作压制或同通道不可打断，则返回 {@code false}。
     */
    public boolean tryStart(ActionSpec spec, long gameTime, double rate, int variant) {
        Objects.requireNonNull(spec, "spec");
        if (!canStart(spec, gameTime)) {
            return false;
        }
        ActionChannel channel = spec.channel();
        // 取消被当前新动作压制的低层级通道动作，以及被高优先级抢占的高层级通道动作
        for (ActionChannel other : ActionChannel.values()) {
            if (channel.suppresses(other) || other.suppresses(channel)) {
                cancel(other);
            }
        }
        ActionInstance prev = active.get(channel);
        if (prev != null) {
            prev.markCancelled();
        }
        ActionInstance next = new ActionInstance(spec, gameTime, rate, variant);
        active.put(channel, next);
        buffered.remove(channel);
        syncListener.onStateChanged(channel, next);
        return true;
    }

    /**
     * 尝试立即启动；若当前正忙且尚不能打断，则写入有界输入缓冲（默认 4 tick），
     * 待进入 {@code cancelWindow} 或动作结束时自动衔接。
     */
    public boolean requestOrBuffer(ActionSpec spec, long gameTime, double rate, int variant, int bufferTicks) {
        if (tryStart(spec, gameTime, rate, variant)) {
            return true;
        }
        int window = Math.max(1, Math.min(bufferTicks, 10));
        buffered.put(spec.channel(), new BufferedAction(spec, rate, variant, gameTime + window,
                Objects.requireNonNull(bufferGuard.apply(spec), "buffer validation")));
        return false;
    }

    public boolean requestOrBuffer(ActionSpec spec, long gameTime, double rate, int variant) {
        return requestOrBuffer(spec, gameTime, rate, variant, DEFAULT_BUFFER_TICKS);
    }

    public boolean canStart(ActionSpec incoming, long gameTime) {
        ActionChannel incomingChannel = incoming.channel();
        // 检查所有存在双向压制关系的活跃通道（既防高层活跃压制低层，也防低优先级高层非法强杀高优先级/不可打断低层）
        for (Map.Entry<ActionChannel, ActionInstance> entry : active.entrySet()) {
            ActionChannel existingChannel = entry.getKey();
            ActionInstance existing = entry.getValue();
            if (existing.isExpired(gameTime)) {
                continue;
            }
            if (existingChannel.suppresses(incomingChannel)) {
                if (incoming.priority() <= existing.spec().priority()
                        || !ActionInterruptPolicy.allowsPreempt(existing.spec().interruptFlags(),
                        existing.spec().priority(), incoming.priority())) {
                    return false;
                }
            } else if (incomingChannel.suppresses(existingChannel)) {
                if (!canReplace(existing, incoming, gameTime)) {
                    return false;
                }
            }
        }
        // 再检查同通道冲突
        ActionInstance current = active.get(incomingChannel);
        if (current == null || current.isExpired(gameTime)) {
            return true;
        }
        return canReplace(current, incoming, gameTime);
    }

    private static boolean canReplace(ActionInstance existing, ActionSpec incoming, long gameTime) {
        if (existing.inCancelWindow(gameTime, 0f)) {
            return incoming.priority() >= existing.spec().priority()
                    || ActionInterruptPolicy.allowsPreempt(existing.spec().interruptFlags(),
                    existing.spec().priority(), incoming.priority());
        }
        return ActionInterruptPolicy.allowsPreempt(existing.spec().interruptFlags(),
                existing.spec().priority(), incoming.priority());
    }

    /**
     * 服务端每 tick 推进：第一阶段按权威时钟触发唯一命中帧并清理到期动作；第二阶段消费有效输入缓冲。
     * 两阶段分离保证跨通道到期（如 MAIN_HAND 到期衔接 UPPER_BODY 缓冲）不受枚举遍历顺序影响。
     */
    public void tick(long gameTime, @Nullable ImpactListener impactListener) {
        for (ActionChannel channel : ActionChannel.values()) {
            ActionInstance current = active.get(channel);
            if (current != null) {
                double age = current.age(gameTime, 0f);
                if (impactListener != null && !current.isCancelled() && gameTime >= current.startGameTime()) {
                    ActionSpec spec = current.spec();
                    for (int i = 0; i < spec.impactCount(); i++) {
                        int impactTick = spec.impactTick(i);
                        if (age >= impactTick && current.tryMarkImpact(i)) {
                            impactListener.onImpact(current, i, impactTick);
                            if (current.isCancelled()) {
                                break;
                            }
                        }
                    }
                }
                if (active.get(channel) == current && current.isExpired(gameTime)) {
                    active.remove(channel);
                    syncListener.onStateChanged(channel, null);
                }
            }
        }
        for (ActionChannel channel : ActionChannel.values()) {
            BufferedAction pending = buffered.get(channel);
            if (pending != null) {
                if (gameTime > pending.expireGameTime() || !pending.stillValid().getAsBoolean()) {
                    buffered.remove(channel);
                } else {
                    // 成功时 tryStart 自行移除候补，仍被压制则保留到下一 tick。
                    tryStart(pending.spec(), gameTime, pending.rate(), pending.variant());
                }
            }
        }
    }

    /** 按事件位标志打断所有匹配通道（例如移动、受击、换物）。 */
    public void interruptBy(int interruptMask) {
        for (ActionChannel channel : ActionChannel.values()) {
            BufferedAction pending = buffered.get(channel);
            if (pending != null && ActionInterruptPolicy.has(pending.spec().interruptFlags(), interruptMask)) {
                buffered.remove(channel);
            }
            ActionInstance current = active.get(channel);
            if (current != null && ActionInterruptPolicy.has(current.spec().interruptFlags(), interruptMask)) {
                cancelActive(channel);
            }
        }
    }

    public boolean cancel(ActionChannel channel) {
        buffered.remove(channel);
        return cancelActive(channel);
    }

    private boolean cancelActive(ActionChannel channel) {
        ActionInstance removed = active.remove(channel);
        if (removed != null) {
            removed.markCancelled();
            syncListener.onStateChanged(channel, null);
            return true;
        }
        return false;
    }

    /** 死亡、跨维度或重载时强制清空全部动作与缓冲。 */
    public void clearAll() {
        buffered.clear();
        for (ActionChannel channel : ActionChannel.values()) {
            ActionInstance removed = active.remove(channel);
            if (removed != null) {
                removed.markCancelled();
                syncListener.onStateChanged(channel, null);
            }
        }
    }

    /** 遍历当前所有未过期的活跃通道，供迟到追踪客户端做全量快照同步。 */
    public void forEachActive(long gameTime, BiConsumer<ActionChannel, ActionInstance> consumer) {
        Objects.requireNonNull(consumer, "consumer");
        for (Map.Entry<ActionChannel, ActionInstance> entry : active.entrySet()) {
            ActionInstance instance = entry.getValue();
            if (instance != null && !instance.isExpired(gameTime)) {
                consumer.accept(entry.getKey(), instance);
            }
        }
    }

    /** 客户端镜像按本地时钟清理已过期条目（不触发 SyncListener）。 */
    public void pruneExpired(long gameTime) {
        active.entrySet().removeIf(entry -> {
            ActionInstance instance = entry.getValue();
            if (instance == null || instance.isExpired(gameTime)) {
                if (instance != null) {
                    instance.markCancelled();
                }
                return true;
            }
            return false;
        });
    }

    /** 客户端接收服务端同步包后写入镜像状态（不反向触发 SyncListener）。 */
    public void applyRemoteSync(ActionChannel channel, @Nullable ActionSpec spec,
                                long startGameTime, double rate, int variant) {
        Objects.requireNonNull(channel, "channel");
        if (spec == null) {
            ActionInstance removed = active.remove(channel);
            if (removed != null) {
                removed.markCancelled();
            }
            return;
        }
        for (ActionChannel other : ActionChannel.values()) {
            if (channel.suppresses(other) || other.suppresses(channel)) {
                ActionInstance suppressed = active.remove(other);
                if (suppressed != null) {
                    suppressed.markCancelled();
                }
            }
        }
        ActionInstance previous = active.put(channel, new ActionInstance(spec, startGameTime, rate, variant));
        if (previous != null) {
            previous.markCancelled();
        }
    }
}
