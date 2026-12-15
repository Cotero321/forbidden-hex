package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.LinkedHashMap;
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
    }

    private record Key(Object owner, Style style) { }
    private record Node(Style style, Matrix4f matrix, float size, float alpha, int rgb) {
        void draw(MultiBufferSource buffers) {
            var out = buffers.getBuffer(VisualRenderTypes.material(style.material, style.texture));
            EnergyGeometry.texturedQuad(out, matrix, size, alpha,
                    (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
        }
    }

    private static final Map<Key, Node> pending = new LinkedHashMap<>();
    private static final MultiBufferSource.BufferSource compositeBuffers = MultiBufferSource.immediate(new BufferBuilder(1024));
    private static ClientLevel collecting;

    private SpellLightNodes() { }

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(SpellLightNodes::beginWorld);
        PostComposite.register(new ResourceLocation(AkaishiMod.MOD_ID, "spell_light_nodes"), new PostCompositeLayer() {
            @Override public boolean ready(Frame frame) { return !pending.isEmpty(); }
            @Override public void render(Frame frame) {
                try {
                    if (frame.level() == collecting) {
                        for (Node node : pending.values()) node.draw(compositeBuffers);
                    }
                } finally {
                    collecting = null;
                    pending.clear();
                    compositeBuffers.endBatch();
                }
            }
        });
    }

    private static void beginWorld(RenderLevelStageEvent frame) {
        // The solid terrain stage precedes entities even in dimensions that omit the sky.
        if (frame.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY
                || frame.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            if (PostComposite.deferred() && com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility.shadowPass()) return;
            pending.clear();
            collecting = PostComposite.deferred() ? Minecraft.getInstance().level : null;
        }
    }

    public static void paint(Object owner, Style style, PoseStack pose, MultiBufferSource buffers,
                             Vec3 offset, Quaternionf facing, float size, float aspect, float alpha, int rgb) {
        if (alpha <= .003f || size <= 0) return;
        boolean defer = PostComposite.deferred() && !PostComposite.inScope();
        if (defer && (com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility.shadowPass() || collecting == null || collecting != Minecraft.getInstance().level)) return;
        // Snapshot the actual world transform, including camera roll and the wand-to-flight interpolation.
        var matrix = new Matrix4f(pose.last().pose())
                .translate((float) offset.x, (float) offset.y, (float) offset.z).rotate(facing).scale(1f, aspect, 1f);
        var node = new Node(style, matrix, size, alpha, rgb);
        if (defer) pending.put(new Key(owner, style), node);
        else node.draw(buffers);
    }
}
