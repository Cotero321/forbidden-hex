package com.example.akaishi.forbidden;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/** 物品分类与公共材料接口；分类标签不代替魔法类型、来源和 NBT 校验。 */
public final class ForbiddenItemTags {
    public static final TagKey<Item> HERBS = internal("herbs");
    public static final TagKey<Item> ORE_FRAGMENTS = internal("ore_fragments");
    public static final TagKey<Item> CINNABAR_FRAGMENTS = internal("ore_fragments/cinnabar");
    public static final TagKey<Item> SULFUR_FRAGMENTS = internal("ore_fragments/sulfur");
    public static final TagKey<Item> WAND_PARTS = internal("wand_parts");
    public static final TagKey<Item> WAND_TIPS = internal("wand_parts/tips");
    public static final TagKey<Item> WAND_HANDLES = internal("wand_parts/handles");
    public static final TagKey<Item> WAND_CORES = internal("wand_parts/cores");
    public static final TagKey<Item> WANDS = internal("wands");
    public static final TagKey<Item> INKS = internal("inks");
    public static final TagKey<Item> BOTTLED = internal("bottled");
    public static final TagKey<Item> MAGIC_CORES = internal("magic_cores");

    public static final TagKey<Item> MATERIALS = internal("materials");
    public static final TagKey<Item> FUMES = internal("fumes");
    public static final TagKey<Item> SOUL_CRYSTALS = internal("soul_crystals");
    public static final TagKey<Item> ARMOR_PARTS = internal("armor_parts");
    public static final TagKey<Item> MATERIAL_METALS = internal("materials/metals");
    public static final TagKey<Item> MATERIAL_LEATHERS = internal("materials/leathers");
    public static final TagKey<Item> MATERIAL_THREADS = internal("materials/threads");
    public static final TagKey<Item> MATERIAL_SILKS = internal("materials/silks");
    public static final TagKey<Item> MATERIAL_MINERALS = internal("materials/minerals");
    public static final TagKey<Item> MATERIAL_POWDERS = internal("materials/powders");
    public static final TagKey<Item> MATERIAL_CRYSTALS = internal("materials/crystals");
    public static final TagKey<Item> MATERIAL_SALTS = internal("materials/salts");
    public static final TagKey<Item> MATERIAL_LIQUIDS = internal("materials/liquids");
    public static final TagKey<Item> MATERIAL_BIOMASS = internal("materials/biomass");
    public static final TagKey<Item> MATERIAL_BIOLOGICAL = internal("materials/biological");
    public static final TagKey<Item> MATERIAL_PLANT = internal("materials/plant");
    public static final TagKey<Item> MATERIAL_SOUL = internal("materials/soul");
    public static final TagKey<Item> MATERIAL_CORES = internal("materials/cores");
    public static final TagKey<Item> MATERIAL_CATALYSTS = internal("materials/catalysts");
    public static final TagKey<Item> MATERIAL_ALCHEMICAL = internal("materials/alchemical");
    public static final TagKey<Item> MATERIAL_ACTIVATED = internal("materials/activated");
    public static final TagKey<Item> MATERIAL_ACTIVATABLE = internal("materials/activatable");

    public static final TagKey<Item> TIER_BASIC = internal("material_tiers/basic");
    public static final TagKey<Item> TIER_INTERMEDIATE = internal("material_tiers/intermediate");
    public static final TagKey<Item> TIER_ADVANCED = internal("material_tiers/advanced");
    public static final TagKey<Item> TIER_ULTIMATE = internal("material_tiers/ultimate");
    public static final TagKey<Item> TIER_APEX = internal("material_tiers/apex");

    public static final TagKey<Item> METALS_BASIC = internal("materials/metals/basic");
    public static final TagKey<Item> METALS_INTERMEDIATE = internal("materials/metals/intermediate");
    public static final TagKey<Item> METALS_ADVANCED = internal("materials/metals/advanced");
    public static final TagKey<Item> METALS_ULTIMATE = internal("materials/metals/ultimate");
    public static final TagKey<Item> METALS_APEX = internal("materials/metals/apex");
    public static final TagKey<Item> LEATHERS_BASIC = internal("materials/leathers/basic");
    public static final TagKey<Item> LEATHERS_INTERMEDIATE = internal("materials/leathers/intermediate");
    public static final TagKey<Item> LEATHERS_ADVANCED = internal("materials/leathers/advanced");
    public static final TagKey<Item> LEATHERS_ULTIMATE = internal("materials/leathers/ultimate");
    public static final TagKey<Item> LEATHERS_APEX = internal("materials/leathers/apex");
    public static final TagKey<Item> THREADS_BASIC = internal("materials/threads/basic");
    public static final TagKey<Item> THREADS_INTERMEDIATE = internal("materials/threads/intermediate");
    public static final TagKey<Item> THREADS_ADVANCED = internal("materials/threads/advanced");
    public static final TagKey<Item> THREADS_ULTIMATE = internal("materials/threads/ultimate");
    public static final TagKey<Item> THREADS_APEX = internal("materials/threads/apex");
    public static final TagKey<Item> SILKS_BASIC = internal("materials/silks/basic");
    public static final TagKey<Item> SILKS_INTERMEDIATE = internal("materials/silks/intermediate");
    public static final TagKey<Item> SILKS_ADVANCED = internal("materials/silks/advanced");
    public static final TagKey<Item> SILKS_ULTIMATE = internal("materials/silks/ultimate");
    public static final TagKey<Item> SILKS_APEX = internal("materials/silks/apex");

    public static final TagKey<Item> SILVER_ORES = common("ores/silver");
    public static final TagKey<Item> RAW_SILVER = common("raw_materials/silver");
    public static final TagKey<Item> SILVER_INGOTS = common("ingots/silver");
    public static final TagKey<Item> SILVER_NUGGETS = common("nuggets/silver");
    public static final TagKey<Item> SILVER_BLOCKS = common("storage_blocks/silver");
    public static final TagKey<Item> RAW_SILVER_BLOCKS = common("storage_blocks/raw_silver");

    public static final TagKey<Item> FORM_INGOTS = internal("forms/ingots");
    public static final TagKey<Item> FORM_NUGGETS = internal("forms/nuggets");
    public static final TagKey<Item> FORM_POWDERS = internal("forms/powders");
    public static final TagKey<Item> FORM_FRAGMENTS = internal("forms/fragments");
    public static final TagKey<Item> FORM_RAW_MATERIALS = internal("forms/raw_materials");
    public static final TagKey<Item> FORM_CRYSTALS = internal("forms/crystals");
    public static final TagKey<Item> FORM_LIQUIDS = internal("forms/liquids");

    private ForbiddenItemTags() { }

    private static TagKey<Item> internal(String path) {
        return TagKey.create(Registries.ITEM, new ResourceLocation(AkaishiForbiddenMod.MOD_ID, path));
    }

    private static TagKey<Item> common(String path) {
        return TagKey.create(Registries.ITEM, new ResourceLocation("forge", path));
    }
}
