package com.example.akaishi.forbidden.familiar.core;

import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Resolves the bundled material stats against the positions recorded in a contract. */
public final class FamiliarMaterialData {
    private static final String RESOURCE = "/data/forbidden_hex/familiar/material_stats.json";
    private static final int SLOT_COUNT = FamiliarPartSlot.ORDER.size();
    private static final Data DATA = load();

    private FamiliarMaterialData() {}

    public record Modifiers(
            double attackMultiplier,
            double spellPowerMultiplier,
            double maxHealthMultiplier,
            double armorPoints,
            double armorMultiplier,
            double moveSpeedMultiplier,
            double attackSpeedMultiplier,
            double sourceCapacityMultiplier,
            double hungerConsumptionMultiplier,
            double regenerationMultiplier,
            double magicDamageReduction,
            double knockbackResistance,
            double criticalChance,
            double dodgeChance,
            double lifesteal
    ) {
        public static Modifiers none() {
            return new Modifiers(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        public double maxHealth(FamiliarStats stats, double chimeraBonus) {
            return Math.max(1.0D, stats.maxHealth() * (1.0D + maxHealthMultiplier) * (1.0D + chimeraBonus));
        }

        public int sourceCapacity(FamiliarStats stats) {
            return Math.max(0, (int) Math.floor(stats.sourceEnergyCapacity() * (1.0D + sourceCapacityMultiplier)));
        }
    }

    private enum Stat {
        ATTACK("attack"), SPELL("spell"), HEALTH("hp"), ARMOR("armor"), ARMOR_PERCENT("armor_pct"),
        MOVEMENT("speed"), HASTE("haste"), CAPACITY("capacity"), HUNGER("hunger"), REGENERATION("regen"),
        GUARD("guard"), STABILITY("stability"), CRITICAL("crit"), DODGE("dodge"), DRAIN("drain");

        private final String key;

        Stat(String key) {
            this.key = key;
        }
    }

    private record Rule(double min, double max, double[] weights) {}
    private record Material(double[] base, double[] active) {
        double[] values(boolean activated) {
            return activated && active != null ? active : base;
        }
    }
    private record Data(Map<Stat, Rule> rules, Map<FamiliarTemplateId, Map<Stat, double[]>> overrides,
                        Map<String, Material> materials) {}

    public static Modifiers combined(FamiliarTemplateId template, List<String> materialIds, int activatedSlots) {
        double[] totals = new double[Stat.values().length];
        Map<Stat, double[]> overrides = DATA.overrides().getOrDefault(template, Map.of());
        for (int slot = 0; slot < Math.min(SLOT_COUNT, materialIds.size()); slot++) {
            String id = FamiliarMaterialItems.canonicalId(materialIds.get(slot));
            if (id == null) continue;
            Material material = DATA.materials().get(id);
            if (material == null) continue;
            double[] values = material.values((activatedSlots & (1 << slot)) != 0);
            for (Stat stat : Stat.values()) {
                double[] weights = overrides.getOrDefault(stat, DATA.rules().get(stat).weights());
                totals[stat.ordinal()] += values[stat.ordinal()] * weights[slot];
            }
        }
        for (Stat stat : Stat.values()) {
            int index = stat.ordinal();
            Rule rule = DATA.rules().get(stat);
            totals[index] = Math.max(rule.min(), Math.min(rule.max(), totals[index]));
            if (stat != Stat.ARMOR) totals[index] /= 100.0D;
        }
        return new Modifiers(
                totals[Stat.ATTACK.ordinal()], totals[Stat.SPELL.ordinal()], totals[Stat.HEALTH.ordinal()],
                totals[Stat.ARMOR.ordinal()], totals[Stat.ARMOR_PERCENT.ordinal()], totals[Stat.MOVEMENT.ordinal()],
                totals[Stat.HASTE.ordinal()], totals[Stat.CAPACITY.ordinal()], totals[Stat.HUNGER.ordinal()],
                totals[Stat.REGENERATION.ordinal()], totals[Stat.GUARD.ordinal()], totals[Stat.STABILITY.ordinal()],
                totals[Stat.CRITICAL.ordinal()], totals[Stat.DODGE.ordinal()], totals[Stat.DRAIN.ordinal()]);
    }

    private static Data load() {
        var stream = Objects.requireNonNull(FamiliarMaterialData.class.getResourceAsStream(RESOURCE), RESOURCE);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonObject data = JsonParser.parseReader(reader).getAsJsonObject();
            JsonObject stats = data.getAsJsonObject("stats");
            Map<Stat, Rule> rules = new EnumMap<>(Stat.class);
            for (Stat stat : Stat.values()) {
                JsonObject row = stats.getAsJsonObject(stat.key);
                rules.put(stat, new Rule(row.get("min").getAsDouble(), row.get("max").getAsDouble(),
                        weights(row, stat.key)));
            }
            Map<FamiliarTemplateId, Map<Stat, double[]>> overrides = new EnumMap<>(FamiliarTemplateId.class);
            JsonObject templates = data.getAsJsonObject("templates");
            for (FamiliarTemplateId template : FamiliarTemplateId.values()) {
                if (!template.isConfigured()) continue;
                JsonObject row = templates.getAsJsonObject(template.id());
                Map<Stat, double[]> byStat = new EnumMap<>(Stat.class);
                for (Stat stat : Stat.values()) {
                    if (row.has(stat.key)) byStat.put(stat, weights(row, stat.key, stat.key));
                }
                overrides.put(template, byStat);
            }
            Map<String, Material> materials = new HashMap<>();
            data.getAsJsonObject("materials").entrySet().forEach(entry -> {
                JsonObject row = entry.getValue().getAsJsonObject();
                materials.put(entry.getKey(), new Material(values(row.getAsJsonObject("base")),
                        row.has("active") ? values(row.getAsJsonObject("active")) : null));
            });
            return new Data(rules, overrides, materials);
        } catch (IOException exception) {
            throw new UncheckedIOException("Reading " + RESOURCE, exception);
        }
    }

    private static double[] weights(JsonObject row, String stat) {
        return weights(row, "weights", stat);
    }

    private static double[] weights(JsonObject row, String field, String stat) {
        var array = row.getAsJsonArray(field);
        if (array.size() != SLOT_COUNT) throw new IllegalArgumentException("Invalid familiar slot weights for " + stat);
        double[] weights = new double[SLOT_COUNT];
        for (int i = 0; i < weights.length; i++) weights[i] = array.get(i).getAsDouble();
        return weights;
    }

    private static double[] values(JsonObject row) {
        double[] values = new double[Stat.values().length];
        for (Stat stat : Stat.values()) {
            if (row.has(stat.key)) values[stat.ordinal()] = row.get(stat.key).getAsDouble();
        }
        return values;
    }
}
