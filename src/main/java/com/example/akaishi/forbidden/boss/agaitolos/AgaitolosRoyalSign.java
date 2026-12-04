package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.UUID;

public final class AgaitolosRoyalSign extends PathfinderMob {
    public static final int SEAL = 1, ORB = 2, CROWN = 3;
    public static final double SEAL_HALF_WIDTH = .36;
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(AgaitolosRoyalSign.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> VECTOR = SynchedEntityData.defineId(AgaitolosRoyalSign.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Long> END = SynchedEntityData.defineId(AgaitolosRoyalSign.class, EntityDataSerializers.LONG);
    private AgaitolosEntity queen;
    private AgaitolosPhase phase;
    private UUID target;
    private Vec3 velocity = Vec3.ZERO, castOrigin = Vec3.ZERO;
    private AgaitolosRoyalSigns.SealSet seals;
    private static final EntityDataAccessor<Boolean> REFLECTED = SynchedEntityData.defineId(AgaitolosRoyalSign.class, EntityDataSerializers.BOOLEAN);

    public AgaitolosRoyalSign(EntityType<? extends AgaitolosRoyalSign> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setNoAi(true);
        setSilent(true);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(KIND, 0);
        entityData.define(VECTOR, new Vector3f());
        entityData.define(END, 0L);
        entityData.define(REFLECTED, false);
    }

    void bind(AgaitolosEntity boss, int kind, Vec3 position, Vec3 vector, int ticks, AgaitolosRoyalSigns.SealSet set) {
        queen = boss;
        phase = boss.getPhase();
        target = boss.getTarget().getUUID();
        castOrigin = boss.position();
        setPos(position);
        entityData.set(KIND, kind);
        entityData.set(VECTOR, vector.toVector3f());
        entityData.set(END, level().getGameTime() + Math.max(1, ticks));
        velocity = vector;
        seals = set;
    }

    public boolean isReflected() { return entityData.get(REFLECTED); }
    public int kind() { return entityData.get(KIND); }
    public Vec3 line() { return new Vec3(entityData.get(VECTOR)); }
    public long remaining() { return entityData.get(END) - level().getGameTime(); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isPickable() { return isAlive() && kind() != CROWN; }
    @Override public boolean canBeAffected(net.minecraft.world.effect.MobEffectInstance effect) { return false; }

    private boolean current() {
        return queen != null && queen.isAlive() && !queen.isRemoved() && queen.level() == level() && phase == queen.getPhase()
                && !queen.isIntroPlaying() && !queen.isRespawning()
                && queen.getTarget() != null && queen.getTarget().isAlive() && queen.getTarget().level() == level()
                && queen.canAttack(queen.getTarget()) && queen.getTarget().getUUID().equals(target);
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (!current()) { discard(); return; }
        if (remaining() <= 0) {
            if (kind() == SEAL && AgaitolosPerchMachine.ready(queen, false)) {
                seals.expired = true;
                Vec3 start = position(), end = start.add(line());
                for (LivingEntity victim : level().getEntitiesOfClass(LivingEntity.class, new AABB(start,end).inflate(.55,1.3,.55))) {
                    // Damage callbacks can synchronously revoke this seal or change the phase.
                    if (isRemoved() || !current()) break;
                    if (!AgaitolosRoyalSigns.targetInReach(queen, victim) || Math.abs(victim.getY()-start.y) > .7) continue;
                    if (AgaitolosRoyalSigns.lineDistanceSqr(victim.position(), start, end) <= SEAL_HALF_WIDTH * SEAL_HALF_WIDTH)
                        victim.hurt(damageSources().mobAttack(queen), 6f);
                }
            }
            discard(); return;
        }
        if (kind() != ORB) return;
        Vec3 from = position(), to = from.add(velocity);
        if (!AgaitolosPerchMachine.ready(queen,false) || !AgaitolosRoyalSigns.clearRay(queen,from,to)) { discard(); return; }
        if (to.subtract(castOrigin).horizontalDistanceSqr() > AgaitolosRoyalDuelShape.MAX_REACH * AgaitolosRoyalDuelShape.MAX_REACH
                || Math.abs(to.y - castOrigin.y) > 3.2) { discard(); return; }
        if (isReflected()) {
            AABB center = queen.getBoundingBox();
            Vec3 crystal = new Vec3(queen.getX(), queen.getY() + queen.getBbHeight()*.67, queen.getZ());
            AABB core = AABB.ofSize(crystal, center.getXsize()+.16,.88,center.getZsize()+.16);
            if (core.contains(from) || core.clip(from,to).isPresent()) {
                discard(); queen.royalDuel().stagger(queen, 24); return;
            }
        } else {
            LivingEntity hit = null;
            double nearest = Double.POSITIVE_INFINITY;
            for (LivingEntity victim : level().getEntitiesOfClass(LivingEntity.class, new AABB(from,to).inflate(.34))) {
                if (!AgaitolosRoyalSigns.targetInReach(queen,victim)) continue;
                AABB box = victim.getBoundingBox().inflate(.12);
                var contact = box.contains(from) ? java.util.Optional.of(from) : box.clip(from,to);
                if (contact.isEmpty() || contact.get().subtract(castOrigin).horizontalDistanceSqr() > 9) continue;
                double distance = from.distanceToSqr(contact.get());
                if (distance < nearest) { hit=victim; nearest=distance; }
            }
            if (hit != null) { hit.hurt(damageSources().mobAttack(queen), 6f); discard(); return; }
        }
        setPos(to);
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (isRemoved() || level().isClientSide || amount <= 0 || !current() || kind()==CROWN || remaining()<=0
                || !(source.getEntity() instanceof LivingEntity attacker) || attacker == queen || attacker == this
                || attacker.isSpectator() || queen.isAlliedTo(attacker)) return false;
        if (kind()==SEAL) {
            AgaitolosBattleSounds.play(level(), position(), AkaishiForbiddenSounds.AGAITOLOS_SFX_SIGN_BREAK);
            discard();
            queen.noticeBrokenSeal();
            if (--seals.remaining == 0 && !seals.expired) queen.royalDuel().stagger(queen, 24);
            return true;
        }
        if (kind()!=ORB || isReflected() || source.getDirectEntity()!=attacker || !(attacker instanceof Player)) return false;
        entityData.set(REFLECTED, true);
        velocity = attacker.getLookAngle().normalize().scale(.32);
        entityData.set(VECTOR, velocity.toVector3f());
        AgaitolosBattleSounds.play(level(), position(), AkaishiForbiddenSounds.AGAITOLOS_SFX_ORB_RICOCHET);
        return true;
    }
}
