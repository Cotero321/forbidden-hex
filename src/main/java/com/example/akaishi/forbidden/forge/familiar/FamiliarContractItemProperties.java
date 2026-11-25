package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Selects the existing template emblem using the contract's synchronized NBT. */
public final class FamiliarContractItemProperties {
    private FamiliarContractItemProperties() { }

    public static void register() {
        ItemProperties.register(FamiliarContent.FAMILIAR_CONTRACT.get(),
                new ResourceLocation(AkaishiMod.MOD_ID, "familiar_template"),
                (stack, level, entity, seed) -> modelVariant(stack));
    }

    private static float modelVariant(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(FamiliarContractItem.DATA_KEY, Tag.TAG_COMPOUND)) return 0;
        String id = root.getCompound(FamiliarContractItem.DATA_KEY).getString(FamiliarData.TEMPLATE_TAG);
        // Match the ascending thresholds in models/item/familiar_contract.json.
        return switch (FamiliarTemplateId.fromId(id)) {
            case NONE -> 0;
            case WOLF -> 1;
            case CAT -> 2;
            case BAT -> 3;
            case FROG -> 4;
            case PARROT -> 5;
            case DRAGON -> 6;
        };
    }
}
