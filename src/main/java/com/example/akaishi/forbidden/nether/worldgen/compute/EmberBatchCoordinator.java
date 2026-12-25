package com.example.akaishi.forbidden.nether.worldgen.compute;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.RandomState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Phase 2 parallel batch compute coordinator for the Ember dimension.
 *
 * <p>Provides:
 * <ul>
 *   <li>Dedicated daemon CPU compute pool (C2ME-aware sizing) with strict priority separation
 *       between urgent chunk-gen calls and speculative prefetch chunks;</li>
 *   <li>Adaptive micro-batch coalescing when an optional client GPU compute backend is active;</li>
 *   <li>Zero-deadlock deadline watchdog: if any urgent chunk stalls in the GPU pipeline (e.g.
 *       client paused/minimized), it transparently completes on the CPU pool;</li>
 *   <li>Clean server-stop drainage wired into {@link EmberComputeService#clearAllServerState()}.</li>
 * </ul>
 */
public final class EmberBatchCoordinator {
    private static final Logger LOGGER = LoggerFactory.getLogger(EmberBatchCoordinator.class);
    private static final long GPU_URGENT_DEADLINE_NS = TimeUnit.MILLISECONDS.toNanos(30L);
    public static final int MAX_CONSECUTIVE_GPU_TIMEOUTS = 6;

    private static final AtomicReference<EmberComputeBackend.BackendMode> BACKEND_MODE =
            new AtomicReference<>(parseInitialMode());
    private static final AtomicBoolean PREFETCH_ENABLED = new AtomicBoolean(
            !"false".equalsIgnoreCase(System.getProperty("forbidden_hex.ember.prefetch", "true")));

    private static final AtomicReference<EmberComputeBackend> GPU_BACKEND = new AtomicReference<>(null);
    private static final AtomicInteger CONSECUTIVE_GPU_TIMEOUTS = new AtomicInteger(0);
    private static final AtomicBoolean GPU_SLOW_TRIPPED = new AtomicBoolean(false);
    private static final AtomicInteger SPECULATIVE_IN_FLIGHT = new AtomicInteger(0);
    private static final AtomicInteger THREAD_COUNTER = new AtomicInteger(0);

    private static volatile ExecutorService cpuPool;
    private static volatile ScheduledExecutorService batchTimer;

    private record QueuedGpuItem(EmberTerrainProfile profile, EmberComputeBackend.BatchRequest request) {
    }

    private static final ConcurrentLinkedQueue<QueuedGpuItem> GPU_QUEUE = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger GPU_QUEUE_SIZE = new AtomicInteger(0);
    private static final AtomicBoolean FLUSH_SCHEDULED = new AtomicBoolean(false);
    private static volatile ScheduledFuture<?> pendingFlushTask;

    private EmberBatchCoordinator() {
    }

    private static EmberComputeBackend.BackendMode parseInitialMode() {
        String prop = System.getProperty("forbidden_hex.ember.backend", "auto").trim().toLowerCase(Locale.ROOT);
        return switch (prop) {
            case "cpu" -> EmberComputeBackend.BackendMode.CPU;
            case "gpu" -> EmberComputeBackend.BackendMode.GPU;
            default -> EmberComputeBackend.BackendMode.AUTO;
        };
    }

    /** Registers the optional client-side GPU compute backend (invoked only from client setup). */
    public static void registerGpuBackend(EmberComputeBackend backend) {
        GPU_BACKEND.set(backend);
        CONSECUTIVE_GPU_TIMEOUTS.set(0);
        GPU_SLOW_TRIPPED.set(false);
        if (backend != null) {
            LOGGER.info("Registered Ember GPU compute backend: {} ({})", backend.id(), backend.statusSummary());
        }
    }

    public static EmberComputeBackend registeredGpuBackend() {
        return GPU_BACKEND.get();
    }

    public static EmberComputeBackend.BackendMode backendMode() {
        return BACKEND_MODE.get();
    }

    public static void setBackendMode(EmberComputeBackend.BackendMode mode) {
        BACKEND_MODE.set(mode == null ? EmberComputeBackend.BackendMode.AUTO : mode);
    }

    public static boolean isPrefetchEnabled() {
        return PREFETCH_ENABLED.get();
    }

    public static boolean setPrefetchEnabled(boolean enabled) {
        PREFETCH_ENABLED.set(enabled);
        return enabled;
    }

    public static int speculativeInFlight() {
        return SPECULATIVE_IN_FLIGHT.get();
    }

    public static boolean isGpuBackendActive() {
        EmberComputeBackend.BackendMode mode = BACKEND_MODE.get();
        if (mode == EmberComputeBackend.BackendMode.CPU || GPU_SLOW_TRIPPED.get()) {
            return false;
        }
        EmberComputeBackend gpu = GPU_BACKEND.get();
        return gpu != null && gpu.isAvailable();
    }

    public static boolean isGpuSlowTripped() {
        return GPU_SLOW_TRIPPED.get();
    }

    public static String activeBackendId() {
        if (isGpuBackendActive()) {
            return GPU_BACKEND.get().id();
        }
        return "cpu_fused";
    }

    /**
     * Submits a chunk for fused computation, deduplicating against any in-flight speculative prefetch
     * or prior {@code BIOMES} scheduling.
     */
    public static CompletableFuture<EmberChunkData> submitChunk(RandomState randomState,
                                                                EmberTerrainProfile profile,
                                                                ChunkPos pos,
                                                                long biomeZoomSeed,
                                                                Executor callerExecutor,
                                                                boolean speculative) {
        if (speculative) {
            if (EmberPrecomputedChunkCache.hasFuture(randomState, pos)) {
                return null;
            }
            if (SPECULATIVE_IN_FLIGHT.get() >= C2MECompatBridge.recommendedPrefetchBudget()) {
                return null;
            }
        }

        AtomicBoolean newlyCreated = new AtomicBoolean(false);
        CompletableFuture<EmberChunkData> result = EmberPrecomputedChunkCache.getOrCreateFuture(randomState, pos, () -> {
            newlyCreated.set(true);
            return dispatchCompute(profile, pos.x, pos.z, biomeZoomSeed, callerExecutor, speculative);
        });

        if (!newlyCreated.get() && !speculative) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.PREFETCH_HIT);
        } else if (newlyCreated.get() && speculative) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.PREFETCH_SUBMITTED);
        }
        return result;
    }

    /** Direct batch compute helper (used by benchmarks and standalone tests without cache coupling). */
    public static List<CompletableFuture<EmberChunkData>> computeBatchDirect(EmberTerrainProfile profile,
                                                                             List<ChunkPos> coords,
                                                                             long biomeZoomSeed,
                                                                             boolean allowGpu) {
        List<CompletableFuture<EmberChunkData>> futures = new ArrayList<>(coords.size());
        Executor pool = ensureCpuPool();
        if (allowGpu && isGpuBackendActive()) {
            EmberComputeBackend gpu = GPU_BACKEND.get();
            List<EmberComputeBackend.BatchRequest> batch = new ArrayList<>(coords.size());
            long now = System.nanoTime();
            for (ChunkPos p : coords) {
                CompletableFuture<EmberChunkData> f = new CompletableFuture<>();
                futures.add(f);
                batch.add(new EmberComputeBackend.BatchRequest(p.x, p.z, biomeZoomSeed, false, now, f));
            }
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.GPU_BATCH_SUBMITTED);
            gpu.submitBatch(profile, batch, pool);
            scheduleUrgentWatchdog(gpu, profile, batch, pool);
            return futures;
        }
        for (ChunkPos p : coords) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.BATCH_POOL_EXEC);
            futures.add(CompletableFuture.supplyAsync(
                    () -> EmberCpuFastPath.computeChunk(profile, p.x, p.z, biomeZoomSeed), pool));
        }
        return futures;
    }

    private static CompletableFuture<EmberChunkData> dispatchCompute(EmberTerrainProfile profile,
                                                                     int chunkX, int chunkZ,
                                                                     long biomeZoomSeed,
                                                                     Executor callerExecutor,
                                                                     boolean speculative) {
        CompletableFuture<EmberChunkData> future = new CompletableFuture<>();
        if (speculative) {
            SPECULATIVE_IN_FLIGHT.incrementAndGet();
            future.whenComplete((data, err) -> SPECULATIVE_IN_FLIGHT.decrementAndGet());
        }

        if (isGpuBackendActive()) {
            EmberComputeBackend gpu = GPU_BACKEND.get();
            if (gpu != null && gpu.isAvailable()) {
                enqueueForGpu(profile, new EmberComputeBackend.BatchRequest(
                        chunkX, chunkZ, biomeZoomSeed, speculative, System.nanoTime(), future));
                return future;
            }
        }

        // Parallel CPU fast-path: speculative tasks always run on our low-priority daemon pool;
        // urgent tasks use our dedicated compute pool unless C2ME owns the thread pool.
        Executor targetExecutor = (speculative || callerExecutor == null || !C2MECompatBridge.isC2meLoaded())
                ? ensureCpuPool()
                : callerExecutor;
        EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.BATCH_POOL_EXEC);
        targetExecutor.execute(() -> {
            if (future.isDone()) {
                return;
            }
            try {
                future.complete(EmberCpuFastPath.computeChunk(profile, chunkX, chunkZ, biomeZoomSeed));
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        return future;
    }

    private static void enqueueForGpu(EmberTerrainProfile profile, EmberComputeBackend.BatchRequest req) {
        GPU_QUEUE.add(new QueuedGpuItem(profile, req));
        int depth = GPU_QUEUE_SIZE.incrementAndGet();
        int maxBatch = C2MECompatBridge.recommendedMaxGpuBatchSize();
        if (depth >= maxBatch) {
            flushGpuQueueNow();
            return;
        }
        if (FLUSH_SCHEDULED.compareAndSet(false, true)) {
            long delayNs = C2MECompatBridge.recommendedBatchWindowNanos();
            pendingFlushTask = ensureTimer().schedule(
                    EmberBatchCoordinator::flushGpuQueueNow, delayNs, TimeUnit.NANOSECONDS);
        }
    }

    /** Drains queued GPU requests into profile-grouped micro-batches and submits them to the GPU backend. */
    public static void flushGpuQueueNow() {
        FLUSH_SCHEDULED.set(false);
        EmberComputeBackend gpu = GPU_BACKEND.get();
        Executor pool = ensureCpuPool();
        int maxBatch = C2MECompatBridge.recommendedMaxGpuBatchSize();

        while (true) {
            QueuedGpuItem first = GPU_QUEUE.poll();
            if (first == null) {
                return;
            }
            GPU_QUEUE_SIZE.decrementAndGet();
            if (first.request().future().isDone()) {
                continue;
            }

            EmberTerrainProfile activeProfile = first.profile();
            List<EmberComputeBackend.BatchRequest> batch = new ArrayList<>(Math.min(maxBatch, 16));
            batch.add(first.request());

            while (batch.size() < maxBatch) {
                QueuedGpuItem peek = GPU_QUEUE.peek();
                if (peek == null || peek.profile() != activeProfile) {
                    break;
                }
                QueuedGpuItem next = GPU_QUEUE.poll();
                if (next == null) {
                    break;
                }
                GPU_QUEUE_SIZE.decrementAndGet();
                if (!next.request().future().isDone()) {
                    batch.add(next.request());
                }
            }

            if (gpu != null && gpu.isAvailable() && isGpuBackendActive()) {
                EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.GPU_BATCH_SUBMITTED);
                try {
                    gpu.submitBatch(activeProfile, batch, pool);
                    scheduleUrgentWatchdog(gpu, activeProfile, batch, pool);
                } catch (Throwable t) {
                    LOGGER.warn("Ember GPU batch dispatch threw; failing batch over to CPU pool", t);
                    failoverBatchToCpu(activeProfile, batch, pool);
                }
            } else {
                failoverBatchToCpu(activeProfile, batch, pool);
            }
        }
    }

    private static void scheduleUrgentWatchdog(EmberComputeBackend dispatchedGpu,
                                               EmberTerrainProfile profile,
                                               List<EmberComputeBackend.BatchRequest> batch,
                                               Executor pool) {
        boolean hasUrgent = false;
        for (EmberComputeBackend.BatchRequest r : batch) {
            if (!r.speculative()) {
                hasUrgent = true;
                break;
            }
        }
        if (!hasUrgent) {
            return;
        }
        ensureTimer().schedule(() -> {
            int timedOut = 0;
            for (EmberComputeBackend.BatchRequest req : batch) {
                if (!req.speculative() && !req.future().isDone()) {
                    timedOut++;
                    EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.GPU_FALLBACK_CPU);
                    pool.execute(() -> {
                        if (!req.future().isDone()) {
                            try {
                                req.future().complete(EmberCpuFastPath.computeChunk(
                                        profile, req.chunkX(), req.chunkZ(), req.biomeZoomSeed()));
                            } catch (Throwable t) {
                                req.future().completeExceptionally(t);
                            }
                        }
                    });
                }
            }
            if (GPU_BACKEND.get() == dispatchedGpu) {
                if (timedOut == 0) {
                    CONSECUTIVE_GPU_TIMEOUTS.set(0);
                } else {
                    int streak = CONSECUTIVE_GPU_TIMEOUTS.incrementAndGet();
                    if (streak >= MAX_CONSECUTIVE_GPU_TIMEOUTS && GPU_SLOW_TRIPPED.compareAndSet(false, true)) {
                        LOGGER.warn("Ember GPU backend ({}) missed urgent 30ms deadline {} consecutive times "
                                        + "(likely software-emulated FP64 or saturated GPU); auto-disabling GPU offload.",
                                dispatchedGpu.id(), streak);
                        dispatchedGpu.onUrgentTimeoutTrip("gpu_too_slow_for_deadline");
                    }
                }
            }
        }, GPU_URGENT_DEADLINE_NS, TimeUnit.NANOSECONDS);
    }

    private static void failoverBatchToCpu(EmberTerrainProfile profile,
                                           List<EmberComputeBackend.BatchRequest> batch,
                                           Executor pool) {
        for (EmberComputeBackend.BatchRequest req : batch) {
            if (req.future().isDone()) {
                continue;
            }
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.GPU_FALLBACK_CPU);
            pool.execute(() -> {
                if (!req.future().isDone()) {
                    try {
                        req.future().complete(EmberCpuFastPath.computeChunk(
                                profile, req.chunkX(), req.chunkZ(), req.biomeZoomSeed()));
                    } catch (Throwable t) {
                        req.future().completeExceptionally(t);
                    }
                }
            });
        }
    }

    public static ExecutorService ensureCpuPool() {
        ExecutorService existing = cpuPool;
        if (existing != null && !existing.isShutdown()) {
            return existing;
        }
        synchronized (EmberBatchCoordinator.class) {
            existing = cpuPool;
            if (existing == null || existing.isShutdown()) {
                int threads = C2MECompatBridge.recommendedWorkerThreads();
                existing = Executors.newFixedThreadPool(threads, runnable -> {
                    Thread t = new Thread(runnable, "EmberCompute-" + THREAD_COUNTER.incrementAndGet());
                    t.setDaemon(true);
                    t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
                    return t;
                });
                cpuPool = existing;
            }
            return existing;
        }
    }

    private static ScheduledExecutorService ensureTimer() {
        ScheduledExecutorService existing = batchTimer;
        if (existing != null && !existing.isShutdown()) {
            return existing;
        }
        synchronized (EmberBatchCoordinator.class) {
            existing = batchTimer;
            if (existing == null || existing.isShutdown()) {
                existing = Executors.newSingleThreadScheduledExecutor(runnable -> {
                    Thread t = new Thread(runnable, "EmberCompute-BatchTimer");
                    t.setDaemon(true);
                    t.setPriority(Thread.NORM_PRIORITY);
                    return t;
                });
                batchTimer = existing;
            }
            return existing;
        }
    }

    public static void resetFaultLatches() {
        CONSECUTIVE_GPU_TIMEOUTS.set(0);
        GPU_SLOW_TRIPPED.set(false);
        EmberComputeBackend gpu = GPU_BACKEND.get();
        if (gpu != null) {
            gpu.resetFaultLatch();
        }
    }

    public static String statusSummary() {
        EmberComputeBackend gpu = GPU_BACKEND.get();
        String gpuInfo = gpu == null ? "none (server/unregistered)" : gpu.statusSummary();
        return String.format(Locale.ROOT,
                "mode=%s active=%s workers=%d prefetch=%s(inFlight=%d/%d) gpu=[%s]",
                BACKEND_MODE.get().name().toLowerCase(Locale.ROOT),
                activeBackendId(),
                C2MECompatBridge.recommendedWorkerThreads(),
                PREFETCH_ENABLED.get(),
                SPECULATIVE_IN_FLIGHT.get(),
                C2MECompatBridge.recommendedPrefetchBudget(),
                gpuInfo);
    }

    /** Drains queued tasks and clears backend profile caches on server stop. */
    public static void clearAllServerState() {
        ScheduledFuture<?> task = pendingFlushTask;
        if (task != null) {
            task.cancel(false);
            pendingFlushTask = null;
        }
        FLUSH_SCHEDULED.set(false);
        QueuedGpuItem item;
        while ((item = GPU_QUEUE.poll()) != null) {
            GPU_QUEUE_SIZE.decrementAndGet();
            item.request().future().cancel(false);
        }
        GPU_QUEUE_SIZE.set(0);
        CONSECUTIVE_GPU_TIMEOUTS.set(0);
        SPECULATIVE_IN_FLIGHT.set(0);

        EmberComputeBackend gpu = GPU_BACKEND.get();
        if (gpu != null) {
            gpu.clearProfileCaches();
        }

        synchronized (EmberBatchCoordinator.class) {
            if (batchTimer != null) {
                batchTimer.shutdownNow();
                batchTimer = null;
            }
            if (cpuPool != null) {
                cpuPool.shutdownNow();
                cpuPool = null;
            }
        }
    }
}
