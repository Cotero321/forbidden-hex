package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 64 条远古法术静态数值定义（从 {@code data/forbidden_hex/engine/ancient_spells.json} 加载）。 */
public enum AncientSpell {
    UNDEAD_BANE, ARTHROPOD_BANE, HOMING_MISSILES, ICE_ARROW, ANTIDOTE, FLOATING_LIGHT, REPULSE, PULL,
    ARMOR_SPLINTER, BIND_FEET, MEND, ECHO_SCOUT, KINDLE, FROST_BRIDGE, WALL_CRAWL, TRACKING_MARK,

    SONIC_BOOM, TEMPORARY_ENCHANT, STUPEFY, FLAME_BREATH, CHAIN_LIGHTNING, FROST_TRAP, BLINK, LIFE_SIPHON,
    SWAP, SILENCE, SHIELD_SPLINTER, COUNTER_SIGIL, DISARM, WIND_SCREEN, PURGE_FIELD, RESCUE_HAND,

    SELF_BURST, VEX_SUMMON, DRAGON_BOMB, WITHER_BOMB, CORE_ERUPTION, TREASURE_SIGHT, ORBITING_WARD, THUNDERCLOUD,
    MAGMA_RIFT, SOUL_ANCHOR, SOUL_CHAIN, HEALING_BANE, BULWARK, GOLDEN_STASIS, SAVING_SIGIL, HEALING_FIELD,

    ULTIMATE_FLASH, COMBAT_STANCE, METEOR, GRAVITY_WELL, SANCTUARY, GREATER_HEAL, DEATH_MARK, MIRROR_WARD,
    KILLING_CURSE, IMPERIUS, TORMENT, SOUL_PRISON, ARCANE_STORM, FRENZY_WAVE, DISINTEGRATION_RAY, REBIRTH;

    private record Spec(AncientSpell spell, int tier, MagicSource source, String ink, String effectProfile,
                        int price, int cooldownSeconds, int minimumCooldownSeconds) {}

    private static final Map<String, AncientSpell> BY_ID = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(AncientSpell::id, Function.identity()));
    private static final ReloadableEngineTable<Map<AncientSpell, Spec>> TABLE = ReloadableEngineRegistry.register(
            "ancient_spells", "ancient_spells.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, false,
            (bytes, strict) -> buildSpecs(StartupTable.parse("ancient_spells.json", bytes,
                    values().length, AncientSpell::decode)),
            Map::size, null);

    private final String id = name().toLowerCase(Locale.ROOT);

    private static Map<AncientSpell, Spec> buildSpecs(List<Spec> specs) {
        EnumMap<AncientSpell, Spec> map = new EnumMap<>(AncientSpell.class);
        for (Spec spec : specs) {
            if (!MagicInkTable.order().contains(spec.ink())) {
                throw new IllegalArgumentException("Unknown ink '" + spec.ink()
                        + "' in ancient_spells.json for " + spec.spell().id());
            }
            map.put(spec.spell(), spec);
        }
        if (map.size() != values().length) {
            throw new IllegalArgumentException("ancient_spells.json must define all " + values().length + " spells");
        }
        return Map.copyOf(map);
    }

    private static Spec decode(StartupTable.Row row) {
        AncientSpell spell = BY_ID.get(row.id());
        if (spell == null) throw row.invalid("id", "unknown ancient spell");
        int tier = row.count("tier", 4);
        MagicSource source = row.choice("source", MagicSource.class);
        String ink = row.text("ink");
        String effectProfile = "forbidden_hex:word_" + row.text("effect_profile");
        int price = row.count("price", 10000);
        int cooldownSeconds = row.count("cooldown_seconds", 3600);
        int minimumCooldownSeconds = row.count("minimum_cooldown_seconds", 3600);
        if (minimumCooldownSeconds > cooldownSeconds) {
            throw row.invalid("minimum_cooldown_seconds", "exceeds cooldown_seconds " + cooldownSeconds);
        }
        return new Spec(spell, tier, source, ink, effectProfile, price, cooldownSeconds, minimumCooldownSeconds);
    }

    public static AncientSpell byId(String id) { return BY_ID.get(id); }
    public String id() { return id; }
    public int tier() { return TABLE.get().get(this).tier(); }
    public MagicSource source() { return TABLE.get().get(this).source(); }
    public String ink() { return TABLE.get().get(this).ink(); }
    public String effectProfile() { return TABLE.get().get(this).effectProfile(); }
    public int price() { return TABLE.get().get(this).price(); }
    public int cooldownTicks() { return TABLE.get().get(this).cooldownSeconds() * 20; }
    public int minimumCooldownTicks() { return TABLE.get().get(this).minimumCooldownSeconds() * 20; }
    /** Fixed, aimed surface range for persistent fields. Other delivery types return zero. */
    public double aimedFieldRange() {
        return switch (this) {
            case FROST_TRAP, HEALING_FIELD -> 12;
            case CORE_ERUPTION, TORMENT -> 16;
            case GRAVITY_WELL -> 18;
            case THUNDERCLOUD -> 20;
            case METEOR -> 24;
            default -> 0;
        };
    }

    /** Fixed range to the initial aimed target. Dynamic ranges and other targeting rules are excluded. */
    public double aimedTargetRange() {
        return switch (this) {
            case REPULSE, PULL -> 10;
            case ARMOR_SPLINTER -> 14;
            case CHAIN_LIGHTNING -> 16;
            case DEATH_MARK -> 18;
            case ARCANE_STORM -> 20;
            case TRACKING_MARK -> 24;
            case SHIELD_SPLINTER -> 8;
            default -> 0;
        };
    }

    public boolean channel() { return this == FLAME_BREATH || this == LIFE_SIPHON || this == DISINTEGRATION_RAY; }
    public String translationKey() { return "spell.forbidden_hex.ancient." + id; }
}
