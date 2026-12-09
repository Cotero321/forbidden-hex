package com.example.akaishi.forbidden.material;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/** Explicit material identities shared by content rendering and item descriptions. */
public final class SageMaterialIdentity {
    private SageMaterialIdentity() { }

    /** The source item determines identity; arbitrary stack NBT cannot turn another item into sage material. */
    public static boolean isSageMaterial(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && isSageId(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    public static boolean isSageId(String id) {
        return profile(id) >= 0;
    }

    /** Stone / red material = 0, alloy = 1, brocade = 2, hide = 3; all other fully qualified ids return -1. */
    public static int profile(String id) {
        if (id == null) return -1;
        return switch (id) {
            case "forbidden_hex:forbidden_hex_philosophers_stone", "forbidden_hex:red_material" -> 0;
            case "forbidden_hex:sage_alloy" -> 1;
            case "forbidden_hex:sage_brocade" -> 2;
            case "forbidden_hex:sage_hide" -> 3;
            default -> -1;
        };
    }
}
