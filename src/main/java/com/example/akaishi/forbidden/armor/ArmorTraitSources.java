package com.example.akaishi.forbidden.armor;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

/** Material trait source points of correctly slotted, position-weighted armor. */
public final class ArmorTraitSources {
    static final java.util.List<EquipmentSlot> SLOTS = java.util.List.of(
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    private ArmorTraitSources() { }

    public static double strength(LivingEntity wearer, String chineseName) {
        double source = 0;
        for (EquipmentSlot slot : SLOTS) {
            var stack = wearer.getItemBySlot(slot);
            if (stack.getItem() instanceof ForgedArmorItem armor && armor.part().slot() == slot
                    && ForgedArmorItem.usesWeightedComponents(stack)) {
                source += WeightedArmorPiece.read(armor, stack).sources().getOrDefault(chineseName, 0D);
            }
        }
        return effective(source);
    }

    /** Applied movement from forged pieces and their set adjustment, in percent. */
    public static double equipmentMovementPct(LivingEntity wearer) {
        var instance = wearer.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if (instance == null) return 0;
        var adjustment = instance.getModifier(ArmorPanel.Stat.MOVEMENT_PCT.adjustmentId);
        double amount = adjustment == null ? 0 : adjustment.getAmount();
        for (EquipmentSlot slot : SLOTS) {
            if (wearer.getItemBySlot(slot).getItem() instanceof ForgedArmorItem armor && armor.part().slot() == slot) {
                var modifier = instance.getModifier(ArmorAttributeEvents.movementId(armor));
                if (modifier != null) amount += modifier.getAmount();
            }
        }
        return amount * 100;
    }

    static double effective(double source) {
        return Math.min(source, 1) + 0.5 * Math.min(Math.max(source - 1, 0), 2)
                + 0.25 * Math.min(Math.max(source - 3, 0), 4);
    }
}
