package com.example.akaishi.forbidden.familiar.item;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.ForbiddenItemTags;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Formal item identities for the first fifteen familiar-workbench materials. */
public final class FamiliarMaterialItems {
    private static final String MATERIAL_TAG = "FamiliarMaterial";
    private static final String BIOMASS_COST_TAG = "BiomassCost";
    public static final String ACTIVATED_TAG = "FamiliarMaterialActive";
    public static final String ACTIVATION_TRAIT_TAG = "FamiliarActivationTrait";
    private static final Map<String, Definition> DEFINITIONS = new LinkedHashMap<>();
    private static final Map<String, String> LEGACY_ALIASES = Map.of(
            "starfall_iron", "starfallen_iron",
            "gilded_gold", "aurum",
            "white_salt", "alchemical_white_salt",
            "wind_silk", "windwhisper_thread",
            "abyssal_soft_leather", "abyssal_soft_hide",
            "soul_bone", "soul_bone_block",
            "anti_magic_crystal", "antimagic_crystal"
    );
    private static final java.util.Set<String> LEGACY_AUXILIARY_IDS = java.util.Set.of(
            "void_obsidian", "alchemical_white_salt", "soul_bone_block",
            "resilient_vine_core", "dream_crystal", "antimagic_crystal"
    );

    private FamiliarMaterialItems() {
    }

    public static void register() {
        definition("starfallen_iron", "Starfallen Iron", 3);
        definition("molten_steel", "Molten Steel", 3);
        definition("shadow_iron", "Shadow Iron", 3);
        definition("flawless_silver", "Flawless Silver", 3);
        // Auxiliary ingredients are not armor/familiar material families and must
        // not enter the activation infuser. Their recipes use them as-is.
        definition("void_obsidian", "Void Obsidian", 4, 0, false);
        definition("polar_silver", "Polar Silver", 4, 16, true);
        definition("moonshadow_silver", "Moonshadow Silver", 4, 16, true);
        definition("storm_copper", "Storm Copper", 4, 16, true);
        definition("corroded_copper", "Corroded Copper", 4, 16, true);
        definition("aurum", "Aurum", 5);
        definition("sinking_lead", "Sinking Lead", 5, 32, true);
        definition("fool_gold_block", "Fool's Gold Block", 5, 32, true);
        definition("blood_iron", "Blood Iron", 5, 32, true);
        definition("star_mithril", "Star Mithril", 5, 64, true);
        definition("conductive_alloy", "Conductive Alloy", 5, 64, true);
        definition("source_superconducting_gold", "Source Superconducting Gold", 5, 64, true);
        definition("sage_alloy", "Sage Alloy", 5, 0, false);
        definition("alchemical_white_salt", "Alchemical White Salt", 3, 0, false);
        definition("moonlight_brocade", "Moonlight Brocade", 4);
        definition("windwhisper_thread", "Windwhisper Thread", 3);
        definition("hardened_leather", "Hardened Leather", 3);
        definition("abyssal_soft_hide", "Abyssal Soft Hide", 4);
        definition("soul_bone_block", "Soul Bone Block", 4, 0, false);
        definition("carbonized_flesh", "Carbonized Flesh", 3);
        definition("active_protoplasm", "Active Protoplasm", 4);
        definition("resilient_vine_core", "Resilient Vine Core", 3, 0, false);
        definition("dream_crystal", "Dream Crystal", 5, 0, false);
        definition("antimagic_crystal", "Antimagic Crystal", 5, 0, false);

        // Leather families from the material dossier.
        definition("abyssal_slime", "Abyssal Slime", 3, 8, true);
        definition("ice_frost_hide", "Ice Frost Hide", 4, 16, true);
        definition("shriveled_eyeball", "Shriveled Eyeball", 4, 16, true);
        definition("shadow_beast_hide", "Shadow Beast Hide", 4, 16, true);
        definition("glow_hide", "Glow Hide", 5, 32, true);
        definition("bone_leather", "Bone Leather", 5, 32, true);
        definition("thunder_beast_hide", "Thunder Beast Hide", 5, 32, true);
        definition("pure_dragon_hide", "Pure Dragon Hide", 5, 32, true);
        definition("dream_skin", "Dream Skin", 5, 64, true);
        definition("strong_acid_soft_hide", "Strong Acid Soft Hide", 5, 64, true);
        definition("star_dragon_hide", "Star Dragon Hide", 5, 64, true);
        definition("chimera_stitched_hide", "Chimera Stitched Hide", 5, 64, true);

        // Thread families. Active vine silk is already an apex-like active
        // material in the dossier and therefore cannot be activated again.
        definition("shadow_spider_silk", "Shadow Spider Silk", 3, 8, true);
        definition("thorn_fiber", "Thorn Fiber", 3, 8, true);
        definition("active_vine_silk", "Active Vine Silk", 3, 0, false);
        definition("phantom_fluff", "Phantom Fluff", 4, 16, true);
        definition("holy_light_thread", "Holy Light Thread", 4, 16, true);
        definition("extreme_cold_fiber", "Extreme Cold Fiber", 4, 16, true);
        definition("thunder_thread", "Thunder Thread", 4, 16, true);
        definition("corrupted_thread", "Corrupted Thread", 5, 32, true);
        definition("abyssal_soft_thread", "Abyssal Soft Thread", 5, 32, true);
        definition("molten_fiber", "Molten Fiber", 5, 32, true);
        definition("source_energy_fiber", "Source Energy Fiber", 5, 32, true);

        // Silk families, including the formal antimagic name "Antimagic Sky
        // Silk" (破魔天绸). The old "天丝" wording is not a registry id.
        definition("scorching_sun_brocade", "Scorching Sun Brocade", 3, 8, true);
        definition("underworld_soul_silk", "Underworld Soul Silk", 3, 8, true);
        definition("antimagic_silk", "Antimagic Sky Silk", 3, 8, true);
        definition("flourishing_brocade", "Flourishing Brocade", 4, 16, true);
        definition("thunderlight_luo_silk", "Thunderlight Luo Silk", 4, 16, true);
        definition("soul_binding_band", "Soul Binding Band", 4, 16, true);
        definition("void_fine_silk", "Void Fine Silk", 4, 16, true);
        definition("dream_gauze", "Dream Gauze", 5, 32, true);
        definition("frost_spun_silk", "Frost Spun Silk", 5, 32, true);
        definition("source_silk", "Source Silk", 5, 32, true);
        definition("source_superconducting_fabric", "Source Superconducting Fabric", 5, 64, true);
        definition("source_weave", "Source Weave", 5, 64, true);
        definition("sage_hide", "Sage Hide", 5, 0, false);
        definition("sage_brocade", "Sage Brocade", 5, 0, false);
    }

    private static void definition(String id, String displayName, int biomassCost) {
        definition(id, displayName, biomassCost, defaultActivationCost(biomassCost), true);
    }

    private static int defaultActivationCost(int biomassCost) {
        return switch (biomassCost) {
            case 3 -> 8;
            case 4 -> 16;
            case 5 -> 32;
            default -> 0;
        };
    }

    private static void definition(String id, String displayName, int biomassCost, int activationBiomassCost,
                                   boolean activationAllowed) {
        var items = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.ITEM);
        RegistrySupplier<Item> item = items.register(new ResourceLocation(AkaishiMod.MOD_ID, id),
                () -> new Item(new Item.Properties().stacksTo(1)));
        DEFINITIONS.put(id, new Definition(id, displayName, biomassCost, activationBiomassCost,
                activationAllowed, item));
    }

    public static Map<String, Definition> definitions() {
        return Map.copyOf(DEFINITIONS);
    }

    public static Definition definition(String id) {
        String canonical = canonicalId(id);
        return canonical == null ? null : DEFINITIONS.get(canonical);
    }

    /** Returns the current stable id for a legacy material id, or null for blank/unknown ids. */
    public static String canonicalId(String id) {
        if (id == null || id.isBlank()) return null;
        String normalized = id.toLowerCase(Locale.ROOT);
        String alias = LEGACY_ALIASES.get(normalized);
        return alias == null ? normalized : alias;
    }

    public static boolean isLegacyAuxiliaryId(String id) {
        String canonical = canonicalId(id);
        return canonical != null && LEGACY_AUXILIARY_IDS.contains(canonical);
    }

    public static RegistrySupplier<Item> item(String id) {
        Definition definition = definition(id);
        return definition == null ? null : definition.item();
    }

    public static ItemStack stack(String id) {
        Definition definition = definition(id);
        if (definition == null) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(definition.item().get());
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(MATERIAL_TAG, definition.id());
        tag.putInt(BIOMASS_COST_TAG, definition.biomassCost());
        return stack;
    }

    public static boolean isMaterial(ItemStack stack) {
        return materialId(stack) != null && biomassCost(stack) >= 3 && biomassCost(stack) <= 5;
    }

    /** Familiar contracts only accept the four armor material families. */
    public static boolean isFamiliarMaterial(ItemStack stack) {
        return isMaterial(stack) && (stack.is(ForbiddenItemTags.MATERIAL_METALS)
                || stack.is(ForbiddenItemTags.MATERIAL_LEATHERS)
                || stack.is(ForbiddenItemTags.MATERIAL_THREADS)
                || stack.is(ForbiddenItemTags.MATERIAL_SILKS));
    }

    public static boolean isActivated(ItemStack stack) {
        return stack != null && stack.hasTag() && stack.getTag().getBoolean(ACTIVATED_TAG);
    }

    public static boolean isActivatable(ItemStack stack) {
        // Keep activation eligibility independent from familiar-slot eligibility.
        // The data tag is the authoritative list as more activatable material families land.
        return isMaterial(stack) && stack.is(ForbiddenItemTags.MATERIAL_ACTIVATABLE)
                && !isActivated(stack) && stack.getCount() == 1;
    }

    /** Activation biomass follows the material band: basic/intermediate/advanced = 8/16/32. */
    public static int activationBiomassCost(ItemStack stack) {
        if (!isActivatable(stack)) return 0;
        Definition definition = definition(materialId(stack));
        return definition == null ? 0 : definition.activationBiomassCost();
    }

    public static ItemStack activatedCopy(ItemStack input) {
        if (!isActivatable(input)) return ItemStack.EMPTY;
        ItemStack output = input.copyWithCount(1);
        output.getOrCreateTag().putBoolean(ACTIVATED_TAG, true);
        output.getOrCreateTag().putString(ACTIVATION_TRAIT_TAG, "activated:" + materialId(input));
        output.getOrCreateTag().putInt(BIOMASS_COST_TAG, biomassCost(input));
        return output;
    }

    /** Returns a stable material id, accepting both formal items and legacy NBT-marked stacks. */
    public static String materialId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        CompoundTag tag = stack.getTag();
        if (tag != null) {
            String legacy = tag.getString(MATERIAL_TAG);
            String canonical = canonicalId(legacy);
            if (canonical != null && DEFINITIONS.containsKey(canonical)) {
                return canonical;
            }
        }
        for (Definition definition : DEFINITIONS.values()) {
            if (stack.is(definition.item().get())) return definition.id();
        }
        return null;
    }

    public static int biomassCost(ItemStack stack) {
        String id = materialId(stack);
        if (id == null) return 0;
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(BIOMASS_COST_TAG)) {
            int tagged = tag.getInt(BIOMASS_COST_TAG);
            if (tagged >= 3 && tagged <= 5) return tagged;
        }
        Definition definition = definition(id);
        return definition == null ? 0 : definition.biomassCost();
    }

    public record Definition(String id, String displayName, int biomassCost, int activationBiomassCost,
                             boolean activationAllowed, RegistrySupplier<Item> item) {
    }
}
