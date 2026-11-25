package com.example.akaishi.forbidden.ritual;

import java.util.Locale;

/** 稳固物特性标签。仪式可按特性给成功率加成或扣除（文档 §3、§6）。 */
public enum RitualTrait {
    LIGHT, FLAME, WATER, BONE, PLANT, CRYSTAL, METAL, SOUND, TIME, EYE, VESSEL;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
