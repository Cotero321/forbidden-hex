package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.equipment.EquipmentBalance;
import com.google.gson.JsonObject;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** One version-six assembly in the master table's display units, before wearer-wide scaling. */
record WeightedArmorPiece(Map<String, Double> base, Map<String, Double> penalties,
                          Map<String, Double> sources, int durability) {
    private static final WeightedArmorPiece EMPTY = new WeightedArmorPiece(Map.of(), Map.of(), Map.of(), 0);
    private record Cached(ListTag components, WeightedArmorPiece piece) { }
    private static final Map<ItemStack, Cached> CACHE = Collections.synchronizedMap(new WeakHashMap<>());

    static void clearCache() {
        CACHE.clear();
    }

    static WeightedArmorPiece read(ForgedArmorItem item, ItemStack stack) {
        ListTag components = stack.getTag().getList(ForgedArmorItem.COMPONENTS, Tag.TAG_COMPOUND);
        Cached cached = CACHE.get(stack);
        if (cached != null && cached.components.equals(components)) return cached.piece;
        ArmorForgeAssembly recipe = ArmorForgeAssembly.forEquipment(item.style(), item.part());
        if (recipe == null) return EMPTY;
        var materials = recipe.materials(components);
        if (materials.isEmpty()) return EMPTY;
        java.util.List<JsonObject> rows = new java.util.ArrayList<>(materials.size());
        for (var material : materials) {
            JsonObject row = EquipmentBalance.material(material.id(), material.activated());
            if (row == null) return EMPTY;
            rows.add(row);
        }
        String slot = recipe.equipment() == ArmorPart.ROBE_BOTTOM ? "legs" : recipe.equipment().id();
        var formula = EquipmentBalance.table("armorRecipes").getAsJsonObject(recipe.style().id() + "_" + slot);
        var piece = calculate(formula, rows);
        CACHE.put(stack, new Cached(components.copy(), piece));
        return piece;
    }

    static WeightedArmorPiece calculate(JsonObject formula, java.util.List<JsonObject> rows) {
        String slot = formula.get("slot").getAsString();
        var parts = formula.getAsJsonArray("parts");
        int count = 0;
        for (var part : parts) count += part.getAsJsonArray().get(1).getAsInt();
        JsonObject weights = formula.getAsJsonObject("weights");
        JsonObject groups = EquipmentBalance.table("armorStatGroups");
        double scale = EquipmentBalance.table("slotScale").get(slot).getAsDouble();
        Map<String, Double> totals = new HashMap<>();
        Map<String, Double> penalties = new HashMap<>();
        Map<String, Double> sources = new LinkedHashMap<>();
        double durabilityPercent = 0;
        for (int i = 0; i < rows.size(); i++) {
            JsonObject row = rows.get(i);
            for (var stat : row.getAsJsonObject("armor").entrySet()) {
                String group = groups.get(stat.getKey()).getAsString();
                double weight = weights.getAsJsonArray(group).get(i).getAsDouble();
                double raw = stat.getValue().getAsDouble();
                if (stat.getKey().equals("item_durability_pct")) {
                    durabilityPercent += raw * count * weight / 100;
                    continue;
                }
                double value = EquipmentBalance.materialContribution(row, raw) * count * weight / 100;
                totals.merge(stat.getKey(), value, Double::sum);
                if (value < 0) penalties.merge(stat.getKey(), value * scale, Double::sum);
            }
            if (row.get("armorTrait") != null && !row.get("armorTrait").isJsonNull()) {
                sources.merge(row.get("armorTrait").getAsString(), parts.get(i).getAsJsonArray().get(1).getAsInt() * scale, Double::sum);
            }
        }
        int durability = EquipmentBalance.maxDurability(EquipmentBalance.table("baseDurability").get(slot).getAsDouble()
                * (1 + durabilityPercent / 100));
        EquipmentBalance.table("styleBase").getAsJsonObject(formula.get("style").getAsString()).entrySet()
                .forEach(stat -> {
                    double value = stat.getValue().getAsDouble();
                    totals.merge(stat.getKey(), value, Double::sum);
                    if (value < 0) penalties.merge(stat.getKey(), value * scale, Double::sum);
                });
        totals.replaceAll((stat, value) -> value * scale);
        return new WeightedArmorPiece(Map.copyOf(totals), Map.copyOf(penalties), Collections.unmodifiableMap(sources), durability);
    }

    int maxDamage(int fallback) {
        return durability > 0 ? durability : fallback;
    }
}
