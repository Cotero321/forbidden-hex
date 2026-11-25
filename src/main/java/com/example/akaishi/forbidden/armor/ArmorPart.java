package com.example.akaishi.forbidden.armor;

import net.minecraft.world.entity.EquipmentSlot;

public enum ArmorPart {
    HELMET("helmet", EquipmentSlot.HEAD, 15),
    CHEST("chest", EquipmentSlot.CHEST, 40),
    LEGS("legs", EquipmentSlot.LEGS, 30),
    BOOTS("boots", EquipmentSlot.FEET, 15),
    ROBE_BOTTOM("robe_bottom", EquipmentSlot.LEGS, 30);

    private final String id;
    private final EquipmentSlot slot;
    private final int weight;

    ArmorPart(String id, EquipmentSlot slot, int weight) {
        this.id = id;
        this.slot = slot;
        this.weight = weight;
    }

    public String id() { return id; }
    public EquipmentSlot slot() { return slot; }
    public int weight() { return weight; }
}
