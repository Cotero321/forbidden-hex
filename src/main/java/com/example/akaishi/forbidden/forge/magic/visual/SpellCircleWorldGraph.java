package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import net.minecraft.resources.ResourceLocation;

/** Submits placed and caster-following spell circles through the Mod-owned world graph. */
public final class SpellCircleWorldGraph {
    private static final int MAX_CIRCLES_PER_FRAME = 48;
    private static final SpellCircleGeometryBatch PENDING = new SpellCircleGeometryBatch();
    private static int accepted;
    private static boolean registered;

    private SpellCircleWorldGraph() { }

    public static void register() {
        if (registered) return;
        VisualPipeline.registerWorldGraphPass(new ResourceLocation("forbidden_hex", "spell_circle_geometry"),
                () -> !PENDING.isEmpty(), SpellCircleWorldGraph::draw);
        registered = true;
    }

    public static void enqueue(SpellCircleGeometryBatch batch) {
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
