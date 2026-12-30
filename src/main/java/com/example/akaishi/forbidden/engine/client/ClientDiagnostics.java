package com.example.akaishi.forbidden.engine.client;

import com.example.akaishi.forbidden.action.core.ActionCueOverrides;
import com.example.akaishi.forbidden.engine.PerformanceRedlines;
import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.forge.AkaishiForbiddenClientSetup;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.forge.client.worldgen.EmberGl43ComputeBackend;
import com.example.akaishi.forbidden.forge.magic.sound.SpellSoundHandler;
import com.example.akaishi.forbidden.nether.worldgen.compute.C2MECompatBridge;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberBatchCoordinator;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberComputeService;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberWorldgenProfiler;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.post.ClientPostEffects;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 客户端统一诊断引擎（与服务端 {@code EngineDiagnostics} 对称，严格仅客户端加载）：
 * <ul>
 *   <li>零分配滚动帧耗时采样器 {@link FrameSampler}（120 帧滑动窗口，记录帧间隔与单帧渲染耗时 avg/p95/max）；</li>
 *   <li>聚合客户端 13 模块拓扑、{@link VisualPipeline} 各 Graph 耗时与瞬态显存池、{@link ClientShaderCompatibility}
 *       光影兼容状态与 {@link EmberGl43ComputeBackend} GPU 地形卸载状态；</li>
 *   <li>注册客户端命令 {@code /fh_client [modules | visual | ember | shader | reset]}，联机/单人本地即可实时排障。</li>
 * </ul>
 */
public final class ClientDiagnostics {
    public static final int DEFAULT_FRAME_WINDOW = 120;
    private static final int SUMMARY_TOP_LIMIT = 5;
    private static final FrameSampler FRAMES = new FrameSampler(DEFAULT_FRAME_WINDOW);
    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);

    private ClientDiagnostics() {
    }

    /** 只读帧耗时采样快照，供 {@code /fh_client} 与离线自检共享。 */
    public record FrameStats(int samples, long totalFrames,
                             long avgFrameNanos, long p95FrameNanos, long maxFrameNanos,
                             long avgRenderNanos, long p95RenderNanos, long maxRenderNanos,
                             double estimatedFps) {}

    /**
     * 纯 Java、零 Minecraft/Forge 依赖的固定窗口帧耗时采样器（循环缓冲，热路径零对象分配）。
     * 供运行时 {@code TickEvent.RenderTickEvent} 采样及 {@code ClientLifecycleSelfTest} 离线精确校验。
     */
    public static final class FrameSampler {
        private final long[] frameIntervals;
        private final long[] renderDurations;
        private int intervalCursor;
        private int intervalCount;
        private int renderCursor;
        private int renderCount;
        private long totalFrames;
        private long lastFrameStartNanos;
        private long currentFrameStartNanos;
        private boolean hasLastStart;
        private boolean inFrame;

        public FrameSampler(int windowSize) {
            if (windowSize < 1) throw new IllegalArgumentException("windowSize must be >= 1");
            this.frameIntervals = new long[windowSize];
            this.renderDurations = new long[windowSize];
        }

        public int capacity() {
            return frameIntervals.length;
        }

        public synchronized void beginFrame(long nowNanos) {
            if (hasLastStart) {
                long delta = nowNanos - lastFrameStartNanos;
                if (delta > 0L) {
                    frameIntervals[intervalCursor] = delta;
                    intervalCursor = (intervalCursor + 1) % frameIntervals.length;
                    if (intervalCount < frameIntervals.length) intervalCount++;
                }
            }
            lastFrameStartNanos = nowNanos;
            currentFrameStartNanos = nowNanos;
            hasLastStart = true;
            inFrame = true;
            totalFrames++;
        }

        public synchronized void endFrame(long nowNanos) {
            if (!inFrame) return;
            inFrame = false;
            long duration = nowNanos - currentFrameStartNanos;
            if (duration >= 0L) {
                renderDurations[renderCursor] = duration;
                renderCursor = (renderCursor + 1) % renderDurations.length;
                if (renderCount < renderDurations.length) renderCount++;
            }
        }

        public synchronized FrameStats snapshot() {
            long[] iStats = summarize(frameIntervals, intervalCount);
            long[] rStats = summarize(renderDurations, renderCount);
            double fps = iStats[0] > 0L ? 1_000_000_000.0 / iStats[0] : 0.0;
            return new FrameStats(Math.max(intervalCount, renderCount), totalFrames,
                    iStats[0], iStats[1], iStats[2],
                    rStats[0], rStats[1], rStats[2], fps);
        }

        public synchronized void reset() {
            intervalCursor = 0;
            intervalCount = 0;
            renderCursor = 0;
            renderCount = 0;
            totalFrames = 0L;
            lastFrameStartNanos = 0L;
            currentFrameStartNanos = 0L;
            hasLastStart = false;
            inFrame = false;
        }

        /** 返回 [avg, p95, max]（单位 ns）。 */
        private static long[] summarize(long[] buffer, int count) {
            if (count <= 0) return new long[]{0L, 0L, 0L};
            long[] sorted = Arrays.copyOf(buffer, count);
            Arrays.sort(sorted);
            long sum = 0L;
            for (long v : sorted) sum += v;
            long avg = sum / count;
            int p95Idx = Math.min(count - 1, (int) Math.ceil(count * 0.95) - 1);
            return new long[]{avg, sorted[p95Idx], sorted[count - 1]};
        }
    }

    /** 由 {@link ForbiddenClientLifecycle#install} 统一挂接，禁止散落订阅。 */
    public static void install() {
        if (!INSTALLED.compareAndSet(false, true)) return;
        MinecraftForge.EVENT_BUS.addListener(ClientDiagnostics::registerCommands);
        MinecraftForge.EVENT_BUS.addListener(ClientDiagnostics::onRenderTick);
    }

    /** 退档/断线时由 {@link ForbiddenClientLifecycle} 内置钩子调用，防止跨会话采样串味。 */
    public static void clearClientState() {
        resetMetrics();
    }

    public static void resetMetrics() {
        FRAMES.reset();
        VisualPipeline.resetTimings();
        ClientVisualBudget.resetWorldCostSamples();
    }

    public static FrameStats frameStats() {
        return FRAMES.snapshot();
    }

    static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            FRAMES.beginFrame(System.nanoTime());
        } else if (event.phase == TickEvent.Phase.END) {
            FRAMES.endFrame(System.nanoTime());
        }
    }

    static void registerCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("fh_client")
                .executes(ctx -> reportOverview(ctx.getSource()))
                .then(Commands.literal("modules").executes(ctx -> reportModules(ctx.getSource())))
                .then(Commands.literal("visual").executes(ctx -> reportVisual(ctx.getSource())))
                .then(Commands.literal("audio").executes(ctx -> reportAudio(ctx.getSource())))
                .then(Commands.literal("perf").executes(ctx -> reportPerf(ctx.getSource())))
                .then(Commands.literal("ember").executes(ctx -> reportEmber(ctx.getSource())))
                .then(Commands.literal("shader").executes(ctx -> reportShader(ctx.getSource())))
                .then(Commands.literal("reset").executes(ctx -> resetCommand(ctx.getSource()))));
    }

    private static int reportOverview(CommandSourceStack source) {
        FrameStats fs = FRAMES.snapshot();
        var modStatus = AkaishiForbiddenClientSetup.moduleStatus();
        var modPlan = AkaishiForbiddenClientSetup.modulePlan();
        var shaderState = ClientShaderCompatibility.state();
        List<VisualPipeline.GraphTiming> timings = sortedTimings();

        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT,
                "[FH-Client] Frame(%d/%d): %.1f FPS | interval avg=%.2fms p95=%.2fms max=%.2fms | render avg=%.2fms p95=%.2fms",
                fs.samples(), fs.totalFrames(), fs.estimatedFps(),
                ms(fs.avgFrameNanos()), ms(fs.p95FrameNanos()), ms(fs.maxFrameNanos()),
                ms(fs.avgRenderNanos()), ms(fs.p95RenderNanos())));
        lines.add(String.format(Locale.ROOT,
                "[FH-Client] Modules=%s (%d/%d) logoutHooks=%d reloadGroups=%d tablesSynced=%d cuesSynced=%d | Shader=%s custom=%s loaded=%d/%d",
                modStatus.status(), modStatus.registered().size(), modPlan.size(),
                ForbiddenClientLifecycle.logoutHookIds().size(),
                ForbiddenClientLifecycle.reloadHookIds().size(),
                ReloadableEngineRegistry.syncedCount(),
                ActionCueOverrides.syncedCount(),
                shaderState,
                ClientShaderCompatibility.allowsCustomPrograms() ? "yes" : "fallback",
                ClientVisualShaders.loadedCount(), ClientVisualShaders.registeredCount()));
        lines.add(String.format(Locale.ROOT,
                "[FH-Client] VisualPipeline graphs=%d pools=%d targets=%d failures=%d | EmberGPU=%s",
                VisualPipeline.registeredGraphCount(), VisualPipeline.activePoolCount(),
                VisualPipeline.allocatedTargetCount(), VisualPipeline.reportedFailureCount(),
                EmberGl43ComputeBackend.INSTANCE.statusSummary()));
        lines.add("Top visual graphs (by total time):");
        int shown = 0;
        for (var timing : timings) {
            if (timing.calls() == 0L) continue;
            lines.add("  " + formatGraphTiming(timing));
            if (++shown >= SUMMARY_TOP_LIMIT) break;
        }
        if (shown == 0) {
            lines.add("  (no visual graph passes executed since reset)");
        }
        lines.add("Subcommands: /fh_client [modules | visual | audio | perf | ember | shader | reset]");
        sendLines(source, lines);
        return 1;
    }

    private static int reportModules(CommandSourceStack source) {
        var result = AkaishiForbiddenClientSetup.moduleStatus();
        var plan = AkaishiForbiddenClientSetup.modulePlan();
        List<String> lines = new ArrayList<>();
        lines.add("[FH-Client] ClientModuleBootstrap status=" + result.status()
                + " registered=" + result.registered().size() + "/" + plan.size()
                + " logout_hooks=" + ForbiddenClientLifecycle.logoutHookIds().size()
                + " reload_groups=" + ForbiddenClientLifecycle.reloadHookIds().size());
        if (!result.diagnostic().isEmpty()) {
            lines.add("  diagnostic=" + result.diagnostic());
        }
        for (int i = 0; i < plan.size(); i++) {
            var info = plan.get(i);
            lines.add(String.format(Locale.ROOT,
                    "  #%02d %s [%s] v%d provides=%d logout=%d reload=%d",
                    i + 1, info.id(), info.phase(), info.version(),
                    info.provides().size(), info.logoutHooks().size(), info.reloadHooks().size()));
        }
        sendLines(source, lines);
        return 1;
    }

    private static int reportVisual(CommandSourceStack source) {
        FrameStats fs = FRAMES.snapshot();
        List<VisualPipeline.GraphTiming> timings = sortedTimings();
        long sumNanos = timings.stream().mapToLong(VisualPipeline.GraphTiming::totalNanos).sum();
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT,
                "[FH-Client] VisualPipeline: graphs=%d pools=%d transient_targets=%d failures=%d total=%.2fms | %.1f FPS",
                VisualPipeline.registeredGraphCount(), VisualPipeline.activePoolCount(),
                VisualPipeline.allocatedTargetCount(), VisualPipeline.reportedFailureCount(),
                ms(sumNanos), fs.estimatedFps()));
        int index = 0;
        for (var timing : timings) {
            index++;
            lines.add(String.format(Locale.ROOT, "  #%02d %s", index, formatGraphTiming(timing)));
        }
        ResourceLocation activePost = ClientPostEffects.INSTANCE.activeId();
        Set<ResourceLocation> failedPosts = ClientPostEffects.INSTANCE.failedIds();
        lines.add(String.format(Locale.ROOT,
                "[FH-Client] PostEffects: registered=%d active=%s failed=%d",
                ClientPostEffects.INSTANCE.registeredCount(),
                activePost == null ? "none" : activePost,
                failedPosts.size()));
        GpuParticles.Stats gpu = GpuParticles.stats();
        lines.add(String.format(Locale.ROOT,
                "[FH-Client] GpuParticles: backend=%s gl43=%s cap=%d vram=%dKiB emitted=%d dispatches=%d fields=%d cpuLive=%d%s",
                gpu.backend(), gpu.gl43Supported(), gpu.maxCapacity(), gpu.vramBytes() / 1024L,
                gpu.totalEmitted(), gpu.totalDispatches(), gpu.activeForceFields(), gpu.cpuFallbackLive(),
                gpu.faulted() ? " fault=" + gpu.faultReason() : ""));
        lines.add("[FH-Client] VisualBudget:");
        for (String line : ClientVisualBudget.diagnostics()) {
            lines.add("  " + line);
        }
        sendLines(source, lines);
        return 1;
    }

    private static int reportAudio(CommandSourceStack source) {
        List<String> lines = new ArrayList<>();
        lines.add("[FH-Client] Audio: " + SpellSoundHandler.INSTANCE.diagnostics());
        sendLines(source, lines);
        return 1;
    }

    private static int reportPerf(CommandSourceStack source) {
        FrameStats fs = FRAMES.snapshot();
        List<VisualPipeline.GraphTiming> timings = VisualPipeline.timings();
        long sumNanos = 0L;
        long maxCalls = 0L;
        for (var t : timings) {
            sumNanos += t.totalNanos();
            if (t.calls() > maxCalls) maxCalls = t.calls();
        }
        double visualAvgMs = maxCalls > 0L ? (sumNanos / (double) maxCalls) / 1_000_000.0 : 0.0;
        double budgetMs = VisualLibrary.settings().worldBudgetMillis();
        ClientVisualBudget.WorldCostSnapshot worldCost = ClientVisualBudget.worldCostSnapshot();
        GpuParticles.Stats gpu = GpuParticles.stats();
        PerformanceRedlines.AuditReport report = PerformanceRedlines.auditClient(
                fs.samples(), fs.p95FrameNanos(), visualAvgMs, budgetMs,
                worldCost.gpuSamples(), worldCost.p95GpuNanos(), worldCost.peakGpuNanos(),
                VisualPipeline.reportedFailureCount(), gpu.faulted() ? 1 : 0);
        List<String> lines = new ArrayList<>();
        lines.add("[FH-Client] " + report.headline());
        lines.add(worldCost.hasGpuSamples()
                ? String.format(Locale.ROOT,
                        "[FH-Client] WorldGPU(GL33): n=%d/%d tier=T%d(%s) emaCPU=%.2fms emaGPU=%.2fms | p50=%.2fms p95=%.2fms peak=%.2fms",
                        worldCost.gpuSamples(), worldCost.samples(), worldCost.detailTier(),
                        worldCost.adaptive() ? "auto" : "fixed",
                        ms(worldCost.emaCpuNanos()), ms(worldCost.emaGpuNanos()),
                        ms(worldCost.p50GpuNanos()), ms(worldCost.p95GpuNanos()), ms(worldCost.peakGpuNanos()))
                : String.format(Locale.ROOT,
                        "[FH-Client] WorldGPU(GL33): no GPU timestamp samples yet (cpuSamples=%d tier=T%d)",
                        worldCost.samples(), worldCost.detailTier()));
        if (report.findings().isEmpty()) {
            lines.add("  All client frame, visual pipeline, world GPU, and GPU particle redlines within budget.");
        } else {
            for (PerformanceRedlines.Finding finding : report.findings()) {
                lines.add("  " + finding.format());
            }
        }
        sendLines(source, lines);
        return 1;
    }

    private static int reportEmber(CommandSourceStack source) {
        boolean cfgOffload = readBoolConfig(() -> ForbiddenVisualConfig.EMBER_GPU_OFFLOAD.get(), true);
        int cfgBatch = readIntConfig(() -> ForbiddenVisualConfig.EMBER_GPU_MAX_BATCH.get(), 16);
        List<String> lines = new ArrayList<>();
        lines.add("[FH-Client] Ember GL43 Backend: " + EmberGl43ComputeBackend.INSTANCE.statusSummary());
        lines.add(String.format(Locale.ROOT,
                "  config: emberGpuOffload=%s maxBatchSize=%d | coordinator: %s",
                cfgOffload, cfgBatch, EmberBatchCoordinator.statusSummary()));
        lines.add(String.format(Locale.ROOT,
                "  service: fastPathEnabled=%s active=%s circuitOpen=%s%s | c2me=%s",
                EmberComputeService.isFastPathEnabled(),
                EmberComputeService.isFastPathActive(),
                EmberComputeService.isCircuitOpen(),
                EmberComputeService.isCircuitOpen() ? "(" + EmberComputeService.tripReason() + ")" : "",
                C2MECompatBridge.isC2meLoaded()));
        lines.add(String.format(Locale.ROOT,
                "  profiler: gpu_batches=%d gpu_chunks=%d gpu_fallback_cpu=%d gpu_canary_tripped=%d",
                EmberWorldgenProfiler.reasonCount(EmberWorldgenProfiler.BypassReason.GPU_BATCH_SUBMITTED),
                EmberWorldgenProfiler.reasonCount(EmberWorldgenProfiler.BypassReason.GPU_CHUNK_COMPLETED),
                EmberWorldgenProfiler.reasonCount(EmberWorldgenProfiler.BypassReason.GPU_FALLBACK_CPU),
                EmberWorldgenProfiler.reasonCount(EmberWorldgenProfiler.BypassReason.GPU_CANARY_TRIPPED)));
        sendLines(source, lines);
        return 1;
    }

    private static int reportShader(CommandSourceStack source) {
        var state = ClientShaderCompatibility.state();
        var settings = VisualLibrary.settings();
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT,
                "[FH-Client] ShaderCompat: state=%s allowsCustom=%s postDeferred=%s shadowPass=%s",
                state,
                ClientShaderCompatibility.allowsCustomPrograms(),
                PostComposite.deferred(),
                ClientShaderCompatibility.shadowPass()));
        lines.add(String.format(Locale.ROOT,
                "  programs: loaded=%d/%d | energyShaders=%s forceVanilla=%s glow=%.2f flow=%.2f postStrength=%.2f",
                ClientVisualShaders.loadedCount(), ClientVisualShaders.registeredCount(),
                settings.energyShaders(), settings.forceVanillaRendering(),
                settings.glowStrength(), settings.flowSpeed(), settings.postStrength()));
        lines.add(String.format(Locale.ROOT,
                "  postChains: registered=%d active=%s failed=%s",
                ClientPostEffects.INSTANCE.registeredCount(),
                ClientPostEffects.INSTANCE.activeId() == null ? "none" : ClientPostEffects.INSTANCE.activeId(),
                ClientPostEffects.INSTANCE.failedIds()));
        sendLines(source, lines);
        return 1;
    }

    private static int resetCommand(CommandSourceStack source) {
        resetMetrics();
        source.sendSuccess(() -> Component.literal("[FH-Client] Client diagnostics metrics reset."), false);
        return 1;
    }

    private static List<VisualPipeline.GraphTiming> sortedTimings() {
        List<VisualPipeline.GraphTiming> timings = new ArrayList<>(VisualPipeline.timings());
        timings.sort(Comparator.comparingLong(VisualPipeline.GraphTiming::totalNanos).reversed());
        return timings;
    }

    private static String formatGraphTiming(VisualPipeline.GraphTiming timing) {
        long avgNanos = timing.calls() > 0L ? timing.totalNanos() / timing.calls() : 0L;
        return String.format(Locale.ROOT,
                "%s calls=%d total=%.2fms avg=%.1fus last=%.1fus max=%.1fus fail=%d",
                timing.id(), timing.calls(),
                ms(timing.totalNanos()), us(avgNanos), us(timing.lastNanos()), us(timing.maxNanos()),
                timing.failures());
    }

    private static double ms(long nanos) {
        return nanos / 1_000_000.0;
    }

    private static double us(long nanos) {
        return nanos / 1_000.0;
    }

    private static boolean readBoolConfig(java.util.function.BooleanSupplier supplier, boolean fallback) {
        try {
            return supplier.getAsBoolean();
        } catch (IllegalStateException ignored) {
            return fallback;
        }
    }

    private static int readIntConfig(java.util.function.IntSupplier supplier, int fallback) {
        try {
            return supplier.getAsInt();
        } catch (IllegalStateException ignored) {
            return fallback;
        }
    }

    private static void sendLines(CommandSourceStack source, List<String> lines) {
        for (String line : lines) {
            source.sendSuccess(() -> Component.literal(line), false);
        }
    }
}
