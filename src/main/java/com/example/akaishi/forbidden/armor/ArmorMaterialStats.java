package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Server-owned interpretation of the material ids sealed into forged armor.
 * Values in the table are budget points; conversion to game attributes happens here so
 * the NBT never becomes an unchecked source of attribute values.
 */
public final class ArmorMaterialStats {
    private static final double ARMOR_PER_POINT = 0.5D;
    private static final double TOUGHNESS_PER_POINT = 0.2D;
    private static final double MAGIC_RESISTANCE_PER_POINT = 0.005D;
    private static final double SPELL_POWER_PER_POINT = 0.01D;
    private static final double CAST_SPEED_PER_POINT = 0.008D;
    private static final double COOLDOWN_PER_POINT = 0.004D;
    private static final double DURABILITY_PER_POINT = 0.02D;
    private static final double MAX_HEALTH_PER_POINT = 0.2D;
    private static final double MANA_CAPACITY_PER_POINT = 0.015D;
    private static final double KNOCKBACK_PER_POINT = 0.005D;
    private static final double MOVEMENT_PER_POINT = 0.003D;
    private static final double NATURAL_REGEN_PER_POINT = 0.004D;
    private static final double MANA_COST_PER_POINT = 0.002D;
    private static final double NEGATIVE_DURATION_PER_POINT = 0.008D;

    private static final int EXPECTED_MATERIALS = 24;
    private static volatile Set<String> builtinIds;

    private record Snapshot(Map<String, Profile> materials, Set<String> metalIds) {}

    private static final ReloadableEngineTable<Snapshot> TABLE = ReloadableEngineRegistry.register(
            "armor_materials", "armor_materials.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, false,
            (bytes, strict) -> buildSnapshot(StartupTable.parse("armor_materials.json", bytes,
                    EXPECTED_MATERIALS, ArmorMaterialStats::decode), strict),
            snap -> snap.materials().size(), null);

    private static Snapshot buildSnapshot(java.util.List<Entry> entries, boolean strict) {
        Map<String, Profile> materials = new LinkedHashMap<>();
        Set<String> metals = new LinkedHashSet<>();
        for (var entry : entries) {
            materials.put(entry.id(), new Profile(entry.normal(), entry.activated()));
            if (entry.metal()) metals.add(entry.id());
        }
        Set<String> idSet = Set.copyOf(materials.keySet());
        if (strict) {
            builtinIds = idSet;
        } else if (builtinIds != null && !idSet.equals(builtinIds)) {
            throw new IllegalArgumentException("armor_materials.json override must keep exact "
                    + EXPECTED_MATERIALS + " built-in material IDs");
        }
        return new Snapshot(Collections.unmodifiableMap(materials), Set.copyOf(metals));
    }

    private record Entry(String id, boolean metal, Budget normal, Budget activated) { }

    private static Entry decode(StartupTable.Row row) {
        String id = row.id();
        if (!id.matches("[a-z0-9_]+")) {
            throw row.invalid("id", "expected lowercase material id");
        }
        boolean metal = row.flag("metal");
        Budget normal = row.object("normal", ArmorMaterialStats::decodeBudget);
        Budget activated = row.optionalObject("activated", ArmorMaterialStats::decodeBudget);
        return new Entry(id, metal, normal, activated);
    }

    private static Budget decodeBudget(StartupTable.Fields fields) {
        return new Budget(
                fields.optionalNonNegativeDouble("armor", 0),
                fields.optionalNonNegativeDouble("toughness", 0),
                fields.optionalNonNegativeDouble("magic_resistance", 0),
                fields.optionalNonNegativeDouble("spell_power", 0),
                fields.optionalNonNegativeDouble("cast_speed", 0),
                fields.optionalNonNegativeDouble("cooldown_reduction", 0),
                fields.optionalNonNegativeDouble("durability", 0),
                fields.optionalNonNegativeDouble("max_health", 0),
                fields.optionalNonNegativeDouble("mana_capacity", 0),
                fields.optionalNonNegativeDouble("knockback_resistance", 0),
                fields.optionalNonNegativeDouble("movement", 0),
                fields.optionalNonNegativeDouble("natural_mana_regen", 0),
                fields.optionalNonNegativeDouble("mana_cost_reduction", 0),
                fields.optionalNonNegativeDouble("negative_duration_shortening", 0));
    }

    public static int materialCount() { return TABLE.get().materials().size(); }

    public static int metalCount() { return TABLE.get().metalIds().size(); }

    private ArmorMaterialStats() { }

    /** Returns a computed contribution in actual game units. */
    public static Computed compute(ArmorStyle style, ArmorPart part, ItemStack stack) {
        if (style == null || part == null || stack == null || !stack.hasTag()) return Computed.forStyle(style, part);
        if (ForgedArmorItem.usesWeightedComponents(stack) && stack.getItem() instanceof ForgedArmorItem armor) {
            var piece = WeightedArmorPiece.read(armor, stack);
            var panel = new ArmorPanel();
            panel.add(piece);
            double durability = piece.durability() > 0 ? piece.durability() / (double) armor.getMaxDamage() - 1 : 0;
            return panel.standingPreview(durability);
        }
        CompoundTag tag = stack.getTag();
        Budget total = Budget.ZERO;
        ListTag components = tag.getList(ForgedArmorItem.COMPONENTS, CompoundTag.TAG_COMPOUND);
        if (ForgedArmorItem.usesAssemblyComponents(stack)) {
            ArmorForgeAssembly recipe = ArmorForgeAssembly.forEquipment(style, part);
            return Computed.from(style, part, recipe == null ? total : recipe.contribution(components));
        }
        if (tag.contains(ForgedArmorItem.COMPONENTS, CompoundTag.TAG_LIST) && !components.isEmpty()) {
            Set<String> metalIds = TABLE.get().metalIds();
            int secondaryLimit = tag.getInt(ForgedArmorItem.DATA_VERSION) >= ForgedArmorItem.SPLIT_METAL_VERSION
                    ? style.secondaryMetals() : 0;
            boolean hasBackPlate = style == ArmorStyle.HEAVY && part == ArmorPart.CHEST
                    && ForgedArmorItem.hasBackPlate(tag);
            Map<String, String> materialByType = new HashMap<>();
            Map<String, Boolean> activationByType = new HashMap<>();
            Map<String, Integer> countByType = new HashMap<>();
            for (int i = 0; i < components.size(); i++) {
                CompoundTag component = components.getCompound(i);
                String type = component.getString(ForgedArmorItem.COMPONENT_TYPE);
                if (!component.getString(ForgedArmorItem.COMPONENT_PART).equals(part.id())) continue;
                int max = switch (type) {
                    case "metal" -> hasBackPlate ? 1 : style.metals() - secondaryLimit;
                    case ForgedArmorItem.BACK_PLATE_COMPONENT -> hasBackPlate ? 1 : 0;
                    case ForgedArmorItem.SECONDARY_METAL_COMPONENT -> secondaryLimit;
                    case "leather" -> style.leathers();
                    case "thread" -> style.threads();
                    case "silk" -> style.silks();
                    default -> 0;
                };
                int count = countByType.getOrDefault(type, 0);
                if (count >= max) continue;
                String material = component.getString(ForgedArmorItem.COMPONENT_MATERIAL);
                boolean activated = component.getBoolean(ForgedArmorItem.COMPONENT_ACTIVATED);
                if (type.equals(ForgedArmorItem.BACK_PLATE_COMPONENT)
                        && (!material.equals(tag.getString(ForgedArmorItem.BACK_PLATE_METAL))
                        || activated != tag.getBoolean(ForgedArmorItem.BACK_PLATE_ACTIVATED)
                        || !metalIds.contains(normalizeId(material)))) continue;
                if (type.equals(ForgedArmorItem.SECONDARY_METAL_COMPONENT)
                        && !metalIds.contains(normalizeId(material))) continue;
                String firstMaterial = materialByType.putIfAbsent(type, material);
                Boolean firstActivated = activationByType.putIfAbsent(type, activated);
                if ((firstMaterial != null && !firstMaterial.equals(material))
                        || (firstActivated != null && firstActivated != activated)) continue;
                countByType.put(type, count + 1);
                total = total.plus(forStack(material, activated));
            }
        } else {
            // Version 1 armor has one legacy entry per category. Preserve that
            // exact contribution; do not infer repeated slots from the style.
            total = total.plus(forStack(tag.getString(ForgedArmorItem.METAL), tag.getBoolean(ForgedArmorItem.METAL_ACTIVATED)));
            total = total.plus(forStack(tag.getString(ForgedArmorItem.LEATHER), tag.getBoolean(ForgedArmorItem.LEATHER_ACTIVATED)));
            total = total.plus(forStack(tag.getString(ForgedArmorItem.THREAD), tag.getBoolean(ForgedArmorItem.THREAD_ACTIVATED)));
            if (style.silks() > 0) {
                total = total.plus(forStack(tag.getString(ForgedArmorItem.SILK), tag.getBoolean(ForgedArmorItem.SILK_ACTIVATED)));
            }
        }
        return Computed.from(style, part, total);
    }

    private static Budget forStack(String rawId, boolean activated) {
        String id = normalizeId(rawId);
        Snapshot snap = TABLE.get();
        Profile profile = snap.materials().get(id);
        if (profile == null) return Budget.ZERO;
        if (activated && profile.activated() != null) return profile.activated();
        if (activated && !snap.metalIds().contains(id)) return profile.normal().scale(1.25D);
        return profile.normal();
    }

    /** Exposed for data and GameTest checks without exposing the mutable table. */
    public static Budget forId(String rawId) {
        if (rawId == null || rawId.isBlank()) return Budget.ZERO;
        Profile profile = TABLE.get().materials().get(normalizeId(rawId));
        return profile == null ? Budget.ZERO : profile.normal();
    }

    public static Budget forId(String rawId, boolean activated) {
        return forStack(rawId, activated);
    }

    private static String normalizeId(String rawId) {
        if (rawId == null || rawId.isBlank()) return "";
        String id = rawId.toLowerCase(Locale.ROOT);
        int separator = id.indexOf(':');
        if (separator >= 0) {
            if (!"forbidden_hex".equals(id.substring(0, separator))) return "";
            id = id.substring(separator + 1);
        }
        return id;
    }

    private record Profile(Budget normal, Budget activated) { }

    public record Budget(double armor, double toughness, double magicResistancePp, double spellPowerPp,
                         double castSpeedPp, double cooldownReductionPp, double durabilityPct,
                         double maxHealthPoints, double manaCapacityPoints, double knockbackResistancePp,
                         double movementPoints, double naturalManaRegenPoints,
                         double manaCostReductionPoints, double negativeDurationShorteningPoints) {
        static final Budget ZERO = new Budget(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

        Budget plus(Budget other) {
            return new Budget(armor + other.armor, toughness + other.toughness,
                    magicResistancePp + other.magicResistancePp, spellPowerPp + other.spellPowerPp,
                    castSpeedPp + other.castSpeedPp, cooldownReductionPp + other.cooldownReductionPp,
                    durabilityPct + other.durabilityPct, maxHealthPoints + other.maxHealthPoints,
                    manaCapacityPoints + other.manaCapacityPoints,
                    knockbackResistancePp + other.knockbackResistancePp, movementPoints + other.movementPoints,
                    naturalManaRegenPoints + other.naturalManaRegenPoints,
                    manaCostReductionPoints + other.manaCostReductionPoints,
                    negativeDurationShorteningPoints + other.negativeDurationShorteningPoints);
        }

        Budget scale(double factor) {
            return new Budget(armor * factor, toughness * factor, magicResistancePp * factor,
                    spellPowerPp * factor, castSpeedPp * factor, cooldownReductionPp * factor,
                    durabilityPct * factor, maxHealthPoints * factor, manaCapacityPoints * factor,
                    knockbackResistancePp * factor, movementPoints * factor, naturalManaRegenPoints * factor,
                    manaCostReductionPoints * factor, negativeDurationShorteningPoints * factor);
        }
    }

    public record Computed(double armor, double toughness, double magicResistance, double spellPower,
                           double castSpeed, double cooldownReduction, double durabilityMultiplier,
                           double maxHealth, double manaCapacity, double knockbackResistance,
                           double movementMultiplier, double naturalManaRegen, double manaCostReduction,
                           double negativeDurationShortening) {
        static Computed forStyle(ArmorStyle style, ArmorPart part) {
            return from(style == null ? ArmorStyle.LIGHT : style, part == null ? ArmorPart.CHEST : part, Budget.ZERO);
        }

        private static Computed from(ArmorStyle style, ArmorPart part, Budget budget) {
            double scale = partScale(part);
            double[] base = styleBase(style);
            return new Computed(
                    budget.armor * ARMOR_PER_POINT * scale,
                    budget.toughness * TOUGHNESS_PER_POINT * scale,
                    clamp(budget.magicResistancePp * MAGIC_RESISTANCE_PER_POINT * scale + base[0] * 0.01D * scale, 0, 0.8),
                    clamp(budget.spellPowerPp * SPELL_POWER_PER_POINT * scale + base[1] * 0.01D * scale, -1, 1),
                    clamp(budget.castSpeedPp * CAST_SPEED_PER_POINT * scale + base[2] * 0.01D * scale, -1, 1),
                    clamp(budget.cooldownReductionPp * COOLDOWN_PER_POINT * scale + base[3] * 0.01D * scale, -0.5, 0.5),
                    Math.max(0, budget.durabilityPct * DURABILITY_PER_POINT),
                    clamp(budget.maxHealthPoints * MAX_HEALTH_PER_POINT * scale, 0, 6),
                    clamp(budget.manaCapacityPoints * MANA_CAPACITY_PER_POINT * scale, 0, 0.4),
                    clamp(budget.knockbackResistancePp * KNOCKBACK_PER_POINT * scale, 0, 0.099),
                    clamp(budget.movementPoints * MOVEMENT_PER_POINT * scale, -0.1, 0.1),
                    clamp(budget.naturalManaRegenPoints * NATURAL_REGEN_PER_POINT * scale, 0, 0.072),
                    clamp(budget.manaCostReductionPoints * MANA_COST_PER_POINT * scale, 0, 0.036),
                    clamp(budget.negativeDurationShorteningPoints * NEGATIVE_DURATION_PER_POINT * scale, 0, 0.216));
        }

        private static double[] styleBase(ArmorStyle style) {
            return switch (style) {
                case HEAVY -> new double[]{5, -5, -10, -20};
                case LIGHT -> new double[]{4, 0, 10, 0};
                case ROBE -> new double[]{7, 20, 10, 10};
            };
        }

        private static double partScale(ArmorPart part) {
            return switch (part) {
                case CHEST -> 1D;
                case LEGS, ROBE_BOTTOM -> 0.75D;
                case HELMET, BOOTS -> 0.375D;
            };
        }

        private static double clamp(double value, double min, double max) {
            return Math.max(min, Math.min(max, value));
        }
    }
}
