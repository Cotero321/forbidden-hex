package com.example.akaishi.forbidden.sound.composer;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 纯逻辑的音效编排调度与声部预算器（无客户端类依赖，可直接用于 GameTest / 单元测试）：
 * <ul>
 *     <li>支持 {@code delayTicks} 错峰调度队列；</li>
 *     <li>支持 {@code coalesceKey} 短窗口同源防抖合并，防止散/雨/连/链在同一 tick 炸耳或吃光配额；</li>
 *     <li>支持按 {@link SoundPriority} + 监听距离 + 存活时间的优先级声部抢占，确保关键反馈不被普通命中淹没。</li>
 * </ul>
 */
public final class SoundBudgetPlanner<T> {
    public static final int DEFAULT_PER_TICK_LIMIT = 10;
    public static final int CRITICAL_PER_TICK_HEADROOM = 2;
    private static final int MAX_PENDING_LAYERS = 96;
    private static final long COALESCE_PRUNE_AGE = 40L;

    @FunctionalInterface
    public interface Launcher<T> {
        /** 实际播放一层并返回句柄；返回 null 表示放弃播放（不计入活跃声部）。 */
        T launch(SoundLayer layer, long now);
    }

    @FunctionalInterface
    public interface Stopper<T> {
        void stop(T handle);
    }

    private record ActiveVoice<T>(T handle, SoundPriority priority, Vec3 position, long started, long expires) { }
    private record PendingLayer(SoundLayer layer, long dueTick) { }

    private final List<ActiveVoice<T>> activeVoices = new ArrayList<>();
    private final List<PendingLayer> pendingLayers = new ArrayList<>();
    private final Map<String, Long> recentCoalesce = new HashMap<>();

    private final int perTickLimit;
    private long budgetTick = Long.MIN_VALUE;
    private int playedThisTick = 0;
    private long totalPlayed = 0;
    private long totalCoalesced = 0;
    private long totalPreempted = 0;
    private long totalDropped = 0;

    public SoundBudgetPlanner() {
        this(DEFAULT_PER_TICK_LIMIT);
    }

    public SoundBudgetPlanner(int perTickLimit) {
        this.perTickLimit = Math.max(1, perTickLimit);
    }

    /**
     * 提交一份编排计划：delayTicks == 0 的层立即尝试播放，delayTicks > 0 的层进入错峰队列。
     */
    public void submit(SoundCuePlan plan, long now, Vec3 listenerPos, int maxTotalVoices,
                       int externalVoiceCount, Launcher<T> launcher, Stopper<T> stopper) {
        if (plan == null || plan.isEmpty()) return;
        for (SoundLayer layer : plan.layers()) {
            if (layer.delayTicks() <= 0) {
                tryDispatch(layer, now, listenerPos, maxTotalVoices, externalVoiceCount, launcher, stopper);
            } else if (pendingLayers.size() < MAX_PENDING_LAYERS) {
                pendingLayers.add(new PendingLayer(layer, now + layer.delayTicks()));
            } else {
                totalDropped++;
            }
        }
    }

    /**
     * 每 client tick 推进一次：回收过期声部，并触发到点的错峰层。
     */
    public void tick(long now, Vec3 listenerPos, int maxTotalVoices, int externalVoiceCount,
                     Launcher<T> launcher, Stopper<T> stopper) {
        Objects.requireNonNull(launcher, "launcher");
        Objects.requireNonNull(stopper, "stopper");
        // Release expired budget entries without hard-stopping active one-shot playback;
        // only explicit preemption or clear() should cut an ongoing sound short.
        activeVoices.removeIf(voice -> now >= voice.expires());
        if (!pendingLayers.isEmpty()) {
            List<SoundLayer> due = null;
            Iterator<PendingLayer> it = pendingLayers.iterator();
            while (it.hasNext()) {
                PendingLayer item = it.next();
                if (now >= item.dueTick()) {
                    if (due == null) due = new ArrayList<>(4);
                    due.add(item.layer());
                    it.remove();
                }
            }
            if (due != null) {
                // 同一 tick 到点的层按优先级从高到低派发
                due.sort((a, b) -> Integer.compare(b.priority().weight(), a.priority().weight()));
                for (SoundLayer layer : due) {
                    tryDispatch(layer, now, listenerPos, maxTotalVoices, externalVoiceCount, launcher, stopper);
                }
            }
        }
        if ((now & 31L) == 0L && !recentCoalesce.isEmpty()) {
            recentCoalesce.entrySet().removeIf(entry -> now - entry.getValue() > COALESCE_PRUNE_AGE);
        }
    }

    private void tryDispatch(SoundLayer layer, long now, Vec3 listenerPos, int maxTotalVoices,
                             int externalVoiceCount, Launcher<T> launcher, Stopper<T> stopper) {
        // 1. 同源防抖合并
        String key = layer.coalesceKey();
        if (key != null && layer.coalesceWindowTicks() > 0) {
            Long last = recentCoalesce.get(key);
            if (last != null && now - last <= layer.coalesceWindowTicks()) {
                totalCoalesced++;
                return;
            }
        }

        // 2. 单 tick 配额（CRITICAL 保留少量应急余量）
        if (budgetTick != now) {
            budgetTick = now;
            playedThisTick = 0;
        }
        int tickCap = layer.priority() == SoundPriority.CRITICAL
                ? perTickLimit + CRITICAL_PER_TICK_HEADROOM
                : perTickLimit;
        if (playedThisTick >= tickCap) {
            totalDropped++;
            return;
        }

        // 3. 总声部预算 + 优先级抢占
        int totalUsed = activeVoices.size() + Math.max(0, externalVoiceCount);
        if (totalUsed >= maxTotalVoices) {
            int victimIndex = findPreemptibleVictim(layer.priority(), listenerPos);
            if (victimIndex < 0) {
                totalDropped++;
                return;
            }
            ActiveVoice<T> victim = activeVoices.remove(victimIndex);
            stopper.stop(victim.handle());
            totalPreempted++;
        }

        // 4. 派发播放
        T handle = launcher.launch(layer, now);
        if (handle == null) return;
        playedThisTick++;
        totalPlayed++;
        if (key != null && layer.coalesceWindowTicks() > 0) {
            recentCoalesce.put(key, now);
        }
        activeVoices.add(new ActiveVoice<>(handle, layer.priority(), layer.position(), now, now + layer.durationTicks()));
    }

    private int findPreemptibleVictim(SoundPriority incoming, Vec3 listenerPos) {
        int bestIndex = -1;
        ActiveVoice<T> best = null;
        double bestDistSq = -1d;
        for (int i = 0; i < activeVoices.size(); i++) {
            ActiveVoice<T> candidate = activeVoices.get(i);
            if (!incoming.outranks(candidate.priority())) continue;
            double distSq = listenerPos == null ? 0d : listenerPos.distanceToSqr(candidate.position());
            if (best == null
                    || candidate.priority().weight() < best.priority().weight()
                    || (candidate.priority() == best.priority() && distSq > bestDistSq + 1e-3)
                    || (candidate.priority() == best.priority() && Math.abs(distSq - bestDistSq) <= 1e-3
                    && candidate.started() < best.started())) {
                best = candidate;
                bestIndex = i;
                bestDistSq = distSq;
            }
        }
        return bestIndex;
    }

    public void clear(Stopper<T> stopper) {
        if (stopper != null) {
            for (ActiveVoice<T> voice : activeVoices) stopper.stop(voice.handle());
        }
        activeVoices.clear();
        pendingLayers.clear();
        recentCoalesce.clear();
        budgetTick = Long.MIN_VALUE;
        playedThisTick = 0;
    }

    public int activeVoiceCount() { return activeVoices.size(); }
    public int pendingLayerCount() { return pendingLayers.size(); }
    public long totalPlayed() { return totalPlayed; }
    public long totalCoalesced() { return totalCoalesced; }
    public long totalPreempted() { return totalPreempted; }
    public long totalDropped() { return totalDropped; }
}
