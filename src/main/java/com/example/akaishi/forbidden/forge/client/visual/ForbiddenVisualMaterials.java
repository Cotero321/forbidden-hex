package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.material.VisualMaterial;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/** Forbidden Hex content materials; resource-pack overrides stay at assets/forbidden_hex/visual/materials. */
public final class ForbiddenVisualMaterials {
    public static final ResourceLocation SHADOW_EYES = id("shadow_eyes");
    public static final ResourceLocation AGAITOLOS_GLOW = id("agaitolos_glow");
    public static final ResourceLocation EMBER_NETHER_GLOW = id("ember_nether_glow");
    public static final ResourceLocation INCINERATION_SPIRIT = id("incineration_spirit");
    public static final ResourceLocation INCINERATION_BOMB = id("incineration_bomb");
    public static final ResourceLocation INCINERATION_FLAME = id("incineration_flame");
    public static final ResourceLocation INK_TRACE = id("ink_trace");
    public static final ResourceLocation OFFERING_TRACE = id("offering_trace");
    public static final ResourceLocation NETHER_EMBER_SUN = id("nether_ember_sun");
    public static final ResourceLocation NETHER_SOUL_MOON = id("nether_soul_moon");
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
    public static final ResourceLocation IMPERIUS_THREAD = id("imperius_thread");
    public static final ResourceLocation FAMILIAR_SOUL = id("familiar_soul");
    public static final ResourceLocation IMPERIUS_FLAME = id("imperius_flame");
    public static final ResourceLocation IMPERIUS_RING = id("imperius_ring");
    public static final ResourceLocation DISINTEGRATION_BEAM = id("disintegration_beam");
    public static final ResourceLocation DISINTEGRATION_IMPACT = id("disintegration_impact");
    public static final ResourceLocation DISINTEGRATION_SIGIL = id("disintegration_sigil");
    public static final ResourceLocation REBIRTH_HALO = id("rebirth_halo");
    public static final ResourceLocation REBIRTH_SIGIL = id("rebirth_sigil");
    public static final ResourceLocation REBIRTH_BAND = id("rebirth_band");
    public static final ResourceLocation FRENZY_BODY = id("frenzy_body");
    public static final ResourceLocation FRENZY_POOL = id("frenzy_pool");
    public static final ResourceLocation FRENZY_CREST = id("frenzy_crest");
    public static final ResourceLocation FRENZY_HALO = id("frenzy_halo");
    public static final ResourceLocation FRENZY_MARK = id("frenzy_mark");
    public static final ResourceLocation FRENZY_SPLASH = id("frenzy_splash");
    public static final ResourceLocation STORM_FIELD = id("storm_field");
    public static final ResourceLocation STORM_BOLT = id("storm_bolt");
    public static final ResourceLocation STORM_PULSE = id("storm_pulse");
    public static final ResourceLocation STORM_COLUMN = id("storm_column");
    public static final ResourceLocation STORM_TRAIL = id("storm_trail");
    public static final ResourceLocation TORMENT_SIGIL = id("torment_sigil");
    public static final ResourceLocation TORMENT_THORN = id("torment_thorn");
    public static final ResourceLocation TORMENT_FLASH = id("torment_flash");
    public static final ResourceLocation BURST_RING = id("burst_ring");
    public static final ResourceLocation BURST_SHELL = id("burst_shell");
    public static final ResourceLocation BURST_STREAK = id("burst_streak");
    public static final ResourceLocation BURST_CORE = id("burst_core");
    public static final ResourceLocation BURST_SCORCH = id("burst_scorch");
    public static final ResourceLocation VEX_SIGIL = id("vex_sigil");
    public static final ResourceLocation VEX_PILLAR = id("vex_pillar");
    public static final ResourceLocation VEX_LINE = id("vex_line");
    public static final ResourceLocation VEX_EDGE = id("vex_edge");
    public static final ResourceLocation VEX_PUFF = id("vex_puff");
    public static final ResourceLocation VEX_HAZE = id("vex_haze");
    public static final ResourceLocation VEX_RIM = id("vex_rim");
    public static final ResourceLocation BLINK_SLIT = id("blink_slit");
    public static final ResourceLocation BLINK_RING = id("blink_ring");
    public static final ResourceLocation BLINK_STREAK = id("blink_streak");
    public static final ResourceLocation BLINK_VORTEX = id("blink_vortex");
    public static final ResourceLocation SPLINTER_BODY = id("splinter_body");
    public static final ResourceLocation SPLINTER_RIM = id("splinter_rim");
    public static final ResourceLocation SPLINTER_CRACK = id("splinter_crack");
    public static final ResourceLocation SPLINTER_RING = id("splinter_ring");
    public static final ResourceLocation SPLINTER_SHIELD = id("splinter_shield");
    public static final ResourceLocation CHAIN_BOLT = id("chain_bolt");
    public static final ResourceLocation CHAIN_FLASH = id("chain_flash");
    public static final ResourceLocation CHAIN_HALO = id("chain_halo");
    public static final ResourceLocation BOOM_BEAM = id("boom_beam");
    public static final ResourceLocation BOOM_RING = id("boom_ring");
    public static final ResourceLocation BOOM_WALL = id("boom_wall");
    public static final ResourceLocation BOOM_PUFF = id("boom_puff");
    public static final ResourceLocation STAR_BEAM = id("star_beam");
    public static final ResourceLocation STAR_MARK = id("star_mark");
    public static final ResourceLocation STAR_BURST = id("star_burst");
    public static final ResourceLocation STAR_RING = id("star_ring");
    public static final ResourceLocation FROST_GROUND = id("frost_ground");
    public static final ResourceLocation FROST_SPIKE = id("frost_spike");
    public static final ResourceLocation FROST_RING = id("frost_ring");
    public static final ResourceLocation FROST_GLINT = id("frost_glint");
    public static final ResourceLocation FROST_DARK = id("frost_dark");
    public static final ResourceLocation GALE_PANE = id("gale_pane");
    public static final ResourceLocation GALE_RIPPLE = id("gale_ripple");
    public static final ResourceLocation GALE_SHARD = id("gale_shard");
    public static final ResourceLocation GALE_THREAD = id("gale_thread");
    public static final ResourceLocation PURGE_RING = id("purge_ring");
    public static final ResourceLocation PURGE_FILL = id("purge_fill");
    public static final ResourceLocation PURGE_MOTE = id("purge_mote");
    public static final ResourceLocation FLOATING_LIGHT = id("floating_light");
    public static final ResourceLocation SPELL_NODE = id("spell_node");
    public static final ResourceLocation HEX_ORB_NODE = id("hex_orb_node");
    public static final ResourceLocation OFFERING_ORBIT = id("offering_orbit");
    public static final ResourceLocation SWAP_SIGIL = id("swap_sigil");
    public static final ResourceLocation SWAP_SLIT = id("swap_slit");
    public static final ResourceLocation SWAP_BAND = id("swap_band");
    public static final ResourceLocation SILENCE_RING = id("silence_ring");
    public static final ResourceLocation SILENCE_SEAL = id("silence_seal");
    public static final ResourceLocation DISARM_X = id("disarm_x");
    public static final ResourceLocation DISARM_BURST = id("disarm_burst");
    public static final ResourceLocation DISARM_SEAL = id("disarm_seal");
    public static final ResourceLocation RESCUE_ROPE = id("rescue_rope");
    public static final ResourceLocation RESCUE_PALM = id("rescue_palm");
    public static final ResourceLocation RESCUE_TRAIL = id("rescue_trail");
    public static final ResourceLocation BANE_BONE_RING = id("bane_bone_ring");
    public static final ResourceLocation BANE_NODE_RING = id("bane_node_ring");
    public static final ResourceLocation BANE_BONE_HIT = id("bane_bone_hit");
    public static final ResourceLocation BANE_NODE_HIT = id("bane_node_hit");
    public static final ResourceLocation ANTIDOTE_RING = id("antidote_ring");
    public static final ResourceLocation ANTIDOTE_MOTE = id("antidote_mote");
    public static final ResourceLocation ANTIDOTE_PURGE = id("antidote_purge");
    public static final ResourceLocation FRACTURE_SPIKE = id("fracture_spike");
    public static final ResourceLocation FRACTURE_SHARD = id("fracture_shard");
    public static final ResourceLocation FRACTURE_PLATE = id("fracture_plate");
    public static final ResourceLocation FRACTURE_GLOW = id("fracture_glow");
    public static final ResourceLocation GUST_BEAM = id("gust_beam");
    public static final ResourceLocation GUST_WAVE = id("gust_wave");
    public static final ResourceLocation GUST_CHEVRON = id("gust_chevron");
    public static final ResourceLocation GUST_STREAK = id("gust_streak");
    public static final ResourceLocation VERDANT_VINE = id("verdant_vine");
    public static final ResourceLocation VERDANT_LEAF = id("verdant_leaf");
    public static final ResourceLocation VERDANT_RING = id("verdant_ring");
    public static final ResourceLocation VERDANT_MOTE = id("verdant_mote");

    private ForbiddenVisualMaterials() { }

    /** Called by {@link ForbiddenVisualShaders#register()} after the shaders are registered. */
    static void registerDefaults() {
        for (var id : java.util.List.of(SHADOW_EYES, AGAITOLOS_GLOW, EMBER_NETHER_GLOW,
                INCINERATION_SPIRIT, INCINERATION_BOMB, INCINERATION_FLAME)) {
            VisualMaterials.register(id, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                    ForbiddenVisualShaders.ENTITY_GLOW, Map.of()));
        }
        // No scrolling UVs: each confirmed segment starts its own arc length at zero.
        VisualMaterials.register(INK_TRACE, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ClientVisualShaders.ENERGY, Map.of("GlowStrength", .94f, "EdgeSoftness", .12f)));
        VisualMaterials.register(OFFERING_TRACE, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ClientVisualShaders.ENERGY, Map.of("GlowStrength", 1.04f, "EdgeSoftness", .55f)));
        VisualMaterials.register(NETHER_EMBER_SUN, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.NETHER_EMBER_SUN, Map.of("forbidden_hex_CelestialMode", 0f)));
        VisualMaterials.register(NETHER_SOUL_MOON, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.NETHER_EMBER_SUN, Map.of("forbidden_hex_CelestialMode", 1f)));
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
        VisualMaterials.register(IMPERIUS_THREAD, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.SOUL_THREAD, Map.of()));
        VisualMaterials.register(FAMILIAR_SOUL, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.SOUL_THREAD, Map.of("FlowSpeed", .45f, "GlowStrength", .32f)));
        VisualMaterials.register(IMPERIUS_FLAME, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.SOUL_THREAD, Map.of("forbidden_hex_SoulMode", 1f)));
        VisualMaterials.register(IMPERIUS_RING, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.SOUL_THREAD, Map.of("forbidden_hex_SoulMode", 2f)));
        VisualMaterials.register(DISINTEGRATION_BEAM, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.DISINTEGRATION_RAY, Map.of()));
        VisualMaterials.register(DISINTEGRATION_IMPACT, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.DISINTEGRATION_RAY, Map.of("forbidden_hex_RayMode", 1f)));
        VisualMaterials.register(DISINTEGRATION_SIGIL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.DISINTEGRATION_RAY, Map.of("forbidden_hex_RayMode", 2f)));
        VisualMaterials.register(REBIRTH_HALO, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.REBIRTH_OATH, Map.of()));
        VisualMaterials.register(REBIRTH_SIGIL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.REBIRTH_OATH, Map.of("forbidden_hex_OathMode", 1f)));
        VisualMaterials.register(REBIRTH_BAND, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.REBIRTH_OATH, Map.of("forbidden_hex_OathMode", 2f)));
        VisualMaterials.register(FRENZY_BODY, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.FRENZY_WAVE, Map.of()));
        VisualMaterials.register(FRENZY_POOL, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.FRENZY_WAVE, Map.of("forbidden_hex_WaveMode", 1f)));
        VisualMaterials.register(FRENZY_CREST, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.FRENZY_WAVE, Map.of("forbidden_hex_WaveMode", 2f)));
        VisualMaterials.register(FRENZY_HALO, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.FRENZY_WAVE, Map.of("forbidden_hex_WaveMode", 3f)));
        VisualMaterials.register(FRENZY_MARK, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.FRENZY_WAVE, Map.of("forbidden_hex_WaveMode", 4f)));
        VisualMaterials.register(FRENZY_SPLASH, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.FRENZY_WAVE, Map.of("forbidden_hex_WaveMode", 5f)));
        VisualMaterials.register(STORM_FIELD, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.ARCANE_STORM, Map.of()));
        VisualMaterials.register(STORM_BOLT, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.ARCANE_STORM, Map.of("forbidden_hex_StormMode", 1f)));
        VisualMaterials.register(STORM_PULSE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.ARCANE_STORM, Map.of("forbidden_hex_StormMode", 2f)));
        VisualMaterials.register(STORM_COLUMN, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.ARCANE_STORM, Map.of("forbidden_hex_StormMode", 3f)));
        VisualMaterials.register(STORM_TRAIL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.ARCANE_STORM, Map.of("forbidden_hex_StormMode", 4f)));
        VisualMaterials.register(TORMENT_SIGIL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.TORMENT, Map.of()));
        VisualMaterials.register(TORMENT_THORN, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.TORMENT, Map.of("forbidden_hex_TormentMode", 1f)));
        VisualMaterials.register(TORMENT_FLASH, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.TORMENT, Map.of("forbidden_hex_TormentMode", 2f)));
        VisualMaterials.register(BURST_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SELF_BURST, Map.of()));
        VisualMaterials.register(BURST_SHELL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SELF_BURST, Map.of("forbidden_hex_BurstMode", 1f)));
        VisualMaterials.register(BURST_STREAK, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SELF_BURST, Map.of("forbidden_hex_BurstMode", 2f)));
        VisualMaterials.register(BURST_CORE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SELF_BURST, Map.of("forbidden_hex_BurstMode", 3f)));
        VisualMaterials.register(BURST_SCORCH, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.SELF_BURST, Map.of("forbidden_hex_BurstMode", 4f)));
        VisualMaterials.register(VEX_SIGIL, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.VEX_UMBRA, Map.of()));
        VisualMaterials.register(VEX_PILLAR, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.VEX_UMBRA, Map.of("forbidden_hex_UmbraMode", 1f)));
        VisualMaterials.register(VEX_LINE, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.VEX_UMBRA, Map.of("forbidden_hex_UmbraMode", 2f)));
        VisualMaterials.register(VEX_EDGE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.VEX_UMBRA, Map.of("forbidden_hex_UmbraMode", 3f)));
        VisualMaterials.register(VEX_PUFF, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.VEX_UMBRA, Map.of("forbidden_hex_UmbraMode", 4f)));
        VisualMaterials.register(VEX_HAZE, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.VEX_UMBRA, Map.of("forbidden_hex_UmbraMode", 5f)));
        VisualMaterials.register(VEX_RIM, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.VEX_UMBRA, Map.of("forbidden_hex_UmbraMode", 6f)));
        VisualMaterials.register(BLINK_SLIT, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.BLINK_RIFT, Map.of()));
        VisualMaterials.register(BLINK_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.BLINK_RIFT, Map.of("forbidden_hex_RiftMode", 1f)));
        VisualMaterials.register(BLINK_STREAK, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.BLINK_RIFT, Map.of("forbidden_hex_RiftMode", 2f)));
        VisualMaterials.register(BLINK_VORTEX, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.BLINK_RIFT, Map.of("forbidden_hex_RiftMode", 3f)));
        VisualMaterials.register(SPLINTER_BODY, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.SHIELD_SPLINTER, Map.of()));
        VisualMaterials.register(SPLINTER_RIM, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SHIELD_SPLINTER, Map.of("forbidden_hex_SplinterMode", 1f)));
        VisualMaterials.register(SPLINTER_CRACK, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.SHIELD_SPLINTER, Map.of("forbidden_hex_SplinterMode", 2f)));
        VisualMaterials.register(SPLINTER_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SHIELD_SPLINTER, Map.of("forbidden_hex_SplinterMode", 3f)));
        VisualMaterials.register(SPLINTER_SHIELD, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SHIELD_SPLINTER, Map.of("forbidden_hex_SplinterMode", 4f)));
        VisualMaterials.register(CHAIN_BOLT, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.CHAIN_ARC, Map.of()));
        VisualMaterials.register(CHAIN_FLASH, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.CHAIN_ARC, Map.of("forbidden_hex_ArcMode", 1f)));
        VisualMaterials.register(CHAIN_HALO, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.CHAIN_ARC, Map.of("forbidden_hex_ArcMode", 2f)));
        VisualMaterials.register(BOOM_BEAM, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SONIC_BOOM, Map.of()));
        VisualMaterials.register(BOOM_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SONIC_BOOM, Map.of("forbidden_hex_BoomMode", 1f)));
        VisualMaterials.register(BOOM_WALL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SONIC_BOOM, Map.of("forbidden_hex_BoomMode", 2f)));
        VisualMaterials.register(BOOM_PUFF, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SONIC_BOOM, Map.of("forbidden_hex_BoomMode", 3f)));
        VisualMaterials.register(STAR_BEAM, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.STUPEFY_STAR, Map.of()));
        VisualMaterials.register(STAR_MARK, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.STUPEFY_STAR, Map.of("forbidden_hex_StarMode", 1f)));
        VisualMaterials.register(STAR_BURST, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.STUPEFY_STAR, Map.of("forbidden_hex_StarMode", 2f)));
        VisualMaterials.register(STAR_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.STUPEFY_STAR, Map.of("forbidden_hex_StarMode", 3f)));
        VisualMaterials.register(FROST_GROUND, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.FROST_RIME, Map.of()));
        VisualMaterials.register(FROST_SPIKE, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.FROST_RIME, Map.of("forbidden_hex_FrostMode", 1f)));
        VisualMaterials.register(FROST_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.FROST_RIME, Map.of("forbidden_hex_FrostMode", 2f)));
        VisualMaterials.register(FROST_GLINT, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.FROST_RIME, Map.of("forbidden_hex_FrostMode", 3f)));
        VisualMaterials.register(FROST_DARK, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.FROST_RIME, Map.of("forbidden_hex_FrostMode", 4f)));
        VisualMaterials.register(GALE_PANE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.GALE_SCREEN, Map.of()));
        VisualMaterials.register(GALE_RIPPLE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.GALE_SCREEN, Map.of("forbidden_hex_GaleMode", 1f)));
        VisualMaterials.register(GALE_SHARD, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.GALE_SCREEN, Map.of("forbidden_hex_GaleMode", 2f)));
        VisualMaterials.register(GALE_THREAD, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.GALE_SCREEN, Map.of("forbidden_hex_GaleMode", 3f)));
        VisualMaterials.register(PURGE_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.PURGE_SWEEP, Map.of()));
        VisualMaterials.register(PURGE_FILL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.PURGE_SWEEP, Map.of("forbidden_hex_PurgeMode", 1f)));
        VisualMaterials.register(PURGE_MOTE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.PURGE_SWEEP, Map.of("forbidden_hex_PurgeMode", 2f)));
        VisualMaterials.register(FLOATING_LIGHT, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.PURGE_SWEEP, Map.of("forbidden_hex_PurgeMode", 3f)));
        VisualMaterials.register(SPELL_NODE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.PURGE_SWEEP, Map.of("forbidden_hex_PurgeMode", 4f)));
        VisualMaterials.register(HEX_ORB_NODE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.PURGE_SWEEP, Map.of("forbidden_hex_PurgeMode", 5f)));
        VisualMaterials.register(OFFERING_ORBIT, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.PURGE_SWEEP, Map.of("forbidden_hex_PurgeMode", 6f)));
        VisualMaterials.register(SWAP_SIGIL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SWAP_RIFT, Map.of()));
        VisualMaterials.register(SWAP_SLIT, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SWAP_RIFT, Map.of("forbidden_hex_SwapMode", 1f)));
        VisualMaterials.register(SWAP_BAND, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SWAP_RIFT, Map.of("forbidden_hex_SwapMode", 2f)));
        VisualMaterials.register(SILENCE_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SILENCE_LOCK, Map.of()));
        VisualMaterials.register(SILENCE_SEAL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.SILENCE_LOCK, Map.of("forbidden_hex_SilenceMode", 1f)));
        VisualMaterials.register(DISARM_X, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.DISARM_BREAK, Map.of()));
        VisualMaterials.register(DISARM_BURST, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.DISARM_BREAK, Map.of("forbidden_hex_DisarmMode", 1f)));
        VisualMaterials.register(DISARM_SEAL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.DISARM_BREAK, Map.of("forbidden_hex_DisarmMode", 2f)));
        VisualMaterials.register(RESCUE_ROPE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.RESCUE_TETHER, Map.of()));
        VisualMaterials.register(RESCUE_PALM, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.RESCUE_TETHER, Map.of("forbidden_hex_RescueMode", 1f)));
        VisualMaterials.register(RESCUE_TRAIL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.RESCUE_TETHER, Map.of("forbidden_hex_RescueMode", 2f)));
        VisualMaterials.register(BANE_BONE_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.BANE_SIGIL, Map.of()));
        VisualMaterials.register(BANE_NODE_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.BANE_SIGIL, Map.of("forbidden_hex_BaneMode", 1f)));
        VisualMaterials.register(BANE_BONE_HIT, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.BANE_SIGIL, Map.of("forbidden_hex_BaneMode", 2f)));
        VisualMaterials.register(BANE_NODE_HIT, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.BANE_SIGIL, Map.of("forbidden_hex_BaneMode", 3f)));
        VisualMaterials.register(ANTIDOTE_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.ANTIDOTE_BLOOM, Map.of()));
        VisualMaterials.register(ANTIDOTE_MOTE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.ANTIDOTE_BLOOM, Map.of("forbidden_hex_AntidoteMode", 1f)));
        VisualMaterials.register(ANTIDOTE_PURGE, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.ANTIDOTE_BLOOM, Map.of("forbidden_hex_AntidoteMode", 2f)));
        VisualMaterials.register(FRACTURE_SPIKE, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.FRACTURE_RIFT, Map.of()));
        VisualMaterials.register(FRACTURE_SHARD, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.FRACTURE_RIFT, Map.of("forbidden_hex_FractureMode", 1f)));
        VisualMaterials.register(FRACTURE_PLATE, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.FRACTURE_RIFT, Map.of("forbidden_hex_FractureMode", 2f)));
        VisualMaterials.register(FRACTURE_GLOW, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.FRACTURE_RIFT, Map.of("forbidden_hex_FractureMode", 3f)));
        VisualMaterials.register(GUST_BEAM, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.GUST_LANCE, Map.of()));
        VisualMaterials.register(GUST_WAVE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.GUST_LANCE, Map.of("forbidden_hex_GustMode", 1f)));
        VisualMaterials.register(GUST_CHEVRON, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.GUST_LANCE, Map.of("forbidden_hex_GustMode", 2f)));
        VisualMaterials.register(GUST_STREAK, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.GUST_LANCE, Map.of("forbidden_hex_GustMode", 3f)));
        VisualMaterials.register(VERDANT_VINE, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.VERDANT_WEAVE, Map.of()));
        VisualMaterials.register(VERDANT_LEAF, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.VERDANT_WEAVE, Map.of("forbidden_hex_VerdantMode", 1f)));
        VisualMaterials.register(VERDANT_RING, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.VERDANT_WEAVE, Map.of("forbidden_hex_VerdantMode", 2f)));
        VisualMaterials.register(VERDANT_MOTE, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.VERDANT_WEAVE, Map.of("forbidden_hex_VerdantMode", 3f)));
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}
