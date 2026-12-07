package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.visual.ChalkSheen;
import com.example.akaishi.forbidden.magic.table.MagicGlyphs;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualChalkBlock;
import com.example.akaishi.forbidden.ritual.RitualChalkBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualProperties;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.level.block.state.BlockState;

import java.util.EnumMap;
import java.util.Map;

/** Surface lettering uses the same bitmap font as the word table and receives ordinary world light. */
public final class RitualChalkRenderer implements BlockEntityRenderer<RitualChalkBlockEntity> {
    private static final RenderType ARC = groundTexture("ritual_chalk_arc");
    private final Map<RitualCategory, RenderType> strokes = new EnumMap<>(RitualCategory.class);
    private final Font font;
    private final ChalkSheen sheen = new ChalkSheen();

    public RitualChalkRenderer(BlockEntityRendererProvider.Context context) {
        font = context.getFont();
        for (RitualCategory category : RitualCategory.values()) {
            strokes.put(category, groundTexture("forbidden_hex_ritual_chalk_line_" + category.id()));
        }
    }

    private static RenderType groundTexture(String name) {
        return RenderType.entityCutoutNoCull(new ResourceLocation(AkaishiMod.MOD_ID, "textures/block/" + name + ".png"));
    }

    @Override
    public void render(RitualChalkBlockEntity mark, float partialTick, PoseStack poses, MultiBufferSource buffers,
                       int light, int overlay) {
        BlockState state = mark.getBlockState();
        if (!state.getValue(RitualChalkBlock.WRITTEN) || mark.getLevel() == null) return;
        RitualCategory category = state.getValue(RitualProperties.CATEGORY);
        // At the south slot the word reads upright from outside the altar. Rotate the same footprint around the core.
        double angle = Math.atan2(mark.slotX(), mark.slotZ());
        poses.pushPose();
        poses.translate(.5, .009, .5);
        poses.mulPose(Axis.YP.rotation((float)angle));
        if (mark.wordId().isEmpty()) {
            surface(poses.last(), buffers.getBuffer(strokes.get(category)), 0xffffff, light, overlay);
        } else {
            var glyph = MagicGlyphs.component(mark.wordId()).getVisualOrderText();
            poses.pushPose();
            poses.translate(0, 0, -.045);
            poses.mulPose(Axis.XP.rotationDegrees(-90));
            poses.scale(.049f, -.049f, .049f);
            font.drawInBatch(glyph, -font.width(glyph) * .5f, -3.5f, 0xff000000 | category.rgb(), false,
                    poses.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
            if (category == RitualCategory.OVERWORLD) {
                sheen.render(mark, partialTick, font, glyph, poses.last().pose(), buffers);
            }
            poses.popPose();
        }
        float pulse = 0;
        if (state.getValue(RitualProperties.FORMED) && mark.formedAt() != Long.MIN_VALUE) {
            double phase = (angle + Math.PI) / (2 * Math.PI);
            double ticks = mark.getLevel().getGameTime() - mark.formedAt() + partialTick - phase * 12;
            if (ticks > 0 && ticks < 8) pulse = (float)Math.sin(Math.PI * ticks / 8);
        }
        int arcColor = FastColor.ARGB32.lerp(.44f * pulse, category.rgb(), 0xfff2d6);
        int arcLight = LightTexture.pack(Math.max(LightTexture.block(light), Math.round(15 * pulse)), LightTexture.sky(light));
        surface(poses.last(), buffers.getBuffer(ARC), arcColor, arcLight, overlay);
        poses.popPose();
    }

    private static void surface(PoseStack.Pose pose, VertexConsumer out, int color, int light, int overlay) {
        vertex(pose, out, -.5f, -.5f, 0, 0, color, light, overlay);
        vertex(pose, out, -.5f,  .5f, 0, 1, color, light, overlay);
        vertex(pose, out,  .5f,  .5f, 1, 1, color, light, overlay);
        vertex(pose, out,  .5f, -.5f, 1, 0, color, light, overlay);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out, float x, float z, float u, float v,
                               int color, int light, int overlay) {
        out.vertex(pose.pose(), x, 0, z).color(FastColor.ARGB32.red(color), FastColor.ARGB32.green(color),
                        FastColor.ARGB32.blue(color), 255).uv(u, v).overlayCoords(overlay).uv2(light)
                .normal(pose.normal(), 0, 1, 0).endVertex();
    }
}
