package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.cinematic.AgaitolosIntroLayers;
import com.example.akaishi.forbidden.forge.client.cinematic.AgaitolosSummonMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/** Forbidden Hex content shaders, registered into the local visual library; program files stay under {@code forbidden_hex}. */
public final class ForbiddenVisualShaders {
    public static final ResourceLocation ENTITY_GLOW = id("entity_glow");
    public static final ResourceLocation NETHER_EMBER_SUN = id("nether_ember_sun");
    public static final ResourceLocation HEALING_VEIN = id("healing_vein");
    public static final ResourceLocation STASIS_GOLD = id("stasis_gold");
    public static final ResourceLocation ROYAL_FRACTURE = id("royal_fracture");
    public static final ResourceLocation ROYAL_REGALIA = id("royal_regalia");
    public static final ResourceLocation EIKALANDU_EDGE = id("eikalandu_edge");
    public static final ResourceLocation ROYAL_BLADE = id("royal_blade");
    public static final ResourceLocation FLAME_BREATH = id("flame_breath");
    public static final ResourceLocation DRAGON_BREATH = id("dragon_breath");
    public static final ResourceLocation SOUL_THREAD = id("soul_thread");
    public static final ResourceLocation DISINTEGRATION_RAY = id("disintegration_ray");
    public static final ResourceLocation REBIRTH_OATH = id("rebirth_oath");
    public static final ResourceLocation FRENZY_WAVE = id("frenzy_wave");
    public static final ResourceLocation ARCANE_STORM = id("arcane_storm");
    public static final ResourceLocation TORMENT = id("torment_sigil");
    public static final ResourceLocation SELF_BURST = id("self_burst");
    public static final ResourceLocation VEX_UMBRA = id("vex_umbra");
    public static final ResourceLocation BLINK_RIFT = id("blink_rift");
    public static final ResourceLocation SHIELD_SPLINTER = id("shield_splinter");
    public static final ResourceLocation CHAIN_ARC = id("chain_arc");
    public static final ResourceLocation SONIC_BOOM = id("sonic_boom");
    public static final ResourceLocation STUPEFY_STAR = id("stupefy_star");
    public static final ResourceLocation FROST_RIME = id("frost_rime");
    public static final ResourceLocation GALE_SCREEN = id("gale_screen");
    public static final ResourceLocation PURGE_SWEEP = id("purge_sweep");
    public static final ResourceLocation SWAP_RIFT = id("swap_rift");
    public static final ResourceLocation SILENCE_LOCK = id("silence_lock");
    public static final ResourceLocation DISARM_BREAK = id("disarm_break");
    public static final ResourceLocation RESCUE_TETHER = id("rescue_tether");
    public static final ResourceLocation BANE_SIGIL = id("bane_sigil");
    public static final ResourceLocation ANTIDOTE_BLOOM = id("antidote_bloom");
    public static final ResourceLocation FRACTURE_RIFT = id("fracture_rift");
    public static final ResourceLocation GUST_LANCE = id("gust_lance");
    public static final ResourceLocation VERDANT_WEAVE = id("verdant_weave");
    private static boolean registered;

    private ForbiddenVisualShaders() { }

    /** Client mod construction, before the first shader and resource reload. Registers shaders, then materials. */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        SageItemSurfaces.registerMaterials();
        ClientVisualShaders.register(ENTITY_GLOW, Map.of("forbidden_hex_Emission", 1f));
        ClientVisualShaders.register(NETHER_EMBER_SUN, Map.of("forbidden_hex_CelestialMode", 0f));
        ClientVisualShaders.register(HEALING_VEIN, Map.of());
        ClientVisualShaders.register(STASIS_GOLD, Map.of("FlowSpeed", .68f, "GlowStrength", .88f));
        ClientVisualShaders.register(ROYAL_FRACTURE, Map.of("forbidden_hex_FissureDensity", 7f, "forbidden_hex_FissureScroll", .36f,
                "GlowStrength", .82f, "forbidden_hex_CourtFlameMode", 0f));
        ClientVisualShaders.register(ROYAL_REGALIA, Map.of("forbidden_hex_RegaliaFlow", .68f,
                "forbidden_hex_CrownLock", 0f));
        ClientVisualShaders.register(EIKALANDU_EDGE, Map.of());
        ClientVisualShaders.register(ROYAL_BLADE, Map.of("forbidden_hex_BladeGrain", .44f, "forbidden_hex_BladeDrift", .72f,
                "forbidden_hex_BladeSweep", 0f, "forbidden_hex_BladeConverge", 0f));
        ClientVisualShaders.register(FLAME_BREATH, Map.of("forbidden_hex_FlameSoftness", .60f, "forbidden_hex_FlameExposure", .94f));
        ClientVisualShaders.register(DRAGON_BREATH, Map.of("forbidden_hex_DragonCloud", 0f));
        ClientVisualShaders.register(SOUL_THREAD, Map.of("FlowSpeed", .9f, "GlowStrength", .85f, "forbidden_hex_SoulMode", 0f));
        ClientVisualShaders.register(DISINTEGRATION_RAY, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_RayMode", 0f));
        ClientVisualShaders.register(REBIRTH_OATH, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_OathMode", 0f));
        ClientVisualShaders.register(FRENZY_WAVE, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_WaveMode", 0f));
        ClientVisualShaders.register(ARCANE_STORM, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_StormMode", 0f));
        ClientVisualShaders.register(TORMENT, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_TormentMode", 0f));
        ClientVisualShaders.register(SELF_BURST, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_BurstMode", 0f));
        ClientVisualShaders.register(VEX_UMBRA, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_UmbraMode", 0f));
        ClientVisualShaders.register(BLINK_RIFT, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_RiftMode", 0f));
        ClientVisualShaders.register(SHIELD_SPLINTER, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_SplinterMode", 0f));
        ClientVisualShaders.register(CHAIN_ARC, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_ArcMode", 0f));
        ClientVisualShaders.register(SONIC_BOOM, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_BoomMode", 0f));
        ClientVisualShaders.register(STUPEFY_STAR, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_StarMode", 0f));
        ClientVisualShaders.register(FROST_RIME, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_FrostMode", 0f));
        ClientVisualShaders.register(GALE_SCREEN, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_GaleMode", 0f));
        ClientVisualShaders.register(PURGE_SWEEP, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_PurgeMode", 0f));
        ClientVisualShaders.register(SWAP_RIFT, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_SwapMode", 0f));
        ClientVisualShaders.register(SILENCE_LOCK, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_SilenceMode", 0f));
        ClientVisualShaders.register(DISARM_BREAK, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_DisarmMode", 0f));
        ClientVisualShaders.register(RESCUE_TETHER, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_RescueMode", 0f));
        ClientVisualShaders.register(BANE_SIGIL, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_BaneMode", 0f));
        ClientVisualShaders.register(ANTIDOTE_BLOOM, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_AntidoteMode", 0f));
        ClientVisualShaders.register(FRACTURE_RIFT, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_FractureMode", 0f));
        ClientVisualShaders.register(GUST_LANCE, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_GustMode", 0f));
        ClientVisualShaders.register(VERDANT_WEAVE, Map.of("FlowSpeed", 1f, "GlowStrength", 1f, "forbidden_hex_VerdantMode", 0f));
        ForbiddenVisualMaterials.registerDefaults();
        AgaitolosIntroLayers.registerMaterials();
        AgaitolosSummonMaterials.register();
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}
