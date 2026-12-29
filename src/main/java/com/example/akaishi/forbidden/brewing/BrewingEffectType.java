package com.example.akaishi.forbidden.brewing;

import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 101 种酿造效果基础数值表（从 {@code data/forbidden_hex/engine/brewing_effects.json} 加载）。 */
public enum BrewingEffectType {
    GLOWING, SNOW_TRAIL, GROWTH, OVERGROWTH, DYE, EXTINGUISH, SWIM_SPEED, CRUSH, DISPEL,
    LAVA_REPULSION, ABSORB_WATER, LINGERING_IMMUNITY, DRUNK, NOURISH, LEVITATION, WATER_WALKING,
    LUCK, JUMP_BOOST, SLOW_FALLING, WEB, THORNS, FROST, SMITE, REFLECTION, WITHER_PLANTS,
    POISON_COATING, LAUNCH, EROSION, KNOCKBACK, PLAGUE, TWILIGHT, ABSORPTION, RANDOM_TELEPORT, EXPLOSIVE,
    SPEED, SLOWNESS, STRENGTH, HEALING, HARMING, POISON, REGENERATION, FIRE_RESISTANCE, WATER_BREATHING,
    NIGHT_VISION, INVISIBILITY, WEAKNESS, TURTLE, BLINDNESS, SCORCH_TRAIL, BLEACH, IGNITE, SINKING,
    CONDENSE, FAMINE, HEAVY, FAST_FALLING, UNLUCK, ANTIDOTE, EPIDEMIC_GUARD, PULL, SHIELD_BREAK, ANCHOR,
    INERT, TENACITY, COLD_RESISTANCE, SOBRIETY, MENDING, PHOTOSENSITIVITY, CONCEALMENT, VISCOSITY, SLUMBER,
    HARDENING, BLOOD_RUSH, LIFESTEAL, WITHERING, DRUG_RESISTANCE, CONVULSIONS, BERSERK, SEDATION,
    HALLUCINATION, CHILLING_POISON, STRONG_HEART, BAD_BLOOD, BOILING_BLOOD, LUCIDITY, COLD_SUSCEPTIBILITY,
    DRUG_SENSITIVITY, DEFLAGRATION, EXTREME_COLD, FLOURISHING, BEWILDERMENT, GRAVITY_FIELD, THUNDER, RUST,
    PIERCING, HELLFIRE, CORROSION, PURGE_BENEFITS, SONIC_BURST, DELIRIUM, SINKING_WATER_ACCLIMATION;

    private record Spec(BrewingEffectType type, int cost, int seconds, int color) {}

    private static final Map<String, BrewingEffectType> BY_KEY = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(t -> t.key, Function.identity()));
    private static final ReloadableEngineTable<Map<BrewingEffectType, Spec>> TABLE = ReloadableEngineRegistry.register(
            "brewing_effects", "brewing_effects.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, false,
            (bytes, strict) -> buildSpecs(StartupTable.parse("brewing_effects.json", bytes,
                    values().length, BrewingEffectType::decode)),
            Map::size, null);

    private final String key = name().toLowerCase(Locale.ROOT);
    private final ResourceLocation id = new ResourceLocation("forbidden_hex", "brewing_" + key);

    private static Map<BrewingEffectType, Spec> buildSpecs(List<Spec> specs) {
        EnumMap<BrewingEffectType, Spec> map = new EnumMap<>(BrewingEffectType.class);
        for (Spec spec : specs) {
            map.put(spec.type(), spec);
        }
        if (map.size() != values().length) {
            throw new IllegalArgumentException("brewing_effects.json must define all " + values().length + " effects");
        }
        return Map.copyOf(map);
    }

    private static Spec decode(StartupTable.Row row) {
        BrewingEffectType type = BY_KEY.get(row.id());
        if (type == null) throw row.invalid("id", "unknown brewing effect");
        return new Spec(type, row.count("cost", 16), row.nonNegativeInt("seconds", 3600), row.hexColor("color"));
    }

    public int cost() { return TABLE.get().get(this).cost(); }
    public int color() { return TABLE.get().get(this).color(); }
    public ResourceLocation id() { return id; }
    public String translationKey() { return "effect.forbidden_hex." + id.getPath(); }
    public boolean instantaneous() { return TABLE.get().get(this).seconds() == 0; }
    public boolean harmful() {
        return switch (this) {
            case OVERGROWTH, DISPEL, LEVITATION, WEB, THORNS, FROST, SMITE, REFLECTION, POISON_COATING,
                    LAUNCH, EROSION, KNOCKBACK, PLAGUE, RANDOM_TELEPORT, EXPLOSIVE, SLOWNESS, HARMING,
                    POISON, WEAKNESS, BLINDNESS, SCORCH_TRAIL, IGNITE, SINKING, FAMINE, HEAVY,
                    FAST_FALLING, UNLUCK, PULL, SHIELD_BREAK, ANCHOR, PHOTOSENSITIVITY, VISCOSITY,
                    SLUMBER, WITHERING, CONVULSIONS, BERSERK, SEDATION, HALLUCINATION, CHILLING_POISON,
                    BAD_BLOOD, COLD_SUSCEPTIBILITY, DRUG_SENSITIVITY, DEFLAGRATION, EXTREME_COLD,
                    BEWILDERMENT, GRAVITY_FIELD, THUNDER, RUST, PIERCING, HELLFIRE, CORROSION,
                    PURGE_BENEFITS, SONIC_BURST, DELIRIUM -> true;
            default -> false;
        };
    }

    public int ticks(int strength, int multiplier) {
        int seconds = TABLE.get().get(this).seconds();
        int base = this == WEB ? (strength + 3) * 20 : Math.max(1, seconds * 20);
        if (instantaneous()) return 1;
        int cap = switch (this) {
            case LEVITATION, WEB -> 400;
            case BLINDNESS -> 600;
            case SLUMBER -> 200;
            case SEDATION -> 300;
            case CONVULSIONS -> 400;
            default -> Integer.MAX_VALUE;
        };
        return Math.min(cap, base * Math.max(1, Math.min(6, multiplier)));
    }

    public int ticks(int strength, int multiplier, boolean currentRules) {
        int legacyTicks = ticks(strength, multiplier);
        return !currentRules || instantaneous() ? legacyTicks : BrewingPotionData.strengthenedTicks(legacyTicks, strength);
    }

    public static Optional<BrewingEffectType> byId(String name) {
        ResourceLocation parsed = ResourceLocation.tryParse(name);
        if (parsed == null) return Optional.empty();
        for (BrewingEffectType type : values()) if (type.id.equals(parsed)) return Optional.of(type);
        return Optional.empty();
    }
}
