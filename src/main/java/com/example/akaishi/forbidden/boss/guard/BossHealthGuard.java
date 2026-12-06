package com.example.akaishi.forbidden.boss.guard;

import com.example.akaishi.forbidden.mixin.AgaitolosHealthDataAccess;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Server-side record of the boss's health and the current vanilla hit. */
public final class BossHealthGuard {
    private final LivingEntity boss;
    private final float damageLimit;
    private final int cooldownTicks;
    private boolean active;
    private float health;
    private DamageSource acceptedHit;
    private boolean settling;
    private boolean settled;
    private boolean deathStarted;
    private boolean encounterRemoval;

    public BossHealthGuard(LivingEntity boss, float damageLimit, int cooldownTicks) {
        this.boss = boss;
        this.damageLimit = damageLimit;
        this.cooldownTicks = cooldownTicks;
    }

    public void activate(float initialHealth) {
        if (active || boss.level().isClientSide()) return;
        health = initialHealth;
        deathStarted = health <= 0;
        active = true;
    }

    public boolean isActive() {
        return active;
    }

    public float health() {
        return health;
    }

    public boolean canSetHealth(float value) {
        return Float.isFinite(value) && (!active || !deathStarted && value >= health);
    }

    public void setEncounterHealth(float value) {
        health = Mth.clamp(value, 0.0F, boss.getMaxHealth());
        syncHealth();
    }

    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        if (active && accessor.equals(AgaitolosHealthDataAccess.forbiddenHex$healthData())) syncHealth();
    }

    public void syncHealth() {
        if (!active) return;
        var accessor = AgaitolosHealthDataAccess.forbiddenHex$healthData();
        Object synced = boss.getEntityData().get(accessor);
        if (!(synced instanceof Float value) || Float.compare(value, health) != 0) {
            boss.getEntityData().set(accessor, health);
        }
    }

    public boolean beginHit(DamageSource source) {
        if (acceptedHit != null || deathStarted) return false;
        acceptedHit = source;
        settled = false;
        return true;
    }

    public void endHit() {
        acceptedHit = null;
    }

    public boolean beginSettlement(DamageSource source) {
        if (acceptedHit == null || source != acceptedHit || settling || settled) return false;
        settling = true;
        return true;
    }

    public void endSettlement() {
        settling = false;
    }

    public boolean hitOnCooldown(long now, long previousHit) {
        return previousHit != Long.MIN_VALUE && now - previousHit < cooldownTicks;
    }

    public boolean settle(DamageSource source, float requestedHealth, long previousHit) {
        float current = boss.getHealth();
        if (!settling || settled || source != acceptedHit || !Float.isFinite(requestedHealth)
                || requestedHealth >= current || hitOnCooldown(boss.level().getGameTime(), previousHit)) return false;
        settled = true;
        float remaining = Math.max(requestedHealth, Math.max(0.0F, current - damageLimit));
        if (active) setEncounterHealth(remaining);
        else boss.setHealth(remaining);
        return true;
    }

    public boolean beginDeath(DamageSource source) {
        if (!settled || acceptedHit == null || source != acceptedHit || boss.getHealth() > 0 || deathStarted) return false;
        deathStarted = true;
        return true;
    }

    public boolean allowsRemoval(Entity.RemovalReason reason) {
        return !active || !reason.shouldDestroy() || encounterRemoval;
    }

    public void removeEncounter(Entity.RemovalReason reason) {
        encounterRemoval = true;
        try {
            boss.remove(reason);
        } finally {
            encounterRemoval = false;
        }
    }
}
