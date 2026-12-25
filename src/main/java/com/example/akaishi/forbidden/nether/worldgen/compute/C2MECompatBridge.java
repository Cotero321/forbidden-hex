package com.example.akaishi.forbidden.nether.worldgen.compute;

import net.minecraftforge.fml.ModList;

import java.util.List;

/**
 * Runtime detection and tuning bridge for C2ME (Forge port / Sinytra Connector + C2ME).
 * Safe to invoke outside Forge bootstrap (e.g., standalone JVM self-tests).
 */
public final class C2MECompatBridge {
    private static final List<String> C2ME_MOD_IDS = List.of(
            "c2me",
            "c2mef",
            "c2me_base",
            "c2me_threading_worldgen",
            "c2me_opts_worldgen_general"
    );

    private static volatile Boolean cachedDetected;
    private static volatile int configuredMaxGpuBatchSize = 16;

    private C2MECompatBridge() {
    }

    public static void setConfiguredMaxGpuBatchSize(int maxBatch) {
        configuredMaxGpuBatchSize = Math.max(4, Math.min(32, maxBatch));
    }

    public static boolean isC2meLoaded() {
        Boolean detected = cachedDetected;
        if (detected != null) {
            return detected;
        }
        boolean found = false;
        try {
            ModList modList = ModList.get();
            if (modList != null) {
                for (String id : C2ME_MOD_IDS) {
                    if (modList.isLoaded(id)) {
                        found = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
            // Standalone unit-test JVM without FML ModList initialized.
            found = false;
        }
        cachedDetected = found;
        return found;
    }

    /** Larger short-lived cache when C2ME runs many concurrent chunk pipelines in parallel. */
    public static int recommendedPrecomputeCacheSize() {
        return isC2meLoaded() ? 512 : 192;
    }

    /** Larger column-climate cache under C2ME because BIOMES -> FEATURES in-flight window is wider. */
    public static int recommendedClimateCacheSize() {
        return isC2meLoaded() ? 1024 : 384;
    }

    /** Adaptive GPU micro-batch window (Phase 2) in nanoseconds: 1.5 ms with C2ME, 4.0 ms otherwise. */
    public static long recommendedBatchWindowNanos() {
        return isC2meLoaded() ? 1_500_000L : 4_000_000L;
    }

    /** Dedicated daemon worker pool size: conservative when C2ME already saturates cores. */
    public static int recommendedWorkerThreads() {
        int cores = Runtime.getRuntime().availableProcessors();
        if (isC2meLoaded()) {
            return Math.max(1, Math.min(2, cores / 4));
        }
        return Math.max(2, Math.min(6, Math.max(2, cores / 2)));
    }

    /** Maximum concurrent speculative prefetch chunks in flight. */
    public static int recommendedPrefetchBudget() {
        return isC2meLoaded() ? 24 : 32;
    }

    /** Maximum chunks coalesced into one GPU compute dispatch. */
    public static int recommendedMaxGpuBatchSize() {
        int configured = configuredMaxGpuBatchSize;
        return isC2meLoaded() ? Math.min(configured, 12) : configured;
    }
}
