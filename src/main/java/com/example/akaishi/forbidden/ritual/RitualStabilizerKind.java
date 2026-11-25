package com.example.akaishi.forbidden.ritual;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * 15 种自制稳固物（每大类 5 种，含 1 个基础石墩），见 docs/ritual-altar-structure.md §5。
 * 方块注册名 = forbidden_hex_ritual_ + {@link #id()}。
 * body 是底板之上主体的碰撞盒 {x1,y1,z1,x2,y2,z2}（像素，0..16）。
 */
public enum RitualStabilizerKind {
    OBSIDIAN_PLINTH(RitualCategory.NETHER, true, new int[]{4, 2, 4, 12, 6, 12}),
    SOUL_CANDLE_CLUSTER(RitualCategory.NETHER, false, new int[]{4, 2, 4, 12, 9, 12}, RitualTrait.LIGHT, RitualTrait.FLAME),
    SLAG_CRUCIBLE(RitualCategory.NETHER, false, new int[]{3, 2, 3, 13, 8, 13}, RitualTrait.FLAME, RitualTrait.VESSEL),
    HANGING_LANTERN(RitualCategory.NETHER, false, new int[]{6, 2, 6, 10, 16, 10}, RitualTrait.LIGHT, RitualTrait.METAL),
    FANG_CAGE(RitualCategory.NETHER, false, new int[]{4, 2, 4, 12, 10, 12}, RitualTrait.BONE, RitualTrait.LIGHT),

    PURPUR_PLINTH(RitualCategory.END, true, new int[]{4, 2, 4, 12, 6, 12}),
    STARSAND_HOURGLASS(RitualCategory.END, false, new int[]{5, 2, 5, 11, 13, 11}, RitualTrait.TIME, RitualTrait.CRYSTAL),
    VOID_EYE(RitualCategory.END, false, new int[]{4, 2, 4, 12, 13, 12}, RitualTrait.EYE),
    INVERTED_END_CANDLE(RitualCategory.END, false, new int[]{6, 2, 6, 10, 14, 10}, RitualTrait.LIGHT, RitualTrait.FLAME),
    AMETHYST_BLOOM(RitualCategory.END, false, new int[]{4, 2, 4, 12, 11, 12}, RitualTrait.CRYSTAL, RitualTrait.LIGHT),

    MOSS_PLINTH(RitualCategory.OVERWORLD, true, new int[]{4, 2, 4, 12, 6, 12}),
    BEESWAX_CANDLE(RitualCategory.OVERWORLD, false, new int[]{5, 2, 5, 11, 9, 11}, RitualTrait.LIGHT, RitualTrait.FLAME),
    SEED_JAR(RitualCategory.OVERWORLD, false, new int[]{4, 2, 4, 12, 10, 12}, RitualTrait.PLANT, RitualTrait.VESSEL),
    BONE_BELL(RitualCategory.OVERWORLD, false, new int[]{3, 2, 3, 13, 14, 13}, RitualTrait.BONE, RitualTrait.SOUND),
    WATER_BASIN(RitualCategory.OVERWORLD, false, new int[]{2, 2, 2, 14, 6, 14}, RitualTrait.WATER, RitualTrait.VESSEL);

    private final String id;
    private final RitualCategory category;
    private final boolean base;
    private final int[] body;
    private final Set<RitualTrait> traits;

    RitualStabilizerKind(RitualCategory category, boolean base, int[] body, RitualTrait... traits) {
        this.id = name().toLowerCase(Locale.ROOT);
        this.category = category;
        this.base = base;
        this.body = body;
        this.traits = traits.length == 0 ? EnumSet.noneOf(RitualTrait.class) : EnumSet.copyOf(java.util.List.of(traits));
    }

    public String id() {
        return id;
    }

    public RitualCategory category() {
        return category;
    }

    /** 基础石墩：无特性，只提供通用加成。 */
    public boolean isBase() {
        return base;
    }

    public int[] body() {
        return body.clone();
    }

    public Set<RitualTrait> traits() {
        return java.util.Collections.unmodifiableSet(traits);
    }

    public boolean has(RitualTrait trait) {
        return traits.contains(trait);
    }

    public String blockName() {
        return "forbidden_hex_ritual_" + id;
    }
}
