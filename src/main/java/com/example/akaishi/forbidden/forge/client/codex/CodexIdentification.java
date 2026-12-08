package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.forge.CodexMaterials;
import com.example.akaishi.forbidden.forge.client.ClientCodexIdentityState;
import java.util.HashMap;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** The local reader's vocabulary for physical specimens and their printed illustrations. */
public final class CodexIdentification {
    private static final String KEY = "gui.forbidden_hex.codex.identification.";

    record Article(ResourceLocation chapter, String textKey, String storyKey) {}

    private static final Map<String, Article> APPENDICES = appendixKeys();

    private CodexIdentification() {}

    private static Map<String, Article> appendixKeys() {
        var keys = new HashMap<String, Article>();
        for (var node : CodexTable.all()) {
            for (var section : node.pages()) {
                if (section.suffix().startsWith("appendix.")) {
                    keys.putIfAbsent(CodexMaterials.appendixItem(section.suffix()), new Article(node.id(), node.pageKey(section),
                            "codex.forbidden_hex.story." + section.suffix().substring("appendix.".length())));
                }
            }
        }
        return Map.copyOf(keys);
    }

    static Article article(ItemStack stack) {
        return APPENDICES.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    static String materialKey(ItemStack stack) {
        return CodexMaterials.key(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                FamiliarMaterialItems.isActivated(stack));
    }

    static Component specimenNotes(ItemStack stack) {
        if (!identified(stack)) return description(stack);
        var article = article(stack);
        if (article == null) return Component.translatable(KEY + "identified");
        String text = Component.translatable(article.textKey()).getString();
        int heading = text.indexOf('\n');
        return Component.literal(heading < 0 ? text : text.substring(heading + 1).stripLeading());
    }

    public static boolean identified(ItemStack stack) { return ClientCodexIdentityState.identified(stack); }
    public static boolean encountered(ItemStack stack) { return ClientCodexIdentityState.encountered(stack); }
    public static boolean learned(ResourceLocation node) { return ClientCodexIdentityState.learned(node); }
    public static long revision() { return ClientCodexIdentityState.revision(); }

    public static Component name(ItemStack stack) {
        if (identified(stack)) return stack.getHoverName();
        return Component.translatable(KEY + form(stack) + (encountered(stack) ? ".seen" : ".unknown"));
    }

    public static Component description(ItemStack stack) {
        return Component.translatable(KEY + form(stack) + (encountered(stack) ? ".observation" : ".drawing"));
    }

    static ItemStack specimen(String key) {
        boolean active = key.endsWith("/active");
        var id = ResourceLocation.tryParse(active ? key.substring(0, key.length() - "/active".length()) : key);
        if (id == null) return ItemStack.EMPTY;
        var stack = BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY);
        return active ? FamiliarMaterialItems.activatedCopy(stack) : stack;
    }

    private static String form(ItemStack stack) {
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return switch (path) {
            case "source_silk" -> "silk";
            case "molten_steel", "shadow_iron", "flawless_silver", "polar_silver", "moonshadow_silver",
                    "storm_copper", "corroded_copper", "aurum", "sinking_lead", "fool_gold_block",
                    "blood_iron", "star_mithril", "conductive_alloy", "source_superconducting_gold", "sage_alloy" -> "metal";
            case "chimera_hide", "abyssal_soft_hide", "ice_frost_hide", "star_dragon_hide", "bone_leather",
                    "strong_acid_soft_hide", "shadow_beast_hide", "thunder_beast_hide", "pure_dragon_hide",
                    "glow_hide", "dream_skin", "sage_hide", "chimera_stitched_hide" -> "hide";
            case "forbidden_hex_moon_salt", "forbidden_hex_quicklime", "alchemical_white_salt" -> "powder";
            case "forbidden_hex_wood_ash", "forbidden_hex_grass_ash", "forbidden_hex_transmutation_dust" -> "dust";
            case "forbidden_hex_slaked_lime_bottle", "forbidden_hex_sulfurous_acid" -> "bottle";
            case "windwhisper_thread", "molten_fiber", "source_energy_fiber", "holy_light_thread", "extreme_cold_fiber",
                    "thunder_thread", "corrupted_thread", "abyssal_soft_thread", "active_vine_silk" -> "thread";
            case "moonlight_brocade", "source_superconducting_fabric", "soul_binding_band", "void_fine_silk",
                    "source_weave", "scorching_sun_brocade", "underworld_soul_silk", "antimagic_silk",
                    "flourishing_brocade", "thunderlight_luo_silk", "dream_gauze", "frost_spun_silk",
                    "sage_brocade" -> "cloth";
            case "carbonized_flesh", "chimera_core", "abyssal_slime", "active_protoplasm", "red_material", "biomass", "compressed_biomass",
                    "ultimate_biomass" -> "mass";
            default -> "stone";
        };
    }
}
