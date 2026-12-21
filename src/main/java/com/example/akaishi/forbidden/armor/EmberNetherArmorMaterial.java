package com.example.akaishi.forbidden.armor;

import com.example.akaishi.AkaishiMod;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.EnumMap;
import java.util.Map;

/**
 * 余烬幽冥套装材质参数（下界合金同级偏强，带击退抗性与高附魔值）。
 */
public enum EmberNetherArmorMaterial implements ArmorMaterial {
    INSTANCE;

    private static final Map<ArmorItem.Type, Integer> DURABILITY = new EnumMap<>(ArmorItem.Type.class);
    private static final Map<ArmorItem.Type, Integer> DEFENSE = new EnumMap<>(ArmorItem.Type.class);

    static {
        DURABILITY.put(ArmorItem.Type.HELMET, 462);
        DURABILITY.put(ArmorItem.Type.CHESTPLATE, 672);
        DURABILITY.put(ArmorItem.Type.LEGGINGS, 630);
        DURABILITY.put(ArmorItem.Type.BOOTS, 546);

        DEFENSE.put(ArmorItem.Type.HELMET, 4);
        DEFENSE.put(ArmorItem.Type.CHESTPLATE, 9);
        DEFENSE.put(ArmorItem.Type.LEGGINGS, 7);
        DEFENSE.put(ArmorItem.Type.BOOTS, 4);
    }

    @Override
    public int getDurabilityForType(ArmorItem.Type type) {
        return DURABILITY.getOrDefault(type, 462);
    }

    @Override
    public int getDefenseForType(ArmorItem.Type type) {
        return DEFENSE.getOrDefault(type, 4);
    }

    @Override
    public int getEnchantmentValue() {
        return 18;
    }

    @Override
    public SoundEvent getEquipSound() {
        return SoundEvents.ARMOR_EQUIP_NETHERITE;
    }

    @Override
    public Ingredient getRepairIngredient() {
        return Ingredient.of(Items.NETHERITE_INGOT);
    }

    @Override
    public String getName() {
        return AkaishiMod.MOD_ID + ":ember_nether";
    }

    @Override
    public float getToughness() {
        return 3.5F;
    }

    @Override
    public float getKnockbackResistance() {
        return 0.15F;
    }
}
