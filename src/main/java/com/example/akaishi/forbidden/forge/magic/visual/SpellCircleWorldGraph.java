package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;

/** Submits placed and caster-following spell circles through the Mod-owned world graph. */
public final class SpellCircleWorldGraph {
    private static final int MAX_CIRCLES_PER_FRAME = 48;
    private static final SpellCircleGeometryBatch PENDING = new SpellCircleGeometryBatch();
    private static int accepted;
    private static boolean registered;

    private SpellCircleWorldGraph() { }

    public static void register() {
        if (registered) return;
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
        VisualPipeline.registerWorldGraphPass(new ResourceLocation("forbidden_hex", "spell_circle_geometry"),
                () -> !PENDING.isEmpty(), SpellCircleWorldGraph::draw);
        registered = true;
    }

    public static void clear() {
        PENDING.clear();
        accepted = 0;
    }

    public static void enqueue(SpellCircleGeometryBatch batch) {
        if (ClientShaderCompatibility.shadowPass()) return;
        if (batch.isEmpty() || accepted >= MAX_CIRCLES_PER_FRAME) return;
        if (batch.appendTo(PENDING)) accepted++;
    }

    private static void draw(VisualPipelineFrame frame,
            VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        try {
            PENDING.draw(pass);
        } finally {
            PENDING.clear();
            accepted = 0;
        }
    }
}
