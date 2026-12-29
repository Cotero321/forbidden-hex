package com.example.akaishi.forbidden.visual.api.client.pipeline;

import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.platform.GlStateManager;
import com.example.akaishi.forbidden.forge.client.visual.MinecraftTransientTarget;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool;
import com.example.akaishi.forbidden.visual.internal.client.RenderGraphPassExecutor;
import com.example.akaishi.forbidden.visual.internal.client.VisualPipelineShaders;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import com.mojang.blaze3d.systems.RenderSystem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import java.util.function.Function;
import com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection;

/**
 * Public registration point for Forbidden Hex render graphs.
 *
 * <p>The current Forge host adapter obtains the world frame at the correct ordinary or post-shader
 * composite stage. Graph planning and pass failure isolation belong to this pipeline. GPU resource
 * allocation and pass target binding are provided by the transient-resource backend. The host remains
 * responsible for world timing and final output ownership.</p>
 */
public final class VisualPipeline {
    /** Read-only timing snapshot for one registered world render graph. */
    public record GraphTiming(String id, long calls, long totalNanos, long lastNanos, long maxNanos, long failures) {}

    private static final class GraphMetric {
        final String id;
        long calls;
        long totalNanos;
        long lastNanos;
        long maxNanos;
        long failures;

        GraphMetric(String id) {
            this.id = id;
        }

        synchronized void record(long elapsedNanos, boolean failed) {
            calls++;
            if (elapsedNanos > 0L) {
                totalNanos += elapsedNanos;
                lastNanos = elapsedNanos;
                if (elapsedNanos > maxNanos) maxNanos = elapsedNanos;
            } else {
                lastNanos = 0L;
            }
            if (failed) failures++;
        }

        synchronized GraphTiming snapshot() {
            return new GraphTiming(id, calls, totalNanos, lastNanos, maxNanos, failures);
        }

        synchronized void reset() {
            calls = 0L;
            totalNanos = 0L;
            lastNanos = 0L;
            maxNanos = 0L;
            failures = 0L;
        }
    }

    private static final ConcurrentMap<String, TransientTexturePool<MinecraftTransientTarget>> POOLS =
            new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, GraphMetric> METRICS = new ConcurrentHashMap<>();
    private static final List<GraphMetric> METRIC_ORDER = new CopyOnWriteArrayList<>();
    private static final java.util.Set<String> REPORTED_FAILURES = ConcurrentHashMap.newKeySet();
    private static final AtomicBoolean RELOAD_PENDING = new AtomicBoolean();
    private static int validatedColorTexture, validatedColorWidth, validatedColorHeight;

    private VisualPipeline() { }

    /**
     * Registers one compiled graph for the world view. The host adapter invokes it once per eligible
     * view and chooses the post-shader stage when shader compatibility is active.
     */
    public static void registerWorld(ResourceLocation id, BooleanSupplier ready,
                                     VisualRenderGraph<VisualPipelineFrame> graph) {
        Objects.requireNonNull(graph, "graph");
        registerWorld(id, ready, frame -> graph);
    }

    /** Registers a world pass directly against the pipeline frame. */
    public static void registerWorldPass(ResourceLocation id, BooleanSupplier ready,
                                         Consumer<VisualPipelineFrame> draw) {
        registerWorldPass(id, PostComposite.Phase.WORLD, ready, draw);
    }

    public static void registerWorldPass(ResourceLocation id, PostComposite.Phase phase, BooleanSupplier ready,
                                         Consumer<VisualPipelineFrame> draw) {
        Objects.requireNonNull(draw, "draw");
        registerWorldGraphPass(id, phase, ready, (frame, pass) -> draw.accept(frame));
    }

    /** Registers world drawing with the owning graph context, so geometry can use pipeline materials. */
    public static void registerWorldGraphPass(ResourceLocation id, BooleanSupplier ready,
            BiConsumer<VisualPipelineFrame, VisualRenderGraph.PassContext<VisualPipelineFrame>> draw) {
        registerWorldGraphPass(id, PostComposite.Phase.WORLD, ready, draw);
    }

    public static void registerWorldGraphPass(ResourceLocation id, PostComposite.Phase phase, BooleanSupplier ready,
            BiConsumer<VisualPipelineFrame, VisualRenderGraph.PassContext<VisualPipelineFrame>> draw) {
        Objects.requireNonNull(draw, "draw");
        var graph = VisualRenderGraph.<VisualPipelineFrame>builder()
                .resource(VisualRenderGraph.HOST_OUTPUT, VisualRenderGraph.ResourceKind.EXTERNAL)
                .pass("world_pass", pass -> draw.accept(pass.frame(), pass),
                        VisualRenderGraph.ResourceUse.write(VisualRenderGraph.HOST_OUTPUT))
                .compile();
        registerWorld(id, phase, ready, frame -> graph);
    }

    /** Selects a precompiled graph per view. Pass failures are isolated and retried on the next frame. */
    public static void registerWorld(ResourceLocation id, BooleanSupplier ready,
                                     Function<VisualPipelineFrame, VisualRenderGraph<VisualPipelineFrame>> select) {
        registerWorld(id, PostComposite.Phase.WORLD, ready, select);
    }

    public static void registerWorld(ResourceLocation id, PostComposite.Phase phase, BooleanSupplier ready,
                                     Function<VisualPipelineFrame, VisualRenderGraph<VisualPipelineFrame>> select) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(ready, "ready");
        Objects.requireNonNull(select, "select");
        String key = id.toString();
        GraphMetric metric = METRICS.computeIfAbsent(key, ignored -> {
            GraphMetric created = new GraphMetric(key);
            METRIC_ORDER.add(created);
            return created;
        });
        PostComposite.registerWorld(id, phase, ready, hostFrame -> {
            VisualPipelineFrame.RenderMoment moment = PostComposite.deferred()
                    ? VisualPipelineFrame.RenderMoment.AFTER_SHADER_COMPOSITE
                    : VisualPipelineFrame.RenderMoment.AFTER_WORLD;
            VisualPipelineFrame frame = VisualPipelineFrame.fromHost(hostFrame, moment);
            if (frame.output().width() < 1 || frame.output().height() < 1) return;
            if (GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)
                    != frame.output().framebuffer()) return;
            if (RELOAD_PENDING.getAndSet(false)) {
                validatedColorTexture = validatedColorWidth = validatedColorHeight = 0;
                GeometryPass.release();
                FrameSnapshotPool.requestSharedReload();
                POOLS.values().forEach(TransientTexturePool::requestReload);
            }
            long startNanos = System.nanoTime();
            boolean failed = false;
            try {
                var graph = Objects.requireNonNull(select.apply(frame), "selected graph");
                boolean singleExternalPass = graph.passOrder().size() == 1
                        && graph.resources().stream().allMatch(r -> r.kind() == VisualRenderGraph.ResourceKind.EXTERNAL);
                Map<String, VisualRenderGraph.ResourceBinding> bindings;
                VisualRenderGraph.PassExecutor<VisualPipelineFrame> executor;
                if (singleExternalPass) {
                    bindings = new LinkedHashMap<>();
                    bindHostResources(graph, frame.output(), bindings);
                    executor = RenderGraphPassExecutor.usingHostSinglePass();
                } else {
                    TransientTexturePool<MinecraftTransientTarget> pool = POOLS.computeIfAbsent(key,
                            ignored -> new TransientTexturePool<>(MinecraftTransientTarget::new,
                                    RenderSystem::assertOnRenderThread));
                    bindings = new LinkedHashMap<>(
                            pool.prepare(graph, frame.output().width(), frame.output().height()));
                    bindHostResources(graph, frame.output(), bindings);
                    executor = RenderGraphPassExecutor.using(pool);
                }
                var report = graph.execute(frame, bindings, (pass, action) -> executor.execute(pass, bound -> {
                    action.execute(bound);
                }), (passId, failure, context) -> {
                    String failureKey = id + "/" + passId;
                    if (REPORTED_FAILURES.add(failureKey)) {
                        LogUtils.getLogger().error("Forbidden Hex render graph pass {} failed; it will retry next frame",
                                failureKey, failure);
                    }
                });
                failed = report.failedCount() > 0;
            } catch (RuntimeException failure) {
                failed = true;
                String failureKey = id + "/prepare";
                if (REPORTED_FAILURES.add(failureKey)) {
                    LogUtils.getLogger().error("Forbidden Hex render graph {} could not prepare resources", id, failure);
                }
            } finally {
                metric.record(System.nanoTime() - startNanos, failed);
            }
        });
    }

    public static int registeredGraphCount() {
        return METRIC_ORDER.size();
    }

    public static int activePoolCount() {
        return POOLS.size();
    }

    public static int allocatedTargetCount() {
        int total = 0;
        for (TransientTexturePool<MinecraftTransientTarget> pool : POOLS.values()) {
            total += pool.allocatedTargetCount();
        }
        return total;
    }

    public static int reportedFailureCount() {
        return REPORTED_FAILURES.size();
    }

    public static List<GraphTiming> timings() {
        List<GraphTiming> snapshot = new ArrayList<>(METRIC_ORDER.size());
        for (GraphMetric metric : METRIC_ORDER) {
            snapshot.add(metric.snapshot());
        }
        return List.copyOf(snapshot);
    }

    public static void resetTimings() {
        for (GraphMetric metric : METRIC_ORDER) {
            metric.reset();
        }
    }

    /** Requests resource recreation after reload. Allocation and release remain on the render thread. */
    public static void onResourceReload() {
        RELOAD_PENDING.set(true);
        FrameSnapshotPool.requestSharedReload();
        REPORTED_FAILURES.clear();
    }

    /** Retire one inactive effect without disturbing other graph pools. */
    public static void releaseTargets(ResourceLocation id) {
        RenderSystem.assertOnRenderThread();
        var pool = POOLS.remove(id.toString());
        if (pool != null) pool.close();
    }

    /** Releases only this pipeline's transient resources. Safe to request from the client thread. */
    public static void releaseTargets() {
        Runnable release = () -> {
            validatedColorTexture = validatedColorWidth = validatedColorHeight = 0;
            GeometryPass.release();
            FrameSnapshotPool.releaseShared();
            var pools = java.util.List.copyOf(POOLS.values());
            POOLS.clear();
            for (TransientTexturePool<MinecraftTransientTarget> pool : pools) {
                try {
                    pool.close();
                } catch (RuntimeException failure) {
                    LogUtils.getLogger().error("Failed to release a Forbidden Hex transient render target", failure);
                }
            }
        };
        if (RenderSystem.isOnRenderThread()) release.run();
        else RenderSystem.recordRenderCall(release::run);
    }

    private static void bindHostResources(VisualRenderGraph<VisualPipelineFrame> graph,
                                          VisualPipelineFrame.HostOutput host,
                                          Map<String, VisualRenderGraph.ResourceBinding> bindings) {
        for (VisualRenderGraph.Resource resource : graph.resources()) {
            if (resource.kind() != VisualRenderGraph.ResourceKind.EXTERNAL
                    || graph.accessesOf(resource.id()).isEmpty()) continue;
            String id = resource.id();
            boolean reads = graph.accessesOf(id).stream().anyMatch(access ->
                    access == VisualRenderGraph.Access.READ || access == VisualRenderGraph.Access.READ_WRITE);
            boolean writes = graph.accessesOf(id).stream().anyMatch(access ->
                    access == VisualRenderGraph.Access.WRITE || access == VisualRenderGraph.Access.READ_WRITE);
            int texture;
            VisualRenderGraph.PixelFormat format;
            switch (id) {
                case VisualRenderGraph.HOST_SURFACE -> {
                    texture = host.colorTexture();
                    format = VisualRenderGraph.PixelFormat.RGBA8;
                    validateColorInput(host);
                }
                case VisualRenderGraph.HOST_COLOR -> {
                    validateColorInput(host);
                    texture = host.colorTexture();
                    format = VisualRenderGraph.PixelFormat.RGBA8;
                    if (writes) throw new IllegalArgumentException("Host scene color is read-only");
                }
                case VisualRenderGraph.HOST_DEPTH -> {
                    texture = host.depthTexture();
                    format = SoftIntersection.graphDepthFormat();
                    if (format == null) throw new IllegalStateException("No readable scene depth attachment");
                    if (writes) throw new IllegalArgumentException("Host scene depth is read-only");
                }
                case VisualRenderGraph.HOST_OUTPUT -> {
                    texture = host.colorTexture();
                    format = VisualRenderGraph.PixelFormat.RGBA8;
                    if (reads) throw new IllegalArgumentException("Host output cannot be sampled while drawing");
                }
                default -> throw new IllegalArgumentException("Unbound external render resource " + id);
            }
            if (texture <= 0) throw new IllegalStateException("Host attachment is unavailable for " + id);
            bindings.put(id, new VisualRenderGraph.ResourceBinding(id, host.framebuffer(), texture,
                    host.width(), host.height(), format, true, reads, writes));
        }
    }

    private static void validateColorInput(VisualPipelineFrame.HostOutput host) {
        int target = GL30.GL_DRAW_FRAMEBUFFER;
        int color = GL30.GL_COLOR_ATTACHMENT0;
        if (host.framebuffer() <= 0 || GL11.glGetInteger(GL13.GL_SAMPLES) != 0
                || GL30.glCheckFramebufferStatus(target) != GL30.GL_FRAMEBUFFER_COMPLETE
                || GL30.glGetFramebufferAttachmentParameteri(target, color,
                    GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL11.GL_TEXTURE
                || GL30.glGetFramebufferAttachmentParameteri(target, color,
                    GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME) != host.colorTexture()
                || GL30.glGetFramebufferAttachmentParameteri(target, color,
                    GL30.GL_FRAMEBUFFER_ATTACHMENT_TEXTURE_LEVEL) != 0) {
            throw new IllegalStateException("The scene colour attachment is not readable");
        }
        if (validatedColorTexture == host.colorTexture()
                && validatedColorWidth == host.width()
                && validatedColorHeight == host.height()) {
            return;
        }
        int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GlStateManager._bindTexture(host.colorTexture());
            if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT) != GL11.GL_RGBA8
                    || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) != host.width()
                    || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) != host.height()) {
                throw new IllegalStateException("The scene colour attachment format or dimensions do not match");
            }
            validatedColorTexture = host.colorTexture();
            validatedColorWidth = host.width();
            validatedColorHeight = host.height();
        } finally {
            GlStateManager._bindTexture(previousTexture);
            GlStateManager._activeTexture(active);
        }
    }

}
