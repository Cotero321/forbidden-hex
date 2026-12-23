package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.equipment.EquipmentTraitText;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.soul.SoulContent;
import com.example.akaishi.forbidden.soul.SoulCrystalData;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.sounds.SoundEvents;
import java.util.List;

public class ForgedArmorItem extends ArmorItem {
    public static final String DATA_VERSION = "ArmorDataVersion";
    public static final String STYLE = "ArmorStyle";
    public static final String PART = "ArmorPart";
    public static final String TEMPLATE = "TemplateId";
    public static final String METAL = "MetalMaterial";
    public static final String BACK_PLATE_METAL = "BackPlateMaterial";
    public static final String SECONDARY_METAL = "SecondaryMetalMaterial";
    public static final String LEATHER = "LeatherMaterial";
    public static final String THREAD = "ThreadMaterial";
    public static final String SILK = "SilkMaterial";
    public static final String METAL_ACTIVATED = "MetalMaterialActivated";
    public static final String BACK_PLATE_ACTIVATED = "BackPlateMaterialActivated";
    private static final String SECONDARY_METAL_ACTIVATED = "SecondaryMetalMaterialActivated";
    public static final String LEATHER_ACTIVATED = "LeatherMaterialActivated";
    public static final String THREAD_ACTIVATED = "ThreadMaterialActivated";
    public static final String SILK_ACTIVATED = "SilkMaterialActivated";
    public static final String SOUL = "SoulSlot";
    public static final String COMPONENTS = "ArmorComponents";
    public static final String COMPONENT_TYPE = "Type";
    public static final String COMPONENT_ID = "ComponentId";
    public static final String COMPONENT_PART = "Part";
    public static final String COMPONENT_MATERIAL = "Material";
    public static final String COMPONENT_ACTIVATED = "Activated";
    static final String BACK_PLATE_COMPONENT = "back_plate";
    static final String SECONDARY_METAL_COMPONENT = "secondary_metal";
    static final int SPLIT_METAL_VERSION = 3;
    private static final int BACK_PLATE_VERSION = 4;
    static final int ASSEMBLY_VERSION = 5;
    static final int WEIGHTED_VERSION = 6;

    private final ArmorStyle style;
    private final ArmorPart part;
    private static final java.util.EnumMap<ArmorStyle, ArmorMaterial> MATERIALS = buildMaterials();

    public static net.minecraft.sounds.SoundEvent equipSoundFor(ArmorStyle style) {
        if (style == null) return SoundEvents.ARMOR_EQUIP_LEATHER;
        return switch (style) {
            case HEAVY -> SoundEvents.ARMOR_EQUIP_IRON;
            case LIGHT -> SoundEvents.ARMOR_EQUIP_CHAIN;
            case ROBE -> SoundEvents.ARMOR_EQUIP_LEATHER;
        };
    }

    private static java.util.EnumMap<ArmorStyle, ArmorMaterial> buildMaterials() {
        java.util.EnumMap<ArmorStyle, ArmorMaterial> map = new java.util.EnumMap<>(ArmorStyle.class);
        for (ArmorStyle s : ArmorStyle.values()) {
            map.put(s, new ArmorMaterial() {
                @Override public int getDurabilityForType(Type type) { return switch (type) {
                    case HELMET -> 165; case CHESTPLATE -> 240; case LEGGINGS -> 225; case BOOTS -> 195;
                }; }
                @Override public int getDefenseForType(Type type) { return 0; }
                @Override public int getEnchantmentValue() { return 15; }
                @Override public net.minecraft.sounds.SoundEvent getEquipSound() { return equipSoundFor(s); }
                @Override public Ingredient getRepairIngredient() { return Ingredient.of(Items.LEATHER); }
                @Override public String getName() { return "forbidden_hex:forged"; }
                @Override public float getToughness() { return 0; }
                @Override public float getKnockbackResistance() { return 0; }
            });
        }
        return map;
    }

    public ForgedArmorItem(ArmorStyle style, ArmorPart part) {
        super(MATERIALS.get(style), slotType(part), new Properties().stacksTo(1));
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

    @Override
    public int getMaxDamage(ItemStack stack) {
        if (usesWeightedComponents(stack)) return WeightedArmorPiece.read(this, stack).maxDamage(getMaxDamage());
        return com.example.akaishi.forbidden.equipment.EquipmentBalance.maxDurability(
                getMaxDamage() * (1 + ArmorMaterialStats.compute(style, part, stack).durabilityMultiplier()));
    }

    @Override
    public boolean isValidRepairItem(ItemStack stack, ItemStack repair) {
        if (!usesAssemblyComponents(stack)) return super.isValidRepairItem(stack, repair);
        ArmorForgeAssembly recipe = ArmorForgeAssembly.forEquipment(style, part);
        ListTag components = stack.getTag().getList(COMPONENTS, CompoundTag.TAG_COMPOUND);
        if (recipe == null || components.isEmpty()) return false;
        CompoundTag main = components.getCompound(0);
        ArmorForgePart mainPart = recipe.requirements().get(0).part();
        if (!mainPart.id().equals(main.getString(COMPONENT_ID))) return false;
        ItemStack base = mainPart.rawMaterial(main.getString(COMPONENT_MATERIAL));
        return !base.isEmpty() && repair.is(base.getItem());
    }

    static boolean usesWeightedComponents(ItemStack stack) {
        return stack.hasTag() && stack.getTag().getInt(DATA_VERSION) == WEIGHTED_VERSION;
    }

    public static boolean usesAssemblyComponents(ItemStack stack) {
        return stack.hasTag() && stack.getTag().getInt(DATA_VERSION) >= ASSEMBLY_VERSION;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack armor, ItemStack cursor, Slot slot, ClickAction click,
                                            Player player, SlotAccess carried) {
        if (click != ClickAction.SECONDARY || armor.getCount() != 1 || slot.container != player.getInventory() || !slot.isActive()
                || !slot.allowModification(player) || player.isSpectator() || !player.isAlive()) return false;
        if (cursor.isEmpty()) {
            ItemStack crystal = socketedSoul(armor);
            if (crystal.isEmpty()) return false;
            if (carried.set(crystal)) {
                armor.getOrCreateTag().putString(SOUL, "empty");
                slot.setChanged();
            }
            return true;
        }
        if (!cursor.is(SoulContent.SOUL_CRYSTAL.get())) return false;
        if (isEmptySoulSlot(armor.getTag()) && isFormedSoul(cursor)) {
            armor.getOrCreateTag().put(SOUL, cursor.copyWithCount(1).save(new CompoundTag()));
            cursor.shrink(1);
            slot.setChanged();
        }
        return true;
    }

    private static boolean isEmptySoulSlot(CompoundTag tag) {
        return tag == null || !tag.contains(SOUL) || "empty".equals(tag.getString(SOUL));
    }

    private static boolean isFormedSoul(ItemStack crystal) {
        return crystal.is(SoulContent.SOUL_CRYSTAL.get()) && crystal.hasTag()
                && SoulCrystalData.read(crystal.getTag()).hasAffinity();
    }

    private static ItemStack socketedSoul(ItemStack armor) {
        CompoundTag tag = armor.getTag();
        if (tag == null || !tag.contains(SOUL, Tag.TAG_COMPOUND)) return ItemStack.EMPTY;
        ItemStack crystal = ItemStack.of(tag.getCompound(SOUL));
        return crystal.getCount() == 1 && isFormedSoul(crystal) ? crystal : ItemStack.EMPTY;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        ItemStack crystal = socketedSoul(stack);
        if (!crystal.isEmpty()) {
            var data = SoulCrystalData.read(crystal.getTag());
            tooltip.add(Component.translatable("tooltip.forbidden_hex.forged_armor.soul",
                            Component.translatable(data.affinity().translationKey()), data.resonanceTier())
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
            tooltip.add(Component.translatable("tooltip.forbidden_hex.forged_armor.soul_remove").withStyle(ChatFormatting.GRAY));
        } else if (isEmptySoulSlot(stack.getTag())) {
            tooltip.add(Component.translatable("tooltip.forbidden_hex.forged_armor.soul_empty").withStyle(ChatFormatting.GRAY));
        }
        if (usesWeightedComponents(stack)) {
            WeightedArmorPiece.read(this, stack).sources().forEach((name, source) -> {
                tooltip.add(Component.translatable("tooltip.forbidden_hex.equipment.source", EquipmentTraitText.name(name),
                        java.math.BigDecimal.valueOf(source).stripTrailingZeros().toPlainString()));
                if (flag.isAdvanced()) EquipmentTraitText.armorDetails(name, tooltip);
            });
        }
        if (!usesAssemblyComponents(stack)) return;
        ArmorForgeAssembly recipe = ArmorForgeAssembly.forEquipment(style, part);
        if (recipe == null) return;
        var components = stack.getTag().getList(COMPONENTS, CompoundTag.TAG_COMPOUND);
        int index = 0;
        for (var requirement : recipe.requirements()) {
            if (index >= components.size()) return;
            CompoundTag stored = components.getCompound(index);
            index += requirement.count();
            ItemStack material = requirement.part().rawMaterial(stored.getString(COMPONENT_MATERIAL));
            if (material.isEmpty()) continue;
            Component name = material.getHoverName();
            if (stored.getBoolean(COMPONENT_ACTIVATED)) {
                name = Component.translatable("tooltip.forbidden_hex.forged_heavy.activated", name);
            }
            Component label = Component.translatable(requirement.part().item().getDescriptionId());
            if (recipe == ArmorForgeAssembly.CHEST && requirement.slot() == ArmorForgeSlotLayout.ASSEMBLY_MAIN) {
                label = Component.translatable("gui.forbidden_hex.armor_forge.assembly.front_plate");
            } else if (recipe == ArmorForgeAssembly.CHEST && requirement.slot() == ArmorForgeSlotLayout.ASSEMBLY_MAIN_TWO) {
                label = Component.translatable("gui.forbidden_hex.armor_forge.assembly.back_plate");
            }
            tooltip.add(Component.translatable("tooltip.forbidden_hex.forged_part.formatted", label, name));
        }
    }

    public static void writeData(ItemStack stack, ArmorStyle style, ArmorPart part, ItemStack template,
                                 ItemStack metal, ItemStack leather, ItemStack thread, ItemStack silk) {
        writeData(stack, style, part, template, metal, leather, thread, silk, ItemStack.EMPTY);
    }

    public static void writeData(ItemStack stack, ArmorStyle style, ArmorPart part, ItemStack template,
                                 ItemStack metal, ItemStack leather, ItemStack thread, ItemStack silk,
                                 ItemStack secondaryMetal) {
        int secondaryCount = secondaryMetal.isEmpty() ? 0 : style.secondaryMetals();
        writeMaterials(stack, style, part, metal, ItemStack.EMPTY, leather, thread, silk, secondaryMetal,
                style.metals() - secondaryCount, secondaryCount);
        stack.getOrCreateTag().putString(TEMPLATE,
                new ResourceLocation("forbidden_hex", "armor_template_" + style.id() + "_" + part.id()).toString());
    }

    static void writeAssemblyData(ItemStack stack, ArmorForgeAssembly recipe, ItemStack[] materials) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(DATA_VERSION, WEIGHTED_VERSION);
        tag.putString(STYLE, recipe.style().id());
        tag.putString(PART, recipe.equipment().id());
        if (!tag.contains(SOUL)) tag.putString(SOUL, "empty");
        ListTag components = new ListTag();
        for (int i = 0; i < recipe.requirements().size(); i++) {
            var required = recipe.requirements().get(i);
            ItemStack material = materials[i];
            int start = components.size();
            addComponents(components, required.role(), recipe.equipment(), material, required.count());
            for (int index = start; index < components.size(); index++) {
                components.getCompound(index).putString(COMPONENT_ID, required.part().id());
            }
            String key = switch (required.role()) {
                case "metal" -> METAL;
                case BACK_PLATE_COMPONENT -> BACK_PLATE_METAL;
                case SECONDARY_METAL_COMPONENT -> SECONDARY_METAL;
                case "leather" -> LEATHER;
                case "thread" -> THREAD;
                case "silk" -> SILK;
                default -> null;
            };
            if (key != null) {
                tag.putString(key, materialId(material));
                tag.putBoolean(key + "Activated", FamiliarMaterialItems.isActivated(material));
            }
        }
        tag.put(COMPONENTS, components);
    }

    private static void writeMaterials(ItemStack stack, ArmorStyle style, ArmorPart part, ItemStack metal,
                                       ItemStack backPlate, ItemStack leather, ItemStack thread, ItemStack silk, ItemStack secondaryMetal,
                                       int primaryCount, int secondaryCount) {
        CompoundTag tag = stack.getOrCreateTag();
        int version = secondaryCount > 0 ? SPLIT_METAL_VERSION : 2;
        tag.putInt(DATA_VERSION, backPlate.isEmpty() ? version : BACK_PLATE_VERSION);
        tag.putString(STYLE, style.id());
        tag.putString(PART, part.id());
        tag.putString(METAL, materialId(metal));
        if (backPlate.isEmpty()) {
            tag.remove(BACK_PLATE_METAL);
            tag.remove(BACK_PLATE_ACTIVATED);
        } else {
            tag.putString(BACK_PLATE_METAL, materialId(backPlate));
            tag.putBoolean(BACK_PLATE_ACTIVATED, FamiliarMaterialItems.isActivated(backPlate));
        }
        if (secondaryCount > 0) {
            tag.putString(SECONDARY_METAL, materialId(secondaryMetal));
            tag.putBoolean(SECONDARY_METAL_ACTIVATED,
                    com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems.isActivated(secondaryMetal));
        } else {
            tag.remove(SECONDARY_METAL);
            tag.remove(SECONDARY_METAL_ACTIVATED);
        }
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
        addComponents(components, "metal", part, metal, primaryCount);
        if (!backPlate.isEmpty()) addComponents(components, BACK_PLATE_COMPONENT, part, backPlate, 1);
        addComponents(components, SECONDARY_METAL_COMPONENT, part, secondaryMetal, secondaryCount);
        addComponents(components, "leather", part, leather, style.leathers());
        addComponents(components, "thread", part, thread, style.threads());
        addComponents(components, "silk", part, silk, style.silks());
        tag.put(COMPONENTS, components);
        if (!tag.contains(SOUL)) tag.putString(SOUL, "empty");
    }

    public static boolean hasBackPlate(CompoundTag tag) {
        return tag.getInt(DATA_VERSION) >= BACK_PLATE_VERSION
                && ArmorStyle.HEAVY.id().equals(tag.getString(STYLE))
                && ArmorPart.CHEST.id().equals(tag.getString(PART))
                && !tag.getString(BACK_PLATE_METAL).isEmpty();
    }

    public static boolean isSecondaryMetalActivated(CompoundTag tag) {
        String material = tag.getString(SECONDARY_METAL);
        if (material.isEmpty()) return tag.getBoolean(METAL_ACTIVATED);
        if (tag.contains(SECONDARY_METAL_ACTIVATED, CompoundTag.TAG_BYTE)) {
            return tag.getBoolean(SECONDARY_METAL_ACTIVATED);
        }
        // The initial split-metal format kept the secondary activation state only on the component.
        ListTag components = tag.getList(COMPONENTS, CompoundTag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(components.size(), 5); i++) {
            CompoundTag component = components.getCompound(i);
            if (SECONDARY_METAL_COMPONENT.equals(component.getString(COMPONENT_TYPE))
                    && material.equals(component.getString(COMPONENT_MATERIAL))
                    && tag.getString(PART).equals(component.getString(COMPONENT_PART))) {
                return component.getBoolean(COMPONENT_ACTIVATED);
            }
        }
        return false;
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
