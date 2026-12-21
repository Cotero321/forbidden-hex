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

/** Collects entity-local spell-circle rune transforms and submits them through the world graph. */
public final class SpellCircleRuneGraph {
    private static final int MAX_GLYPHS_PER_FRAME = 2048;
    private static final SpellRuneAtlas.Batch PENDING = new SpellRuneAtlas.Batch();
    private static boolean registered;

    private SpellCircleRuneGraph() { }

    public static void register() {
        if (registered) return;
        MinecraftForge.EVENT_BUS.addListener((TickEvent.RenderTickEvent event) -> {
            if (event.phase == TickEvent.Phase.START) PENDING.clear();
        });
        MinecraftForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS
                    && !ClientShaderCompatibility.shadowPass()) PENDING.clear();
        });
        MinecraftForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ClientLevel) PENDING.clear();
        });
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> PENDING.clear());
        VisualPipeline.registerWorldGraphPass(new ResourceLocation("forbidden_hex", "spell_circle_runes"),
                () -> !PENDING.isEmpty(), SpellCircleRuneGraph::draw);
        registered = true;
    }

    public static void enqueue(SpellRuneAtlas.Batch runes) {
        if (ClientShaderCompatibility.shadowPass()) return;
        if (PENDING.size() + runes.size() > MAX_GLYPHS_PER_FRAME) return;
        PENDING.append(runes);
    }

    private static void draw(VisualPipelineFrame frame,
            VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        try {
            PENDING.draw(pass);
        } finally {
            PENDING.clear();
        }
    }
}
