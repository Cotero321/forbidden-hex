package com.example.akaishi.forbidden.visual.api.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.IntSupplier;

/**
 * Client-only budgets for decorative particles and distance-based visual detail.
 *
 * <p>Each mod registers its own particle channels with {@link #registerChannel}. A channel's limit is per client tick
 * and is scaled down by the vanilla particle setting. Distance detail and the global active-effect cap come from the
 * shared library settings.
 */
public final class ClientVisualBudget {
    /** A registered per-tick particle budget; obtain one with {@link #registerChannel}. */
    public static final class Channel {
        private final ResourceLocation id;
        private final IntSupplier limitPerTick;
        private final Quota quota = new Quota();

        private Channel(ResourceLocation id, IntSupplier limitPerTick) {
            this.id = id;
            this.limitPerTick = limitPerTick;
        }

        public ResourceLocation id() {
            return id;
        }

        /** Current per-tick limit after the vanilla particle setting is applied. */
        public int limit() {
            return scaledLimit(limitPerTick.getAsInt());
        }

        public boolean reserve(ClientLevel level, int amount) {
            return level != null && level == Minecraft.getInstance().level && !Minecraft.getInstance().isPaused()
                    && quota.take(level, level.getGameTime(), limit(), amount);
        }

        public boolean reserve(ClientLevel level, Vec3 position, int amount) {
            return level != null && level == Minecraft.getInstance().level
                    && detailScale(level, position) > 0f && reserve(level, amount);
        }

        /** One-particle reservation in the shape of a particle type's local gate. */
        public boolean reserveLocal(Level level, double x, double y, double z) {
            return level instanceof ClientLevel client && client == Minecraft.getInstance().level
                    && detailScale(client, new Vec3(x, y, z)) > 0f && reserve(client, 1);
        }
    }

    private static final Map<ResourceLocation, Channel> CHANNELS = new LinkedHashMap<>();
    private static volatile List<Channel> channels = List.of();
    private static final Map<String, Integer> ACTIVE_EFFECTS = new TreeMap<>();
    private static long rejectedEffects;

    private ClientVisualBudget() { }

    /**
     * Registers a particle channel. {@code limitPerTick} is read live on every reservation (for example from the
     * registering mod's config). Duplicate IDs are rejected.
     */
    public static synchronized Channel registerChannel(ResourceLocation id, IntSupplier limitPerTick) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(limitPerTick, "limitPerTick");
        if (CHANNELS.containsKey(id)) {
            throw new IllegalArgumentException("Duplicate visual budget channel: " + id);
        }
        Channel channel = new Channel(id, limitPerTick);
        CHANNELS.put(id, channel);
        channels = List.copyOf(CHANNELS.values());
        return channel;
    }

    public static List<Channel> channels() {
        return channels;
    }

    public static void beginTick(ClientLevel level) {
        if (level == null) clear();
        else for (Channel channel : channels) channel.quota.advance(level, level.getGameTime());
    }

    /**
     * Global admission for dispatcher-managed effects (new entries only). Each dispatcher calls this before
     * enqueueing and reports its live count via {@link #reportActive(String, int)}. With
     * {@code maxActiveEffects = 0} (default) every effect is admitted and only the diagnostics are updated,
     * so existing per-dispatcher caps keep their behaviour. This is not a second particle budget.
     */
    public static boolean admitEffect(String channel) {
        int cap = VisualLibrary.settings().maxActiveEffects();
        if (!admits(cap, activeEffects())) {
            rejectedEffects++;
            return false;
        }
        ACTIVE_EFFECTS.merge(channel, 1, Integer::sum);
        return true;
    }

    /** Overwrites a channel's live entry count; call after pruning. A count of zero removes the channel. */
    public static void reportActive(String channel, int count) {
        if (count <= 0) ACTIVE_EFFECTS.remove(channel);
        else ACTIVE_EFFECTS.put(channel, count);
    }

    public static int activeEffects() {
        int total = 0;
        for (int count : ACTIVE_EFFECTS.values()) total += count;
        return total;
    }

    /** Read-only snapshot for a diagnostics command; never changes budgets. */
    public static List<String> diagnostics() {
        List<String> lines = new ArrayList<>();
        int cap = VisualLibrary.settings().maxActiveEffects();
        lines.add(worldCost());
        lines.add("active effects " + activeEffects() + " / " + (cap <= 0 ? "unlimited" : cap)
                + ", rejected since reset " + rejectedEffects);
        ACTIVE_EFFECTS.forEach((channel, count) -> lines.add("  " + channel + ": " + count));
        for (Channel channel : channels) {
            lines.add(channel.id + " particles this tick " + channel.quota.used + " / " + channel.limit()
                    + ", denied this tick " + channel.quota.denied + ", denied since reset " + channel.quota.deniedTotal);
        }
        lines.add("shader state " + ClientShaderCompatibility.state()
                + ", custom programs " + (ClientShaderCompatibility.allowsCustomPrograms() ? "allowed" : "fallback"));
        return lines;
    }

    static boolean admits(int cap, int active) {
        return cap <= 0 || active < cap;
    }

    private static final class Quota {
        private Object world;
        private long tick = Long.MIN_VALUE;
        private int used;
        private int denied;
        private long deniedTotal;

        void advance(Object nextWorld, long nextTick) {
            if (world != nextWorld || tick != nextTick) {
                world = nextWorld;
                tick = nextTick;
                used = 0;
                denied = 0;
            }
        }

        boolean take(Object nextWorld, long nextTick, int limit, int amount) {
            advance(nextWorld, nextTick);
            if (amount < 0 || amount > Math.max(0, limit) - used) {
                denied++;
                deniedTotal++;
                return false;
            }
            used += amount;
            return true;
        }

        void clear() {
            world = null;
            tick = Long.MIN_VALUE;
            used = 0;
            denied = 0;
            deniedTotal = 0;
        }
    }

    /**
     * Returns a multiplier for decorative geometry. The main silhouette remains visible at long range;
     * extra rings, glyphs and filaments are reduced first.
     */
    public static float detailScale(ClientLevel level, Vec3 position) {
        if (level == null || level != Minecraft.getInstance().level || position == null) return 0f;
        return detailScale(position.distanceToSqr(cameraPosition()));
    }

    /** Read-only snapshot of live world-visual CPU/GPU timing collected by {@code WorldFrameCost}. */
    public record WorldCostSnapshot(
            boolean adaptive,
            int detailTier,
            double budgetMillis,
            long samples,
            long gpuSamples,
            long emaCpuNanos,
            long emaGpuNanos,
            long p50GpuNanos,
            long p95GpuNanos,
            long peakGpuNanos
    ) {
        public boolean hasGpuSamples() {
            return gpuSamples > 0L && p95GpuNanos >= 0L;
        }
    }

    static final class CostWindow {
        private static final int CAPACITY = 120;
        private final long[] values = new long[CAPACITY];
        private int cursor;
        private int count;
        private long totalSamples;

        synchronized void record(long nanos) {
            if (nanos < 0L) return;
            values[cursor] = nanos;
            cursor = (cursor + 1) % CAPACITY;
            if (count < CAPACITY) count++;
            totalSamples++;
        }

        /** Returns [p50, p95, peak] in nanos, or [-1, -1, -1] when empty. */
        synchronized long[] percentiles() {
            if (count == 0) return new long[]{-1L, -1L, -1L};
            long[] sorted = Arrays.copyOf(values, count);
            Arrays.sort(sorted);
            int p50 = (count - 1) / 2;
            int p95 = Math.min(count - 1, (95 * count - 1) / 100);
            return new long[]{sorted[p50], sorted[p95], sorted[count - 1]};
        }

        synchronized long totalSamples() {
            return totalSamples;
        }

        synchronized void clear() {
            cursor = 0;
            count = 0;
            totalSamples = 0L;
        }
    }

    private static final float[] QUALITY = {.5f, .65f, .82f, 1f};
    private static final CostWindow GPU_WINDOW = new CostWindow();
    private static int tier = 3, over, under, observed;
    private static long cpu, gpu = -1;
    private static boolean adaptive;
    private static double target;
    private static int ceiling = 3;

    /** Called once before polling asynchronous queries. A settings change invalidates queued samples. */
    public static boolean syncWorldSettings() {
        VisualSettings s = VisualLibrary.settings();
        int cap = Math.max(0, Math.min(3, s.detailTier()));
        double budget = s.worldBudgetMillis();
        boolean enabled = s.adaptiveDetail() && Double.isFinite(budget) && budget > 0;
        if (adaptive == enabled && ceiling == cap && Double.compare(target, budget) == 0) return false;
        adaptive = enabled;
        ceiling = cap;
        target = budget;
        resetWorldCost();
        return true;
    }

    public static int detailTier() {
        VisualSettings s = VisualLibrary.settings();
        int ceiling = Math.max(0, Math.min(3, s.detailTier()));
        return s.adaptiveDetail() ? Math.min(ceiling, tier) : ceiling;
    }

    /** Delayed, non-blocking samples from the world dispatcher. Keep hysteresis across frames. */
    public static void observeWorld(long cpuNanos, long gpuNanos) {
        observeWorld(cpuNanos, gpuNanos, true);
    }

    /** Delayed, non-blocking samples; always updates telemetry window, only adjusts adaptive tier when requested. */
    public static void observeWorld(long cpuNanos, long gpuNanos, boolean adjustTier) {
        syncWorldSettings();
        if (cpuNanos < 0 || cpuNanos >= 5_000_000_000L || gpuNanos >= 5_000_000_000L) return;
        cpu = observed == 0 ? cpuNanos : (cpu * 7 + cpuNanos) / 8;
        if (gpuNanos >= 0) {
            gpu = gpu < 0 ? gpuNanos : (gpu * 7 + gpuNanos) / 8;
            GPU_WINDOW.record(gpuNanos);
        }
        observed++;
        if (!adaptive || !adjustTier) return;
        tier = Math.min(ceiling, tier);
        double load = Math.max(cpu, gpu) / (1e6 * target);
        over = load > 1.15 ? over + 1 : 0;
        under = load < .62 ? under + 1 : 0;
        if (over >= 12 || under >= 120) {
            tier = Math.max(0, Math.min(ceiling, tier + (over >= 12 ? -1 : 1)));
            under = over = 0;
        }
    }

    public static void resetWorldCost() {
        tier = 3;
        over = under = observed = 0;
        cpu = 0;
        gpu = -1;
        GPU_WINDOW.clear();
    }

    /** Resets telemetry sample windows for diagnostics reset without disturbing the active adaptive tier. */
    public static void resetWorldCostSamples() {
        observed = 0;
        cpu = 0;
        gpu = -1;
        GPU_WINDOW.clear();
    }

    public static WorldCostSnapshot worldCostSnapshot() {
        long[] pct = GPU_WINDOW.percentiles();
        double budget = target > 0 ? target : VisualLibrary.settings().worldBudgetMillis();
        return new WorldCostSnapshot(adaptive, detailTier(), budget, observed,
                GPU_WINDOW.totalSamples(), cpu, gpu, pct[0], pct[1], pct[2]);
    }

    public static String worldCost() {
        long[] pct = GPU_WINDOW.percentiles();
        String gpuPct = pct[1] < 0 ? "" : " GPU_p50/p95/peak " + (pct[0] / 1000) + "/" + (pct[1] / 1000) + "/" + (pct[2] / 1000) + " us";
        return (adaptive ? "auto " + target + "ms " : "fixed ") + "T" + detailTier() + " CPU " + (observed == 0 ? "-" : cpu / 1000) +
                " GPU " + (gpu < 0 ? "-" : gpu / 1000) + " us" + gpuPct + " n=" + observed + " gpuN=" + GPU_WINDOW.totalSamples();
    }

    public static float detailScale(double distanceSquared) {
        if (!Double.isFinite(distanceSquared) || distanceSquared < 0d) return 0f;
        VisualSettings settings = VisualLibrary.settings();
        double max = Math.max(16d, settings.effectDistance());
        if (distanceSquared > max * max) return 0f;
        double detail = Math.max(16d, Math.min(max, settings.detailDistance()));
        ParticleStatus setting = Minecraft.getInstance().options.particles().get();
        if (setting == ParticleStatus.MINIMAL) return 0.5f;
        double far = max * 0.82d;
        if (distanceSquared > far * far) return 0.5f;
        float quality = QUALITY[detailTier()];
        if (distanceSquared > detail * detail || setting == ParticleStatus.DECREASED) return Math.min(.72f, quality);
        return quality;
    }

    /** Clears counters on logout, dimension change, or client shutdown. */
    public static void clear() {
        for (Channel channel : channels) channel.quota.clear();
        ACTIVE_EFFECTS.clear();
        rejectedEffects = 0;
        resetWorldCost();
    }

    public static boolean contractCheck() {
        Quota quota = new Quota();
        Object first = new Object();
        Object second = new Object();
        boolean valid = !quota.take(first, 5, 0, 1)
                && quota.take(first, 5, 3, 3) && !quota.take(first, 5, 3, 1)
                && !quota.take(first, 5, 2, 1) && quota.take(first, 5, 4, 1)
                && quota.take(first, 6, 3, 3) && !quota.take(first, 6, 3, 1)
                && quota.take(second, 6, 3, 3) && !quota.take(second, 6, 3, 1)
                && !quota.take(second, 6, 3, -1);
        quota.clear();
        if (!valid || !quota.take(second, 6, 3, 3)) return false;
        for (int limit : new int[] {0, 1, 48, 64, 192}) {
            for (int concurrency : new int[] {1, 8, 32}) {
                quota.clear();
                int emitted = 0;
                for (int effect = 0; effect < concurrency; effect++) {
                    for (int particle = 0; particle < 64; particle++) {
                        if (quota.take(first, 10, limit, 1)) emitted++;
                    }
                }
                if (emitted != Math.min(limit, concurrency * 64)) return false;
                quota.advance(first, 10);
                if (quota.take(first, 10, limit, 1) != (emitted < limit)) return false;
                if (quota.take(first, 11, limit, limit + 1)) return false;
                if (!quota.take(first, 11, limit, limit)) return false;
            }
        }
        CostWindow win = new CostWindow();
        if (win.percentiles()[0] != -1L || win.totalSamples() != 0L) return false;
        for (int i = 1; i <= 100; i++) win.record(i * 100_000L);
        long[] pct = win.percentiles();
        if (win.totalSamples() != 100L || pct[0] != 5_000_000L || pct[1] != 9_500_000L || pct[2] != 10_000_000L) return false;
        win.clear();
        if (win.totalSamples() != 0L || win.percentiles()[1] != -1L) return false;
        return true;
    }

    private static int scaledLimit(int limit) {
        limit = Math.round(limit * QUALITY[detailTier()]);
        return switch (Minecraft.getInstance().options.particles().get()) {
            case MINIMAL -> Math.max(0, limit / 4);
            case DECREASED -> Math.max(0, limit / 2);
            default -> Math.max(0, limit);
        };
    }

    private static Vec3 cameraPosition() {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
    }
}
