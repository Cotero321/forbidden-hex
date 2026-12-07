package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.familiar.core.FamiliarPartSlot;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** One reusable template and a batch of like materials on the forge's fabrication page. */
public interface ForgeFabrication {
    Item item();
    int inputCount();
    int outputCount();
    boolean acceptsMaterial(ItemStack material);
    ItemStack craft(ItemStack material);
    Component materialHint();

    @Nullable
    static ForgeFabrication forTemplate(ItemStack template) {
        ArmorForgePart armor = ArmorForgePart.forTemplate(template);
        return armor != null ? armor : FamiliarPartSlot.forTemplate(template);
    }
}
