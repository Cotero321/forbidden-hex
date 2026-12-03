package com.example.akaishi.forbidden.ritual.pact;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.ritual.RitualDonorClaims;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.UUID;
import java.util.function.Predicate;

public final class RitualLifeDrain {
    private static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(
            Registries.DAMAGE_TYPE, new ResourceLocation(AkaishiMod.MOD_ID, "ritual_life_drain"));
    private static final TagKey<EntityType<?>> DONORS = TagKey.create(
            Registries.ENTITY_TYPE, new ResourceLocation(AkaishiMod.MOD_ID, "ritual_life_donors"));

    private RitualLifeDrain() {}

    public enum Status {
        READY, FULL, CLAIMED, ACTOR_INVALID, DONOR_INVALID, LIMIT
    }

    public record Plan(Status status, @Nullable LivingEntity donor, float hp) {}

    public record Transfer(float donorHp, float recipientHp) {}

    @Nullable
    public static LivingEntity chooseDonor(ServerLevel level, BlockPos core, Player actor, int radius,
                                           Predicate<LivingEntity> permitted) {
        if (!actorInCircle(level, core, actor)) return null;
        Vec3 center = Vec3.atCenterOf(core);
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(core).inflate(radius),
                        candidate -> eligible(level, center, actor, candidate, radius, permitted))
                .stream()
                .min(Comparator.comparingDouble((LivingEntity entity) -> entity.distanceToSqr(center))
                        .thenComparing(Entity::getUUID))
                .orElse(null);
    }

    /** Supply the original UUID, current configuration and the HP remaining in the run's ledger. */
    public static Plan plan(ServerLevel level, BlockPos core, Player actor, UUID donorId, int radius,
                            int halfHpPerSecond, float remainingHp, Predicate<LivingEntity> permitted) {
        if (!actorInCircle(level, core, actor)) return new Plan(Status.ACTOR_INVALID, null, 0f);
        Entity original = level.getEntity(donorId);
        if (!(original instanceof LivingEntity donor)
                || !eligible(level, Vec3.atCenterOf(core), actor, donor, radius, permitted)) {
            return new Plan(Status.DONOR_INVALID, null, 0f);
        }
        if (remainingHp <= 0f) return new Plan(Status.LIMIT, donor, 0f);
        float missing = actor.getMaxHealth() - actor.getHealth();
        if (missing <= 0f) return new Plan(Status.FULL, donor, 0f);
        if (!RitualDonorClaims.available(donor)) return new Plan(Status.CLAIMED, donor, 0f);
        float hp = Math.min(remainingHp, Math.min(missing, Math.min(donor.getHealth() - 1f, halfHpPerSecond * 0.5f)));
        return new Plan(Status.READY, donor, hp);
    }

    /** Call once after a successful Source debit and while the caller owns the claim. */
    public static Transfer transfer(Player actor, LivingEntity donor, float hp) {
        if (!(donor.level() instanceof ServerLevel level) || actor.level() != level || !actor.isAlive()
                || !donor.isAlive() || donor == actor
                || LifePact.checkTarget(donor, actor.getUUID(), true) != LifePact.Status.OK) {
            return new Transfer(0f, 0f);
        }
        float beforeDonor = donor.getHealth();
        float beforeActor = actor.getHealth();
        float amount = Math.min(hp, Math.min(beforeDonor - 1f, actor.getMaxHealth() - beforeActor));
        if (!Float.isFinite(amount) || amount <= 0f) return new Transfer(0f, 0f);

        donor.hurt(RitualHealthDamage.source(level, DAMAGE, actor, donor, amount), amount);
        float extracted = Math.min(amount, Math.max(0f, beforeDonor - donor.getHealth()));
        if (extracted > 0f && actor.isAlive() && actor.level() == level) actor.heal(extracted);
        return new Transfer(extracted, Math.min(extracted, Math.max(0f, actor.getHealth() - beforeActor)));
    }

    public static boolean actorInCircle(ServerLevel level, BlockPos core, Player actor) {
        if (actor.level() != level || actor.isSpectator() || !actor.isAlive()) return false;
        Vec3 center = Vec3.atCenterOf(core);
        AABB circle = new AABB(center.subtract(4.5d, 2d, 4.5d), center.add(4.5d, 2d, 4.5d));
        return circle.contains(actor.position());
    }

    private static boolean eligible(ServerLevel level, Vec3 center, Player actor, LivingEntity donor,
                                    int radius, Predicate<LivingEntity> permitted) {
        if (donor == actor || donor.getHealth() <= 1f || donor.isInvulnerable()
                || donor.distanceToSqr(center) > (double) radius * radius
                || !level.hasChunkAt(donor.blockPosition()) || !level.mayInteract(actor, donor.blockPosition())
                || LifePact.checkTarget(donor, actor.getUUID(), true) != LifePact.Status.OK) return false;
        if (donor instanceof Player player) return !player.isCreative() && permitted.test(player);
        return donor instanceof Animal animal && !animal.isBaby() && donor.getType().is(DONORS)
                && permitted.test(donor);
    }
}
