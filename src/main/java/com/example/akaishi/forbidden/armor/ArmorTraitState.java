package com.example.akaishi.forbidden.armor;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** One live wearer's online clock. Only unexpired internal cooldowns survive unloading. */
final class ArmorTraitState {
    static final String COOLDOWNS = "forbidden_hex:armor_trait_cooldowns";
    static final String OUTPUT = "reaction_output";
    record Grant(double strength, long until) {}
    record Healing(long tick, double amount) {}
    static final class Worn {
        final ItemStack stack;
        final long since;
        double credit;
        Worn(ItemStack stack, long since) { this.stack = stack; this.since = since; }
    }

    final Map<String, Grant> grants = new HashMap<>();
    final Map<String, Integer> cooldowns = new HashMap<>();
    final Map<EquipmentSlot, Worn> worn = new EnumMap<>(EquipmentSlot.class);
    final ArrayDeque<Healing> healing = new ArrayDeque<>();
    final ArrayDeque<Long> casts = new ArrayDeque<>();
    final Map<String, Long> equippedSince = new HashMap<>();
    final Map<String, Long> recoveryDue = new HashMap<>();
    long tick, lastCombat, nextRepair = 200, lastOffensive;
    long lastTick = Long.MIN_VALUE;
    int still, brace, vine, sneak, ice, sprint, pulse;
    double pulseFraction;
    Vec3 previous;
    UUID chargedTarget;
    Grant pendingCharge, pendingWard, pendingFall;
    net.minecraft.world.damagesource.DamageSource chargeHit, wardHit, fallHit;
    UUID chargeVictim;
    double chargeShare;

    ArmorTraitState(LivingEntity wearer) {
        CompoundTag saved = wearer.getPersistentData().getCompound(COOLDOWNS);
        for (String key : saved.getAllKeys()) {
            int remaining = Math.min(200, saved.getInt(key));
            if (remaining > 0) cooldowns.put(key, remaining);
        }
        previous = wearer.position();
    }

    void save(LivingEntity wearer) {
        if (cooldowns.isEmpty()) {
            wearer.getPersistentData().remove(COOLDOWNS);
        } else {
            CompoundTag saved = new CompoundTag();
            cooldowns.forEach(saved::putInt);
            wearer.getPersistentData().put(COOLDOWNS, saved);
        }
    }

    void cool(LivingEntity wearer, String key, int ticks) {
        cooldowns.merge(key, ticks, Math::max);
        save(wearer);
    }

    boolean ready(String key) { return !cooldowns.containsKey(key); }

    void advance(LivingEntity wearer) {
        tick++;
        if (!cooldowns.isEmpty()) {
            cooldowns.replaceAll((key, value) -> value - 1);
            cooldowns.values().removeIf(value -> value <= 0);
            save(wearer);
        }
        while (!healing.isEmpty() && healing.peek().tick() <= tick - 200) healing.remove();
        while (!casts.isEmpty() && casts.peek() < tick - 160) casts.remove();
    }
}
