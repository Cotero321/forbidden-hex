package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.ssakuracotero.umbralib.api.client.render.VisualMaterials;
import com.ssakuracotero.umbralib.api.material.VisualMaterial;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/** Forbidden Hex content materials; resource-pack overrides stay at assets/forbidden_hex/visual/materials. */
public final class ForbiddenVisualMaterials {
    public static final ResourceLocation HEALING_VEIN = id("healing_vein");
    public static final ResourceLocation STASIS_GOLD = id("stasis_gold");
    public static final ResourceLocation ROYAL_FRACTURE = id("agaitolos_royal_fracture");
    public static final ResourceLocation ROYAL_REGALIA = id("agaitolos_royal_regalia");
    public static final ResourceLocation EIKALANDU_EDGE = id("eikalandu_edge");
    public static final ResourceLocation ROYAL_BLADE = id("agaitolos_royal_blade");
    public static final ResourceLocation FLAME_BREATH = id("flame_breath");
    public static final ResourceLocation DRAGON_SHELL = id("dragon_shell");
    public static final ResourceLocation DRAGON_BANK = id("dragon_bank");
    public static final ResourceLocation DRAGON_MIST = id("dragon_mist");

    private ForbiddenVisualMaterials() { }

    /** Called by {@link ForbiddenVisualShaders#register()} after the shaders are registered. */
    static void registerDefaults() {
        VisualMaterials.register(HEALING_VEIN, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.HEALING_VEIN, Map.of()));
        VisualMaterials.register(STASIS_GOLD, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.STASIS_GOLD, Map.of()));
        VisualMaterials.register(ROYAL_FRACTURE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.ROYAL_FRACTURE, Map.of()));
        VisualMaterials.register(ROYAL_REGALIA, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.ROYAL_REGALIA, Map.of()));
        VisualMaterials.register(EIKALANDU_EDGE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.EIKALANDU_EDGE, Map.of()));
        VisualMaterials.register(ROYAL_BLADE, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.ROYAL_BLADE, Map.of()));
        VisualMaterials.register(FLAME_BREATH, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.FLAME_BREATH, Map.of()));
        VisualMaterials.register(DRAGON_SHELL, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.DRAGON_BREATH, Map.of()));
        VisualMaterials.register(DRAGON_BANK, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.DRAGON_BREATH, Map.of("forbidden_hex_DragonCloud", .5f)));
        VisualMaterials.register(DRAGON_MIST, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.DRAGON_BREATH, Map.of("forbidden_hex_DragonCloud", 1f)));
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}
