package com.example.akaishi.forbidden.sound.composer;

import net.minecraft.resources.ResourceLocation;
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
 *     <li>支持 {@code coalesceKey} 短窗口同源防抖合并，防止单目标重复连击刷屏；</li>
 *     <li>支持同 tick 多目标/同音效阶梯压限与微音高错开，解决散/叉/域/雨群伤炸耳与相位叠响；</li>
 *     <li>支持 {@link SoundPriority#CRITICAL} 瞬时侧链闪避（Ducking），保证破盾/反制/暴露/BOSS 预警清晰穿透；</li>
 *     <li>支持按 {@link SoundPriority} + 监听距离 + 存活时间的优先级声部抢占。</li>
 * </ul>
 */
public final class SoundBudgetPlanner<T> {
    public static final int DEFAULT_PER_TICK_LIMIT = 10;
    public static final int CRITICAL_PER_TICK_HEADROOM = 2;
    public static final int MAX_SAME_SOUND_PER_TICK = 5;
    private static final float[] CROWD_VOLUME_STEPS = {1.00f, 0.80f, 0.64f, 0.50f, 0.38f};
    private static final float[] CROWD_PITCH_STEPS = {1.00f, 1.025f, 0.975f, 1.045f, 0.960f};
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
    private record PendingLayer(SoundLayer layer, long dueTick, boolean reflection) { }

    private final List<ActiveVoice<T>> activeVoices = new ArrayList<>();
    private final List<PendingLayer> pendingLayers = new ArrayList<>();
    private final Map<String, Long> recentCoalesce = new HashMap<>();
    private final Map<ResourceLocation, Integer> sameSoundThisTick = new HashMap<>();

    private final int perTickLimit;
    private SpatialAcoustics.Profile acousticProfile = SpatialAcoustics.Profile.OPEN_DEFAULT;
    private long budgetTick = Long.MIN_VALUE;
    private int playedThisTick = 0;
    private int nonCriticalThisTick = 0;
    private long duckUntilTick = Long.MIN_VALUE;
    private long totalPlayed = 0;
    private long totalCoalesced = 0;
    private long totalPreempted = 0;
    private long totalDropped = 0;
    private long totalCrowdAttenuated = 0;
    private long totalCrowdCompressed = 0;
    private long totalDucked = 0;
    private long totalAcousticTails = 0;

    public SoundBudgetPlanner() {
        this(DEFAULT_PER_TICK_LIMIT);
    }

    public SoundBudgetPlanner(int perTickLimit) {
        this.perTickLimit = Math.max(1, perTickLimit);
    }

    public void setAcousticProfile(SpatialAcoustics.Profile profile) {
        this.acousticProfile = profile == null ? SpatialAcoustics.Profile.OPEN_DEFAULT : profile;
    }

    public SpatialAcoustics.Profile acousticProfile() {
        return acousticProfile;
    }

    /**
     * 提交一份编排计划：delayTicks == 0 的层立即尝试播放，delayTicks > 0 的层进入错峰队列。
     */
    public void submit(SoundCuePlan plan, long now, Vec3 listenerPos, int maxTotalVoices,
                       int externalVoiceCount, Launcher<T> launcher, Stopper<T> stopper) {
        if (plan == null || plan.isEmpty()) return;
        for (SoundLayer layer : plan.layers()) {
            if (layer.delayTicks() <= 0) {
                tryDispatch(layer, false, now, listenerPos, maxTotalVoices, externalVoiceCount, launcher, stopper);
            } else if (pendingLayers.size() < MAX_PENDING_LAYERS) {
                pendingLayers.add(new PendingLayer(layer, now + layer.delayTicks(), false));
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
            List<PendingLayer> due = null;
            Iterator<PendingLayer> it = pendingLayers.iterator();
            while (it.hasNext()) {
                PendingLayer item = it.next();
                if (now >= item.dueTick()) {
                    if (due == null) due = new ArrayList<>(4);
                    due.add(item);
                    it.remove();
                }
            }
            if (due != null) {
                // 同一 tick 到点的层按优先级从高到低派发
                due.sort((a, b) -> Integer.compare(b.layer().priority().weight(), a.layer().priority().weight()));
                for (PendingLayer item : due) {
                    tryDispatch(item.layer(), item.reflection(), now, listenerPos, maxTotalVoices, externalVoiceCount, launcher, stopper);
                }
            }
        }
        if ((now & 31L) == 0L && !recentCoalesce.isEmpty()) {
            recentCoalesce.entrySet().removeIf(entry -> now - entry.getValue() > COALESCE_PRUNE_AGE);
        }
    }

    private void tryDispatch(SoundLayer layer, boolean reflection, long now, Vec3 listenerPos, int maxTotalVoices,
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
            nonCriticalThisTick = 0;
            sameSoundThisTick.clear();
        }
        int tickCap = layer.priority() == SoundPriority.CRITICAL
                ? perTickLimit + CRITICAL_PER_TICK_HEADROOM
                : perTickLimit;
        if (playedThisTick >= tickCap) {
            totalDropped++;
            return;
        }

        // 3. 同 tick 多目标/同音效阶梯压限 + CRITICAL 瞬时 Ducking 闪避
        WordAudioMixConfig.DynamicsSettings dyn = WordAudioMixConfig.current().dynamics();
        float volMul = 1.0f;
        float pitchMul = 1.0f;
        boolean crowdAttenuated = false;
        boolean ducked = false;
        int sameRank = sameSoundThisTick.getOrDefault(layer.soundId(), 0);
        if (dyn.crowdAttenuateEnabled() && layer.priority() != SoundPriority.CRITICAL && !layer.isRelativeUi()) {
            if (sameRank >= MAX_SAME_SOUND_PER_TICK) {
                totalCrowdCompressed++;
                totalDropped++;
                return;
            }
            if (sameRank > 0) {
                volMul *= CROWD_VOLUME_STEPS[Math.min(sameRank, CROWD_VOLUME_STEPS.length - 1)];
                pitchMul *= CROWD_PITCH_STEPS[Math.min(sameRank, CROWD_PITCH_STEPS.length - 1)];
                crowdAttenuated = true;
            }
            if (nonCriticalThisTick >= 4) {
                volMul *= dyn.globalCrowdScale();
                crowdAttenuated = true;
            }
        }
        if (dyn.duckWindowTicks() > 0 && now <= duckUntilTick
                && layer.priority() != SoundPriority.CRITICAL && !layer.isRelativeUi()) {
            float duckGain = switch (layer.priority()) {
                case AMBIENT -> dyn.duckAmbientScale();
                case NORMAL -> dyn.duckNormalScale();
                case IMPORTANT -> dyn.duckImportantScale();
                case CRITICAL -> 1.0f;
            };
            if (duckGain < 0.999f) {
                volMul *= duckGain;
                ducked = true;
            }
        }
        if (!layer.isRelativeUi() && !reflection) {
            volMul *= acousticProfile.volumeGain();
            pitchMul *= acousticProfile.pitchShift();
        }
        SoundLayer shapedLayer = layer.withMixScale(volMul, pitchMul);

        // 4. 总声部预算 + 优先级抢占
        int totalUsed = activeVoices.size() + Math.max(0, externalVoiceCount);
        if (totalUsed >= maxTotalVoices) {
            int victimIndex = findPreemptibleVictim(shapedLayer.priority(), listenerPos);
            if (victimIndex < 0) {
                totalDropped++;
                return;
            }
            ActiveVoice<T> victim = activeVoices.remove(victimIndex);
            stopper.stop(victim.handle());
            totalPreempted++;
        }

        // 5. 派发播放并记录统计与 Ducking 窗口
        T handle = launcher.launch(shapedLayer, now);
        if (handle == null) return;
        playedThisTick++;
        totalPlayed++;
        sameSoundThisTick.put(shapedLayer.soundId(), sameRank + 1);
        if (shapedLayer.priority() == SoundPriority.CRITICAL) {
            if (dyn.duckWindowTicks() > 0 && !shapedLayer.isRelativeUi()) {
                duckUntilTick = Math.max(duckUntilTick, now + dyn.duckWindowTicks());
            }
        } else {
            nonCriticalThisTick++;
        }
        if (crowdAttenuated) totalCrowdAttenuated++;
        if (ducked) totalDucked++;
        if (key != null && shapedLayer.coalesceWindowTicks() > 0) {
            recentCoalesce.put(key, now);
        }
        activeVoices.add(new ActiveVoice<>(handle, shapedLayer.priority(), shapedLayer.position(), now,
                now + shapedLayer.durationTicks()));

        // 6. 大厅/洞窟空间声学轻混响反射尾音（仅高优先级空间音触发，且反射层不再递归触发反射）
        if (!reflection && !shapedLayer.isRelativeUi() && acousticProfile.hasReflection()
                && (shapedLayer.priority() == SoundPriority.IMPORTANT || shapedLayer.priority() == SoundPriority.CRITICAL)
                && pendingLayers.size() < MAX_PENDING_LAYERS) {
            SoundLayer echo = new SoundLayer(
                    shapedLayer.soundId(), shapedLayer.source(), shapedLayer.position(),
                    shapedLayer.volume() * acousticProfile.echoGain(),
                    shapedLayer.pitch() * 0.97f,
                    0.015f, 0.02f, 0, Math.min(20, shapedLayer.durationTicks()),
                    SoundPriority.AMBIENT, null, 0, shapedLayer.maxDistance(), shapedLayer.respectSpellVolume());
            pendingLayers.add(new PendingLayer(echo, now + acousticProfile.echoDelayTicks(), true));
            totalAcousticTails++;
        }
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
        sameSoundThisTick.clear();
        budgetTick = Long.MIN_VALUE;
        playedThisTick = 0;
        nonCriticalThisTick = 0;
        duckUntilTick = Long.MIN_VALUE;
        acousticProfile = SpatialAcoustics.Profile.OPEN_DEFAULT;
    }

    public boolean isDucking(long now) {
        return now <= duckUntilTick;
    }

    public float ambientDuckGain(long now) {
        WordAudioMixConfig.DynamicsSettings dyn = WordAudioMixConfig.current().dynamics();
        if (dyn.duckWindowTicks() <= 0 || now > duckUntilTick) return 1.0f;
        return dyn.duckAmbientScale();
    }

    public int activeVoiceCount() { return activeVoices.size(); }
    public int pendingLayerCount() { return pendingLayers.size(); }
    public long totalPlayed() { return totalPlayed; }
    public long totalCoalesced() { return totalCoalesced; }
    public long totalPreempted() { return totalPreempted; }
    public long totalDropped() { return totalDropped; }
    public long totalCrowdAttenuated() { return totalCrowdAttenuated; }
    public long totalCrowdCompressed() { return totalCrowdCompressed; }
    public long totalDucked() { return totalDucked; }
    public long totalAcousticTails() { return totalAcousticTails; }
}
