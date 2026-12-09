package com.example.akaishi.forbidden.armor;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;
import java.util.HashMap;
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

    private static final Map<String, Profile> MATERIALS = Map.ofEntries(
            profile("ember_iron_ingot", new Budget(3.2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), null),
            profile("starfallen_iron", new Budget(3, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
                    new Budget(3.6, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
            profile("molten_steel", new Budget(3, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0),
                    new Budget(3.6, 0, 0, 0, 0, 0, 1.25, 0, 0, 0, 0, 0, 0, 0)),
            profile("shadow_iron", new Budget(2, 0, 0, 0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0),
                    new Budget(2.4, 0, 0, 0, 0, 0, 0, 0, 2.4666666667, 0, 0, 0, 0, 0)),
            profile("flawless_silver", new Budget(2, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
                    new Budget(2.4, 0, 0, 2.5, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
            profile("void_obsidian", Budget.ZERO, Budget.ZERO),
            profile("polar_silver", new Budget(4, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
                    new Budget(5, 2.5, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
            profile("moonshadow_silver", new Budget(3, 0, 0, 0, 0, 0, 0, 0, 3, 0, 0, 0, 0, 0),
                    new Budget(3.6, 0, 0, 0, 0, 0, 0, 0, 3.7333333333, 0, 0, 0, 0, 0)),
            profile("storm_copper", new Budget(4, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0),
                    new Budget(5, 0, 0, 0, 2.5, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
            profile("corroded_copper", new Budget(4, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
                    new Budget(5, 0, 2.4, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
            profile("aurum", new Budget(4, 0, 0, 3, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0),
                    new Budget(5, 0, 0, 3.7, 0, 0, 0, 0, 1.2, 0, 0, 0, 0, 0)),
            profile("sinking_lead", new Budget(6, 1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0),
                    new Budget(7.4, 1, 0, 0, 0, 0, 0, 0, 0, 1.2, 0, 0, 0, 0)),
            profile("fool_gold_block", new Budget(5, 0, 0, 0, 0, 0, 0, 0, 2, 0, 0, 1, 0, 0),
                    new Budget(6.2, 0, 0, 0, 0, 0, 0, 0, 2.4666666667, 0, 0, 1.25, 0, 0)),
            profile("blood_iron", new Budget(4, 0, 2, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0),
                    new Budget(5, 0, 2.4, 0, 0, 0, 0, 2.5, 0, 0, 0, 0, 0, 0)),
            profile("star_mithril", new Budget(5, 0, 0, 2, 0, 0, 0, 0, 3, 0, 0, 0, 0, 0),
                    new Budget(6.2, 0, 0, 2.5, 0, 0, 0, 0, 3.7333333333, 0, 0, 0, 0, 0)),
            profile("conductive_alloy", new Budget(7, 2, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0),
                    new Budget(8.6, 2.5, 0, 0, 1.25, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
            profile("source_superconducting_gold", new Budget(4, 0, 0, 0, 0, 2, 0, 0, 4, 0, 0, 0, 0, 0),
                    new Budget(5, 0, 0, 0, 0, 2.5, 0, 0, 5, 0, 0, 0, 0, 0)),
            profile("sage_alloy", new Budget(8, 3, 0, 0, 0, 0, 1, 0, 2, 0, 0, 0, 0, 0), null),
            profile("hardened_leather", new Budget(2, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), null),
            profile("carbonized_flesh", new Budget(1, 0, 3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), null),
            profile("active_protoplasm", new Budget(0, 0, 2, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0), null),
            profile("abyssal_soft_hide", new Budget(0, 0, 4, 0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0), null),
            profile("windwhisper_thread", new Budget(0, 0, 0, 0, 0, 0, 2, 0, 0, 0, 2, 0, 0, 0), null),
            profile("moonlight_brocade", new Budget(0, 0, 0, 2, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0), null)
    );
    private static final Set<String> METAL_IDS = Set.of("ember_iron_ingot", "starfallen_iron", "molten_steel", "shadow_iron",
            "flawless_silver", "polar_silver", "moonshadow_silver", "storm_copper", "corroded_copper",
            "aurum", "sinking_lead", "fool_gold_block", "blood_iron", "star_mithril", "conductive_alloy",
            "source_superconducting_gold", "sage_alloy");

    private static Map.Entry<String, Profile> profile(String id, Budget normal, Budget activated) {
        return Map.entry(id, new Profile(normal, activated));
    }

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
                        || !METAL_IDS.contains(normalizeId(material)))) continue;
                if (type.equals(ForgedArmorItem.SECONDARY_METAL_COMPONENT)
                        && !METAL_IDS.contains(normalizeId(material))) continue;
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
        Profile profile = MATERIALS.get(id);
        if (profile == null) return Budget.ZERO;
        if (activated && profile.activated() != null) return profile.activated();
        if (activated && !METAL_IDS.contains(id)) return profile.normal().scale(1.25D);
        return profile.normal();
    }

    /** Exposed for data and GameTest checks without exposing the mutable table. */
    public static Budget forId(String rawId) {
        if (rawId == null || rawId.isBlank()) return Budget.ZERO;
        Profile profile = MATERIALS.get(normalizeId(rawId));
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
