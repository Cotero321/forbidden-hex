package com.example.akaishi.forbidden.boss.guard;

import com.example.akaishi.forbidden.mixin.BossHealthDataAccess;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public final class BossHealthGuard {
    private final LivingEntity owner;
    private boolean active;
    private float health;
    private DamageSource acceptedHit;
    private boolean settling;
    private boolean settled;
    private boolean deathStarted;
    private boolean removing;

    public BossHealthGuard(LivingEntity owner) {
        this.owner = owner;
    }

    public void start(float initialHealth) {
        if (active || owner.level().isClientSide()) return;
        health = Float.isFinite(initialHealth) ? Mth.clamp(initialHealth, 0F, owner.getMaxHealth()) : owner.getMaxHealth();
        deathStarted = health <= 0F;
        active = true;
        synchronize();
    }

    public boolean active() {
        return active;
    }

    public float health() {
        return health;
    }

    public void setExternalHealth(float value) {
        if (!deathStarted && Float.isFinite(value) && Math.min(value, owner.getMaxHealth()) >= health) {
            setTrustedHealth(value);
        }
    }

    public void setTrustedHealth(float value) {
        if (!Float.isFinite(value)) return;
        health = Mth.clamp(value, 0F, owner.getMaxHealth());
        synchronize();
    }

    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        if (active && accessor.equals(BossHealthDataAccess.forbiddenHex$healthData())) synchronize();
    }

    public void synchronize() {
        if (!active) return;
        var accessor = BossHealthDataAccess.forbiddenHex$healthData();
        Object synced = owner.getEntityData().get(accessor);
        if (!(synced instanceof Float value) || Float.compare(value, health) != 0) {
            owner.getEntityData().set(accessor, health);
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
        if (acceptedHit == null || source != acceptedHit || settling) return false;
        settling = true;
        return true;
    }

    public void endSettlement() {
        settling = false;
    }

    public boolean applyDamage(DamageSource source, float requestedHealth, float limit, long lastHit, int cooldown) {
        float current = owner.getHealth();
        if (!settling || settled || source != acceptedHit || !Float.isFinite(requestedHealth) || requestedHealth >= current
                || (lastHit != Long.MIN_VALUE && owner.level().getGameTime() - lastHit < cooldown)) return false;
        settled = true;
        float remaining = Math.max(requestedHealth, Math.max(0F, current - limit));
        if (active) setTrustedHealth(remaining);
        else owner.setHealth(remaining);
        return true;
    }

    public boolean beginDeath(DamageSource source) {
        if (acceptedHit == null || acceptedHit != source || owner.getHealth() > 0F || deathStarted) return false;
        deathStarted = true;
        return true;
    }

    public boolean deathStarted() {
        return deathStarted;
    }

    public boolean allowsRemoval(Entity.RemovalReason reason) {
        return !active || !reason.shouldDestroy() || removing;
    }

    public void runRemoval(Runnable task) {
        boolean wasRemoving = removing;
        removing = true;
        try {
            task.run();
        } finally {
            removing = wasRemoving;
        }
    }
}
