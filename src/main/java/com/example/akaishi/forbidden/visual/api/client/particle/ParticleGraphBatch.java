package com.example.akaishi.forbidden.visual.api.client.particle;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Collects the mod's sprite particles during host simulation and submits them in its world graph. */
public final class ParticleGraphBatch {
    public interface Emitter {
        void emit(GeometryPass.Writer out, Matrix4f viewPose, Camera camera, float partialTick);
    }

    private static final List<Emitter> PENDING = new ArrayList<>();
    private static final Set<Emitter> QUEUED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final int MAX_PARTICLES = 16_384;
    private static final ResourceLocation ID = new ResourceLocation(AkaishiMod.MOD_ID, "particle_graph_batch");
    private static boolean registered;

    private ParticleGraphBatch() { }

    public static void register() {
        if (registered) return;
        registered = true;
        MinecraftForge.EVENT_BUS.addListener((TickEvent.RenderTickEvent event) -> {
            if (event.phase == TickEvent.Phase.START) clear();
        });
        MinecraftForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS
                    && !ClientShaderCompatibility.shadowPass()) clear();
        });
        MinecraftForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ClientLevel) clear();
        });
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> clear());
        var graph = VisualRenderGraph.<VisualPipelineFrame>builder()
                .resource(VisualRenderGraph.HOST_OUTPUT, VisualRenderGraph.ResourceKind.EXTERNAL)
                .pass("particle_sprites", ParticleGraphBatch::flush,
                        VisualRenderGraph.ResourceUse.write(VisualRenderGraph.HOST_OUTPUT))
                .compile();
        VisualPipeline.registerWorld(ID, () -> !PENDING.isEmpty(), frame -> graph);
    }

    public static void enqueue(Emitter particle) {
        if (ClientShaderCompatibility.shadowPass()) return;
        if (PENDING.size() < MAX_PARTICLES && QUEUED.add(particle)) PENDING.add(particle);
    }

    public static boolean flush(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        if (PENDING.isEmpty()) return false;
        try {
            if (pass.frame().level() != null && Minecraft.getInstance().level != null
                    && pass.frame().level() != Minecraft.getInstance().level) {
                return false;
            }
            return GeometryPass.tryEffect(pass, VisualMaterials.GLOW_ALPHA, TextureAtlas.LOCATION_PARTICLES, Map.of(), false,
                    out -> {
                        Matrix4f viewPose = pass.frame().poseStack().last().pose();
                        Camera camera = pass.frame().camera();
                        float partialTick = pass.frame().partialTick();
                        for (Emitter particle : PENDING) particle.emit(out, viewPose, camera, partialTick);
                    });
        } finally {
            PENDING.clear();
            QUEUED.clear();
        }
    }

    public static void clear() {
        PENDING.clear();
        QUEUED.clear();
    }
}
