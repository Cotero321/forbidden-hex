package com.example.akaishi.forbidden.forge.client.worldgen;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.nether.worldgen.compute.C2MECompatBridge;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberComputeBackend;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberComputeService;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberCpuFastPath;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberLatticePayload;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberNoiseSnapshots;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberTerrainProfile;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberWorldgenProfiler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.DoubleBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Client-only OpenGL 4.3 + FP64 compute-shader backend for Ember terrain lattice & climate offload.
 *
 * <p>Strictly isolated in {@code forge.client.worldgen} and registered solely through
 * {@code AkaishiForbiddenClientSetup} so dedicated servers never touch LWJGL or client classes.
 *
 * <p>Design highlights:
 * <ul>
 *   <li>Zero render-thread stalls: dispatches batches on {@link TickEvent.RenderTickEvent} (Phase.END)
 *       into a 2-slot double-buffered SSBO ring and polls completion via non-blocking {@code glFenceSync};</li>
 *   <li>Zero GL state leaks: restores {@code GL_CURRENT_PROGRAM} and unbinds SSBO slots after every pass;</li>
 *   <li>Isolated GPU Canary Gate: verifies chunk 0 of the first batch per profile against CPU reference
 *       ({@code <= 1e-6}) and trips only the GPU latch on driver discrepancy while keeping CPU fast path alive.</li>
 * </ul>
 */
public final class EmberGl43ComputeBackend implements EmberComputeBackend {
    private static final Logger LOGGER = LoggerFactory.getLogger(EmberGl43ComputeBackend.class);
    private static final double GPU_CANARY_EPSILON = 1.0e-6D;
    private static final int MAX_RING_SLOTS = 2;

    public static final EmberGl43ComputeBackend INSTANCE = new EmberGl43ComputeBackend();

    private record PendingDispatch(EmberTerrainProfile profile, List<BatchRequest> batch, Executor cpuExecutor) {
    }

    private static final class RingSlot {
        int coordsSsbo;
        int latColsSsbo;
        int payloadSsbo;
        int allocatedChunks;
        long fence;
        PendingDispatch active;
    }

    private final ConcurrentLinkedQueue<PendingDispatch> pendingQueue = new ConcurrentLinkedQueue<>();
    private final RingSlot[] slots = new RingSlot[MAX_RING_SLOTS];

    private volatile boolean initialized;
    private volatile boolean supported;
    private volatile String initDiagnostic = "awaiting_render_thread";
    private final AtomicBoolean gpuFaulted = new AtomicBoolean(false);
    private volatile String gpuFaultReason = "";
    private final AtomicBoolean disposeRequested = new AtomicBoolean(false);
    private final AtomicBoolean registered = new AtomicBoolean(false);

    private int columnProgram;
    private int densityProgram;
    private int colBatchUniform = -1;
    private int denBatchUniform = -1;

    private int octaveParamsSsbo;
    private int permTableSsbo;
    private int noiseMetaSsbo;
    private int noiseScaleSsbo;
    private EmberTerrainProfile uploadedProfile;
    private volatile EmberTerrainProfile canaryVerifiedProfile;

    private final AtomicLong totalBatchesDispatched = new AtomicLong();
    private final AtomicLong totalChunksReadback = new AtomicLong();

    private EmberGl43ComputeBackend() {
        for (int i = 0; i < MAX_RING_SLOTS; i++) {
            slots[i] = new RingSlot();
        }
    }

    /** Registers this backend with {@link EmberComputeService} and Forge client events (client-only). */
    public static void registerClient() {
        if (!INSTANCE.registered.compareAndSet(false, true)) {
            return;
        }
        EmberComputeService.registerGpuBackend(INSTANCE);
        MinecraftForge.EVENT_BUS.addListener((TickEvent.RenderTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                INSTANCE.onRenderTickEnd();
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) ->
                INSTANCE.clearProfileCaches());
    }

    @Override
    public String id() {
        return "gl43_compute";
    }

    @Override
    public boolean isAvailable() {
        if (!initialized || !supported || gpuFaulted.get()) {
            return false;
        }
        try {
            return ForbiddenVisualConfig.EMBER_GPU_OFFLOAD.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    @Override
    public boolean supportsBatching() {
        return true;
    }

    @Override
    public void submitBatch(EmberTerrainProfile profile, List<BatchRequest> batch, Executor cpuAssemblyExecutor) {
        if (!isAvailable()) {
            fallbackToCpu(profile, batch, cpuAssemblyExecutor);
            return;
        }
        pendingQueue.add(new PendingDispatch(profile, batch, cpuAssemblyExecutor));
    }

    @Override
    public void clearProfileCaches() {
        disposeRequested.set(true);
        canaryVerifiedProfile = null;
        PendingDispatch pending;
        while ((pending = pendingQueue.poll()) != null) {
            for (BatchRequest req : pending.batch()) {
                req.future().cancel(false);
            }
        }
    }

    @Override
    public void resetFaultLatch() {
        gpuFaulted.set(false);
        gpuFaultReason = "";
        canaryVerifiedProfile = null;
    }

    @Override
    public void onUrgentTimeoutTrip(String reason) {
        tripGpuFault(reason == null || reason.isBlank() ? "gpu_too_slow_for_deadline" : reason, null);
    }

    @Override
    public String statusSummary() {
        if (!initialized) {
            return "uninitialized(" + initDiagnostic + ")";
        }
        if (!supported) {
            return "unsupported(" + initDiagnostic + ")";
        }
        if (gpuFaulted.get()) {
            return "faulted(" + gpuFaultReason + ")";
        }
        boolean configEnabled = true;
        try {
            configEnabled = ForbiddenVisualConfig.EMBER_GPU_OFFLOAD.get();
        } catch (IllegalStateException ignored) {
        }
        return String.format(Locale.ROOT, "ready(cfg=%s, batches=%d, chunks=%d)",
                configEnabled, totalBatchesDispatched.get(), totalChunksReadback.get());
    }

    private void onRenderTickEnd() {
        if (!initialized) {
            initOnRenderThread();
        }
        try {
            C2MECompatBridge.setConfiguredMaxGpuBatchSize(ForbiddenVisualConfig.EMBER_GPU_MAX_BATCH.get());
        } catch (IllegalStateException ignored) {
        }
        if (disposeRequested.compareAndSet(true, false)) {
            releaseProfileResourcesOnRenderThread();
        }
        if (!supported || gpuFaulted.get()) {
            drainPendingToCpu();
            return;
        }
        if (!hasActiveOrPendingWork()) {
            return;
        }

        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        try {
            // 1. Poll any in-flight GPU ring slots without blocking the render thread.
            for (RingSlot slot : slots) {
                if (slot.active != null && slot.fence != 0L) {
                    int status = GL32.glClientWaitSync(slot.fence, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, 0L);
                    if (status == GL32.GL_ALREADY_SIGNALED || status == GL32.GL_CONDITION_SATISFIED) {
                        readbackSlotOnRenderThread(slot);
                    }
                }
            }

            // 2. Dispatch pending batches into any free ring slots (max 2 per frame).
            for (RingSlot slot : slots) {
                if (slot.active != null) {
                    continue;
                }
                PendingDispatch next = pollLiveDispatch();
                if (next == null) {
                    break;
                }
                dispatchSlotOnRenderThread(slot, next);
            }
        } catch (Throwable t) {
            tripGpuFault("gl_runtime_exception: " + t.getMessage(), t);
            drainInFlightToCpu();
            drainPendingToCpu();
        } finally {
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, 0);
            for (int binding = 0; binding <= 6; binding++) {
                GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, binding, 0);
            }
            GL20.glUseProgram(prevProgram);
        }
    }

    private boolean hasActiveOrPendingWork() {
        if (!pendingQueue.isEmpty()) {
            return true;
        }
        for (RingSlot slot : slots) {
            if (slot.active != null) {
                return true;
            }
        }
        return false;
    }

    private PendingDispatch pollLiveDispatch() {
        while (true) {
            PendingDispatch next = pendingQueue.poll();
            if (next == null) {
                return null;
            }
            boolean anyPending = false;
            for (BatchRequest req : next.batch()) {
                if (!req.future().isDone()) {
                    anyPending = true;
                    break;
                }
            }
            if (anyPending) {
                return next;
            }
        }
    }

    private void initOnRenderThread() {
        initialized = true;
        try {
            GLCapabilities caps = GL.getCapabilities();
            if (!caps.OpenGL43 || !caps.GL_ARB_compute_shader || !caps.GL_ARB_shader_storage_buffer_object) {
                supported = false;
                initDiagnostic = "requires_OpenGL_4.3_compute";
                return;
            }
            if (!caps.GL_ARB_gpu_shader_fp64 && !caps.OpenGL40) {
                supported = false;
                initDiagnostic = "requires_FP64_shader_support";
                return;
            }

            columnProgram = compileComputeProgram("ember_columns", EmberGl43ShaderSource.COLUMN_COMPUTE_SHADER);
            densityProgram = compileComputeProgram("ember_density", EmberGl43ShaderSource.DENSITY_COMPUTE_SHADER);
            colBatchUniform = GL20.glGetUniformLocation(columnProgram, "uBatchSize");
            denBatchUniform = GL20.glGetUniformLocation(densityProgram, "uBatchSize");
            supported = true;
            initDiagnostic = "ok";
            LOGGER.info("Ember OpenGL 4.3 FP64 compute backend initialized cleanly.");
        } catch (Throwable t) {
            supported = false;
            initDiagnostic = "compile_failed:" + t.getMessage();
            LOGGER.warn("Ember OpenGL 4.3 compute backend unavailable ({}); staying on Phase 2 parallel CPU pool.",
                    t.getMessage());
            deleteProgramSafe(columnProgram);
            deleteProgramSafe(densityProgram);
            columnProgram = 0;
            densityProgram = 0;
        }
    }

    private static int compileComputeProgram(String label, String source) {
        int shader = GL20.glCreateShader(GL43.GL_COMPUTE_SHADER);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(shader, 4096);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException(label + " compile failed: " + log);
        }
        int program = GL20.glCreateProgram();
        GL20.glAttachShader(program, shader);
        GL20.glLinkProgram(program);
        GL20.glDeleteShader(shader);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetProgramInfoLog(program, 4096);
            GL20.glDeleteProgram(program);
            throw new IllegalStateException(label + " link failed: " + log);
        }
        return program;
    }

    private void ensureProfileUploaded(EmberTerrainProfile profile) {
        if (uploadedProfile == profile && octaveParamsSsbo != 0) {
            return;
        }
        EmberNoiseSnapshots.EmberNoiseBundle b = profile.noises;
        EmberNoiseSnapshots.NormalSnapshot[] normals = {
                b.ridge(), b.habitat(), b.cliff(), b.chamber(), b.fold(), b.fault(), b.shaft()
        };
        int totalOctaves = b.totalOctaves();

        DoubleBuffer octBuf = MemoryUtil.memAllocDouble(totalOctaves * 6);
        IntBuffer permBuf = MemoryUtil.memAllocInt(totalOctaves * 256);
        IntBuffer metaBuf = MemoryUtil.memAllocInt(7 * 4);
        DoubleBuffer scaleBuf = MemoryUtil.memAllocDouble(7);
        try {
            int octCursor = 0;
            for (int n = 0; n < 7; n++) {
                EmberNoiseSnapshots.NormalSnapshot ns = normals[n];
                int firstStart = octCursor;
                int firstCount = ns.first().octaves().length;
                for (EmberNoiseSnapshots.OctaveSnapshot oct : ns.first().octaves()) {
                    putOctave(octBuf, permBuf, oct);
                    octCursor++;
                }
                int secondStart = octCursor;
                int secondCount = ns.second().octaves().length;
                for (EmberNoiseSnapshots.OctaveSnapshot oct : ns.second().octaves()) {
                    putOctave(octBuf, permBuf, oct);
                    octCursor++;
                }
                metaBuf.put(firstStart).put(firstCount).put(secondStart).put(secondCount);
                scaleBuf.put(ns.valueFactor());
            }
            octBuf.flip();
            permBuf.flip();
            metaBuf.flip();
            scaleBuf.flip();

            if (octaveParamsSsbo == 0) octaveParamsSsbo = GL15.glGenBuffers();
            if (permTableSsbo == 0) permTableSsbo = GL15.glGenBuffers();
            if (noiseMetaSsbo == 0) noiseMetaSsbo = GL15.glGenBuffers();
            if (noiseScaleSsbo == 0) noiseScaleSsbo = GL15.glGenBuffers();

            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, octaveParamsSsbo);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER, octBuf, GL15.GL_STATIC_DRAW);

            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, permTableSsbo);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER, permBuf, GL15.GL_STATIC_DRAW);

            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, noiseMetaSsbo);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER, metaBuf, GL15.GL_STATIC_DRAW);

            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, noiseScaleSsbo);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER, scaleBuf, GL15.GL_STATIC_DRAW);

            uploadedProfile = profile;
        } finally {
            MemoryUtil.memFree(octBuf);
            MemoryUtil.memFree(permBuf);
            MemoryUtil.memFree(metaBuf);
            MemoryUtil.memFree(scaleBuf);
        }
    }

    private static void putOctave(DoubleBuffer octBuf, IntBuffer permBuf, EmberNoiseSnapshots.OctaveSnapshot oct) {
        octBuf.put(oct.xo()).put(oct.yo()).put(oct.zo())
                .put(oct.amplitude()).put(oct.freqFactor()).put(oct.valueFactor());
        byte[] p = oct.p();
        for (int i = 0; i < 256; i++) {
            permBuf.put(p[i] & 0xFF);
        }
    }

    private void dispatchSlotOnRenderThread(RingSlot slot, PendingDispatch dispatch) {
        ensureProfileUploaded(dispatch.profile());
        int batchSize = dispatch.batch().size();
        ensureSlotCapacity(slot, batchSize);

        IntBuffer coordsBuf = MemoryUtil.memAllocInt(batchSize * 2);
        try {
            for (BatchRequest req : dispatch.batch()) {
                coordsBuf.put(req.chunkX()).put(req.chunkZ());
            }
            coordsBuf.flip();
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, slot.coordsSsbo);
            GL15.glBufferSubData(GL43.GL_SHADER_STORAGE_BUFFER, 0L, coordsBuf);
        } finally {
            MemoryUtil.memFree(coordsBuf);
        }

        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 0, octaveParamsSsbo);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 1, permTableSsbo);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 2, noiseMetaSsbo);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 3, noiseScaleSsbo);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 4, slot.coordsSsbo);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 5, slot.latColsSsbo);
        GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, 6, slot.payloadSsbo);

        // Pass 1: 5x5 lattice columns + 6x6 halo climate + 16x16 basin climate
        GL20.glUseProgram(columnProgram);
        GL20.glUniform1i(colBatchUniform, batchSize);
        int groups1 = (batchSize * EmberGl43ShaderSource.PASS1_ITEMS_PER_CHUNK + 63) / 64;
        GL43.glDispatchCompute(groups1, 1, 1);
        GL43.glMemoryBarrier(GL43.GL_SHADER_STORAGE_BARRIER_BIT);

        // Pass 2: 25x65 3D EmberTerrainDensity lattice
        GL20.glUseProgram(densityProgram);
        GL20.glUniform1i(denBatchUniform, batchSize);
        int groups2 = (batchSize * EmberGl43ShaderSource.PASS2_ITEMS_PER_CHUNK + 63) / 64;
        GL43.glDispatchCompute(groups2, 1, 1);
        GL43.glMemoryBarrier(GL43.GL_BUFFER_UPDATE_BARRIER_BIT | GL43.GL_SHADER_STORAGE_BARRIER_BIT);

        slot.fence = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        GL11.glFlush();
        slot.active = dispatch;
        totalBatchesDispatched.incrementAndGet();
    }

    private void ensureSlotCapacity(RingSlot slot, int batchSize) {
        if (slot.coordsSsbo == 0) {
            slot.coordsSsbo = GL15.glGenBuffers();
            slot.latColsSsbo = GL15.glGenBuffers();
            slot.payloadSsbo = GL15.glGenBuffers();
        }
        if (slot.allocatedChunks >= batchSize) {
            return;
        }
        int cap = Math.max(batchSize, 16);
        GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, slot.coordsSsbo);
        GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER, (long) cap * 2L * Integer.BYTES, GL15.GL_STREAM_DRAW);

        GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, slot.latColsSsbo);
        GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER, (long) cap * 25L * 8L * Double.BYTES, GL15.GL_STREAM_COPY);

        GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, slot.payloadSsbo);
        GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER,
                (long) cap * EmberGl43ShaderSource.CHUNK_PAYLOAD_DOUBLES * Double.BYTES,
                GL15.GL_STREAM_READ);
        slot.allocatedChunks = cap;
    }

    private void readbackSlotOnRenderThread(RingSlot slot) {
        PendingDispatch dispatch = slot.active;
        long fence = slot.fence;
        slot.active = null;
        slot.fence = 0L;
        if (fence != 0L) {
            GL32.glDeleteSync(fence);
        }
        if (dispatch == null) {
            return;
        }

        int batchSize = dispatch.batch().size();
        int totalDoubles = batchSize * EmberGl43ShaderSource.CHUNK_PAYLOAD_DOUBLES;
        double[] raw = new double[totalDoubles];

        GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, slot.payloadSsbo);
        GL15.glGetBufferSubData(GL43.GL_SHADER_STORAGE_BUFFER, 0L, raw);

        totalChunksReadback.addAndGet(batchSize);
        EmberTerrainProfile profile = dispatch.profile();
        List<BatchRequest> batch = dispatch.batch();
        Executor cpuPool = dispatch.cpuExecutor();

        // Offload Canary check + section assembly onto background CPU pool immediately (render thread stays free).
        cpuPool.execute(() -> {
            if (canaryVerifiedProfile != profile) {
                BatchRequest first = batch.get(0);
                EmberLatticePayload gpuPayload0 = slicePayload(raw, 0);
                EmberLatticePayload cpuRef0 = EmberCpuFastPath.computeLatticeCpu(profile, first.chunkX(), first.chunkZ());
                double maxDiff = gpuPayload0.maxDiffAgainst(cpuRef0);
                if (maxDiff > GPU_CANARY_EPSILON || Double.isNaN(maxDiff)) {
                    EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.GPU_CANARY_TRIPPED);
                    tripGpuFault(String.format(Locale.ROOT, "gpu_canary_diff=%.3e", maxDiff), null);
                    fallbackToCpu(profile, batch, cpuPool);
                    return;
                }
                canaryVerifiedProfile = profile;
            }

            for (int i = 0; i < batchSize; i++) {
                final int idx = i;
                BatchRequest req = batch.get(idx);
                if (req.future().isDone()) {
                    continue;
                }
                cpuPool.execute(() -> {
                    if (req.future().isDone()) {
                        return;
                    }
                    try {
                        EmberLatticePayload payload = slicePayload(raw, idx);
                        req.future().complete(EmberCpuFastPath.assembleChunkFromLattice(
                                profile, req.chunkX(), req.chunkZ(), req.biomeZoomSeed(), payload));
                        EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.GPU_CHUNK_COMPLETED);
                    } catch (Throwable t) {
                        req.future().completeExceptionally(t);
                    }
                });
            }
        });
    }

    private static EmberLatticePayload slicePayload(double[] raw, int chunkIdx) {
        int base = chunkIdx * EmberGl43ShaderSource.CHUNK_PAYLOAD_DOUBLES;
        double[] latDensity = Arrays.copyOfRange(raw,
                base + EmberGl43ShaderSource.OFFSET_LAT_DENSITY,
                base + EmberGl43ShaderSource.OFFSET_LAT_RELIEF);
        double[] latRelief = Arrays.copyOfRange(raw,
                base + EmberGl43ShaderSource.OFFSET_LAT_RELIEF,
                base + EmberGl43ShaderSource.OFFSET_HALO_RIDGE);
        double[] haloRidge = Arrays.copyOfRange(raw,
                base + EmberGl43ShaderSource.OFFSET_HALO_RIDGE,
                base + EmberGl43ShaderSource.OFFSET_HALO_HABITAT);
        double[] haloHabitat = Arrays.copyOfRange(raw,
                base + EmberGl43ShaderSource.OFFSET_HALO_HABITAT,
                base + EmberGl43ShaderSource.OFFSET_COL_MOISTURE);
        double[] colMoisture = Arrays.copyOfRange(raw,
                base + EmberGl43ShaderSource.OFFSET_COL_MOISTURE,
                base + EmberGl43ShaderSource.OFFSET_COL_RIDGE);
        double[] colRidge = Arrays.copyOfRange(raw,
                base + EmberGl43ShaderSource.OFFSET_COL_RIDGE,
                base + EmberGl43ShaderSource.CHUNK_PAYLOAD_DOUBLES);
        return new EmberLatticePayload(latDensity, latRelief, haloRidge, haloHabitat, colMoisture, colRidge);
    }

    private void tripGpuFault(String reason, Throwable cause) {
        if (gpuFaulted.compareAndSet(false, true)) {
            gpuFaultReason = reason;
            LOGGER.warn("Ember OpenGL 4.3 GPU backend faulted ({}); falling back to Phase 2 parallel CPU pool.",
                    reason, cause);
        }
    }

    private void drainInFlightToCpu() {
        for (RingSlot slot : slots) {
            if (slot.fence != 0L) {
                GL32.glDeleteSync(slot.fence);
                slot.fence = 0L;
            }
            PendingDispatch active = slot.active;
            slot.active = null;
            if (active != null) {
                fallbackToCpu(active.profile(), active.batch(), active.cpuExecutor());
            }
        }
    }

    private void drainPendingToCpu() {
        PendingDispatch pending;
        while ((pending = pendingQueue.poll()) != null) {
            fallbackToCpu(pending.profile(), pending.batch(), pending.cpuExecutor());
        }
    }

    private static void fallbackToCpu(EmberTerrainProfile profile, List<BatchRequest> batch, Executor cpuPool) {
        for (BatchRequest req : batch) {
            if (req.future().isDone()) {
                continue;
            }
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.GPU_FALLBACK_CPU);
            cpuPool.execute(() -> {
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

    private void releaseProfileResourcesOnRenderThread() {
        for (RingSlot slot : slots) {
            if (slot.fence != 0L) {
                GL32.glDeleteSync(slot.fence);
                slot.fence = 0L;
            }
            if (slot.active != null) {
                for (BatchRequest req : slot.active.batch()) {
                    req.future().cancel(false);
                }
                slot.active = null;
            }
            deleteBufferSafe(slot.coordsSsbo);
            deleteBufferSafe(slot.latColsSsbo);
            deleteBufferSafe(slot.payloadSsbo);
            slot.coordsSsbo = 0;
            slot.latColsSsbo = 0;
            slot.payloadSsbo = 0;
            slot.allocatedChunks = 0;
        }
        deleteBufferSafe(octaveParamsSsbo);
        deleteBufferSafe(permTableSsbo);
        deleteBufferSafe(noiseMetaSsbo);
        deleteBufferSafe(noiseScaleSsbo);
        octaveParamsSsbo = 0;
        permTableSsbo = 0;
        noiseMetaSsbo = 0;
        noiseScaleSsbo = 0;
        uploadedProfile = null;
    }

    private static void deleteBufferSafe(int id) {
        if (id != 0) {
            GL15.glDeleteBuffers(id);
        }
    }

    private static void deleteProgramSafe(int id) {
        if (id != 0) {
            GL20.glDeleteProgram(id);
        }
    }
}
