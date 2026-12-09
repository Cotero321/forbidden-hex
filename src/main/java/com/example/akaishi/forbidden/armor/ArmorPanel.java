package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.armor.ArmorMaterialStats.Computed;
import com.example.akaishi.forbidden.equipment.EquipmentBalance;
import com.example.akaishi.forbidden.magic.MagicAttributes;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

/** Accumulates before applying the positive output multiplier, passive subpools and final caps. */
final class ArmorPanel {
    enum Stat {
        ARMOR("armor", 1, false, Computed::armor, () -> Attributes.ARMOR),
        TOUGHNESS("toughness", 1, false, Computed::toughness, () -> Attributes.ARMOR_TOUGHNESS),
        MAGIC_RESISTANCE_PP("magic_resistance_pp", 100, false, Computed::magicResistance, () -> MagicAttributes.MAGIC_RESISTANCE.get()),
        SPELL_POWER_PP("spell_power_pp", 100, true, Computed::spellPower, () -> MagicAttributes.SPELL_POWER.get()),
        CAST_SPEED_PP("cast_speed_pp", 100, true, Computed::castSpeed, () -> MagicAttributes.CAST_SPEED.get()),
        COOLDOWN_REDUCTION_PP("cooldown_reduction_pp", 100, true, Computed::cooldownReduction, () -> MagicAttributes.COOLDOWN_REDUCTION.get()),
        MAX_HEALTH_HP("max_health_hp", 1, false, Computed::maxHealth, () -> Attributes.MAX_HEALTH),
        MANA_CAPACITY_PCT("mana_capacity_pct", 100, false, Computed::manaCapacity, () -> MagicAttributes.MANA_CAPACITY.get()),
        KNOCKBACK_RESISTANCE_PP("knockback_resistance_pp", 100, false, Computed::knockbackResistance, () -> Attributes.KNOCKBACK_RESISTANCE),
        MOVEMENT_PCT("movement_pct", 100, true, Computed::movementMultiplier, () -> Attributes.MOVEMENT_SPEED),
        NATURAL_MANA_REGEN_PCT("natural_mana_regen_pct", 100, false, Computed::naturalManaRegen, () -> MagicAttributes.NATURAL_MANA_REGEN.get()),
        MANA_COST_REDUCTION_PCT("mana_cost_reduction_pct", 100, false, Computed::manaCostReduction, () -> MagicAttributes.MANA_COST_REDUCTION.get()),
        NEGATIVE_DURATION_SHORTENING_PCT("negative_duration_shortening_pct", 100, false, Computed::negativeDurationShortening, () -> MagicAttributes.NEGATIVE_DURATION_SHORTENING.get());

        final String key;
        final int displayUnits;
        final boolean signed;
        final ToDoubleFunction<Computed> amount;
        final Supplier<Attribute> attribute;
        final UUID adjustmentId;

        Stat(String key, int displayUnits, boolean signed, ToDoubleFunction<Computed> amount, Supplier<Attribute> attribute) {
            this.key = key;
            this.displayUnits = displayUnits;
            this.signed = signed;
            this.amount = amount;
            this.attribute = attribute;
            this.adjustmentId = UUID.nameUUIDFromBytes(("forbidden_hex:armor_set/" + key).getBytes(StandardCharsets.UTF_8));
        }
    }

    private static final Map<String, Stat> PASSIVES = Map.of(
            "稳固", Stat.KNOCKBACK_RESISTANCE_PP, "卸力", Stat.KNOCKBACK_RESISTANCE_PP,
            "导魔", Stat.MANA_COST_REDUCTION_PCT, "余流", Stat.MANA_COST_REDUCTION_PCT,
            "回息", Stat.NATURAL_MANA_REGEN_PCT, "节流", Stat.NATURAL_MANA_REGEN_PCT,
            "回路", Stat.COOLDOWN_REDUCTION_PP, "定序", Stat.COOLDOWN_REDUCTION_PP);

    private final Map<String, Double> base = new HashMap<>();
    private final Map<String, Double> penalties = new HashMap<>();
    private final Map<String, Double> sources = new HashMap<>();
    private final Map<Stat, Double> legacyPenalties = new java.util.EnumMap<>(Stat.class);
    private final Map<Stat, Double> legacy = new java.util.EnumMap<>(Stat.class);

    void add(WeightedArmorPiece piece) {
        piece.base().forEach((stat, amount) -> base.merge(stat, amount, Double::sum));
        piece.sources().forEach((name, amount) -> sources.merge(name, amount, Double::sum));
        piece.penalties().forEach((stat, amount) -> penalties.merge(stat, amount, Double::sum));
    }

    void addLegacy(Computed stats, ArmorStyle style, ArmorPart part) {
        var styleOnly = Computed.forStyle(style, part);
        for (Stat stat : Stat.values()) {
            legacy.merge(stat, stat.amount.applyAsDouble(stats), Double::sum);
            double penalty = stat.amount.applyAsDouble(styleOnly);
            if (penalty < 0) legacyPenalties.merge(stat, penalty, Double::sum);
        }
    }

    private double traitBenefit(String name) {
        double rawSource = sources.getOrDefault(name, 0D);
        if (rawSource == 0) return 0;
        return ArmorTraitRuntime.amount(name, ArmorTraitSources.effective(rawSource));
    }

    Computed standingPreview(double durabilityMultiplier) {
        return finish(durabilityMultiplier, true);
    }

    Computed equipped() {
        return finish(0, false);
    }

    private Computed finish(double durabilityMultiplier, boolean previewGrounded) {
        Map<Stat, Double> passive = new java.util.EnumMap<>(Stat.class);
        PASSIVES.forEach((name, stat) -> passive.merge(stat, traitBenefit(name), Double::sum));
        // The live movement event owns this ground-only benefit and its shared headroom.
        if (previewGrounded) passive.put(Stat.MOVEMENT_PCT, traitBenefit("轻盈") + traitBenefit("踏风缓冲"));
        var penaltyPool = EquipmentBalance.table("sharedPools").getAsJsonObject("equipment_negative_modifier_attenuation_pct");
        double attenuation = Math.min(traitBenefit("调和") + traitBenefit("顺流缝合"), penaltyPool.get("cap").getAsDouble()) / 100;
        var cooldownPool = EquipmentBalance.table("sharedPools").getAsJsonObject("equipment_cooldown_reduction_pp");
        passive.computeIfPresent(Stat.COOLDOWN_REDUCTION_PP, (stat, value) -> Math.min(value, cooldownPool.get("trait_subcap").getAsDouble()));
        Map<Stat, Double> result = new java.util.EnumMap<>(Stat.class);
        var caps = EquipmentBalance.table("armorCaps");
        for (Stat stat : Stat.values()) {
            boolean casting = stat == Stat.SPELL_POWER_PP || stat == Stat.CAST_SPEED_PP || stat == Stat.COOLDOWN_REDUCTION_PP;
            double scale = casting ? attenuation : 0;
            // Penalties retain their sign even if positive materials or another style offset them.
            double penalty = penalties.getOrDefault(stat.key, 0D);
            double positive = base.getOrDefault(stat.key, 0D) - penalty;
            double old = legacy.getOrDefault(stat, 0D) - legacyPenalties.getOrDefault(stat, 0D) * scale;
            double total = EquipmentBalance.boost(positive) + penalty * (1 - scale)
                    + passive.getOrDefault(stat, 0D) + old * stat.displayUnits;
            double cap = caps.get(stat.key).getAsDouble();
            result.put(stat, Math.max(stat.signed ? -cap : 0, Math.min(cap, total)) / stat.displayUnits);
        }
        return new Computed(result.get(Stat.ARMOR), result.get(Stat.TOUGHNESS), result.get(Stat.MAGIC_RESISTANCE_PP),
                result.get(Stat.SPELL_POWER_PP), result.get(Stat.CAST_SPEED_PP), result.get(Stat.COOLDOWN_REDUCTION_PP),
                durabilityMultiplier, result.get(Stat.MAX_HEALTH_HP), result.get(Stat.MANA_CAPACITY_PCT),
                result.get(Stat.KNOCKBACK_RESISTANCE_PP), result.get(Stat.MOVEMENT_PCT), result.get(Stat.NATURAL_MANA_REGEN_PCT),
                result.get(Stat.MANA_COST_REDUCTION_PCT), result.get(Stat.NEGATIVE_DURATION_SHORTENING_PCT));
    }
}
