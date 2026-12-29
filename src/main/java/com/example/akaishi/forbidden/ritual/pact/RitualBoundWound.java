package com.example.akaishi.forbidden.ritual.pact;

import com.example.akaishi.AkaishiMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.function.Predicate;

public final class RitualBoundWound {
    private static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(
            Registries.DAMAGE_TYPE, new ResourceLocation(AkaishiMod.MOD_ID, "ritual_bound_wound"));
    public static final int SUCCESS_SAN = 4;

    private RitualBoundWound() {}

    public record Preview(float plannedHp, float targetAvailableHp, float initiatorAvailableHp, boolean lethal) {}

    public record Vitality(float health, float absorption) {
        static Vitality of(LivingEntity entity) {
            return new Vitality(entity.getHealth(), entity.getAbsorptionAmount());
        }

        public float total() {
            return health + absorption;
        }

        public float lostComparedWith(Vitality after) {
            return Math.max(0f, total() - after.total());
        }
    }

    public record Wound(Vitality targetBefore, Vitality targetAfter,
                        Vitality initiatorBefore, Vitality initiatorAfter, float appliedToInitiator,
                        boolean targetAcceptedHit, boolean initiatorAcceptedHit) {
        public boolean succeeded() {
            return initiatorAcceptedHit && appliedToInitiator > 0f;
        }
    }

    public static Preview preview(Player actor, LivingEntity target, int halfHp) {
        float planned = halfHp * 0.5f;
        float targetAvailable = Vitality.of(target).total();
        float actorAvailable = Vitality.of(actor).total();
        return new Preview(planned, targetAvailable, actorAvailable, Math.min(planned, targetAvailable) >= actorAvailable);
    }

    public static boolean eligible(ServerLevel level, Player actor, LivingEntity target, int radius) {
        return target != actor && actor.level() == level && target.level() == level && actor.isAlive()
                && !actor.isCreative() && !actor.isSpectator() && !actor.isInvulnerable()
                && actor.distanceToSqr(target) <= (double) radius * radius
                && level.hasChunkAt(target.blockPosition()) && level.mayInteract(actor, target.blockPosition())
                && LifePact.checkTarget(target, actor.getUUID(), true) == LifePact.Status.OK;
    }

    /** The caller resolves the original pact and rechecks its shared player policy before reaching settlement. */
    public static Wound apply(ServerLevel level, Player actor, LivingEntity target, int halfHp, int radius,
                              Predicate<LivingEntity> permitted) {
        Vitality targetBefore = Vitality.of(target);
        Vitality actorBefore = Vitality.of(actor);
        if (halfHp <= 0 || !eligible(level, actor, target, radius) || !permitted.test(target)) {
            return new Wound(targetBefore, targetBefore, actorBefore, actorBefore, 0f, false, false);
        }
        float planned = halfHp * 0.5f;
        boolean targetHit = target.hurt(RitualHealthDamage.source(level, DAMAGE, actor, target, planned), planned);
        Vitality targetAfter = Vitality.of(target);
        float due = Math.min(planned, targetBefore.lostComparedWith(targetAfter));
        // The second hit is self-inflicted; other players are never treated as the attacker here.
        Vitality initiatorBefore = Vitality.of(actor);
        boolean initiatorHit = due > 0f && actor.level() == level && actor.isAlive()
                && actor.hurt(RitualHealthDamage.source(level, DAMAGE, null, actor, due), due);
        Vitality initiatorAfter = Vitality.of(actor);
        // Keep the actual pipeline damage applied when accepted (a Totem of Undying grants Absorption II
        // after saving the initiator, making net total() higher than before even though the hit resolved).
        float appliedToInitiator = initiatorHit ? due : 0f;
        return new Wound(targetBefore, targetAfter, initiatorBefore, initiatorAfter, appliedToInitiator, targetHit, initiatorHit);
    }
}
