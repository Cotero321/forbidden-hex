package com.example.akaishi.forbidden.ritual;

import net.minecraft.util.StringRepresentable;

/** 仪式三大类。只是风格分类，与维度无关；粉笔色即大类色（见 docs/ritual-altar-structure.md §10）。 */
public enum RitualCategory implements StringRepresentable {
    NETHER("nether", 0xA8432A),
    END("end", 0x3FA7A0),
    OVERWORLD("overworld", 0xE9DFC9);

    private final String id;
    private final int rgb;

    RitualCategory(String id, int rgb) {
        this.id = id;
        this.rgb = rgb;
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    public String id() {
        return id;
    }

    public int rgb() {
        return rgb;
    }
}
