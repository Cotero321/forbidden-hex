package com.example.akaishi.forbidden.weapon;

import com.example.akaishi.forbidden.equipment.EquipmentBalance;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The five sealed component identities are the only inputs to the equipment table. */
public record WeaponStats(double damage, double speed, int durability, Map<String, Double> traits) {
    public static final double HEAVY_STRIKE = 0.35;

    static WeaponStats compute(WeaponForgeAssembly recipe, List<ItemStack> materials) {
        JsonObject template = recipe.template();
        JsonObject weights = template.getAsJsonObject("weights");
        JsonObject traitWeights = template.getAsJsonObject("traitWeights");
        JsonObject limits = EquipmentBalance.table("weaponLimits");
        Map<String, Double> sources = new LinkedHashMap<>();
        String tier = null;
        double damage = 0, speed = 0, life = 0;
        for (int slot = 0; slot < materials.size(); slot++) {
            ItemStack stack = materials.get(slot);
            JsonObject material = EquipmentBalance.material(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                    FamiliarMaterialItems.isActivated(stack));
            if (material == null) return preview(recipe);
            // Crafting and v1 NBT put the fastener before the grip. The balance table uses role order.
            int position = switch (recipe.requirements().get(slot).role()) {
                case "head" -> 0;
                case "grip" -> 1;
                case "fastener" -> 2;
                case "wrap" -> 3;
                case "thread" -> 4;
                default -> throw new IllegalStateException("Unknown weapon component");
            };
            if (position == 0) tier = material.get("tier").getAsString();
            damage += weighted(material, weights, "damage", position);
            speed += weighted(material, weights, "speed", position);
            life += material.getAsJsonObject("weapon").get("life").getAsDouble()
                    * weights.getAsJsonArray("life").get(position).getAsDouble() / 100;
            if (!material.get("weaponTrait").isJsonNull()) {
                String name = material.get("weaponTrait").getAsString();
                String group = material.get("weaponTraitFamily").getAsString();
                double weight = traitWeights.getAsJsonArray(group.equals("wear") ? "maintenance" : group)
                        .get(position).getAsDouble();
                if (weight > 0) sources.merge(name, weight, Double::sum);
            }
        }
        if (tier == null) return preview(recipe);
        double headDamage = switch (tier) {
            case "basic" -> 6;
            case "intermediate" -> 7;
            case "advanced" -> 8;
            case "ultimate" -> 9;
            case "apex" -> 10;
            default -> throw new IllegalStateException("Unknown head tier: " + tier);
        };
        sources.replaceAll((name, weight) -> {
            JsonArray trait = EquipmentBalance.table("weaponTraits").getAsJsonArray(name);
            double value = EquipmentBalance.boost(trait.get(1).getAsDouble() * weight / 100);
            double cap = switch (trait.get(0).getAsString()) {
                case "wear" -> limits.get("maintenancePct").getAsDouble();
                case "impact" -> recipe == WeaponForgeAssembly.WARHAMMER
                        ? Math.max(0, limits.get("hammerImpact").getAsDouble() - HEAVY_STRIKE) : value;
                default -> limits.get("conditionalDamagePct").getAsDouble();
            };
            return Math.min(value, cap);
        });
        double headLife = EquipmentBalance.table("headDurability").get(tier).getAsDouble();
        return new WeaponStats(
                EquipmentBalance.boost(adjustedBase(headDamage * recipe.damageMultiplier(), damage, limits.getAsJsonArray("damageFactor"))),
                EquipmentBalance.boost(adjustedBase(recipe.attackSpeed(), speed, limits.getAsJsonArray("speedFactor"))),
                EquipmentBalance.maxDurability(adjustedBase(headLife * recipe.durabilityMultiplier(), life, limits.getAsJsonArray("lifeFactor"))),
                Collections.unmodifiableMap(sources));
    }

    static WeaponStats preview(WeaponForgeAssembly recipe) {
        return new WeaponStats(1, recipe.attackSpeed(), 1, Map.of());
    }

    private static double weighted(JsonObject material, JsonObject weights, String key, int position) {
        double value = material.getAsJsonObject("weapon").get(key).getAsDouble();
        return EquipmentBalance.materialContribution(material, value) * weights.getAsJsonArray(key).get(position).getAsDouble() / 100;
    }

    private static double adjustedBase(double base, double percent, JsonArray range) {
        return base * Mth.clamp(1 + percent / 100, range.get(0).getAsDouble(), range.get(1).getAsDouble());
    }

    public double trait(String name) { return traits.getOrDefault(name, 0D); }

    public double conditionalDamage(boolean sprinting, boolean approaching, double armor, boolean wounded) {
        double percent = (sprinting ? trait("追击") : 0) + (approaching ? trait("迎击") : 0)
                + (armor >= 12 ? trait("切甲") : 0) + (wounded && armor >= 8 ? trait("寻隙") : 0);
        return Math.min(percent, EquipmentBalance.table("weaponLimits").get("conditionalDamagePct").getAsDouble()) / 100;
    }

    public double impact(boolean hammer, boolean shieldUser) {
        double extra = trait("重压") + (shieldUser ? trait("破势") : 0);
        return hammer ? Math.min(HEAVY_STRIKE + extra,
                EquipmentBalance.table("weaponLimits").get("hammerImpact").getAsDouble()) : extra;
    }

    /** A + (1 - A) R is capped across both maintenance traits. */
    public double repairFraction() {
        double avoid = trait("护刃") / 100;
        double limit = EquipmentBalance.table("weaponLimits").get("maintenancePct").getAsDouble() / 100;
        return Math.min(trait("回韧") / 100, Math.max(0, limit - avoid) / (1 - avoid));
    }
}
