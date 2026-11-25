package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;

/** Client-only model selection; activation remains authoritative in the stack's existing NBT. */
public final class FamiliarMaterialItemProperties {
    private FamiliarMaterialItemProperties() {
    }

    public static void register() {
        ResourceLocation property = new ResourceLocation(AkaishiMod.MOD_ID, "material_active");
        for (var definition : FamiliarMaterialItems.definitions().values()) {
            if (!definition.activationAllowed()) continue;
            ItemProperties.register(definition.item().get(), property,
                    (stack, level, entity, seed) -> FamiliarMaterialItems.isActivated(stack) ? 1.0F : 0.0F);
        }
    }
}
