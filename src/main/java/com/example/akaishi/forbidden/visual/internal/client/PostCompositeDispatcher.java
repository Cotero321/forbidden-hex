package com.example.akaishi.forbidden.visual.internal.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.logging.LogUtils;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Routes ordinary world submissions and post-composite callbacks. Internal: not API. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PostCompositeDispatcher {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<ResourceLocation, Layer> LAYERS = new LinkedHashMap<>();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
    private record Layer(ResourceLocation id, Consumer<PostCompositeLayer.Frame> callback, BooleanSupplier ready, PostCompositeLayer legacy) {
        boolean world() { return ready != null; }
    }
    private static volatile List<Layer> layers = List.of();
    private static boolean worldSubmitted;
    private static boolean compositeSubmitted;
    private static PostCompositeLayer.Frame pendingWorld;
    private static int scopeDepth;

    private PostCompositeDispatcher() { }

    public static synchronized void register(ResourceLocation id, PostCompositeLayer layer) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(layer, "layer");
        Layer previous = LAYERS.get(id);
        if (previous != null) {
            if (previous.world()) throw new IllegalArgumentException("World layer already registered: " + id);
            LOGGER.warn("Post-composite layer {} replaced", id);
        }
        LAYERS.put(id, new Layer(id, layer::render, null, layer));
        layers = List.copyOf(LAYERS.values());
    }

    public static synchronized void registerWorld(ResourceLocation id, BooleanSupplier ready,
                                                   Consumer<PostCompositeLayer.Frame> draw) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(draw, "draw");
        Objects.requireNonNull(ready, "ready");
        if (LAYERS.putIfAbsent(id, new Layer(id, draw, ready, null)) != null) {
            throw new IllegalArgumentException("Duplicate world layer: " + id);
        }
        layers = List.copyOf(LAYERS.values());
    }

    public static boolean deferred() {
        return ClientShaderCompatibility.state() == ShaderCompatibility.State.ACTIVE;
    }

    static boolean mainTargetBound() {
        return org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING)
                == Minecraft.getInstance().getMainRenderTarget().frameBufferId;
    }

    public static boolean inScope() {
        return scopeDepth > 0;
    }

    /** Custom programs are allowed in scope unless vanilla rendering is forced. */
    public static boolean customProgramsInScope() {
        return scopeDepth > 0 && !VisualLibrary.settings().forceVanillaRendering();
    }

    /** SurfaceLayers uses this only for GUI or draws that have no world queue to defer to. */
    static void compositedSurface(Runnable draw) {
        boolean active = deferred();
        if (active) scopeDepth++;
        try { draw.run(); }
        finally { if (active) scopeDepth--; }
    }

    public static void atFarPlane(Runnable draw) {
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        var far = new Matrix4f(projection)
                .m02(projection.m03()).m12(projection.m13())
                .m22(projection.m23()).m32(projection.m33());
        try {
            RenderSystem.setProjectionMatrix(far, sorting);
            draw.run();
        } finally {
            RenderSystem.setProjectionMatrix(projection, sorting);
        }
    }

    @SubscribeEvent
    public static void logout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
        com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials.clearPreview();
        RenderTrace.reset();
    }

    static void reset() {
        resetView();
        REPORTED.clear();
        SurfaceLayerDispatcher.reset();
    }

    private static void resetView() {
        worldSubmitted = false;
        compositeSubmitted = false;
        pendingWorld = null;
    }

    @SubscribeEvent
    public static void beginFrame(net.minecraftforge.event.TickEvent.RenderTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.START) {
            // An aborted world render need not reach AFTER_LEVEL.
            resetView();
            SurfaceLayerDispatcher.clearView();
            if (Minecraft.getInstance().level != null) RenderTrace.nextView();
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            if (deferred() && ClientShaderCompatibility.shadowPass()) return;
            resetView();
            return;
        }
        boolean composite = stage == RenderLevelStageEvent.Stage.AFTER_LEVEL;
        if (!composite && stage != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        List<Layer> current = layers;
        if (current.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        boolean active = deferred();
        if (active && ClientShaderCompatibility.shadowPass()) return;
        if (!composite) {
            if (worldSubmitted || pendingWorld != null) return;
            var frame = new PostCompositeLayer.Frame(level, event.getCamera(), copyPose(event.getPoseStack()),
                    new Matrix4f(event.getProjectionMatrix()), event.getPartialTick(), event.getFrustum());
            if (active) {
                pendingWorld = frame;
                return;
            }
            worldSubmitted = true;
            dispatch(current, frame, false, frame);
            return;
        }
        if (!active || compositeSubmitted) return;
        var captured = pendingWorld;
        pendingWorld = null;
        compositeSubmitted = true;
        // Never force a foreign renderer off its target, even if its pack reports ACTIVE.
        if (!mainTargetBound()) {
            SurfaceLayerDispatcher.clearView();
            RenderTrace.foreignTarget();
            if (REPORTED.add("external-target")) LOGGER.warn("Skipping composite on a foreign framebuffer");
            return;
        }
        // Forge passes AFTER_LEVEL the bobbing stack, which is already folded into the projection. The camera
        // rotation lives on GameRenderer's level pose stack, so rebuild it the same way: pitch, then yaw + 180.
        var camera = event.getCamera();
        var view = new PoseStack();
        view.mulPose(Axis.XP.rotationDegrees(camera.getXRot()));
        view.mulPose(Axis.YP.rotationDegrees(camera.getYRot() + 180));
        var frame = new PostCompositeLayer.Frame(level, camera, view, event.getProjectionMatrix(), event.getPartialTick());
        if (captured == null || captured.level() != level || captured.camera() != camera) captured = frame;
        var world = worldSubmitted ? null : captured;
        worldSubmitted = true;
        try {
            dispatch(current, frame, true, world);
        } finally {
            // Even empty queues must close before the hand pass.
            SurfaceLayerDispatcher.completeView();
        }
    }

    static PoseStack copyPose(PoseStack source) {
        var pose = new PoseStack();
        pose.last().pose().set(source.last().pose());
        pose.last().normal().set(source.last().normal());
        return pose;
    }

    private static void dispatch(List<Layer> current, PostCompositeLayer.Frame legacy, boolean composite,
                                 PostCompositeLayer.Frame world) {
        drawLayers(current, legacy, composite, world);
    }

    private static void drawLayers(List<Layer> current, PostCompositeLayer.Frame legacy, boolean composite,
                                   PostCompositeLayer.Frame world) {
        LayerRenderState saved = null;
        for (Layer layer : current) {
            if (layer.world() ? world == null : !composite) continue;
            var frame = layer.world() ? world : legacy;
            boolean entered = false;
            RenderTrace.Scope trace = null;
            try {
                if (layer.world() ? !layer.ready().getAsBoolean() : !layer.legacy().ready(frame)) continue;
                if (saved == null) {
                    WorldFrameCost.begin();
                    saved = new LayerRenderState();
                }
                entered = true;
                if (composite) scopeDepth++;
                trace = RenderTrace.begin(layer.id(), composite ? "AFTER_LEVEL" : "AFTER_PARTICLES", false);
                if (composite && layer.world()) {
                    PoseStack modelView = RenderSystem.getModelViewStack();
                    modelView.pushPose();
                    modelView.setIdentity();
                    RenderSystem.applyModelViewMatrix();
                    RenderSystem.setProjectionMatrix(frame.projection(), RenderSystem.getVertexSorting());
                }
                // Never let a failed callback leave a pushed pose on Forge's or the next layer's stack.
                var pose = copyPose(frame.poseStack());
                layer.callback().accept(new PostCompositeLayer.Frame(frame.level(), frame.camera(), pose,
                        new Matrix4f(frame.projection()), frame.partialTick(), frame.frustum()));
            } catch (RuntimeException failure) {
                if (trace != null) RenderTrace.failure(failure);
                else RenderTrace.readinessFailure(layer.id(), failure);
                if (REPORTED.add(layer.id().toString())) {
                    LOGGER.error("Visual layer {} failed; skipped for this frame", layer.id(), failure);
                }
            } finally {
                if (entered) {
                    if (composite) scopeDepth--;
                    RenderTrace.end(trace);
                    saved.restore();
                }
            }
        }
        if (saved != null) {
            WorldFrameCost.end();
        }
    }
}
