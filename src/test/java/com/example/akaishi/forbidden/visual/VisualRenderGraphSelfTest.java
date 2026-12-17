package com.example.akaishi.forbidden.visual;

import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.pipeline.TransientTexturePool;

import java.util.ArrayList;
import java.util.List;

/** Standalone self-test for the graph planner. Run with a Java 17 compiler and assertions enabled. */
public final class VisualRenderGraphSelfTest {
    private VisualRenderGraphSelfTest() { }

    public static void main(String[] args) {
        ordersPassesByResourceHazardsAndTracksLifetimes();
        respectsExplicitDependenciesAndStableOrdering();
        rejectsInvalidTransientReadsAndCycles();
        isolatesPassFailuresAndSkipsDependants();
        validatesPhysicalBindingsAndRejectsFeedbackLoops();
        poolsTransientTargetsByLifetimeAndReleasesOnResize();
        System.out.println("VisualRenderGraphSelfTest: 6 test groups passed");
    }

    private static void ordersPassesByResourceHazardsAndTracksLifetimes() {
        List<String> visited = new ArrayList<>();
        var halfExtent = VisualRenderGraph.TextureDescriptor.halfResolution(
                VisualRenderGraph.PixelFormat.RGBA16F, VisualRenderGraph.Filter.LINEAR).resolve(1919, 1079);
        check(halfExtent.width() == 960 && halfExtent.height() == 540, "half-resolution extent rounds up");
        var graph = VisualRenderGraph.<String>builder()
                .resource("scene", VisualRenderGraph.ResourceKind.EXTERNAL)
                .texture("glow_a", VisualRenderGraph.ResourceKind.TRANSIENT,
                        VisualRenderGraph.TextureDescriptor.halfResolution(VisualRenderGraph.PixelFormat.RGBA16F,
                                VisualRenderGraph.Filter.LINEAR))
                .texture("result", VisualRenderGraph.ResourceKind.TRANSIENT,
                        VisualRenderGraph.TextureDescriptor.fullResolution(VisualRenderGraph.PixelFormat.RGBA8,
                                VisualRenderGraph.Filter.NEAREST))
                .texture("glow_b", VisualRenderGraph.ResourceKind.TRANSIENT,
                        VisualRenderGraph.TextureDescriptor.halfResolution(VisualRenderGraph.PixelFormat.RGBA16F,
                                VisualRenderGraph.Filter.LINEAR))
                .pass("extract_glow", pass -> {
                            check(pass.passId().equals("extract_glow"), "pass context id");
                            check(pass.reads("scene") && pass.writes("glow_a"), "pass context access declarations");
                            visited.add(pass.passId());
                        },
                        VisualRenderGraph.ResourceUse.read("scene"),
                        VisualRenderGraph.ResourceUse.write("glow_a"))
                .pass("composite", pass -> visited.add(pass.passId()),
                        VisualRenderGraph.ResourceUse.read("glow_a"),
                        VisualRenderGraph.ResourceUse.write("result"))
                .pass("extract_secondary_glow", pass -> visited.add(pass.passId()),
                        VisualRenderGraph.ResourceUse.read("scene"),
                        VisualRenderGraph.ResourceUse.write("glow_b"))
                .pass("finish_secondary", pass -> visited.add(pass.passId()),
                        VisualRenderGraph.ResourceUse.read("glow_b"))
                .dependsOn("extract_secondary_glow", "composite")
                .compile();

        check(graph.passOrder().equals(List.of("extract_glow", "composite", "extract_secondary_glow", "finish_secondary")),
                "resource dependency order");
        check(graph.dependenciesOf("composite").equals(List.of("extract_glow")), "read-after-write dependency");
        check(lifetime(graph, "glow_a").firstPass() == 0 && lifetime(graph, "glow_a").lastPass() == 1,
                "inclusive transient lifetime");
        check(lifetime(graph, "glow_a").allocationSlot() == lifetime(graph, "glow_b").allocationSlot(),
                "non-overlapping compatible transients reuse an allocation slot");
        check(lifetime(graph, "result").allocationSlot() != lifetime(graph, "glow_a").allocationSlot(),
                "incompatible transient descriptors do not alias");
        check(lifetime(graph, "scene").firstPass() == 0 && lifetime(graph, "scene").lastPass() == 2,
                "external resource lifetime");
        check(graph.execute("frame", (passId, failure, context) -> { }).succeeded(), "graph execution success");
        check(visited.equals(List.of("extract_glow", "composite", "extract_secondary_glow", "finish_secondary")),
                "pass execution context order");
    }

    private static void respectsExplicitDependenciesAndStableOrdering() {
        var graph = VisualRenderGraph.<String>builder()
                .pass("dependent", ignored -> { })
                .pass("ready_first", ignored -> { })
                .pass("independent", ignored -> { })
                .dependsOn("dependent", "ready_first")
                .compile();

        check(graph.passOrder().equals(List.of("ready_first", "dependent", "independent")),
                "stable topological order");
    }

    private static void rejectsInvalidTransientReadsAndCycles() {
        expectFailure(() -> VisualRenderGraph.<String>builder()
                .resource("scratch", VisualRenderGraph.ResourceKind.TRANSIENT)
                .pass("read_first", ignored -> { }, VisualRenderGraph.ResourceUse.read("scratch"))
                .compile(), "transient read before write");

        expectFailure(() -> VisualRenderGraph.<String>builder()
                .pass("a", ignored -> { })
                .pass("b", ignored -> { })
                .dependsOn("a", "b")
                .dependsOn("b", "a")
                .compile(), "dependency cycle");
    }

    private static void isolatesPassFailuresAndSkipsDependants() {
        List<String> ran = new ArrayList<>();
        var graph = VisualRenderGraph.<String>builder()
                .pass("failure", ignored -> { ran.add("failure"); throw new IllegalStateException("expected"); })
                .pass("dependent", ignored -> ran.add("dependent"))
                .pass("independent", ignored -> ran.add("independent"))
                .dependsOn("dependent", "failure")
                .compile();

        List<String> reported = new ArrayList<>();
        var report = graph.execute("frame", (passId, failure, context) -> reported.add(passId));
        check(ran.equals(List.of("failure", "independent")), "independent pass continued");
        check(reported.equals(List.of("failure")), "failure reported once");
        check(report.failedCount() == 1 && report.skippedCount() == 1 && report.succeededCount() == 1,
                "execution statuses");
        check(!report.succeeded(), "partial execution is not reported as full success");
    }

    private static void validatesPhysicalBindingsAndRejectsFeedbackLoops() {
        List<Integer> sampledTextures = new ArrayList<>();
        var graph = VisualRenderGraph.<String>builder()
                .resource("scene", VisualRenderGraph.ResourceKind.EXTERNAL)
                .texture("scratch", VisualRenderGraph.ResourceKind.TRANSIENT,
                        VisualRenderGraph.TextureDescriptor.fullResolution(
                                VisualRenderGraph.PixelFormat.RGBA8, VisualRenderGraph.Filter.LINEAR))
                .pass("copy", pass -> {
                            var input = pass.resource("scene");
                            var output = pass.resource("scratch");
                            check(input.readable() && !input.writable(), "external scene is read-only");
                            check(!output.external() && output.writable(), "transient output is writable");
                            sampledTextures.add(input.textureId());
                        },
                        VisualRenderGraph.ResourceUse.read("scene"),
                        VisualRenderGraph.ResourceUse.write("scratch"))
                .compile();

        var bindings = java.util.Map.of(
                "scene", new VisualRenderGraph.ResourceBinding("scene", 1, 11, 1920, 1080,
                        null, true, true, false),
                "scratch", new VisualRenderGraph.ResourceBinding("scratch", 2, 12, 1920, 1080,
                        VisualRenderGraph.PixelFormat.RGBA8, false, true, true));
        check(graph.execute("frame", bindings, (id, failure, frame) -> { }).succeeded(),
                "valid resource bindings execute");
        check(sampledTextures.equals(List.of(11)), "pass receives declared physical binding");

        var aliased = java.util.Map.of(
                "scene", new VisualRenderGraph.ResourceBinding("scene", 1, 11, 1920, 1080,
                        null, true, true, false),
                "scratch", new VisualRenderGraph.ResourceBinding("scratch", 2, 11, 1920, 1080,
                        VisualRenderGraph.PixelFormat.RGBA8, false, true, true));
        expectFailure(() -> graph.execute("frame", aliased, (id, failure, frame) -> { }),
                "overlapping writable allocation alias");
    }

    private static void poolsTransientTargetsByLifetimeAndReleasesOnResize() {
        var graph = VisualRenderGraph.<String>builder()
                .resource("scene", VisualRenderGraph.ResourceKind.EXTERNAL)
                .texture("first", VisualRenderGraph.ResourceKind.TRANSIENT,
                        VisualRenderGraph.TextureDescriptor.halfResolution(
                                VisualRenderGraph.PixelFormat.RGBA8, VisualRenderGraph.Filter.LINEAR))
                .texture("second", VisualRenderGraph.ResourceKind.TRANSIENT,
                        VisualRenderGraph.TextureDescriptor.halfResolution(
                                VisualRenderGraph.PixelFormat.RGBA8, VisualRenderGraph.Filter.LINEAR))
                .pass("write_first", ignored -> { }, VisualRenderGraph.ResourceUse.write("first"))
                .pass("read_first", ignored -> { }, VisualRenderGraph.ResourceUse.read("first"))
                .pass("write_second", ignored -> { }, VisualRenderGraph.ResourceUse.write("second"))
                .compile();
        int[] nextId = { 20 };
        int[] disposed = { 0 };
        int[] allocated = { 0 };
        var pool = new TransientTexturePool<FakeTarget>(
                (descriptor, extent) -> {
                    allocated[0]++;
                    return new FakeTarget(nextId[0]++, extent.width(), extent.height(), disposed);
                },
                () -> { });
        expectFailure(() -> pool.prepare(graph, 10000, 10000), "transient texture budget");
        check(allocated[0] == 0, "oversized render graph is rejected before GPU allocation");
        var firstFrame = pool.prepare(graph, 1280, 720);
        check(pool.allocatedTargetCount() == 1, "disjoint lifetimes allocate one physical target");
        check(firstFrame.get("first").textureId() == firstFrame.get("second").textureId(),
                "disjoint transient resources reuse their allocation slot");
        var resized = pool.prepare(graph, 1920, 1080);
        check(resized.get("first").width() == 960 && resized.get("first").height() == 540,
                "viewport resize recomputes transient extent");
        check(disposed[0] == 1, "resize releases replaced private target");
        pool.close();
        check(disposed[0] == 2 && pool.allocatedTargetCount() == 0,
                "close releases target exactly once");
    }

    private static final class FakeTarget implements TransientTexturePool.Target {
        private final int id;
        private final int width;
        private final int height;
        private final int[] disposed;
        private boolean closed;

        private FakeTarget(int id, int width, int height, int[] disposed) {
            this.id = id;
            this.width = width;
            this.height = height;
            this.disposed = disposed;
        }

        @Override public int framebufferId() { return id + 1000; }
        @Override public int textureId() { return id; }
        @Override public int width() { return width; }
        @Override public int height() { return height; }
        @Override public VisualRenderGraph.PixelFormat format() { return VisualRenderGraph.PixelFormat.RGBA8; }
        @Override public void bindWrite(boolean setViewport) { }
        @Override public void close() {
            if (closed) throw new AssertionError("Target disposed twice");
            closed = true;
            disposed[0]++;
        }
    }

    private static VisualRenderGraph.ResourceLifetime lifetime(VisualRenderGraph<?> graph, String id) {
        return graph.resourceLifetimes().stream().filter(value -> value.resourceId().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing resource lifetime: " + id));
    }

    private static void expectFailure(Runnable operation, String description) {
        try {
            operation.run();
        } catch (IllegalArgumentException | IllegalStateException expected) {
            return;
        }
        throw new AssertionError("Expected failure for " + description);
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError("Failed: " + description);
    }
}
