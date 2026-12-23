package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Billboard recipes used by the curse, projectile, siphon and altar renderers. */
public final class SpellLightNodes {
    public enum Style {
        NODE(ForbiddenVisualMaterials.SPELL_NODE, SpellVfx.GLOW),
        HEX_ORB(ForbiddenVisualMaterials.HEX_ORB_NODE, SpellVfx.COMET),
        OFFERING(ForbiddenVisualMaterials.OFFERING_ORBIT, SpellVfx.RING),
        SOURCE_HALO(VisualMaterials.GLOW, SpellVfx.HALO),
        FURNACE_CORE(VisualMaterials.EMISSIVE, new ResourceLocation(AkaishiMod.MOD_ID,
                "textures/entity/incineration_thrall_core.png"));

        private final ResourceLocation material;
        private final ResourceLocation texture;

        Style(ResourceLocation material, ResourceLocation texture) {
            this.material = material;
            this.texture = texture;
        }

        public ResourceLocation material() { return material; }
        public ResourceLocation texture() { return texture; }
    }

    private record Key(Object owner, Style style) { }
    private record Node(Style style, Matrix4f matrix, float size, float alpha, int rgb) {
    }
    private record Batch(ResourceLocation material, ResourceLocation texture) { }

    private static final Map<Key, Node> pending = new LinkedHashMap<>();
    private static ClientLevel collecting;
    private static final VisualRenderGraph<VisualPipelineFrame> WORLD_GRAPH = VisualRenderGraph
            .<VisualPipelineFrame>builder()
            .resource(VisualRenderGraph.HOST_OUTPUT, VisualRenderGraph.ResourceKind.EXTERNAL)
            .pass("spell_light_nodes", pass -> draw(pass.frame().level(), pass),
                    VisualRenderGraph.ResourceUse.write(VisualRenderGraph.HOST_OUTPUT))
            .compile();

    private SpellLightNodes() { }

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(SpellLightNodes::beginFrame);
        MinecraftForge.EVENT_BUS.addListener(SpellLightNodes::beginWorld);
        MinecraftForge.EVENT_BUS.addListener(SpellLightNodes::clearWorld);
        MinecraftForge.EVENT_BUS.addListener(SpellLightNodes::onLoggingOut);
        VisualPipeline.registerWorld(new ResourceLocation(AkaishiMod.MOD_ID, "spell_light_nodes"),
                () -> !pending.isEmpty(), WORLD_GRAPH);
    }

    private static void beginFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) clear();
    }

    private static void clearWorld(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) clear();
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static void clear() {
        collecting = null;
        pending.clear();
    }

    private static void draw(ClientLevel level, VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        try {
            if (level != collecting || pending.isEmpty()) return;
            Map<Batch, List<Node>> batches = new LinkedHashMap<>();
            for (Node node : pending.values())
                batches.computeIfAbsent(new Batch(node.style().material, node.style().texture), ignored -> new ArrayList<>())
                        .add(node);
            batches.forEach((batch, nodes) -> GeometryPass.tryEffect(pass, batch.material(), batch.texture(), Map.of(), false,
                    writer -> nodes.forEach(node -> EnergyGeometry.texturedQuad(writer, node.matrix(), node.size(),
                            node.alpha(), (node.rgb() >> 16 & 255) / 255f, (node.rgb() >> 8 & 255) / 255f,
                            (node.rgb() & 255) / 255f))));
        } finally {
            collecting = null;
            pending.clear();
        }
    }

    private static void beginWorld(RenderLevelStageEvent frame) {
        // The solid terrain stage precedes entities even in dimensions that omit the sky.
        if (frame.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY
                || frame.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            if (com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility.shadowPass()) return;
            pending.clear();
            collecting = Minecraft.getInstance().level;
        }
    }

    public static void paint(Object owner, Style style, PoseStack pose,
                             Vec3 offset, Quaternionf facing, float size, float aspect, float alpha, int rgb) {
        if (alpha <= .003f || size <= 0) return;
        if (collecting == null || collecting != Minecraft.getInstance().level
                || com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility.shadowPass()) return;
        // Snapshot the actual world transform, including camera roll and the wand-to-flight interpolation.
        var matrix = new Matrix4f(pose.last().pose())
                .translate((float) offset.x, (float) offset.y, (float) offset.z).rotate(facing).scale(1f, aspect, 1f);
        var node = new Node(style, matrix, size, alpha, rgb);
        pending.put(new Key(owner, style), node);
    }

    public static void paint(VisualRenderGraph.PassContext<VisualPipelineFrame> pass, Style style, PoseStack pose,
                             Vec3 offset, Quaternionf facing, float size, float aspect, float alpha, int rgb) {
        if (pass == null || alpha <= .003f || size <= 0) return;
        GeometryPass.tryEffect(pass, style.material, style.texture, Map.of(), false,
                writer -> emit(writer, pose, offset, facing, size, aspect, alpha, rgb));
    }

    public static void emit(EnergyGeometry.Sink writer, PoseStack pose,
                            Vec3 offset, Quaternionf facing, float size, float aspect, float alpha, int rgb) {
        if (writer == null || alpha <= .003f || size <= 0) return;
        var matrix = new Matrix4f(pose.last().pose())
                .translate((float) offset.x, (float) offset.y, (float) offset.z).rotate(facing).scale(1f, aspect, 1f);
        EnergyGeometry.texturedQuad(writer, matrix, size, alpha,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }
}
