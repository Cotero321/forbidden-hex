package com.example.akaishi.forbidden.armor;

import net.minecraft.world.item.ItemStack;

/** A fabricated part whose original material can be checked before assembly. */
public interface ForgeAssemblyPart extends ForgeFabrication {
    ItemStack material(ItemStack stack);

    default boolean matches(ItemStack stack) { return stack.is(item()); }
}
