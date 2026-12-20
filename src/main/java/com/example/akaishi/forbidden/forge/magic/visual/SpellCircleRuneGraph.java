package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import net.minecraft.resources.ResourceLocation;

/** Collects entity-local spell-circle rune transforms and submits them through the world graph. */
public final class SpellCircleRuneGraph {
    private static final int MAX_GLYPHS_PER_FRAME = 2048;
    private static final SpellRuneAtlas.Batch PENDING = new SpellRuneAtlas.Batch();
    private static boolean registered;

    private SpellCircleRuneGraph() { }

    public static void register() {
        if (registered) return;
        VisualPipeline.registerWorldGraphPass(new ResourceLocation("forbidden_hex", "spell_circle_runes"),
                () -> !PENDING.isEmpty(), SpellCircleRuneGraph::draw);
        registered = true;
    }

    public static void enqueue(SpellRuneAtlas.Batch runes) {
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
