package com.example.akaishi.forbidden.armor;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.ItemStack;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.sounds.SoundEvents;

public final class ForgedArmorItem extends ArmorItem {
    public static final String DATA_VERSION = "ArmorDataVersion";
    public static final String STYLE = "ArmorStyle";
    public static final String PART = "ArmorPart";
    public static final String TEMPLATE = "TemplateId";
    public static final String METAL = "MetalMaterial";
    public static final String LEATHER = "LeatherMaterial";
    public static final String THREAD = "ThreadMaterial";
    public static final String SILK = "SilkMaterial";
    public static final String METAL_ACTIVATED = "MetalMaterialActivated";
    public static final String LEATHER_ACTIVATED = "LeatherMaterialActivated";
    public static final String THREAD_ACTIVATED = "ThreadMaterialActivated";
    public static final String SILK_ACTIVATED = "SilkMaterialActivated";
    public static final String SOUL = "SoulSlot";
    public static final String COMPONENTS = "ArmorComponents";
    public static final String COMPONENT_TYPE = "Type";
    public static final String COMPONENT_PART = "Part";
    public static final String COMPONENT_MATERIAL = "Material";
    public static final String COMPONENT_ACTIVATED = "Activated";

    private final ArmorStyle style;
    private final ArmorPart part;
    private static final ArmorMaterial FORGED_MATERIAL = new ArmorMaterial() {
        @Override public int getDurabilityForType(Type type) { return switch (type) {
            case HELMET -> 165; case CHESTPLATE -> 240; case LEGGINGS -> 225; case BOOTS -> 195;
        }; }
        @Override public int getDefenseForType(Type type) { return 0; }
        @Override public int getEnchantmentValue() { return 15; }
        @Override public net.minecraft.sounds.SoundEvent getEquipSound() { return SoundEvents.ARMOR_EQUIP_LEATHER; }
        @Override public Ingredient getRepairIngredient() { return Ingredient.of(Items.LEATHER); }
        @Override public String getName() { return "forbidden_hex:forged"; }
        @Override public float getToughness() { return 0; }
        @Override public float getKnockbackResistance() { return 0; }
    };

    public ForgedArmorItem(ArmorStyle style, ArmorPart part) {
        super(FORGED_MATERIAL, slotType(part), new Properties().stacksTo(1));
        this.style = style;
        this.part = part;
    }

    private static Type slotType(ArmorPart part) {
        return switch (part) {
            case HELMET -> Type.HELMET;
            case CHEST -> Type.CHESTPLATE;
            case LEGS, ROBE_BOTTOM -> Type.LEGGINGS;
            case BOOTS -> Type.BOOTS;
        };
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        return ImmutableMultimap.of();
    }

    public ArmorStyle style() { return style; }
    public ArmorPart part() { return part; }

    public static void writeData(ItemStack stack, ArmorStyle style, ArmorPart part, ItemStack template,
                                 ItemStack metal, ItemStack leather, ItemStack thread, ItemStack silk) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(DATA_VERSION, 2);
        tag.putString(STYLE, style.id());
        tag.putString(PART, part.id());
        tag.putString(TEMPLATE, new ResourceLocation("forbidden_hex", "armor_template_" + style.id() + "_" + part.id()).toString());
        tag.putString(METAL, materialId(metal));
        tag.putString(LEATHER, materialId(leather));
        tag.putString(THREAD, materialId(thread));
        // Heavy armor has no silk slot; never seal an unrelated stack that may
        // have been left in the machine's optional silk input.
        tag.putString(SILK, style.silks() > 0 ? materialId(silk) : "");
        tag.putBoolean(METAL_ACTIVATED, com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems.isActivated(metal));
        tag.putBoolean(LEATHER_ACTIVATED, com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems.isActivated(leather));
        tag.putBoolean(THREAD_ACTIVATED, com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems.isActivated(thread));
        tag.putBoolean(SILK_ACTIVATED, style.silks() > 0
                && com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems.isActivated(silk));
        ListTag components = new ListTag();
        addComponents(components, "metal", part, metal, style.metals());
        addComponents(components, "leather", part, leather, style.leathers());
        addComponents(components, "thread", part, thread, style.threads());
        addComponents(components, "silk", part, silk, style.silks());
        tag.put(COMPONENTS, components);
        tag.putString(SOUL, "empty");
    }

    private static void addComponents(ListTag target, String type, ArmorPart part, ItemStack stack, int count) {
        String material = materialId(stack);
        if (count <= 0 || material.isEmpty()) return;
        boolean activated = com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems.isActivated(stack);
        for (int i = 0; i < count; i++) {
            CompoundTag component = new CompoundTag();
            component.putString(COMPONENT_TYPE, type);
            component.putString(COMPONENT_PART, part.id());
            component.putString(COMPONENT_MATERIAL, material);
            component.putBoolean(COMPONENT_ACTIVATED, activated);
            target.add(component);
        }
    }

    private static String materialId(ItemStack stack) {
        ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id == null ? "" : id.toString();
    }
}
