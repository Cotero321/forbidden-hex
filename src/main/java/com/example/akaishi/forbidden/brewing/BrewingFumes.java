package com.example.akaishi.forbidden.brewing;

import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 36 种酿造烟气声明表（从 {@code data/forbidden_hex/engine/brewing_fumes.json} 加载）。 */
public final class BrewingFumes {
    private static final int EXPECTED_FUMES = 36;
    private static final int DEFAULT_COLOR = 0xB4C0C8;

    public static final ResourceLocation EARTH_BREATH = id("earth_breath");
    public static final ResourceLocation WINTER_BREATH = id("winter_breath");
    public static final ResourceLocation DAWN_BREATH = id("dawn_breath");
    public static final ResourceLocation VITALITY_BREATH = id("vitality_breath");
    public static final ResourceLocation SUN_BREATH = id("sun_breath");
    public static final ResourceLocation GLOOM_BREATH = id("gloom_breath");
    public static final ResourceLocation SWAMP_BREATH = id("swamp_breath");
    public static final ResourceLocation DREAM_BREATH = id("dream_breath");
    public static final ResourceLocation WHITE_THORN_BREATH = id("white_thorn_breath");
    public static final ResourceLocation RED_VEIN_BREATH = id("red_vein_breath");
    public static final ResourceLocation BLOODWOOD_BREATH = id("bloodwood_breath");
    public static final ResourceLocation UNDERPASS_BREATH = id("underpass_breath");
    public static final ResourceLocation WATER_MIRROR_BREATH = id("water_mirror_breath");
    public static final ResourceLocation SHRIEK_BREATH = id("shriek_breath");
    public static final ResourceLocation MADNESS_BREATH = id("madness_breath");
    public static final ResourceLocation CHARM_BREATH = id("charm_breath");
    public static final ResourceLocation HALLUCINATION_BREATH = id("hallucination_breath");
    public static final ResourceLocation FROST_POISON_BREATH = id("frost_poison_breath");
    public static final ResourceLocation HEARTBEAT_BREATH = id("heartbeat_breath");
    public static final ResourceLocation CURSE_BREATH = id("curse_breath");
    public static final ResourceLocation HEAT_BREATH = id("heat_breath");
    public static final ResourceLocation BRIGHT_BREATH = id("bright_breath");
    public static final ResourceLocation EVIL_BREATH = id("evil_breath");
    public static final ResourceLocation DEFLAGRATION_BREATH = id("deflagration_breath");
    public static final ResourceLocation EXTREME_COLD_BREATH = id("extreme_cold_breath");
    public static final ResourceLocation FLOURISHING_BREATH = id("flourishing_breath");
    public static final ResourceLocation BEWILDERMENT_BREATH = id("bewilderment_breath");
    public static final ResourceLocation GRAVITY_BREATH = id("gravity_breath");
    public static final ResourceLocation THUNDER_BREATH = id("thunder_breath");
    public static final ResourceLocation RUST_BREATH = id("rust_breath");
    public static final ResourceLocation PIERCING_BREATH = id("piercing_breath");
    public static final ResourceLocation HELLFIRE_BREATH = id("hellfire_breath");
    public static final ResourceLocation CORROSION_BREATH = id("corrosion_breath");
    public static final ResourceLocation PURGE_BREATH = id("purge_breath");
    public static final ResourceLocation SONIC_BREATH = id("sonic_breath");
    public static final ResourceLocation DELIRIUM_BREATH = id("delirium_breath");

    private enum Category { STANDARD, EVIL, REFINED }

    private record Entry(ResourceLocation id, Category category, BrewingEffectType effect, int color) {}

    private record Tables(List<ResourceLocation> nonEvil, List<ResourceLocation> refined, Set<ResourceLocation> allowed,
                          Map<ResourceLocation, BrewingEffectType> effects, Map<ResourceLocation, Integer> colors) {}

    private static volatile List<ResourceLocation> builtinNonEvil;
    private static volatile List<ResourceLocation> builtinRefined;

    private static final ReloadableEngineTable<Tables> TABLE = ReloadableEngineRegistry.register(
            "brewing_fumes", "brewing_fumes.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, false,
            (bytes, strict) -> buildTables(StartupTable.parse("brewing_fumes.json", bytes,
                    EXPECTED_FUMES, BrewingFumes::decode), strict),
            tables -> tables.nonEvil().size() + tables.refined().size() + 1, null);

    public static final List<ResourceLocation> REFINED = TABLE.builtin().refined();
    public static final List<ResourceLocation> NON_EVIL = TABLE.builtin().nonEvil();
    private static final Set<ResourceLocation> ALLOWED = TABLE.builtin().allowed();

    private BrewingFumes() { }

    private static Tables buildTables(List<Entry> entries, boolean strict) {
        List<ResourceLocation> nonEvil = new ArrayList<>();
        List<ResourceLocation> refined = new ArrayList<>();
        Map<ResourceLocation, BrewingEffectType> effects = new LinkedHashMap<>();
        Map<ResourceLocation, Integer> colors = new LinkedHashMap<>();
        boolean sawEvil = false;
        for (Entry entry : entries) {
            switch (entry.category()) {
                case STANDARD -> {
                    nonEvil.add(entry.id());
                    effects.put(entry.id(), entry.effect());
                    colors.put(entry.id(), entry.color());
                }
                case EVIL -> {
                    if (!EVIL_BREATH.equals(entry.id())) {
                        throw new IllegalArgumentException("Unexpected EVIL fume id " + entry.id());
                    }
                    sawEvil = true;
                    colors.put(entry.id(), entry.color());
                }
                case REFINED -> {
                    refined.add(entry.id());
                    effects.put(entry.id(), entry.effect());
                    if (entry.color() >= 0) colors.put(entry.id(), entry.color());
                }
            }
        }
        if (!sawEvil) throw new IllegalArgumentException("Missing evil_breath in brewing_fumes.json");
        List<ResourceLocation> immutableNonEvil = List.copyOf(nonEvil);
        List<ResourceLocation> immutableRefined = List.copyOf(refined);
        if (strict) {
            builtinNonEvil = immutableNonEvil;
            builtinRefined = immutableRefined;
        } else if (builtinNonEvil != null && (!immutableNonEvil.equals(builtinNonEvil)
                || !immutableRefined.equals(builtinRefined))) {
            throw new IllegalArgumentException("brewing_fumes.json override must keep exact 36 built-in fume IDs, categories, and order");
        }
        return new Tables(immutableNonEvil, immutableRefined, Set.copyOf(immutableNonEvil),
                Map.copyOf(effects), Map.copyOf(colors));
    }

    private static Entry decode(StartupTable.Row row) {
        ResourceLocation id = row.location("id");
        Category category = row.choice("category", Category.class);
        return switch (category) {
            case STANDARD -> new Entry(id, category, row.choice("effect", BrewingEffectType.class), row.hexColor("color"));
            case EVIL -> new Entry(id, category, null, row.hexColor("color"));
            case REFINED -> new Entry(id, category, row.choice("effect", BrewingEffectType.class),
                    row.optionalHexColor("color", -1));
        };
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("forbidden_hex", path);
    }

    public static boolean isAllowed(ResourceLocation kind) {
        return kind != null && (EVIL_BREATH.equals(kind) || ALLOWED.contains(kind) || REFINED.contains(kind));
    }

    public static boolean isNonEvil(ResourceLocation kind) {
        return kind != null && (ALLOWED.contains(kind) || REFINED.contains(kind));
    }

    public static BrewingEffectType effect(ResourceLocation kind) {
        return kind == null ? null : TABLE.get().effects().get(kind);
    }

    public static int color(ResourceLocation kind) {
        if (kind == null) return DEFAULT_COLOR;
        Tables tables = TABLE.get();
        Integer explicit = tables.colors().get(kind);
        if (explicit != null) return explicit;
        if (REFINED.contains(kind)) {
            BrewingEffectType eff = tables.effects().get(kind);
            if (eff != null) return eff.color();
        }
        return DEFAULT_COLOR;
    }

    public static ResourceLocation randomNonEvil(RandomSource random) {
        return NON_EVIL.get(random.nextInt(NON_EVIL.size()));
    }
}
