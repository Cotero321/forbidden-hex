package com.example.akaishi.forbidden.nether.worldgen.compute;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Pure-Java SPI for pluggable Ember terrain compute backends.
 *
 * <p>Lives in the server-safe {@code worldgen.compute} package with zero client/GL references.
 * Dedicated servers run the built-in parallel CPU backend; clients with OpenGL 4.3 + FP64 support
 * may register an optional GPU compute-shader backend through {@code AkaishiForbiddenClientSetup}.
 */
public interface EmberComputeBackend {
    enum BackendMode {
        AUTO,
        CPU,
        GPU
    }

    /** Single chunk compute request bundled into a micro-batch. */
    record BatchRequest(
            int chunkX,
            int chunkZ,
            long biomeZoomSeed,
            boolean speculative,
            long enqueuedNanos,
            CompletableFuture<EmberChunkData> future) {
    }

    /** Stable identifier such as {@code "cpu_fused"} or {@code "gl43_compute"}. */
    String id();

    /** Returns true if this backend is initialized, healthy, and enabled for dispatch. */
    boolean isAvailable();

    /** Returns true if coalescing multiple chunks into a micro-batch improves throughput. */
    boolean supportsBatching();

    /** Submits a non-empty batch of chunks; each request's {@link BatchRequest#future()} must be completed. */
    void submitBatch(EmberTerrainProfile profile, List<BatchRequest> batch, Executor cpuAssemblyExecutor);

    /** Releases profile-scoped resources (e.g. uploaded noise SSBOs) and resets transient fault state. */
    void clearProfileCaches();

    /** Resets any tripped backend-local fault latch (e.g. from {@code /fh_ember_perf reset}). */
    default void resetFaultLatch() {
    }

    /** Notifies the backend that consecutive urgent GPU batches exceeded deadline (e.g. software FP64). */
    default void onUrgentTimeoutTrip(String reason) {
    }

    /** Human-readable one-line status for {@code /fh_ember_perf status}. */
    String statusSummary();
}
