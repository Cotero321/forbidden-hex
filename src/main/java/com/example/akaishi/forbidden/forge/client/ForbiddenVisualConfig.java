package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.forbidden.visual.api.client.VisualSettings;
import net.minecraftforge.common.ForgeConfigSpec;

public final class ForbiddenVisualConfig {
    public static final ForgeConfigSpec.DoubleValue WAND_WHEEL_OPACITY;
    public static final ForgeConfigSpec.DoubleValue WAND_WHEEL_TOOLTIP_OPACITY;
    public static final ForgeConfigSpec.IntValue WAND_WHEEL_TOOLTIP_DELAY;
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue CINEMATICS_ENABLED;
    public static final ForgeConfigSpec.BooleanValue CINEMATICS_LETTERBOX;
    public static final ForgeConfigSpec.BooleanValue CINEMATICS_SUBTITLES;
    public static final ForgeConfigSpec.BooleanValue EMBER_GPU_OFFLOAD;
    public static final ForgeConfigSpec.IntValue EMBER_GPU_MAX_BATCH;
    public static final ForgeConfigSpec.BooleanValue BLADE_EXECUTION_CAMERA;
    public static final ForgeConfigSpec.BooleanValue PROJECTILE_TRAILS;
    public static final ForgeConfigSpec.BooleanValue BREWING_EFFECTS;
    public static final ForgeConfigSpec.BooleanValue AGAITOLOS_INTRO_SHAKE;
    public static final ForgeConfigSpec.BooleanValue AGAITOLOS_INTRO_BANNER;
    public static final ForgeConfigSpec.BooleanValue AGAITOLOS_ARENA_ATMOSPHERE;
    public static final ForgeConfigSpec.IntValue TRAIL_TICKS;
    public static final ForgeConfigSpec.IntValue MAX_TRAILS;
    public static final ForgeConfigSpec.IntValue MAX_BURSTS;
    public static final ForgeConfigSpec.IntValue PARTICLE_BUDGET;
    public static final ForgeConfigSpec.IntValue SPELL_PARTICLE_BUDGET;
    public static final ForgeConfigSpec.BooleanValue SPELL_CAMERA_FEEDBACK;
    public static final ForgeConfigSpec.BooleanValue WAND_TARGET_PREVIEW;
    public static final ForgeConfigSpec.BooleanValue SPELL_SOUNDS;
    public static final ForgeConfigSpec.DoubleValue SPELL_SOUND_VOLUME;
    public static final ForgeConfigSpec.IntValue SPELL_SOUND_VOICES;

    public static final ForgeConfigSpec.BooleanValue FORCE_VANILLA_RENDERING;
    public static final ForgeConfigSpec.BooleanValue ENERGY_SHADERS;
    public static final ForgeConfigSpec.BooleanValue SOFT_SOUL_RIBBONS;
    public static final ForgeConfigSpec.BooleanValue GRAVITY_SCENE_LENS;
    public static final ForgeConfigSpec.BooleanValue POST_EFFECTS;
    public static final ForgeConfigSpec.DoubleValue POST_STRENGTH;
    public static final ForgeConfigSpec.DoubleValue GLOW_STRENGTH;
    public static final ForgeConfigSpec.DoubleValue FLOW_SPEED;
    public static final ForgeConfigSpec.IntValue EFFECT_DISTANCE;
    public static final ForgeConfigSpec.IntValue DETAIL_DISTANCE;
    public static final ForgeConfigSpec.IntValue MAX_ACTIVE_EFFECTS;
    public static final ForgeConfigSpec.IntValue DETAIL_TIER;
    public static final ForgeConfigSpec.BooleanValue ADAPTIVE_DETAIL;
    public static final ForgeConfigSpec.DoubleValue WORLD_BUDGET_MS;
    public static final ForgeConfigSpec.BooleanValue GPU_PARTICLES;
    public static final ForgeConfigSpec.IntValue GPU_PARTICLE_MAX_COUNT;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("visuals");
        FORCE_VANILLA_RENDERING = builder.comment("Force vanilla visual render types and disable local post effects for unsupported shader loaders.")
                .define("forceVanillaRendering", false);
        ENERGY_SHADERS = builder.comment("Enable energy shaders, including post-composite rendering with shader packs.")
                .define("energyShaders", true);
        SOFT_SOUL_RIBBONS = builder.comment("Fade nearby familiar soul ribbons at solid intersections using a private depth copy.")
                .define("softSoulRibbons", false);
        GRAVITY_SCENE_LENS = builder.comment("Refract opaque world scenery around lens fields when custom client shaders are allowed.")
                .define("gravitySceneLens", true);
        POST_EFFECTS = builder.comment("Enable post effects registered by mods; post chains installed by other renderers always take priority.")
                .define("postEffects", true);
        POST_STRENGTH = builder.comment("Post-effect intensity multiplier; zero disables local post effects.")
                .defineInRange("postStrength", 1d, 0d, 1d);
        GLOW_STRENGTH = builder.defineInRange("glowStrength", 1.15d, 0.25d, 2d);
        FLOW_SPEED = builder.comment("Multiplier applied to material flow speeds; zero freezes UV movement.")
                .defineInRange("flowSpeed", 1d, 0d, 2d);
        EFFECT_DISTANCE = builder.comment("Blocks beyond which optional effects are not drawn.")
                .defineInRange("effectDistance", 64, 16, 128);
        DETAIL_DISTANCE = builder.comment("Distance at which optional rings and glyph details begin to reduce.")
                .defineInRange("detailDistance", 48, 16, 128);
        DETAIL_TIER = builder.comment("Decoration ceiling: 0 minimal, 1 reduced, 2 balanced, 3 full.")
                .defineInRange("detailTier", 3, 0, 3);
        ADAPTIVE_DETAIL = builder.comment("Adapt decoration to measured world layer cost below this ceiling.")
                .define("adaptiveDetail", false);
        WORLD_BUDGET_MS = builder.comment("Target milliseconds for this mod's world layers and scene optics combined.")
                .defineInRange("worldBudgetMillis", 2.5, 0.25, 16.0);
        MAX_ACTIVE_EFFECTS = builder.comment("Global cap on simultaneously active dispatcher-managed effects; 0 means unlimited (default).")
                .defineInRange("maxActiveEffects", 0, 0, 512);
        SPELL_CAMERA_FEEDBACK = builder.comment("Allow subtle nearby strong-spell camera impulses (maximum 0.3 degrees, five ticks, no screen flash).")
                .define("spellCameraFeedback", true);
        BLADE_EXECUTION_CAMERA = builder.comment("Show a short third-person cutaway on your successful Eikalandu execution.",
                        "Change perspective during the shot to skip it. Disabling the camera preserves the attack and effects.")
                .define("bladeExecutionCamera", true);
        WAND_TARGET_PREVIEW = builder.comment("Draw faint red outlines for visible targets of the held wand spell.")
                .define("wandTargetPreview", true);
        PROJECTILE_TRAILS = builder.comment("Draw fading ribbons along actual projectile positions.")
                .define("projectileTrails", true);
        BREWING_EFFECTS = builder.comment("Draw brewing bottle auras, impact ripples and lingering mist.")
                .define("brewingEffects", true);
        AGAITOLOS_INTRO_SHAKE = builder.comment("Short camera shake when Agaitolos lands during her entrance (pitch/yaw only, fades in 0.6 s).")
                .define("agaitolosIntroShake", true);
        AGAITOLOS_INTRO_BANNER = builder.comment("Show the name banner at the end of the Agaitolos entrance.")
                .define("agaitolosIntroBanner", true);
        AGAITOLOS_ARENA_ATMOSPHERE = builder.comment("Darken and close in the fog near an engaged Agaitolos (client fog only, no block changes).")
                .define("agaitolosArenaAtmosphere", true);
        TRAIL_TICKS = builder.defineInRange("trailTicks", 10, 2, 24);
        MAX_TRAILS = builder.defineInRange("maxTrails", 64, 0, 128);
        MAX_BURSTS = builder.defineInRange("maxBursts", 32, 0, 128);
        PARTICLE_BUDGET = builder.comment("Maximum extra brewing particles per client tick; vanilla particle settings also apply.")
                .defineInRange("particleBudget", 48, 0, 128);
        SPELL_PARTICLE_BUDGET = builder.comment("Maximum extra spell decoration particles per client tick; the server spell result is unchanged.")
                .defineInRange("spellParticleBudget", 64, 0, 192);
        GPU_PARTICLES = builder.comment("Enable OpenGL 4.3 Compute + Indirect Draw GPU particles with curl turbulence and force fields when supported.")
                .define("gpuParticles", true);
        GPU_PARTICLE_MAX_COUNT = builder.comment("Resident GPU particle pool capacity (4096-65536). Uses ~84 bytes of VRAM per slot.")
                .defineInRange("gpuParticleMaxCount", 32768, 4096, 65536);
        builder.pop();
        builder.push("audio");
        SPELL_SOUNDS = builder.define("spellSounds", true);
        SPELL_SOUND_VOLUME = builder.comment("Spell effects also respect the vanilla Players sound category.")
                .defineInRange("spellVolume", 0.8d, 0d, 1d);
        SPELL_SOUND_VOICES = builder.comment("Maximum simultaneous spell sound layers, including loops and tails.")
                .defineInRange("maxSpellVoices", 32, 4, 64);
        builder.pop();
        builder.push("wandWheel");
        WAND_WHEEL_OPACITY = builder.comment("Background opacity; icons and text remain opaque.")
                .defineInRange("backgroundOpacity", 0.55d, 0.1d, 1d);
        WAND_WHEEL_TOOLTIP_OPACITY = builder.defineInRange("tooltipOpacity", 0.9d, 0.1d, 1d);
        WAND_WHEEL_TOOLTIP_DELAY = builder.comment("Hover delay in milliseconds.")
                .defineInRange("tooltipDelayMs", 200, 0, 2000);
        builder.pop();
        builder.push("cinematics");
        CINEMATICS_ENABLED = builder.define("enabled", true);
        CINEMATICS_LETTERBOX = builder.define("letterbox", true);
        CINEMATICS_SUBTITLES = builder.define("subtitles", true);
        builder.pop();
        builder.push("compute");
        EMBER_GPU_OFFLOAD = builder.comment("Offload Ember dimension terrain density lattice computation to OpenGL 4.3 FP64 compute shaders when supported by the GPU driver.")
                .define("emberGpuOffload", true);
        EMBER_GPU_MAX_BATCH = builder.comment("Maximum Ember chunks coalesced into one GPU compute dispatch batch (4-32).")
                .defineInRange("emberGpuMaxBatchSize", 16, 4, 32);
        builder.pop();
        SPEC = builder.build();
    }

    public static final VisualSettings SETTINGS = new VisualSettings() {
        @Override public boolean forceVanillaRendering() { return FORCE_VANILLA_RENDERING.get(); }
        @Override public boolean energyShaders() { return ENERGY_SHADERS.get(); }
        @Override public boolean gravitySceneLens() { return GRAVITY_SCENE_LENS.get(); }
        @Override public boolean postEffects() { return POST_EFFECTS.get(); }
        @Override public double postStrength() { return POST_STRENGTH.get(); }
        @Override public double glowStrength() { return GLOW_STRENGTH.get(); }
        @Override public double flowSpeed() { return FLOW_SPEED.get(); }
        @Override public int effectDistance() { return EFFECT_DISTANCE.get(); }
        @Override public int detailDistance() { return DETAIL_DISTANCE.get(); }
        @Override public int detailTier() { return DETAIL_TIER.get(); }
        @Override public boolean adaptiveDetail() { return ADAPTIVE_DETAIL.get(); }
        @Override public double worldBudgetMillis() { return WORLD_BUDGET_MS.get(); }
        @Override public int maxActiveEffects() { return MAX_ACTIVE_EFFECTS.get(); }
        @Override public boolean gpuParticles() { return GPU_PARTICLES.get(); }
        @Override public int gpuParticleMaxCount() { return GPU_PARTICLE_MAX_COUNT.get(); }
    };

    private ForbiddenVisualConfig() { }
}
