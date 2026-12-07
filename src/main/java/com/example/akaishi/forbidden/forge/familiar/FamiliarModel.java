package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import software.bernie.geckolib.model.GeoModel;

import java.util.HashMap;
import java.util.Map;

/** Geo resource contract for template-specific familiar assets. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
public final class FamiliarModel extends GeoModel<FamiliarEntity> {
    private static final Map<String, TemplateAssets> TEMPLATES = createTemplates();
    private static final TemplateAssets DEFAULT = TEMPLATES.get(FamiliarTemplateId.WOLF.id());

    private static Map<String, TemplateAssets> createTemplates() {
        Map<String, TemplateAssets> templates = new HashMap<>();
        for (FamiliarTemplateId template : FamiliarTemplateId.values()) {
            if (template.isConfigured()) templates.put(template.id(), new TemplateAssets(template.id()));
        }
        return Map.copyOf(templates);
    }

    private static final class TemplateAssets {
        final ResourceLocation model;
        final ResourceLocation animation;
        final FamiliarPartTextures textures;

        TemplateAssets(String template) {
            model = id("geo/entity/familiar_" + template + ".geo.json");
            animation = id("animations/entity/familiar_" + template + ".animation.json");
            String prefix = "textures/entity/familiar/" + template + "_";
            textures = new FamiliarPartTextures(id(prefix + "base.png"), id(prefix + "parts.png"), id(prefix + "shading.png"));
        }
    }

    private static TemplateAssets assets(FamiliarEntity entity) {
        return TEMPLATES.getOrDefault(entity.templateId(), DEFAULT);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            for (TemplateAssets template : TEMPLATES.values()) template.textures.trim(64);
        }
    }

    public static void onResourceReload() {
        for (TemplateAssets template : TEMPLATES.values()) template.textures.reset();
    }

    @Override
    public ResourceLocation getModelResource(FamiliarEntity entity) {
        return assets(entity).model;
    }

    @Override
    public ResourceLocation getTextureResource(FamiliarEntity entity) {
        return assets(entity).textures.texture(entity.materialColors());
    }

    @Override
    public ResourceLocation getAnimationResource(FamiliarEntity entity) {
        return assets(entity).animation;
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}
