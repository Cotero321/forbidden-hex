package com.example.akaishi.forbidden.forge.client;

import net.minecraftforge.common.ForgeConfigSpec;

public final class ForbiddenVisualConfig {
    public static final ForgeConfigSpec.DoubleValue WAND_WHEEL_OPACITY;
    public static final ForgeConfigSpec.DoubleValue WAND_WHEEL_TOOLTIP_OPACITY;
    public static final ForgeConfigSpec.IntValue WAND_WHEEL_TOOLTIP_DELAY;
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue CINEMATICS_ENABLED;
    public static final ForgeConfigSpec.BooleanValue CINEMATICS_LETTERBOX;
    public static final ForgeConfigSpec.BooleanValue CINEMATICS_SUBTITLES;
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

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("visuals");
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
        com.example.akaishi.forbidden.forge.client.codex.CodexPaperPreferences.define(builder);
        SPEC = builder.build();
    }

    private ForbiddenVisualConfig() { }
}
