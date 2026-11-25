package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.magic.table.MagicSource;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public enum AncientSpell {
    UNDEAD_BANE("undead_bane", 1, MagicSource.WHITE, "yao", "ward", 95, 20, 14),
    ARTHROPOD_BANE("arthropod_bane", 1, MagicSource.LIFE, "man", "ward", 90, 20, 14),
    HOMING_MISSILES("homing_missiles", 1, MagicSource.DARK, "hun", "strike", 90, 4, 1),
    ICE_ARROW("ice_arrow", 1, MagicSource.DARK, "yuan", "strike", 95, 6, 2),
    ANTIDOTE("antidote", 1, MagicSource.LIFE, "man", "cleanse", 65, 12, 4),
    FLOATING_LIGHT("floating_light", 1, MagicSource.WHITE, "yao", "ward", 45, 3, 1),
    REPULSE("repulse", 1, MagicSource.DARK, "ju", "push", 75, 5, 2),
    PULL("pull", 1, MagicSource.DARK, "ju", "pull", 75, 6, 2),
    ARMOR_SPLINTER("armor_splinter", 1, MagicSource.DARK, "rang", "weaken", 115, 8, 3),
    BIND_FEET("bind_feet", 1, MagicSource.SAN, "man", "bind", 85, 8, 4),
    MEND("mend", 1, MagicSource.LIFE, "man", "heal", 100, 12, 6),
    ECHO_SCOUT("echo_scout", 1, MagicSource.SAN, "ju", "ward", 85, 12, 5),
    KINDLE("kindle", 1, MagicSource.DARK, "chi", "strike", 60, 4, 1),
    FROST_BRIDGE("frost_bridge", 1, MagicSource.WHITE, "yuan", "ward", 90, 10, 4),
    WALL_CRAWL("wall_crawl", 1, MagicSource.LIFE, "man", "ward", 95, 18, 10),
    TRACKING_MARK("tracking_mark", 1, MagicSource.SAN, "xu", "ward", 85, 8, 3),

    SONIC_BOOM("sonic_boom", 2, MagicSource.DARK, "ju", "strike", 145, 8, 2),
    TEMPORARY_ENCHANT("temporary_enchant", 2, MagicSource.WHITE, "xu", "ward", 175, 20, 12),
    STUPEFY("stupefy", 2, MagicSource.SAN, "xing", "bind", 190, 12, 6),
    FLAME_BREATH("flame_breath", 2, MagicSource.DARK, "chi", "strike", 80, 12, 3),
    CHAIN_LIGHTNING("chain_lightning", 2, MagicSource.DARK, "ju", "strike", 220, 10, 3),
    FROST_TRAP("frost_trap", 2, MagicSource.WHITE, "yuan", "bind", 150, 12, 4),
    BLINK("blink", 2, MagicSource.SAN, "ju", "push", 145, 10, 3),
    LIFE_SIPHON("life_siphon", 2, MagicSource.LIFE, "man", "siphon", 60, 12, 3),
    SWAP("swap", 2, MagicSource.SAN, "xu", "pull", 230, 18, 6),
    SILENCE("silence", 2, MagicSource.SAN, "xu", "bind", 175, 14, 6),
    SHIELD_SPLINTER("shield_splinter", 2, MagicSource.DARK, "rang", "strike", 235, 16, 6),
    COUNTER_SIGIL("counter_sigil", 2, MagicSource.WHITE, "xu", "strike", 185, 18, 8),
    DISARM("disarm", 2, MagicSource.SAN, "xu", "bind", 195, 14, 6),
    WIND_SCREEN("wind_screen", 2, MagicSource.WHITE, "ju", "ward", 190, 20, 10),
    PURGE_FIELD("purge_field", 2, MagicSource.WHITE, "yao", "cleanse", 170, 18, 8),
    RESCUE_HAND("rescue_hand", 2, MagicSource.WHITE, "ju", "pull", 175, 18, 8),

    SELF_BURST("self_burst", 3, MagicSource.DARK, "chi", "strike", 285, 25, 10),
    VEX_SUMMON("vex_summon", 3, MagicSource.DARK, "an", "strike", 430, 30, 10),
    DRAGON_BOMB("dragon_bomb", 3, MagicSource.DARK, "an", "strike", 370, 16, 6),
    WITHER_BOMB("wither_bomb", 3, MagicSource.DARK, "shi", "strike", 420, 18, 6),
    CORE_ERUPTION("core_eruption", 3, MagicSource.DARK, "rang", "strike", 370, 20, 6),
    TREASURE_SIGHT("treasure_sight", 3, MagicSource.SAN, "rang", "ward", 250, 45, 25),
    ORBITING_WARD("orbiting_ward", 3, MagicSource.WHITE, "xu", "ward", 430, 30, 18),
    THUNDERCLOUD("thundercloud", 3, MagicSource.DARK, "ju", "strike", 395, 24, 10),
    MAGMA_RIFT("magma_rift", 3, MagicSource.DARK, "chi", "strike", 440, 22, 8),
    SOUL_ANCHOR("soul_anchor", 3, MagicSource.SAN, "xu", "bind", 270, 24, 10),
    SOUL_CHAIN("soul_chain", 3, MagicSource.SAN, "xing", "bind", 500, 28, 12),
    HEALING_BANE("healing_bane", 3, MagicSource.DARK, "shi", "weaken", 350, 24, 10),
    BULWARK("bulwark", 3, MagicSource.WHITE, "rang", "ward", 400, 24, 12),
    GOLDEN_STASIS("golden_stasis", 3, MagicSource.WHITE, "xu", "ward", 435, 40, 25),
    SAVING_SIGIL("saving_sigil", 3, MagicSource.SAN, "xu", "ward", 115, 30, 20),
    HEALING_FIELD("healing_field", 3, MagicSource.LIFE, "man", "heal", 390, 30, 15),

    ULTIMATE_FLASH("ultimate_flash", 4, MagicSource.WHITE, "yao", "strike", 690, 24, 8),
    COMBAT_STANCE("combat_stance", 4, MagicSource.SAN, "xu", "strike", 580, 45, 25),
    METEOR("meteor", 4, MagicSource.DARK, "chi", "strike", 980, 45, 15),
    GRAVITY_WELL("gravity_well", 4, MagicSource.DARK, "yuan", "pull", 750, 40, 12),
    SANCTUARY("sanctuary", 4, MagicSource.WHITE, "yao", "ward", 630, 40, 15),
    GREATER_HEAL("greater_heal", 4, MagicSource.LIFE, "yao", "heal", 580, 30, 10),
    DEATH_MARK("death_mark", 4, MagicSource.DARK, "an", "strike", 550, 40, 16),
    MIRROR_WARD("mirror_ward", 4, MagicSource.WHITE, "xu", "ward", 580, 35, 12),
    KILLING_CURSE("killing_curse", 4, MagicSource.SAN, "xing", "strike", 950, 60, 30),
    IMPERIUS("imperius", 4, MagicSource.SAN, "xing", "bind", 680, 40, 20),
    TORMENT("torment", 4, MagicSource.SAN, "xing", "strike", 620, 20, 8),
    SOUL_PRISON("soul_prison", 4, MagicSource.DARK, "an", "strike", 850, 40, 20),
    ARCANE_STORM("arcane_storm", 4, MagicSource.DARK, "ju", "strike", 780, 35, 15),
    FRENZY_WAVE("frenzy_wave", 4, MagicSource.SAN, "hun", "bind", 760, 45, 20),
    DISINTEGRATION_RAY("disintegration_ray", 4, MagicSource.SAN, "xing", "strike", 200, 35, 15),
    REBIRTH("rebirth", 4, MagicSource.WHITE, "yao", "ward", 1500, 600, 300);

    private static final Map<String, AncientSpell> BY_ID = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(AncientSpell::id, Function.identity()));

    private final String id;
    private final int tier;
    private final MagicSource source;
    private final String ink;
    private final String effectProfile;
    private final int price;
    private final int cooldownSeconds;
    private final int minimumCooldownSeconds;

    AncientSpell(String id, int tier, MagicSource source, String ink, String effectProfile, int price,
                 int cooldownSeconds, int minimumCooldownSeconds) {
        this.id = id;
        this.tier = tier;
        this.source = source;
        this.ink = ink;
        this.effectProfile = "forbidden_hex:word_" + effectProfile;
        this.price = price;
        this.cooldownSeconds = cooldownSeconds;
        this.minimumCooldownSeconds = minimumCooldownSeconds;
    }

    public static AncientSpell byId(String id) { return BY_ID.get(id); }
    public String id() { return id; }
    public int tier() { return tier; }
    public MagicSource source() { return source; }
    public String ink() { return ink; }
    public String effectProfile() { return effectProfile; }
    public int price() { return price; }
    public int cooldownTicks() { return cooldownSeconds * 20; }
    public int minimumCooldownTicks() { return minimumCooldownSeconds * 20; }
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
