package com.example.akaishi.forbidden.magic.rework;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeHooks;

/**
 * 影 (2026-11-27, user Q3=A / Q4=A): the lightweight decoy left by 置影 / 附影.
 *
 * <p>Not a {@code Mob}: no AI, no pathing, never casts, carries no mark and deals no damage. Mobs may target it, but it
 * takes no health damage. A valid hit consumes it only when its paid hit trigger is armed. The entity type is
 * {@code noSave}/{@code noSummon} and {@link #shouldBeSaved} is false, so a chunk unload or a save/reload removes it and
 * nothing restores it. The owner reference is server-only; only the owner UUID is synced (placeholder skin).
 */
public final class ReworkDecoyEntity extends LivingEntity {
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(ReworkDecoyEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private ServerPlayer owner;
    private long until = Long.MIN_VALUE;
    private long lastHitSound = Long.MIN_VALUE;

    public ReworkDecoyEntity(EntityType<? extends ReworkDecoyEntity> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData() { super.defineSynchedData(); entityData.define(OWNER, Optional.empty()); }

    void bind(ServerPlayer owner, long until) {
        this.owner = owner; this.until = until;
        entityData.set(OWNER, Optional.of(owner.getUUID()));
    }
    public UUID ownerId() { return entityData.get(OWNER).orElse(null); }
    public ServerPlayer owner() { return owner; }
    /** Server clock tick (overworld game time) at which the decoy ends. */
    public long until() { return until; }

    @Override public void tick() {
        if (!level().isClientSide()) {
            ReworkDecoys.tick(this);
            if (isRemoved()) return;
        }
        super.tick();
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide() || isRemoved()) return false;
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            discard();
            return false;
        }
        // A decoy never takes life damage. Report a real attack on the live body, not kill/expiry/environment cleanup.
        if (!level().isClientSide() && !isRemoved() && owner != null && source.getEntity() != null
                && Float.isFinite(amount) && amount > 0) {
            long now = ReworkServerSessions.clock(owner);
            // Sound-only throttle: simultaneous contacts and per-tick attacks cannot stack the same hit cue.
            if (now < until && (lastHitSound == Long.MIN_VALUE || now - lastHitSound >= 4)) {
                lastHitSound = now;
                ReworkCastFx.sound(owner, (net.minecraft.server.level.ServerLevel) level(),
                        getBoundingBox().getCenter(), ReworkCastFx.Sound.DECOY_HIT);
            }
        }
        return amount > 0 && Float.isFinite(amount) && !isInvulnerableTo(source)
                && ForgeHooks.onLivingAttack(this, source, amount) && ReworkTriggers.effectiveHit(this, source, amount);
    }
    @Override public boolean isPushable() { return false; }
    @Override protected void doPush(Entity entity) {}
    @Override public boolean isAffectedByPotions() { return false; }
    @Override public boolean canBeAffected(MobEffectInstance effect) { return false; }
    @Override public boolean shouldBeSaved() { return false; }
    @Override public Iterable<ItemStack> getArmorSlots() { return List.of(); }
    @Override public ItemStack getItemBySlot(EquipmentSlot slot) { return ItemStack.EMPTY; }
    @Override public void setItemSlot(EquipmentSlot slot, ItemStack stack) {}
    @Override public HumanoidArm getMainArm() { return HumanoidArm.RIGHT; }
}
