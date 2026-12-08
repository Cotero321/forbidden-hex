package com.example.akaishi.forbidden.ritual;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class ManuscriptRites {
    private record Entry(RitualCategory category, ManuscriptRite handler) {}
    private static final Map<String, Entry> ENTRIES;
    static {
        var entries = new LinkedHashMap<String, Entry>();
        var white = new Entry(RitualCategory.OVERWORLD, new WhiteRituals());
        entries.put("white_change_moon_phase", white);
        entries.put("white_skip_day", white);
        entries.put("white_call_blood_moon", white);
        entries.put("white_change_biome", white);
        entries.put("white_call_ore", white);
        entries.put("white_waystone_bearings", white);
        entries.put("white_hasten_growth", white);
        entries.put("white_hasten_breeding", white);
        entries.put("white_call_animals", white);
        entries.put("white_restore_sanity", white);
        entries.put("white_restore_mana", white);
        entries.put("white_local_haste", white);
        entries.put("white_local_slow", white);
        entries.put("white_dimension_haste", white);
        entries.put("white_dimension_slow", white);
        var red = new Entry(RitualCategory.NETHER, new InfernalRituals());
        entries.put("red_blood_to_mana", red);
        entries.put("red_sanity_wager", red);
        entries.put("red_death_pact", red);
        entries.put("red_soul_harvest", red);
        entries.put("red_flame_ward", red);
        entries.put("red_ember_rain", red);
        entries.put("red_scorched_ground", red);
        entries.put("red_summon_wraith", red);
        entries.put("red_soul_subjugate", red);
        entries.put("red_call_wither_skeleton", red);
        entries.put("red_meteor_strike", red);
        var ender = new Entry(RitualCategory.END, new EnderRituals());
        entries.put("ender_waystone_migration", ender);
        entries.put("ender_self_warp", ender);
        entries.put("ender_dimension_gate", ender);
        entries.put("ender_fall_recall", ender);
        entries.put("ender_phase_body", ender);
        entries.put("ender_void_veil", ender);
        entries.put("ender_void_repulse", ender);
        entries.put("ender_void_excavate", ender);
        entries.put("ender_call_shulker", ender);
        entries.put("ender_levitation_field", ender);
        ENTRIES = Collections.unmodifiableMap(entries);
    }

    private ManuscriptRites() {}

    public static Set<String> ids() { return ENTRIES.keySet(); }
    public static RitualCategory category(String type) { return ENTRIES.get(type).category(); }
    static ManuscriptRite handler(String type) { return ENTRIES.get(type).handler(); }
}
