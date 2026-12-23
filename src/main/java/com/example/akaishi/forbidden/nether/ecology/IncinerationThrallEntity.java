package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class IncinerationThrallEntity extends UpperHostileEntity {
    private static final String RECRUITED = "FHIncinerationThrallRecruited";
    private UUID leader;
    private BlockPos home;
    private int missingLeaderTicks;

    public IncinerationThrallEntity(EntityType<? extends UpperHostileEntity> type, Level level) {
        super(type, level);
        xpReward = 2;
    }

    @SubscribeEvent public static void recruit(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof IncinerationSpiritEntity spirit) || spirit.tickCount % 40 != 0
                || !(spirit.level() instanceof ServerLevel level) || !spirit.isAlive() || spirit.isNoAi()
                || spirit.getPersistentData().getBoolean(RECRUITED) || level.getDifficulty() == Difficulty.PEACEFUL
                || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                || !GrayManeHunterSpawns.upper(level, spirit.blockPosition())
                || level.getNearestPlayer(spirit, 48) == null) return;
        var type = AkaishiForbiddenEntities.INCINERATION_THRALL.get();
        UUID id = UUID.nameUUIDFromBytes(("forbidden_hex:thrall/" + spirit.getUUID()).getBytes(StandardCharsets.UTF_8));
        if (level.getEntity(id) != null) {
            spirit.getPersistentData().putBoolean(RECRUITED, true);
            return;
        }
        BlockPos anchor = spirit.hasRestriction() ? spirit.getRestrictCenter() : spirit.blockPosition();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos column = anchor.relative(side, 2);
            for (int dy = 1; dy >= -2; dy--) {
                BlockPos pos = column.above(dy);
                Vec3 feet = Vec3.atBottomCenterOf(pos);
                if (!GrayManeHunterSpawns.safeStep(level, type, feet)
                        || !level.noCollision(type.getDimensions().makeBoundingBox(feet))) continue;
                var thrall = (IncinerationThrallEntity) type.create(level);
                if (thrall == null) return;
                thrall.leader = spirit.getUUID();
                thrall.home = anchor.immutable();
                thrall.restrictTo(anchor, 20);
                thrall.setPersistenceRequired();
                thrall.setUUID(id);
                thrall.moveTo(feet.x, feet.y, feet.z, spirit.getYRot(), 0);
                thrall.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.MOB_SUMMONED, null, null);
                if (level.addFreshEntity(thrall)) spirit.getPersistentData().putBoolean(RECRUITED, true);
                return;
            }
        }
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (leader == null || tickCount % 10 != 0 || !(level() instanceof ServerLevel level)) return;
        if (!(level.getEntity(leader) instanceof IncinerationSpiritEntity spirit)) {
            // Adjacent chunks can unload independently. Only count absence while the arena is loaded.
            if (home != null && level.hasChunksAt(home.offset(-32, 0, -32), home.offset(32, 0, 32))
                    && (missingLeaderTicks += 10) >= 200) discard();
            return;
        }
        missingLeaderTicks = 0;
        if (!spirit.isAlive()) { discard(); return; }
        LivingEntity target = spirit.getTarget();
        if (target != null && canAttack(target) && spirit.insideArena(target.position())
                && distanceTo(target) <= getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE)) {
            setTarget(target);
        }
        if (!spirit.insideArena(position()) || getTarget() != null && !spirit.insideArena(getTarget().position())) {
            setTarget(null);
            getNavigation().moveTo(spirit, 1.15);
        } else if (getTarget() == null && distanceToSqr(spirit) > 25) {
            getNavigation().moveTo(spirit, 1.05);
        }
    }

    @Override public boolean isAlliedTo(Entity other) {
        return other instanceof IncinerationSpiritEntity || other instanceof IncinerationThrallEntity || super.isAlliedTo(other);
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        return !(source.getEntity() instanceof IncinerationSpiritEntity) && super.hurt(source, amount);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (leader != null) tag.putUUID("ThrallLeader", leader);
        if (home != null) tag.put("ThrallHome", NbtUtils.writeBlockPos(home));
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        leader = tag.hasUUID("ThrallLeader") ? tag.getUUID("ThrallLeader") : null;
        if (tag.contains("ThrallHome")) {
            home = NbtUtils.readBlockPos(tag.getCompound("ThrallHome"));
            restrictTo(home, 20);
        }
    }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_AMBIENT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_HURT.get(); }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds.ENTITY_EMBER_HOLLOW_DEATH.get(); }
    @Override public float getVoicePitch() { return super.getVoicePitch() * 1.08F; }
    @Override protected float getSoundVolume() { return 0.76F; }
}
