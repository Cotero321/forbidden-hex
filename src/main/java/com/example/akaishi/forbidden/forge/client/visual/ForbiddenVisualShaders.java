package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.ssakuracotero.umbralib.api.client.render.ClientVisualShaders;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/** Forbidden Hex content shaders, registered into UmbralLib; program files stay under {@code forbidden_hex}. */
public final class ForbiddenVisualShaders {
    public static final ResourceLocation HEALING_VEIN = id("healing_vein");
    public static final ResourceLocation STASIS_GOLD = id("stasis_gold");
    public static final ResourceLocation ROYAL_FRACTURE = id("royal_fracture");
    public static final ResourceLocation ROYAL_REGALIA = id("royal_regalia");
    public static final ResourceLocation EIKALANDU_EDGE = id("eikalandu_edge");
    public static final ResourceLocation ROYAL_BLADE = id("royal_blade");
    public static final ResourceLocation FLAME_BREATH = id("flame_breath");
    public static final ResourceLocation DRAGON_BREATH = id("dragon_breath");
    private static boolean registered;

    private ForbiddenVisualShaders() { }

    /** Client mod construction, before the first shader and resource reload. Registers shaders, then materials. */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        ClientVisualShaders.register(HEALING_VEIN, Map.of());
        ClientVisualShaders.register(STASIS_GOLD, Map.of("FlowSpeed", .68f, "GlowStrength", .88f));
        ClientVisualShaders.register(ROYAL_FRACTURE, Map.of("forbidden_hex_FissureDensity", 7f, "forbidden_hex_FissureScroll", .36f,
                "GlowStrength", .82f));
        ClientVisualShaders.register(ROYAL_REGALIA, Map.of("forbidden_hex_RegaliaFlow", .68f));
        ClientVisualShaders.register(EIKALANDU_EDGE, Map.of());
        ClientVisualShaders.register(ROYAL_BLADE, Map.of("forbidden_hex_BladeGrain", .44f, "forbidden_hex_BladeDrift", .72f));
        ClientVisualShaders.register(FLAME_BREATH, Map.of("forbidden_hex_FlameSoftness", .60f, "forbidden_hex_FlameExposure", .94f));
        ClientVisualShaders.register(DRAGON_BREATH, Map.of("forbidden_hex_DragonCloud", 0f));
        ForbiddenVisualMaterials.registerDefaults();
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}
