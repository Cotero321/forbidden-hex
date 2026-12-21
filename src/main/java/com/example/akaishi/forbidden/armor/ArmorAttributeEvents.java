package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.magic.MagicAttributes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Derives sealed armor attributes from the server-owned material table. */
public final class ArmorAttributeEvents {
    private static final String MOVEMENT = "material movement";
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
        add(event, Attributes.MOVEMENT_SPEED, stats.movementMultiplier(), MOVEMENT);
        add(event, Attributes.KNOCKBACK_RESISTANCE, stats.knockbackResistance(), "material stability");
        add(event, MagicAttributes.SPELL_POWER.get(), stats.spellPower(), "material spell power");
        add(event, MagicAttributes.CAST_SPEED.get(), stats.castSpeed(), "material cast speed");
        add(event, MagicAttributes.COOLDOWN_REDUCTION.get(), stats.cooldownReduction(), "material cooldown");
        add(event, MagicAttributes.MANA_CAPACITY.get(), stats.manaCapacity(), "material mana capacity");
        add(event, MagicAttributes.NATURAL_MANA_REGEN.get(), stats.naturalManaRegen(), "material mana regen");
        add(event, MagicAttributes.MANA_COST_REDUCTION.get(), stats.manaCostReduction(), "material mana cost");
        add(event, MagicAttributes.NEGATIVE_DURATION_SHORTENING.get(), stats.negativeDurationShortening(), "material status resistance");
    }

    /**
     * Vanilla equips the item's standalone modifiers (also used in its tooltip). Install only the
     * difference to the full-set calculation; unrelated equipment and potion modifiers stay independent.
     * Forge fires this on the server, including the initial equipment scan on join and clone.
     */
    @SubscribeEvent
    public static void onEquipmentChange(net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent event) {
        if (event.getSlot().getType() != EquipmentSlot.Type.ARMOR
                || !(event.getFrom().getItem() instanceof ForgedArmorItem || event.getTo().getItem() instanceof ForgedArmorItem)) return;
        var wearer = event.getEntity();
        var panel = new ArmorPanel();
        var standalone = new java.util.EnumMap<ArmorPanel.Stat, Double>(ArmorPanel.Stat.class);
        for (EquipmentSlot slot : ArmorTraitSources.SLOTS) {
            ItemStack stack = wearer.getItemBySlot(slot);
            if (!(stack.getItem() instanceof ForgedArmorItem armor) || armor.part().slot() != slot) continue;
            var stats = ArmorMaterialStats.compute(armor.style(), armor.part(), stack);
            if (ForgedArmorItem.usesWeightedComponents(stack)) panel.add(WeightedArmorPiece.read(armor, stack));
            else panel.addLegacy(stats, armor.style(), armor.part());
            for (var stat : ArmorPanel.Stat.values()) standalone.merge(stat, stat.amount.applyAsDouble(stats), Double::sum);
        }
        var totals = panel.equipped();
        for (var stat : ArmorPanel.Stat.values()) {
            var attribute = wearer.getAttribute(stat.attribute.get());
            if (attribute == null) continue;
            double adjustment = stat.amount.applyAsDouble(totals) - standalone.getOrDefault(stat, 0D);
            if (Math.abs(adjustment) < 1e-12) adjustment = 0;
            var previous = attribute.getModifier(stat.adjustmentId);
            if (previous != null && previous.getAmount() == adjustment) continue;
            if (previous != null) attribute.removeModifier(stat.adjustmentId);
            if (adjustment != 0) attribute.addTransientModifier(new AttributeModifier(stat.adjustmentId,
                    "forbidden hex armor set " + stat.key, adjustment, operation(stat.attribute.get())));
        }
        // Forge posts before vanilla has finished installing every changed slot.
        if (!wearer.level().isClientSide) ArmorTraitRuntime.equipmentChanged(wearer, totals.movementMultiplier() * 100);
        HEALTH_CHECK.add(wearer);
    }

    private static final java.util.Set<net.minecraft.world.entity.LivingEntity> HEALTH_CHECK =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    static void clearServerState() {
        HEALTH_CHECK.clear();
    }

    @SubscribeEvent
    public static void afterEquipmentUpdates(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        for (var wearer : HEALTH_CHECK) {
            if (wearer.getHealth() > wearer.getMaxHealth()) wearer.setHealth(wearer.getMaxHealth());
        }
        HEALTH_CHECK.clear();
    }

    @SubscribeEvent
    public static void onTagsUpdated(net.minecraftforge.event.TagsUpdatedEvent event) {
        WeightedArmorPiece.clearCache();
    }

    private static final java.util.Map<ForgedArmorItem, UUID> MOVEMENT_IDS = new java.util.concurrent.ConcurrentHashMap<>();

    static UUID movementId(ForgedArmorItem armor) {
        return MOVEMENT_IDS.computeIfAbsent(armor, item -> modifierId(item, item.part().slot(), MOVEMENT));
    }

    private static UUID modifierId(net.minecraft.world.item.Item item, EquipmentSlot slot, String name) {
        return UUID.nameUUIDFromBytes((item + ":" + slot.getName() + ":" + name).getBytes(StandardCharsets.UTF_8));
    }

    private static AttributeModifier.Operation operation(Attribute attribute) {
        return attribute == Attributes.MOVEMENT_SPEED ? AttributeModifier.Operation.MULTIPLY_BASE : AttributeModifier.Operation.ADDITION;
    }

    private static void add(ItemAttributeModifierEvent event, net.minecraft.world.entity.ai.attributes.Attribute attribute,
                            double amount, String name) {
        if (amount == 0 || !Double.isFinite(amount)) return;
        UUID id = modifierId(event.getItemStack().getItem(), event.getSlotType(), name);
        event.addModifier(attribute, new AttributeModifier(id, "forbidden hex " + name, amount,
                operation(attribute)));
    }
}
