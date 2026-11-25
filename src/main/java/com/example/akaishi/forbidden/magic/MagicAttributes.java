package com.example.akaishi.forbidden.magic;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;

/** 法术专属防御属性；装备和效果均通过属性修饰符提供魔法抗性。 */
public final class MagicAttributes {
    public static final double MAX_RESISTANCE = 0.8d;
    public static final double MAX_SPELL_POWER = 1d;
    public static final double MAX_CAST_SPEED = 1d;
    public static final double MAX_COOLDOWN_REDUCTION = 0.5d;
    public static final double MAX_MANA_CAPACITY = 0.4d;
    public static final double MAX_NATURAL_REGEN = 0.072d;
    public static final double MAX_MANA_COST_REDUCTION = 0.036d;
    public static final double MAX_NEGATIVE_DURATION = 0.216d;
    public static RegistrySupplier<Attribute> MAGIC_RESISTANCE;
    public static RegistrySupplier<Attribute> SPELL_POWER;
    public static RegistrySupplier<Attribute> CAST_SPEED;
    public static RegistrySupplier<Attribute> COOLDOWN_REDUCTION;
    public static RegistrySupplier<Attribute> MANA_CAPACITY;
    public static RegistrySupplier<Attribute> NATURAL_MANA_REGEN;
    public static RegistrySupplier<Attribute> MANA_COST_REDUCTION;
    public static RegistrySupplier<Attribute> NEGATIVE_DURATION_SHORTENING;

    private MagicAttributes() {
    }

    public static void register() {
        Registrar<Attribute> registrar = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.ATTRIBUTE);
        MAGIC_RESISTANCE = registrar.register(new ResourceLocation(AkaishiMod.MOD_ID, "magic_resistance"),
                () -> new RangedAttribute("attribute.name.forbidden_hex.magic_resistance",
                        0d, 0d, MAX_RESISTANCE).setSyncable(true));
        SPELL_POWER = register(registrar, "spell_power", -1d, MAX_SPELL_POWER);
        CAST_SPEED = register(registrar, "cast_speed", -1d, MAX_CAST_SPEED);
        COOLDOWN_REDUCTION = register(registrar, "cooldown_reduction", -MAX_COOLDOWN_REDUCTION, MAX_COOLDOWN_REDUCTION);
        MANA_CAPACITY = register(registrar, "mana_capacity", 0d, MAX_MANA_CAPACITY);
        NATURAL_MANA_REGEN = register(registrar, "natural_mana_regen", 0d, MAX_NATURAL_REGEN);
        MANA_COST_REDUCTION = register(registrar, "mana_cost_reduction", 0d, MAX_MANA_COST_REDUCTION);
        NEGATIVE_DURATION_SHORTENING = register(registrar, "negative_duration_shortening", 0d, MAX_NEGATIVE_DURATION);
    }

    private static RegistrySupplier<Attribute> register(Registrar<Attribute> registrar, String id,
            double min, double max) {
        return registrar.register(new ResourceLocation(AkaishiMod.MOD_ID, id),
                () -> new RangedAttribute("attribute.name.forbidden_hex." + id, 0d, min, max).setSyncable(true));
    }

    public static float resistance(LivingEntity entity) {
        return value(entity, MAGIC_RESISTANCE, 0d, MAX_RESISTANCE);
    }

    public static float spellPower(LivingEntity entity) { return value(entity, SPELL_POWER, -1d, MAX_SPELL_POWER); }
    public static float castSpeed(LivingEntity entity) { return value(entity, CAST_SPEED, -1d, MAX_CAST_SPEED); }
    public static float cooldownReduction(LivingEntity entity) { return value(entity, COOLDOWN_REDUCTION, -MAX_COOLDOWN_REDUCTION, MAX_COOLDOWN_REDUCTION); }
    public static float manaCapacity(LivingEntity entity) { return value(entity, MANA_CAPACITY, 0d, MAX_MANA_CAPACITY); }
    public static float naturalManaRegen(LivingEntity entity) { return value(entity, NATURAL_MANA_REGEN, 0d, MAX_NATURAL_REGEN); }
    public static float manaCostReduction(LivingEntity entity) { return value(entity, MANA_COST_REDUCTION, 0d, MAX_MANA_COST_REDUCTION); }
    public static float negativeDurationShortening(LivingEntity entity) { return value(entity, NEGATIVE_DURATION_SHORTENING, 0d, MAX_NEGATIVE_DURATION); }

    public static float castTimeMultiplier(LivingEntity entity) {
        return 1f / Math.max(0.5f, 1f + castSpeed(entity));
    }

    public static float cooldownMultiplier(LivingEntity entity) {
        return Math.max(0.5f, 1f - cooldownReduction(entity));
    }

    public static float manaCostMultiplier(LivingEntity entity) {
        return Math.max(0.5f, 1f - manaCostReduction(entity));
    }

    public static float manaCapacityMultiplier(LivingEntity entity) {
        return 1f + manaCapacity(entity);
    }

    public static float naturalManaRegenMultiplier(LivingEntity entity) {
        return 1f + naturalManaRegen(entity);
    }

    private static float value(LivingEntity entity, RegistrySupplier<Attribute> supplier, double min, double max) {
        if (entity == null || supplier == null) return 0f;
        var attribute = entity.getAttribute(supplier.get());
        double value = attribute == null ? 0d : attribute.getValue();
        return Double.isFinite(value) ? (float) Math.max(min, Math.min(max, value)) : 0f;
    }
}
