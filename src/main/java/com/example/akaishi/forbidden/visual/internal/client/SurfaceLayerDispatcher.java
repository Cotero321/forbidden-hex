package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.post.AfterWorldOverlay;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
import com.example.akaishi.forbidden.visual.api.material.VisualMaterial;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SurfaceLayerDispatcher {
    private interface Pending {
        void replay(LayerRenderState state);
    }

    private record Mesh(String host, ResourceLocation material, ResourceLocation texture, Matrix4f projection,
                        Matrix4f modelView, boolean viewOffset, boolean emissive,
                        int vertexCount, Consumer<VertexConsumer> emit) implements Pending {
        @Override public void replay(LayerRenderState state) { paint(this, "AFTER_LEVEL", state); }
    }
    private static final List<Pending> PENDING = new ArrayList<>();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> REPORTED = new HashSet<>();
    private static final BufferBuilder BUILDER = new BufferBuilder(4096);
    private static final BufferBuilder.SortState EMPTY_BATCH = emptyBatch();
    private static MultiBufferSource.BufferSource buffers = MultiBufferSource.immediate(BUILDER);

    private static BufferBuilder.SortState emptyBatch() {
        BUILDER.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        var empty = BUILDER.getSortState();
        BUILDER.endOrDiscardIfEmpty();
        return empty;
    }

    private static void abortBatch() {
        // discard() alone leaves building=true. End an empty batch without sorting or
        // uploading broken vertices. Reuse the native allocation, drop only wrapper state.
        if (BUILDER.building()) {
            BUILDER.restoreSortState(EMPTY_BATCH);
            BUILDER.endOrDiscardIfEmpty();
        }
        BUILDER.discard();
        BUILDER.unsetDefaultColor();
        buffers = MultiBufferSource.immediate(BUILDER);
    }

    // One-view scratch space, never used by caller-owned Geometry. Keep at most 896 KiB
    // of vertex data across views. Excess pages live only as long as the current view.
    private static final List<Page> PAGES = new ArrayList<>();
    private static int nextPage;
    private static ClientLevel collecting;
    private static boolean initialized;
    private static boolean worldComplete;

    private SurfaceLayerDispatcher() { }

    static void initialize() {
        if (initialized) return;
        initialized = true;
        VisualPipeline.registerWorldPass(new ResourceLocation(AkaishiForbiddenMod.MOD_ID, "surface_layers"),
                PostComposite.Phase.SURFACE,
                () -> !PENDING.isEmpty(), frame -> {
                try {
                    if (frame.level() != collecting || PENDING.isEmpty()) return;
                    LayerRenderState state = PostCompositeDispatcher.activeLayerState();
                    if (state == null) state = new LayerRenderState();
                    RenderTrace.queue(PENDING.size(), nextPage);
                    replayQueue(state);
                } finally { completeView(); }
        });
    }

    // Sorting across meshes would change alpha compositing. Only combine sealed, color-only
    // additive meshes and keep the original order of all other submissions and fallback layers.
    private static final int MAX_BATCH_VERTICES = 16384;

    private static void replayQueue(LayerRenderState state) {
        int first = 0;
        while (first < PENDING.size()) {
            Pending layer = PENDING.get(first);
            int end = first + 1;
            if (layer instanceof Mesh mesh && end < PENDING.size()
                    && PENDING.get(end) instanceof Mesh next && compatible(mesh, next)) {
                var material = VisualMaterials.get(mesh.material());
                if (material.pipeline() == VisualMaterial.Pipeline.ENERGY_ADDITIVE
                        && ClientVisualShaders.available(material.shader())) {
                    int vertices = mesh.vertexCount();
                    while (end < PENDING.size() && PENDING.get(end) instanceof Mesh candidate
                            && candidate.vertexCount() <= MAX_BATCH_VERTICES - vertices
                            && compatible(mesh, candidate)) {
                        vertices += candidate.vertexCount();
                        end++;
                    }
                    if (end > first + 1) {
                        paint(mesh, "AFTER_LEVEL", state, first, end, vertices);
                        first = end;
                        continue;
                    }
                }
            }
            layer.replay(state);
            first++;
        }
    }

    private static boolean compatible(Mesh a, Mesh b) {
        return a.viewOffset() == b.viewOffset() && a.emissive() == b.emissive()
                && a.material().equals(b.material()) && a.texture().equals(b.texture())
                && a.host().equals(b.host()) && a.projection().equals(b.projection())
                && a.modelView().equals(b.modelView());
    }

    @SubscribeEvent
    public static void beginWorld(RenderLevelStageEvent event) {
        initialize();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY
                || event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            boolean active = PostComposite.deferred();
            if (active && ClientShaderCompatibility.shadowPass()) return;
            clearView();
            collecting = active ? Minecraft.getInstance().level : null;
        }
    }

    static void completeView() {
        clearView();
        worldComplete = true;
    }

    /** Discard frame-local references while retaining bounded vertex storage for the next view. */
    public static void clearView() {
        PENDING.clear();
        nextPage = 0;
        collecting = null;
        worldComplete = false;
    }

    /** Release the page pool as well on world exit, resource reload or an invalid render target. */
    public static void reset() {
        clearView();
        PAGES.clear();
        REPORTED.clear();
    }

    public static void draw(ResourceLocation material, ResourceLocation texture, MultiBufferSource base,
                            boolean gui, boolean viewOffset, Consumer<VertexConsumer> geometry) {
        initialize();
        if (PostComposite.deferred() && ClientShaderCompatibility.shadowPass()) return;
        if (!gui && route() == Route.SKIP) return;
        var capture = new Capture();
        geometry.accept(capture);
        capture.finish("baked", material, texture, base, gui, viewOffset, false);
    }

    public static void submit(String host, ResourceLocation material, ResourceLocation texture,
                              MultiBufferSource base, boolean gui, boolean viewOffset, SurfaceLayers.Geometry vertices) {
        initialize();
        submit(host, material, texture, base, gui, viewOffset, false, vertices.size(), vertices::emit);
    }

    private enum Route { DIRECT, CAPTURE, GUI, SKIP }

    private static Route route() {
        if (!PostComposite.deferred() || PostComposite.inScope() || AfterWorldOverlay.drawingScene()) return Route.DIRECT;
        if (ClientShaderCompatibility.shadowPass()) return Route.SKIP;
        if (Math.abs(RenderSystem.getProjectionMatrix().m33()) > .5f) return Route.GUI;
        if (!worldComplete && (collecting == null || collecting != Minecraft.getInstance().level)) return Route.SKIP;
        return Route.CAPTURE;
    }

    public static void emissive(String host, ResourceLocation material, ResourceLocation texture,
                                MultiBufferSource base, Consumer<VertexConsumer> geometry) {
        initialize();
        Route route = route();
        if (route == Route.SKIP) return;
        // Keep the caller's buffer and draw order for ordinary views. Acquiring it may flush
        // the previous material, so attribute the submission only after getBuffer has returned.
        if (route == Route.DIRECT) {
            VertexConsumer out = base.getBuffer(VisualRenderTypes.material(material, texture));
            var trace = RenderTrace.begin(material, "QUEUED", host);
            try {
                geometry.accept(out);
            } finally {
                RenderTrace.end(trace);
            }
            return;
        }
        Capture capture = new Capture();
        geometry.accept(capture);
        capture.finish(host, material, texture, base, route == Route.GUI, false, true);
    }

    public static void layers(String host, MultiBufferSource base, Consumer<SurfaceLayers.Layers> geometry) {
        initialize();
        Route route = route();
        if (route == Route.SKIP) return;
        var batch = new Batch(host, base, route);
        try {
            geometry.accept(batch);
            batch.finish();
        } finally {
            RenderTrace.end(batch.trace);
        }
    }

    public static void posed(ResourceLocation host, PoseStack pose, MultiBufferSource base,
                             BiConsumer<PoseStack, MultiBufferSource> draw) {
        initialize();
        Route route = route();
        if (route == Route.SKIP) return;
        if (route == Route.DIRECT || route == Route.GUI) {
            draw.accept(pose, base);
            return;
        }
        // Keep the original relative order with captured meshes. Do not retain the entity buffer.
        var local = PostCompositeDispatcher.copyPose(pose);
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
        if (worldComplete) {
            if (!PostCompositeDispatcher.mainTargetBound()) return;
            PostCompositeDispatcher.compositedSurface(() ->
                    paintPosed(host, "IMMEDIATE", projection, modelView, local, draw, new LayerRenderState()));
        } else {
            PENDING.add(state -> paintPosed(host, "AFTER_LEVEL", projection, modelView, local, draw, state));
        }
    }

    private static void paintPosed(ResourceLocation host, String stage, Matrix4f projection, Matrix4f modelView,
                                   PoseStack local, BiConsumer<PoseStack, MultiBufferSource> draw, LayerRenderState state) {
        var trace = RenderTrace.begin(host, stage, true);
        try {
            withView(state, projection, modelView, () -> draw.accept(local, buffers));
        } catch (RuntimeException failure) {
            failed(host.toString(), failure);
        } finally {
            RenderTrace.end(trace);
        }
    }

    /** Only adjacent layers coalesce. Reordering transparent geometry changes the image. */
    private static final class Batch implements SurfaceLayers.Layers {
        private final String host;
        private final MultiBufferSource base;
        private final Route route;
        private ResourceLocation material, texture;
        private boolean required;
        private VertexConsumer current;
        private RenderTrace.Scope trace;

        Batch(String host, MultiBufferSource base, Route route) {
            this.host = host;
            this.base = base;
            this.route = route;
        }

        @Override public VertexConsumer getBuffer(ResourceLocation id, ResourceLocation image) {
            return select(id, image, true);
        }

        @Override public VertexConsumer optional(ResourceLocation id, ResourceLocation image) {
            if (route == Route.DIRECT) {
                var definition = VisualMaterials.get(id);
                if (definition.pipeline() == VisualMaterial.Pipeline.EMISSIVE_ALPHA
                        || !ClientVisualShaders.available(definition.shader())) return null;
            }
            return select(id, image, false);
        }

        private VertexConsumer select(ResourceLocation id, ResourceLocation image, boolean essential) {
            if (essential == required && id.equals(material) && image.equals(texture)) return current;
            finish();
            material = id;
            texture = image;
            required = essential;
            if (route == Route.DIRECT) {
                current = base.getBuffer(VisualRenderTypes.material(id, image));
                trace = RenderTrace.begin(id, "QUEUED", host);
            } else {
                current = new Capture();
            }
            return current;
        }

        private void finish() {
            if (current instanceof Capture capture && route != Route.DIRECT) {
                capture.finish(host, material, texture, base, route == Route.GUI, false, required);
            }
            RenderTrace.end(trace);
            trace = null;
        }
    }

    private static void submit(String host, ResourceLocation material, ResourceLocation texture,
                               MultiBufferSource base, boolean gui, boolean viewOffset, boolean emissive,
                               int vertexCount, Consumer<VertexConsumer> emit) {
        if (vertexCount % 4 != 0) {
            RenderTrace.invalidSurface(host, vertexCount);
            return;
        }
        var mesh = new Mesh(host, material, texture, new Matrix4f(RenderSystem.getProjectionMatrix()),
                new Matrix4f(RenderSystem.getModelViewMatrix()), viewOffset, emissive, vertexCount, emit);
        if (PostComposite.deferred() && !PostComposite.inScope()) {
            if (ClientShaderCompatibility.shadowPass()) return;
            if (!gui && !worldComplete) {
                if (collecting == Minecraft.getInstance().level && collecting != null) PENDING.add(mesh);
                return;
            }
            // An orthographic shadow view may look like inventory rendering on older providers.
            // Never flush the host or enable custom programs on an unowned target.
            if (!AfterWorldOverlay.drawingScene() && !PostCompositeDispatcher.mainTargetBound()) return;
        }
        if (base instanceof MultiBufferSource.BufferSource source) source.endBatch();
        PostCompositeDispatcher.compositedSurface(() -> paint(mesh, gui ? "GUI" : "IMMEDIATE", new LayerRenderState()));
    }

    private static void paint(Mesh mesh, String stage, LayerRenderState state) {
        paint(mesh, stage, state, 0, 1, mesh.vertexCount());
    }

    private static void paint(Mesh mesh, String stage, LayerRenderState state, int start, int end, int vertices) {
        var trace = RenderTrace.begin(mesh.material(), stage, mesh.host());
        try {
            var material = VisualMaterials.get(mesh.material());
            if (material.pipeline() == VisualMaterial.Pipeline.EMISSIVE_ALPHA
                    || !ClientVisualShaders.available(material.shader())) {
                if (RenderTrace.active()) RenderTrace.sample((mesh.emissive() ? "emissive " : "base-only ")
                        + ClientVisualShaders.reason(material), 0);
                if (!mesh.emissive()) return;
            }
            withView(state, mesh.projection(), mesh.modelView(), () -> {
                VertexConsumer out = buffers.getBuffer(VisualRenderTypes.material(mesh.material(), mesh.texture(), mesh.viewOffset()));
                mesh.emit().accept(out);
                for (int i = start + 1; i < end; i++) ((Mesh) PENDING.get(i)).emit().accept(out);
            });
            RenderTrace.surface(vertices, end - start);
        } catch (RuntimeException failure) {
            failed(mesh.host(), failure);
        } finally {
            RenderTrace.end(trace);
        }
    }

    private static void failed(String host, RuntimeException failure) {
        RenderTrace.failure(failure);
        if (REPORTED.size() < 32 && REPORTED.add(host)) {
            LOGGER.error("Skipping failed surface {}. Further failures are available in render trace.", host, failure);
        }
    }

    private static void withView(LayerRenderState state, Matrix4f projection, Matrix4f view, Runnable draw) {
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        try {
            RenderSystem.setProjectionMatrix(projection, RenderSystem.getVertexSorting());
            modelView.setIdentity();
            modelView.mulPoseMatrix(view);
            RenderSystem.applyModelViewMatrix();
            try {
                draw.run();
                buffers.endBatch();
            } catch (RuntimeException failure) {
                abortBatch();
                throw failure;
            }
        } finally {
            state.restore();
        }
    }

    private static final class Page {
        static final int SIZE = 256;
        final float[] values = new float[SIZE * 12];
        final int[] packed = new int[SIZE * 2];

        static Page acquire() {
            if (nextPage == 64) {
                RenderTrace.overflowPage();
                return new Page();
            }
            if (nextPage == PAGES.size()) PAGES.add(new Page());
            return PAGES.get(nextPage++);
        }
    }

    private static final class Capture implements VertexConsumer {
        final List<Page> pages = new ArrayList<>();
        int count;
        boolean sealed;

        void finish(String host, ResourceLocation material, ResourceLocation texture, MultiBufferSource base,
                    boolean gui, boolean viewOffset, boolean emissive) {
            sealed = true;
            if (count > 0) {
                submit(host, material, texture, base, gui, viewOffset, emissive, count, this::emit);
            }
        }

        private void emit(VertexConsumer out) {
            int remaining = count;
            for (Page page : pages) {
                float[] data = page.values;
                int limit = Math.min(remaining, Page.SIZE);
                for (int j = 0; j < limit; j++) {
                    int p = j * 12;
                    out.vertex(data[p], data[p+1], data[p+2], data[p+3], data[p+4], data[p+5], data[p+6],
                            data[p+7], data[p+8], page.packed[2*j], page.packed[2*j+1], data[p+9], data[p+10], data[p+11]);
                }
                remaining -= limit;
            }
        }

        float x,y,z,r=1,g=1,b=1,a=1,u,v,nx,ny,nz;
        int overlay,light;
        boolean fixed;
        @Override public VertexConsumer vertex(double x,double y,double z) { this.x=(float)x;this.y=(float)y;this.z=(float)z;return this; }
        @Override public VertexConsumer color(int r,int g,int b,int a) { if(!fixed){this.r=r/255f;this.g=g/255f;this.b=b/255f;this.a=a/255f;}return this; }
        @Override public VertexConsumer uv(float u,float v) {this.u=u;this.v=v;return this;}
        @Override public VertexConsumer overlayCoords(int u,int v) {overlay=u|(v<<16);return this;}
        @Override public VertexConsumer uv2(int u,int v) {light=u|(v<<16);return this;}
        @Override public VertexConsumer normal(float x,float y,float z) {nx=x;ny=y;nz=z;return this;}
        @Override public void endVertex() {
            if (sealed) throw new IllegalStateException("Surface capture already submitted");
            int index = count % Page.SIZE;
            if (index == 0) pages.add(Page.acquire());
            Page page = pages.get(pages.size() - 1);
            float[] data = page.values;
            int p = index * 12;
            data[p] = x; data[p+1] = y; data[p+2] = z;
            data[p+3] = r; data[p+4] = g; data[p+5] = b; data[p+6] = a;
            data[p+7] = u; data[p+8] = v;
            data[p+9] = nx; data[p+10] = ny; data[p+11] = nz;
            page.packed[2*index] = overlay;
            page.packed[2*index+1] = light;
            count++;
        }
        @Override public void defaultColor(int r,int g,int b,int a) {fixed=false;color(r,g,b,a);fixed=true;}
        @Override public void unsetDefaultColor() {fixed=false;}
    }
}
