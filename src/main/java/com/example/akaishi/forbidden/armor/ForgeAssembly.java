package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.weapon.WeaponForgeAssembly;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout.*;

/** Recipes for the existing five assembly wells; armor ordinals remain stable. */
public interface ForgeAssembly {
    interface Requirement {
        int slot();
        ForgeAssemblyPart part();
        int count();
        String role();
    }

    ItemStack preview();
    long sourceCost();
    List<? extends Requirement> requirements();
    @Nullable Requirement requirementAt(int slot);
    ItemStack assemble(Container storage);

    default boolean acceptsContents(Container storage, int replacingSlot) {
        for (int slot = ASSEMBLY_MAIN; slot <= ASSEMBLY_THREAD; slot++) {
            ItemStack stored = storage.getItem(slot);
            if (slot == replacingSlot || stored.isEmpty()) continue;
            Requirement required = requirementAt(slot);
            if (required == null || !required.part().matches(stored)) return false;
        }
        return true;
    }

    static List<ForgeAssembly> all() {
        List<ForgeAssembly> recipes = new ArrayList<>();
        recipes.addAll(List.of(ArmorForgeAssembly.values()));
        recipes.addAll(List.of(WeaponForgeAssembly.values()));
        return recipes;
    }

    @Nullable
    static ForgeAssembly identify(Container storage) {
        boolean hasPart = false;
        for (int slot = ASSEMBLY_MAIN; slot <= ASSEMBLY_THREAD; slot++) hasPart |= !storage.getItem(slot).isEmpty();
        if (!hasPart) return null;
        ForgeAssembly match = null;
        for (ForgeAssembly recipe : all()) {
            if (!recipe.acceptsContents(storage, -1)) continue;
            if (match != null) return null;
            match = recipe;
        }
        return match;
    }

    static int slotLimit(Container storage, int slot, ItemStack stack) {
        if (stack.isEmpty()) return 0;
        int limit = 0;
        for (ForgeAssembly recipe : all()) {
            Requirement required = recipe.requirementAt(slot);
            if (required != null && required.part().matches(stack) && recipe.acceptsContents(storage, slot)
                    && !required.part().material(stack).isEmpty()) limit = Math.max(limit, required.count());
        }
        return limit;
    }

    static int forOutput(@Nullable ItemStack output) {
        if (output == null || output.isEmpty()) return -1;
        List<ForgeAssembly> recipes = all();
        for (int index = 0; index < recipes.size(); index++) {
            if (output.is(recipes.get(index).preview().getItem())) return index;
        }
        return -1;
    }

    @Nullable
    static ForgeAssembly fromIndex(int index) {
        List<ForgeAssembly> recipes = all();
        return index >= 0 && index < recipes.size() ? recipes.get(index) : null;
    }
}
