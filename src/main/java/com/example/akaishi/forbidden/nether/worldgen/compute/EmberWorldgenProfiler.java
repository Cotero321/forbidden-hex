package com.example.akaishi.forbidden.nether.worldgen.compute;

import java.util.EnumMap;
import java.util.Locale;
import java.util.concurrent.atomic.LongAdder;

/**
 * Lock-free worldgen stage timing and bypass profiler for the Ember dimension.
 * Pure server/common Java with zero client references.
 */
public final class EmberWorldgenProfiler {
    public enum Stage {
        BASE_HEIGHT("base_height"),
        BASE_COLUMN("base_column"),
        BIOMES("biomes"),
        NOISE("noise"),
        SURFACE("surface"),
        BASINS("basins"),
        ECOLOGY("ecology");

        public final String label;

        Stage(String label) {
            this.label = label;
        }
    }

    public enum BypassReason {
        BLENDER("blender"),
        BEARDIFIER("beardifier"),
        PROFILE_INVALID("profile_invalid"),
        CANARY_TRIPPED("canary_tripped"),
        DISABLED("disabled"),
        NON_PROTO_CHUNK("non_proto"),
        BASINS_DRY_SKIP("basins_dry_skip"),
        SURFACE_BAKED_SKIP("surface_baked_skip"),
        CACHE_HIT("precomputed_hit"),
        CACHE_MISS("precomputed_miss"),
        PREFETCH_SUBMITTED("prefetch_sub"),
        PREFETCH_HIT("prefetch_hit"),
        BATCH_POOL_EXEC("cpu_pool"),
        GPU_BATCH_SUBMITTED("gpu_batches"),
        GPU_CHUNK_COMPLETED("gpu_chunks"),
        GPU_FALLBACK_CPU("gpu_fallback_cpu"),
        GPU_CANARY_TRIPPED("gpu_canary_tripped");

        public final String label;

        BypassReason(String label) {
            this.label = label;
        }
    }

    private static final class StageCounters {
        final LongAdder calls = new LongAdder();
        final LongAdder fastHits = new LongAdder();
        final LongAdder totalNanos = new LongAdder();

        void reset() {
            calls.reset();
            fastHits.reset();
            totalNanos.reset();
        }
    }

    private static final EnumMap<Stage, StageCounters> STAGES = new EnumMap<>(Stage.class);
    private static final EnumMap<BypassReason, LongAdder> REASONS = new EnumMap<>(BypassReason.class);

    static {
        for (Stage stage : Stage.values()) {
            STAGES.put(stage, new StageCounters());
        }
        for (BypassReason reason : BypassReason.values()) {
            REASONS.put(reason, new LongAdder());
        }
    }

    private EmberWorldgenProfiler() {
    }

    public static void record(Stage stage, long elapsedNanos, boolean fastPath) {
        StageCounters counters = STAGES.get(stage);
        counters.calls.increment();
        if (fastPath) {
            counters.fastHits.increment();
        }
        if (elapsedNanos > 0L) {
            counters.totalNanos.add(elapsedNanos);
        }
    }

    public static void recordReason(BypassReason reason) {
        REASONS.get(reason).increment();
    }

    public static long calls(Stage stage) {
        return STAGES.get(stage).calls.sum();
    }

    public static long fastHits(Stage stage) {
        return STAGES.get(stage).fastHits.sum();
    }

    public static long totalNanos(Stage stage) {
        return STAGES.get(stage).totalNanos.sum();
    }

    public static long reasonCount(BypassReason reason) {
        return REASONS.get(reason).sum();
    }

    public static void reset() {
        for (StageCounters counters : STAGES.values()) {
            counters.reset();
        }
        for (LongAdder adder : REASONS.values()) {
            adder.reset();
        }
    }

    public static String formatReport(boolean fastEnabled, boolean circuitOpen, String tripReason, boolean c2mePresent) {
        StringBuilder sb = new StringBuilder();
        sb.append("[EmberPerf] fastPath=").append(fastEnabled)
                .append(" circuitOpen=").append(circuitOpen)
                .append(" c2me=").append(c2mePresent);
        if (tripReason != null && !tripReason.isEmpty()) {
            sb.append(" tripReason=").append(tripReason);
        }
        sb.append("\n  backend: ").append(EmberBatchCoordinator.statusSummary());
        for (Stage stage : Stage.values()) {
            StageCounters c = STAGES.get(stage);
            long count = c.calls.sum();
            if (count == 0L) {
                continue;
            }
            long fast = c.fastHits.sum();
            double totalMs = c.totalNanos.sum() / 1_000_000.0;
            double avgMs = totalMs / count;
            double pct = (fast * 100.0) / count;
            sb.append(String.format(Locale.ROOT,
                    "%n  %-11s calls=%-6d fast=%-6d (%.1f%%) total=%7.2fms avg=%.3fms",
                    stage.label, count, fast, pct, totalMs, avgMs));
        }
        StringBuilder reasons = new StringBuilder();
        for (BypassReason reason : BypassReason.values()) {
            long n = REASONS.get(reason).sum();
            if (n > 0L) {
                if (!reasons.isEmpty()) reasons.append(", ");
                reasons.append(reason.label).append('=').append(n);
            }
        }
        if (!reasons.isEmpty()) {
            sb.append("\n  counters: ").append(reasons);
        }
        return sb.toString();
    }
}
