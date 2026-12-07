package com.example.akaishi.forbidden.armor;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

import static com.example.akaishi.forbidden.armor.ArmorForgePart.*;
import static com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout.*;

public enum ArmorForgeAssembly {
    HELMET(ArmorStyle.HEAVY, ArmorPart.HELMET,
            main(HELM_SHELL, 1, "metal"), trim(FACE_GUARD, 1, "secondary_metal"),
            lining(LINING, 1, "leather"), thread(HEAVY_THREAD, 1)),
    CHEST(ArmorStyle.HEAVY, ArmorPart.CHEST,
            main(CHEST_MAIN, 1, "metal"), new Requirement(ASSEMBLY_MAIN_TWO, CHEST_MAIN, 1, "back_plate"),
            trim(CHEST_SECONDARY, 1, "secondary_metal"), lining(LINING, 1, "leather"), thread(HEAVY_THREAD, 1)),
    HEAVY_LEGS(ArmorStyle.HEAVY, ArmorPart.LEGS,
            main(HEAVY_LEG_PLATE, 2, "metal"), trim(HEAVY_KNEE_GUARD, 2, "secondary_metal"),
            lining(LINING, 2, "leather"), thread(HEAVY_THREAD, 1)),
    HEAVY_BOOTS(ArmorStyle.HEAVY, ArmorPart.BOOTS,
            main(HEAVY_BOOT_SHELL, 2, "metal"), lining(REINFORCED_SOLE, 2, "leather"), thread(HEAVY_THREAD, 1)),
    LIGHT_HELMET(ArmorStyle.LIGHT, ArmorPart.HELMET,
            main(LIGHT_CAP, 1, "leather"), trim(METAL_FASTENER, 1, "metal"), thread(STITCH_BUNDLE, 1)),
    LIGHT_CHEST(ArmorStyle.LIGHT, ArmorPart.CHEST,
            main(LIGHT_CHEST_PLATE, 2, "metal"), trim(LIGHT_CHEST_WEAVE, 1, "silk"),
            lining(LINING, 1, "leather"), thread(STITCH_BUNDLE, 1)),
    LIGHT_LEGS(ArmorStyle.LIGHT, ArmorPart.LEGS,
            main(LIGHT_LEG_PANEL, 2, "silk"), trim(LIGHT_KNEE_GUARD, 2, "metal"),
            new Requirement(ASSEMBLY_MAIN_TWO, METAL_FASTENER, 1, "secondary_metal"), thread(STITCH_BUNDLE, 2)),
    LIGHT_BOOTS(ArmorStyle.LIGHT, ArmorPart.BOOTS,
            main(LIGHT_BOOT_UPPER, 2, "leather"), trim(METAL_FASTENER, 2, "metal"),
            lining(REINFORCED_SOLE, 2, "sole"), thread(STITCH_BUNDLE, 1)),
    ROBE_HELMET(ArmorStyle.ROBE, ArmorPart.HELMET,
            main(ROBE_HOOD_PANEL, 1, "silk"), lining(LINING, 1, "leather"), thread(STITCH_BUNDLE, 1)),
    ROBE_CHEST(ArmorStyle.ROBE, ArmorPart.CHEST,
            main(ROBE_BODY_PANEL, 2, "silk"), trim(METAL_FASTENER, 1, "metal"),
            lining(LINING, 1, "leather"), thread(STITCH_BUNDLE, 1)),
    ROBE_BOTTOM(ArmorStyle.ROBE, ArmorPart.ROBE_BOTTOM,
            main(ROBE_HEM_PANEL, 2, "silk"), trim(METAL_FASTENER, 1, "metal"),
            lining(LINING, 2, "leather"), thread(STITCH_BUNDLE, 2)),
    ROBE_BOOTS(ArmorStyle.ROBE, ArmorPart.BOOTS,
            main(ROBE_BOOT_UPPER, 2, "silk"), trim(METAL_FASTENER, 2, "metal"),
            lining(REINFORCED_SOLE, 2, "leather"), thread(STITCH_BUNDLE, 1));

    public record Requirement(int slot, ArmorForgePart part, int count, String role) { }

    private final ArmorStyle style;
    private final ArmorPart equipment;
    private final List<Requirement> requirements;

    ArmorForgeAssembly(ArmorStyle style, ArmorPart equipment, Requirement... requirements) {
        this.style = style;
        this.equipment = equipment;
        this.requirements = List.of(requirements);
    }

    private static Requirement main(ArmorForgePart part, int count, String role) {
        return new Requirement(ASSEMBLY_MAIN, part, count, role);
    }

    private static Requirement trim(ArmorForgePart part, int count, String role) {
        return new Requirement(ASSEMBLY_SECONDARY, part, count, role);
    }

    private static Requirement lining(ArmorForgePart part, int count, String role) {
        return new Requirement(ASSEMBLY_LINING, part, count, role);
    }

    private static Requirement thread(ArmorForgePart part, int count) {
        return new Requirement(ASSEMBLY_THREAD, part, count, "thread");
    }

    public ArmorStyle style() { return style; }
    public ArmorPart equipment() { return equipment; }
    public List<Requirement> requirements() { return requirements; }
    public long sourceCost() { return ArmorForgeRules.sourceCost(style, equipment); }

    public ItemStack preview() { return new ItemStack(ArmorForgeContent.armor(style, equipment).get()); }

    @Nullable
    static ArmorForgeAssembly forEquipment(ArmorStyle style, ArmorPart part) {
        for (ArmorForgeAssembly recipe : values()) {
            if (recipe.style == style && recipe.equipment == part) return recipe;
        }
        return null;
    }

    static int forOutput(@Nullable ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof ForgedArmorItem armor)) return -1;
        ArmorForgeAssembly recipe = forEquipment(armor.style(), armor.part());
        return recipe == null ? -1 : recipe.ordinal();
    }

    @Nullable
    public Requirement requirementAt(int slot) {
        for (Requirement requirement : requirements) {
            if (requirement.slot() == slot) return requirement;
        }
        return null;
    }

    static boolean accepts(Container storage, int slot, ItemStack stack) {
        return slotLimit(storage, slot, stack) > 0;
    }

    static int slotLimit(Container storage, int slot, ItemStack stack) {
        int limit = 0;
        for (ArmorForgeAssembly recipe : values()) {
            Requirement required = recipe.requirementAt(slot);
            if (required != null && required.part().matches(stack) && recipe.compatible(storage, slot)
                    && !required.part().material(stack).isEmpty()) limit = Math.max(limit, required.count());
        }
        return limit;
    }

    // Prefer a unique match over guessing from a fitting shared part or fastener.
    @Nullable
    public static ArmorForgeAssembly identify(Container storage) {
        ArmorForgeAssembly match = null;
        boolean anyPart = false;
        for (int slot = ASSEMBLY_MAIN; slot <= ASSEMBLY_THREAD; slot++) anyPart |= !storage.getItem(slot).isEmpty();
        if (!anyPart) return null;
        for (ArmorForgeAssembly recipe : values()) {
            if (!recipe.compatible(storage, -1)) continue;
            if (match != null) return null;
            match = recipe;
        }
        return match;
    }

    private boolean compatible(Container storage, int replacingSlot) {
        for (int slot = ASSEMBLY_MAIN; slot <= ASSEMBLY_THREAD; slot++) {
            ItemStack stack = storage.getItem(slot);
            if (slot == replacingSlot || stack.isEmpty()) continue;
            Requirement required = requirementAt(slot);
            if (required == null || !required.part().matches(stack)) return false;
        }
        return true;
    }

    ItemStack assemble(Container storage) {
        if (!compatible(storage, -1)) return ItemStack.EMPTY;
        ItemStack[] materials = new ItemStack[requirements.size()];
        for (int index = 0; index < requirements.size(); index++) {
            Requirement required = requirements.get(index);
            ItemStack stack = storage.getItem(required.slot());
            if (stack.getCount() < required.count()) return ItemStack.EMPTY;
            materials[index] = required.part().material(stack);
            if (materials[index].isEmpty()) return ItemStack.EMPTY;
        }
        ItemStack result = preview();
        ForgedArmorItem.writeAssemblyData(result, this, materials);
        return result;
    }

    ArmorMaterialStats.Budget contribution(ListTag components) {
        ArmorMaterialStats.Budget total = ArmorMaterialStats.Budget.ZERO;
        int index = 0;
        for (Requirement required : requirements) {
            if (index + required.count() > components.size()) return ArmorMaterialStats.Budget.ZERO;
            CompoundTag first = components.getCompound(index);
            String material = first.getString(ForgedArmorItem.COMPONENT_MATERIAL);
            boolean active = first.getBoolean(ForgedArmorItem.COMPONENT_ACTIVATED);
            if (required.part().rawMaterial(material).isEmpty()) return ArmorMaterialStats.Budget.ZERO;
            for (int i = 0; i < required.count(); i++) {
                CompoundTag component = components.getCompound(index++);
                if (!required.role().equals(component.getString(ForgedArmorItem.COMPONENT_TYPE))
                        || !equipment.id().equals(component.getString(ForgedArmorItem.COMPONENT_PART))
                        || !required.part().id().equals(component.getString(ForgedArmorItem.COMPONENT_ID))
                        || !material.equals(component.getString(ForgedArmorItem.COMPONENT_MATERIAL))
                        || active != component.getBoolean(ForgedArmorItem.COMPONENT_ACTIVATED)) {
                    return ArmorMaterialStats.Budget.ZERO;
                }
            }
            total = total.plus(ArmorMaterialStats.forId(material, active).scale(required.count()));
        }
        return index == components.size() ? total : ArmorMaterialStats.Budget.ZERO;
    }
}
