package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.magic.MagicAttributes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Derives sealed armor attributes from the server-owned material table. */
public final class ArmorAttributeEvents {
    private ArmorAttributeEvents() { }

    @SubscribeEvent
    public static void onItemAttributes(ItemAttributeModifierEvent event) {
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof ForgedArmorItem armor) || event.getSlotType() != armor.part().slot()) return;
        ArmorMaterialStats.Computed stats = ArmorMaterialStats.compute(armor.style(), armor.part(), stack);
        add(event, Attributes.ARMOR, stats.armor(), "material armor");
        add(event, Attributes.ARMOR_TOUGHNESS, stats.toughness(), "material toughness");
        add(event, MagicAttributes.MAGIC_RESISTANCE.get(), stats.magicResistance(), "material magic resistance");
        add(event, Attributes.MAX_HEALTH, stats.maxHealth(), "material vitality");
        add(event, Attributes.MOVEMENT_SPEED, stats.movementMultiplier(), "material movement");
        add(event, Attributes.KNOCKBACK_RESISTANCE, stats.knockbackResistance(), "material stability");
        add(event, MagicAttributes.SPELL_POWER.get(), stats.spellPower(), "material spell power");
        add(event, MagicAttributes.CAST_SPEED.get(), stats.castSpeed(), "material cast speed");
        add(event, MagicAttributes.COOLDOWN_REDUCTION.get(), stats.cooldownReduction(), "material cooldown");
        add(event, MagicAttributes.MANA_CAPACITY.get(), stats.manaCapacity(), "material mana capacity");
        add(event, MagicAttributes.NATURAL_MANA_REGEN.get(), stats.naturalManaRegen(), "material mana regen");
        add(event, MagicAttributes.MANA_COST_REDUCTION.get(), stats.manaCostReduction(), "material mana cost");
        add(event, MagicAttributes.NEGATIVE_DURATION_SHORTENING.get(), stats.negativeDurationShortening(), "material status resistance");
    }

    private static void add(ItemAttributeModifierEvent event, net.minecraft.world.entity.ai.attributes.Attribute attribute,
                            double amount, String name) {
        if (amount == 0 || !Double.isFinite(amount)) return;
        UUID id = UUID.nameUUIDFromBytes((event.getItemStack().getItem().toString() + ":" + event.getSlotType().getName()
                + ":" + name).getBytes(StandardCharsets.UTF_8));
        event.addModifier(attribute, new AttributeModifier(id, "forbidden hex " + name, amount,
                attribute == Attributes.MOVEMENT_SPEED ? AttributeModifier.Operation.MULTIPLY_BASE : AttributeModifier.Operation.ADDITION));
    }
}
