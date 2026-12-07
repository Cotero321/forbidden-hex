package com.example.akaishi.forbidden.familiar;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.LivingEntity;

import java.util.UUID;

/** Recipient-owned shared cooldowns, rolling healing and expiring soul shields. */
public final class FamiliarSoulBudget {
    private static final String ROOT = "forbidden_hex_familiar_soul_budget";
    private static final ThreadLocal<Boolean> HEALING = ThreadLocal.withInitial(() -> false);
    private FamiliarSoulBudget() { }
    public record HealingResult(float healed, float overflow) { }

    public static long now(LivingEntity entity) {
        return entity.getServer() == null ? entity.level().getGameTime()
                : entity.getServer().overworld().getGameTime();
    }
    private static CompoundTag data(LivingEntity entity) {
        CompoundTag persistent = entity.getPersistentData();
        if (!persistent.contains(ROOT, Tag.TAG_COMPOUND)) persistent.put(ROOT, new CompoundTag());
        return persistent.getCompound(ROOT);
    }
    public static boolean claim(LivingEntity target, String key, int ticks) {
        CompoundTag tag = data(target);
        long time = now(target);
        if (tag.getLong(key) > time) return false;
        tag.putLong(key, time + ticks);
        return true;
    }
    public static boolean isSoulHealing() { return HEALING.get(); }
    public static float heal(LivingEntity target, float amount) {
        return healWithOverflow(target, amount).healed();
    }
    public static HealingResult healWithOverflow(LivingEntity target, float amount) {
        if (!target.isAlive() || amount <= 0 || !Float.isFinite(amount) || HEALING.get()) return new HealingResult(0, 0);
        CompoundTag tag = data(target);
        ListTag entries = tag.getList("heals", Tag.TAG_COMPOUND);
        long time = now(target);
        float used = 0;
        for (int i = entries.size() - 1; i >= 0; i--) {
            CompoundTag e = entries.getCompound(i);
            if (e.getLong("at") <= time - 200 || e.getLong("at") > time) entries.remove(i);
            else used += e.getFloat("amount");
        }
        float request = Math.max(0, Math.min(amount, 6 - used));
        float before = target.getHealth();
        float missingBefore = Math.max(0, target.getMaxHealth() - before);
        HEALING.set(true);
        try { target.heal(request); } finally { HEALING.remove(); }
        float actual = Math.max(0, target.getHealth() - before);
        if (actual > 0) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("at", time);
            entry.putFloat("amount", actual);
            entries.add(entry);
        }
        tag.put("heals", entries);
        return new HealingResult(actual, admittedOverflow(request, missingBefore, actual));
    }
    public static float admittedOverflow(float request, float missingHealth, float actualHealing) {
        if (!Float.isFinite(request) || !Float.isFinite(missingHealth) || !Float.isFinite(actualHealing)
                || request <= 0 || missingHealth < 0 || actualHealing < 0) return 0;
        float admittedRequest = Math.min(request, missingHealth);
        return actualHealing + 1.0E-4F >= admittedRequest ? Math.max(0, request - missingHealth) : 0;
    }
    private static ListTag shields(LivingEntity target) {
        CompoundTag tag = data(target);
        ListTag entries = tag.getList("shields", Tag.TAG_COMPOUND);
        long time = now(target);
        for (int i = entries.size() - 1; i >= 0; i--)
            if (entries.getCompound(i).getLong("until") <= time
                    || entries.getCompound(i).getFloat("amount") <= 0) entries.remove(i);
        tag.put("shields", entries);
        return entries;
    }
    public static float shieldAmount(LivingEntity target) {
        float total = 0;
        ListTag entries = shields(target);
        for (int i = 0; i < entries.size(); i++) total += entries.getCompound(i).getFloat("amount");
        return total;
    }
    /** Personality shield grants retain the original six-point limit. */
    public static void shield(LivingEntity target, float grant) {
        if (Float.isFinite(grant)) topUpShield(target, Math.min(6, grant));
    }

    /** Fill to the requested total without stacking or refreshing older portions. */
    static boolean topUpShield(LivingEntity target, float grant) {
        return topUpShield(target, grant, null);
    }

    static boolean topUpShield(LivingEntity target, float grant, UUID wardSource) {
        return topUpShield(target, grant, wardSource, 120);
    }
    static boolean bookShield(LivingEntity target, float grant, int ticks) {
        return topUpShield(target, grant, null, ticks);
    }
    private static boolean topUpShield(LivingEntity target, float grant, UUID wardSource, int ticks) {
        if (!target.isAlive() || !Float.isFinite(grant)) return false;
        float add = grant - shieldAmount(target);
        if (add <= 0) return false;
        ListTag entries = shields(target);
        CompoundTag entry = new CompoundTag();
        entry.putFloat("amount", add);
        entry.putLong("until", now(target) + ticks);
        if (wardSource != null) entry.putUUID("TemplateWard", wardSource);
        entries.add(entry);
        return true;
    }
    public static float absorb(LivingEntity target, float damage) { return absorb(target, damage, null); }

    public static float absorb(LivingEntity target, float damage, LivingEntity attacker) {
        ListTag entries = shields(target);
        for (int i = 0; i < entries.size() && damage > 0; i++) {
            CompoundTag entry = entries.getCompound(i);
            float used = Math.min(damage, entry.getFloat("amount"));
            damage -= used;
            if (used > 0 && attacker != null && entry.hasUUID("TemplateWard")) {
                FamiliarBond.wardAbsorbed(target, attacker, entry.getUUID("TemplateWard"));
            }
            entry.putFloat("amount", entry.getFloat("amount") - used);
        }
        return Math.max(0, damage);
    }
}
