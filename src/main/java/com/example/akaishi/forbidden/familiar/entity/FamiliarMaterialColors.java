package com.example.akaishi.forbidden.familiar.entity;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.familiar.machine.FamiliarWorkbenchSlotLayout;

import java.util.List;

/** Five material colors in contract slot order. An unrecognized material retains the species' base pixels. */
public record FamiliarMaterialColors(int eyes, int head, int body, int limbs, int trim) {
    public static final FamiliarMaterialColors BASE = new FamiliarMaterialColors(-1, -1, -1, -1, -1);
    private static final String NAMESPACE = AkaishiMod.MOD_ID + ":";

    static int[] fromMaterials(List<String> materials) {
        int[] colors = new int[FamiliarWorkbenchSlotLayout.MATERIAL_SLOT_COUNT];
        for (int slot = 0; slot < colors.length; slot++) {
            colors[slot] = slot < materials.size() ? materialColor(materials.get(slot)) : -1;
        }
        return colors;
    }

    static FamiliarMaterialColors fromSync(int[] colors) {
        return colors.length == 5 ? new FamiliarMaterialColors(colors[0], colors[1], colors[2], colors[3], colors[4]) : BASE;
    }

    public int forMask(int part) {
        return switch (part) {
            case 1 -> eyes;
            case 2 -> head;
            case 3 -> body;
            case 4 -> limbs;
            case 5 -> trim;
            default -> -1;
        };
    }

    /** 公开查询材料色（法杖部件染色复用）；未知材料返回 -1。 */
    public static int colorOf(String materialId) {
        return materialColor(materialId);
    }

    // Base item model layer0, first frame: opaque pixel at the 65th percentile by luma.
    private static int materialColor(String storedId) {
        if (storedId == null) return -1;
        String path = storedId.startsWith(NAMESPACE) ? storedId.substring(NAMESPACE.length()) : storedId;
        String canonical = FamiliarMaterialItems.canonicalId(path);
        if (canonical == null) return -1;
        return switch (canonical) {
            // Metals
            case "starfallen_iron" -> 0xA9C8D7;
            case "molten_steel" -> 0xD7A274;
            case "shadow_iron" -> 0x947AA2;
            case "flawless_silver" -> 0xD6DEDF;
            case "polar_silver" -> 0xBCE2E2;
            case "moonshadow_silver" -> 0xCBB8D4;
            case "storm_copper" -> 0xEFC38A;
            case "corroded_copper" -> 0xB8C9A5;
            case "aurum" -> 0xF5D776;
            case "sinking_lead" -> 0xADAEB8;
            case "fool_gold_block" -> 0xDFD4A0;
            case "blood_iron" -> 0xE1918B;
            case "star_mithril" -> 0xBEDFE7;
            case "conductive_alloy" -> 0xD2DCAF;
            case "source_superconducting_gold" -> 0xE8DFBB;
            case "sage_alloy" -> 0xF2CC98;

            // Leathers
            case "hardened_leather" -> 0x844E2E;
            case "carbonized_flesh" -> 0x381C17;
            case "active_protoplasm" -> 0x14402F;
            case "abyssal_slime" -> 0x36697D;
            case "ice_frost_hide" -> 0x74A3B4;
            case "abyssal_soft_hide" -> 0x8957B1;
            case "shriveled_eyeball" -> 0x703A46;
            case "shadow_beast_hide" -> 0x483653;
            case "glow_hide" -> 0x9D796B;
            case "bone_leather" -> 0xA97B6A;
            case "thunder_beast_hide" -> 0x657A9A;
            case "pure_dragon_hide" -> 0xA7A4A4;
            case "dream_skin" -> 0x8070A1;
            case "strong_acid_soft_hide" -> 0x5E7852;
            case "star_dragon_hide" -> 0x635D99;
            case "chimera_stitched_hide" -> 0x52655F;
            case "sage_hide" -> 0x7F8C9A;

            // Threads
            case "windwhisper_thread" -> 0x203F4B;
            case "shadow_spider_silk" -> 0x776181;
            case "thorn_fiber" -> 0x836045;
            case "active_vine_silk" -> 0x416645;
            case "phantom_fluff" -> 0x8B85AE;
            case "holy_light_thread" -> 0xC79351;
            case "extreme_cold_fiber" -> 0x76B3C8;
            case "thunder_thread" -> 0x6A52A2;
            case "corrupted_thread" -> 0x64405E;
            case "abyssal_soft_thread" -> 0x4C4B6B;
            case "molten_fiber" -> 0xB95F44;
            case "source_energy_fiber" -> 0x3D768A;

            // Silks
            case "moonlight_brocade" -> 0x232A4A;
            case "scorching_sun_brocade" -> 0xD08A4B;
            case "underworld_soul_silk" -> 0x3D596D;
            case "antimagic_silk" -> 0x6C678A;
            case "flourishing_brocade" -> 0x709558;
            case "thunderlight_luo_silk" -> 0x748BC1;
            case "soul_binding_band" -> 0x626783;
            case "void_fine_silk" -> 0x4E4368;
            case "dream_gauze" -> 0xB88CAA;
            case "frost_spun_silk" -> 0x8FB2C2;
            case "source_silk" -> 0xB39485;
            case "source_superconducting_fabric" -> 0xAA8B53;
            case "source_weave" -> 0x74394B;
            case "sage_brocade" -> 0x987065;

            default -> -1;
        };
    }
}
