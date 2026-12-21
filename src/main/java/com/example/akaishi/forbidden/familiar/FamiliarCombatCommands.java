package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Comparator;

import static com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill.*;
import static com.example.akaishi.forbidden.familiar.FamiliarBookMovement.*;
import static com.example.akaishi.forbidden.familiar.FamiliarBookSkillService.*;

/** Per-summon, interruptible orders. A successful execute only accepts the request. */
public final class FamiliarCombatCommands {
    private FamiliarBookSkill skill;
    private BlockPos destination;
    private LivingEntity patient;
    private Vec3 start;
    private int began;
    private int pulling;
    private boolean paid;
    private MobEffectInstance grace;

    public static boolean busy(FamiliarEntity f) { return f.combatCommands().skill != null; }

    public static boolean execute(FamiliarEntity f, ServerPlayer owner, FamiliarBookSkill skill,
                                  @Nullable BlockPos pos, @Nullable Entity target) {
        if (skill == null || !f.isOwnedBy(owner) || f.level() != owner.level() || !owner.isAlive()
                || owner.isSpectator() || f.distanceToSqr(owner) > 256 || busy(f) || FamiliarBookOrders.working(f, owner)
                || f.mode() != FamiliarMode.FOLLOW
                || f.getTarget() != null || !ready(f, skill)) return false;
        var order = f.combatCommands();
        if (!order.prepare(f, owner, skill, pos)) return false;
        order.skill = skill;
        order.start = owner.position();
        order.began = f.tickCount;
        order.pulling = 0;
        order.paid = false;
        f.getNavigation().stop();
        return true;
    }

    private boolean prepare(FamiliarEntity f, ServerPlayer owner, FamiliarBookSkill skill, BlockPos pos) {
        if (skill == HEALING_CHORUS) {
            var candidates = f.level().getEntitiesOfClass(LivingEntity.class, f.getBoundingBox().inflate(5),
                    e -> healable(f, owner, e) && e.getHealth() < e.getMaxHealth());
            patient = candidates.stream().min(Comparator.comparingDouble((LivingEntity e) -> e.getHealth() / e.getMaxHealth())
                    .thenComparing(LivingEntity::getUUID)).orElse(null);
            return patient != null;
        }
        if (pos == null || !owner.level().hasChunkAt(pos) || !owner.level().getWorldBorder().isWithinBounds(pos)) return false;
        if (skill == CURRENT_GUIDE) {
            Vec3 point = Vec3.atCenterOf(pos);
            if (!owner.isInWater() || !f.isInWater() || f.distanceToSqr(owner) > 9 || !water(owner, point) || !visible(owner, point)
                    || owner.position().distanceToSqr(point) > 64 || f.position().distanceToSqr(point) > 64) return false;
            destination = pos.immutable();
            return true;
        }
        if (skill != STEPPING_STONE && skill != ROPE_CROSSING) return false;
        // Contract clicks may name the support block or the open feet cell above it.
        BlockPos feet = standable(owner, pos) ? pos : pos.above();
        if (!owner.onGround() || !standable(owner, feet)) return false;
        Vec3 landing = Vec3.atBottomCenterOf(feet);
        Vec3 displacement = landing.subtract(owner.position());
        if (!visible(owner, landing.add(0, .1, 0))) return false;
        if (skill == STEPPING_STONE) {
            if (displacement.lengthSqr() > 16 || displacement.multiply(1,0,1).dot(owner.getLookAngle()) <= 0
                    || f.distanceToSqr(owner) > 4 || !headroom(owner)) return false;
        } else if (!owner.isShiftKeyDown() || displacement.lengthSqr() > 36 || Math.abs(displacement.y) > 1
                || !standable(owner, owner.blockPosition()) || !clear(owner, owner.position(), landing)
                || !clear(f, f.position(), landing.add(0, .4, 0))) return false;
        destination = feet.immutable();
        return true;
    }

    private static boolean headroom(ServerPlayer owner) {
        return clear(owner, owner.position(), owner.position().add(0, 2.25, 0));
    }

    private static boolean healable(FamiliarEntity f, ServerPlayer owner, LivingEntity e) {
        return e != null && e.isAlive() && e.level() == f.level() && f.distanceToSqr(e) <= 25
                && (e == owner || e instanceof FamiliarEntity other && other != f && other.isOwnedBy(owner) && !other.deathPending());
    }

    void hit(FamiliarEntity f, ServerPlayer owner) {
        if (skill == HEALING_CHORUS) stop(f, owner);
    }

    private void stop(FamiliarEntity f, ServerPlayer owner) {
        if (owner != null && grace != null && owner.getEffect(MobEffects.DOLPHINS_GRACE) == grace
                && !grace.isInfiniteDuration() && grace.getAmplifier() == 0 && grace.getDuration() <= 3) owner.removeEffect(MobEffects.DOLPHINS_GRACE);
        grace = null;
        skill = null;
        patient = null;
        destination = null;
        f.getNavigation().stop();
    }

    void ownerUnavailable(FamiliarEntity f) {
        if (skill != null) stop(f, null);
    }

    boolean tick(FamiliarEntity f, ServerPlayer owner) {
        if (skill == null) return false;
        if (f.mode() != FamiliarMode.FOLLOW || f.getTarget() != null || !owner.isAlive() || owner.isSpectator()
                || !f.hasEquippedSkill(skill) || !FamiliarTemplateSkillService.canUseNeeds(f)
                || !paid && !ready(f, skill) || f.distanceToSqr(owner) > 256 || f.tickCount - began > 300) {
            stop(f, owner);
            return false;
        }
        int elapsed = f.tickCount - began;
        switch (skill) {
            case HEALING_CHORUS -> {
                if (healable(f, owner, patient)) {
                    if (elapsed < 60) return true;
                    float health = patient.getHealth();
                    patient.heal((float) (4 + 2 * f.spellPower()));
                    if (patient.getHealth() > health) {
                        spend(f, skill);
                        var voice = switch (f.template()) {
                            case WOLF -> SoundEvents.WOLF_WHINE;
                            case CAT -> SoundEvents.CAT_PURR;
                            case BAT -> SoundEvents.BAT_AMBIENT;
                            case FROG -> SoundEvents.FROG_AMBIENT;
                            case PARROT -> SoundEvents.PARROT_AMBIENT;
                            case DRAGON -> SoundEvents.ENDER_DRAGON_AMBIENT;
                            default -> null;
                        };
                        if (voice != null) {
                            com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(f.level(),
                                    com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.familiarAction(
                                            voice, f.position(), 0.8F, 1.0F));
                        }
                    }
                }
            }
            case STEPPING_STONE -> {
                if (elapsed < 80 && f.distanceToSqr(owner) <= 4 && standable(owner, destination)) return true;
            }
            case CURRENT_GUIDE -> {
                Vec3 point = Vec3.atCenterOf(destination);
                if (elapsed < 100 && owner.isInWater() && f.isInWater() && water(f, point)
                        && f.distanceToSqr(owner) <= 9 && f.position().distanceToSqr(point) > .16) {
                    Vec3 next = step(f.position(), point, .15);
                    if (water(f, next) && fly(f, next, .15)) {
                        var existing = owner.getEffect(MobEffects.DOLPHINS_GRACE);
                        if ((existing == null || existing == grace && existing.getDuration() <= 1)
                                && owner.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, Math.min(3, 100 - elapsed)), f)) {
                            grace = owner.getEffect(MobEffects.DOLPHINS_GRACE);
                            if (!paid) spend(f, skill);
                            paid = true;
                        }
                        return true;
                    }
                }
            }
            case ROPE_CROSSING -> {
                if (rope(f, owner)) return true;
            }
            default -> { }
        }
        stop(f, owner);
        return false;
    }

    private boolean rope(FamiliarEntity f, ServerPlayer owner) {
        Vec3 end = Vec3.atBottomCenterOf(destination);
        if (!owner.isShiftKeyDown() || !standable(owner, destination)) return false;
        if (!paid) {
            if (owner.position().distanceToSqr(start) > .25 || !standable(owner, owner.blockPosition())) return false;
            Vec3 anchor = end.add(0, .4, 0);
            if (f.position().distanceToSqr(anchor) > .16) return fly(f, anchor, .45);
            start = owner.position();
            if (!clear(owner, start, end)) return false;
            paid = true;
            spend(f, skill);
        }
        Vec3 expected = start.lerp(end, pulling / 30d);
        Vec3 next = start.lerp(end, (pulling + 1) / 30d);
        if (owner.position().distanceToSqr(expected) > .36 || !clear(owner, owner.position(), next)) return false;
        owner.teleportTo(next.x, next.y, next.z);
        owner.setDeltaMovement(Vec3.ZERO);
        owner.fallDistance = 0;
        return ++pulling < 30;
    }

    public static void jump(ServerPlayer owner) {
        if (!owner.onGround()) return;
        var eligible = FamiliarSoulAbilityService.nearby(owner).stream().filter(f -> {
            var order = f.combatCommands();
            return order.skill == STEPPING_STONE && f.mode() == FamiliarMode.FOLLOW && ready(f, STEPPING_STONE)
                    && f.tickCount - order.began < 80 && f.distanceToSqr(owner) <= 4
                    && standable(owner, order.destination) && headroom(owner)
                    && Vec3.atBottomCenterOf(order.destination).distanceToSqr(owner.position()) <= 16;
        }).min(FamiliarBookSpells.nearestTo(owner));
        eligible.ifPresent(f -> {
            // Extra apex stays below one block under vanilla gravity, including jump boost.
            double speed = owner.getDeltaMovement().y;
            double extra = Math.min(.15, .072 / Math.max(.42, speed));
            owner.setDeltaMovement(owner.getDeltaMovement().add(0, extra, 0));
            owner.hurtMarked = true;
            spend(f, STEPPING_STONE);
            f.combatCommands().stop(f, owner);
        });
    }
}
