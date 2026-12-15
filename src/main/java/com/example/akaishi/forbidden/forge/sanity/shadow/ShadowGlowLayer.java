package com.example.akaishi.forbidden.forge.sanity.shadow;

import com.example.akaishi.forbidden.sanity.shadow.ShadowEntity;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** Eyes use the original alpha mask and current animated pose. Never resample the model during replay. */
public class ShadowGlowLayer extends GeoRenderLayer<ShadowEntity> {

    /** 重绘用的打包光照值（方块光 0 / 天空光 15）；该着色器本身不吃光照贴图，此值只为与上游写法对齐 */
    private static final int FULL_BRIGHT_LIGHT = 15728640;

    public ShadowGlowLayer(GeoEntityRenderer<ShadowEntity> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, ShadowEntity animatable, BakedGeoModel bakedModel, RenderType renderType,
                       MultiBufferSource bufferSource, VertexConsumer buffer, float partialTick, int packedLight,
                       int packedOverlay) {
        ResourceLocation glowTexture = ShadowModel.glowTexture();
        RenderType emissiveType = RenderType.entityTranslucentEmissive(glowTexture);
        SurfaceLayers.emissive("shadow", ForbiddenVisualMaterials.SHADOW_EYES, glowTexture, bufferSource,
                out -> getRenderer().reRender(bakedModel, poseStack, bufferSource, animatable, emissiveType,
                        out, partialTick, FULL_BRIGHT_LIGHT, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1));
    }
}
