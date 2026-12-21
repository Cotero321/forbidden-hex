package com.example.akaishi.forbidden.forge.armor.client;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.armor.EmberNetherArmorItem;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoArmorRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * 「余烬幽冥」GeckoLib 4.4.9 客户端护甲渲染器（含双面幽焰裁剪与独立自发光遮罩层）。
 */
public final class EmberNetherArmorRenderer extends GeoArmorRenderer<EmberNetherArmorItem> {
    private static final ResourceLocation MODEL = asset("geo/armor/ember_nether_armor.geo.json");
    private static final ResourceLocation TEXTURE = asset("textures/models/armor/ember_nether_armor.png");
    private static final ResourceLocation GLOW_TEXTURE = asset("textures/models/armor/ember_nether_armor_glow.png");
    private static final ResourceLocation ANIMATION = asset("animations/armor/ember_nether_armor.animation.json");
    private static final int FULL_BRIGHT_LIGHT = 15728640;

    public EmberNetherArmorRenderer() {
        super(new ArmorModel());
        addRenderLayer(new GlowLayer(this));
    }

    @Override
    public RenderType getRenderType(EmberNetherArmorItem animatable, ResourceLocation texture,
                                    @Nullable MultiBufferSource bufferSource, float partialTick) {
        // 双面像素裁剪：保证幽焰薄片与破损披风正反两面均清晰渲染且无半透明排序错乱
        return RenderType.entityCutoutNoCull(texture);
    }

    public static IClientItemExtensions createItemExtension() {
        return new IClientItemExtensions() {
            private EmberNetherArmorRenderer renderer;

            @Override
            public HumanoidModel<?> getHumanoidArmorModel(LivingEntity wearer, ItemStack stack,
                                                          EquipmentSlot slot, HumanoidModel<?> baseModel) {
                if (renderer == null) {
                    renderer = new EmberNetherArmorRenderer();
                }
                renderer.prepForRender(wearer, stack, slot, baseModel);
                return renderer;
            }
        };
    }

    private static final class ArmorModel extends GeoModel<EmberNetherArmorItem> {
        @Override
        public ResourceLocation getModelResource(EmberNetherArmorItem item) {
            return MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(EmberNetherArmorItem item) {
            return TEXTURE;
        }

        @Override
        public ResourceLocation getAnimationResource(EmberNetherArmorItem item) {
            return ANIMATION;
        }
    }

    private static final class GlowLayer extends GeoRenderLayer<EmberNetherArmorItem> {
        private GlowLayer(EmberNetherArmorRenderer renderer) {
            super(renderer);
        }

        @Override
        public void render(PoseStack poseStack, EmberNetherArmorItem animatable, BakedGeoModel bakedModel,
                           RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                           float partialTick, int packedLight, int packedOverlay) {
            RenderType emissiveType = RenderType.entityTranslucentEmissive(GLOW_TEXTURE);
            SurfaceLayers.emissive("ember_nether_armor", ForbiddenVisualMaterials.EMBER_NETHER_GLOW,
                    GLOW_TEXTURE, bufferSource,
                    out -> getRenderer().reRender(bakedModel, poseStack, bufferSource, animatable, emissiveType,
                            out, partialTick, FULL_BRIGHT_LIGHT, OverlayTexture.NO_OVERLAY,
                            1.0F, 1.0F, 1.0F, 1.0F));
        }
    }

    private static ResourceLocation asset(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}
