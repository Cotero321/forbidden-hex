package com.example.akaishi.forbidden.armor;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

import static com.example.akaishi.forbidden.armor.ArmorForgePart.*;
import static com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout.*;

public enum ArmorForgeAssembly implements ForgeAssembly {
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

    public record Requirement(int slot, ArmorForgePart part, int count, String role) implements ForgeAssembly.Requirement { }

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

    @Nullable
    public Requirement requirementAt(int slot) {
        for (Requirement requirement : requirements) {
            if (requirement.slot() == slot) return requirement;
        }
        return null;
    }

    public ItemStack assemble(Container storage) {
        if (!acceptsContents(storage, -1)) return ItemStack.EMPTY;
        ItemStack[] materials = new ItemStack[requirements.size()];
        for (int index = 0; index < requirements.size(); index++) {
            Requirement required = requirements.get(index);
            ItemStack stack = storage.getItem(required.slot());
            if (stack.getCount() < required.count()) return ItemStack.EMPTY;
            materials[index] = required.part().material(stack);
            if (materials[index].isEmpty() || com.example.akaishi.forbidden.equipment.EquipmentBalance.material(
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(materials[index].getItem()).toString(),
                    com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems.isActivated(materials[index])) == null) {
                return ItemStack.EMPTY;
            }
        }
        ItemStack result = preview();
        ForgedArmorItem.writeAssemblyData(result, this, materials);
        return result;
    }

    record SealedMaterial(String id, boolean activated) { }

    List<SealedMaterial> materials(ListTag components) {
        List<SealedMaterial> materials = new java.util.ArrayList<>(requirements.size());
        int index = 0;
        for (Requirement required : requirements) {
            if (index + required.count() > components.size()) return List.of();
            CompoundTag first = components.getCompound(index);
            String material = first.getString(ForgedArmorItem.COMPONENT_MATERIAL);
            boolean active = first.getBoolean(ForgedArmorItem.COMPONENT_ACTIVATED);
            if (required.part().rawMaterial(material).isEmpty()) return List.of();
            for (int i = 0; i < required.count(); i++) {
                CompoundTag component = components.getCompound(index++);
                if (!required.role().equals(component.getString(ForgedArmorItem.COMPONENT_TYPE))
                        || !equipment.id().equals(component.getString(ForgedArmorItem.COMPONENT_PART))
                        || !required.part().id().equals(component.getString(ForgedArmorItem.COMPONENT_ID))
                        || !material.equals(component.getString(ForgedArmorItem.COMPONENT_MATERIAL))
                        || active != component.getBoolean(ForgedArmorItem.COMPONENT_ACTIVATED)) {
                    return List.of();
                }
            }
            materials.add(new SealedMaterial(material, active));
        }
        return index == components.size() ? materials : List.of();
    }

    ArmorMaterialStats.Budget contribution(ListTag components) {
        ArmorMaterialStats.Budget total = ArmorMaterialStats.Budget.ZERO;
        List<SealedMaterial> materials = materials(components);
        for (int i = 0; i < materials.size(); i++) {
            SealedMaterial material = materials.get(i);
            total = total.plus(ArmorMaterialStats.forId(material.id(), material.activated()).scale(requirements.get(i).count()));
        }
        return total;
    }
}
