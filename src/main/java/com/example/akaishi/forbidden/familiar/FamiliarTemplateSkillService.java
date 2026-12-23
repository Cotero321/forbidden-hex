package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.Comparator;

public final class FamiliarTemplateSkillService {
    public static final int BAT_RANGE = 8;
    public static final int BAT_COST = 20;
    public static final int BAT_COOLDOWN = 80;
    public static final int PARROT_RANGE = 8;
    public static final int PARROT_COST = 40;
    public static final int PARROT_COOLDOWN = 400;
    private static final String RECOVERY = "templateSourceRecovery";
    private static final String COOLDOWN = "templateSkillUntil";
    private static final String OWNER_WARD = "forbidden_hex_parrot_ward_until";

    private FamiliarTemplateSkillService() { }

    public static int cost(FamiliarTemplateId template) {
        return switch (template) {
            case BAT -> BAT_COST;
            case PARROT -> PARROT_COST;
            default -> 0;
        };
    }

    /** Raw damage or shield points before the recipient's mitigation or existing shield. */
    public static float skillAmount(FamiliarEntity familiar) {
        double spellPower = familiar.spellPower();
        return switch (familiar.template()) {
            case BAT -> (float) (2 + 15 * spellPower);
            case PARROT -> (float) (2 + 10 * spellPower);
            default -> 0;
        };
    }

    public static int cooldown(FamiliarEntity familiar, Player owner) {
        long until = familiar.soulState().time(COOLDOWN);
        if (familiar.template() == FamiliarTemplateId.PARROT && owner != null) {
            until = Math.max(until, owner.getPersistentData().getLong(OWNER_WARD));
        }
        long now = FamiliarSoulBudget.now(familiar);
        return until <= now ? 0 : (int) Math.min(PARROT_COOLDOWN, until - now);
    }

    public static boolean canUseNeeds(FamiliarEntity familiar) {
        return familiar.isAlive() && !familiar.deathPending() && familiar.hunger() > 0 && familiar.mood() >= 20;
    }

    static void recover(FamiliarEntity familiar, Player owner) {
        int capacity = familiar.sourceEnergyCapacity();
        if (!familiar.template().isConfigured() || !canUseNeeds(familiar) || familiar.sourceEnergy() >= capacity
                || familiar.distanceToSqr(owner) > 64) return;
        if (familiar.soulState().claim(RECOVERY, FamiliarSoulBudget.now(familiar), 40)) {
            familiar.setSourceEnergy(familiar.sourceEnergy() + Math.min(6,
                    capacity - familiar.sourceEnergy()), capacity);
        }
    }

    public static boolean battleMode(FamiliarMode mode) {
        return mode == FamiliarMode.GUARD || mode == FamiliarMode.AGGRESSIVE;
    }

    static boolean castBat(FamiliarEntity familiar, Player owner, LivingEntity target) {
        if (familiar.template() != FamiliarTemplateId.BAT || familiar.sourceEnergy() < BAT_COST
                || cooldown(familiar, owner) != 0 || familiar.distanceToSqr(target) > BAT_RANGE * BAT_RANGE
                || !familiar.hasLineOfSight(target)) return false;
        float damage = skillAmount(familiar);
        if (!Float.isFinite(damage) || damage <= 0) return false;
        // Keep the kill credit without classifying this as a direct hit for soul effects.
        if (!FamiliarBookSpells.hit(familiar, target, damage)) return false;
        spend(familiar, BAT_COST, BAT_COOLDOWN);
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(familiar.level(),
                com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.familiarAction(
                        SoundEvents.BAT_AMBIENT, familiar.position(), 0.7F, 1.0F));
        FamiliarBookSpells.afterCast(familiar, target);
        return true;
    }

    public static void protectOwner(Player owner, LivingEntity attacker, float incoming) {
        if (!owner.isAlive() || owner.isSpectator() || incoming <= 0 || !Float.isFinite(incoming)) return;
        long now = FamiliarSoulBudget.now(owner);
        if (owner.getPersistentData().getLong(OWNER_WARD) > now) return;
        float shield = FamiliarSoulBudget.shieldAmount(owner);
        if (shield >= incoming) return;
        FamiliarSoulAbilityService.nearby(owner).stream()
                .filter(f -> f.template() == FamiliarTemplateId.PARROT && canUseNeeds(f)
                        && f.distanceToSqr(owner) <= PARROT_RANGE * PARROT_RANGE
                        && f.sourceEnergy() >= PARROT_COST && cooldown(f, owner) == 0
                        && FamiliarSoulAbilityService.isEnemy(f, attacker))
                .map(f -> new Ward(f, skillAmount(f)))
                .filter(ward -> Float.isFinite(ward.points()) && ward.points() > shield)
                .min(Comparator.comparingDouble((Ward ward) -> ward.familiar().distanceToSqr(owner))
                        .thenComparing(ward -> ward.familiar().getUUID()))
                .ifPresent(ward -> {
                    FamiliarEntity f = ward.familiar();
                    if (!FamiliarSoulBudget.topUpShield(owner, ward.points(), f.getUUID())) return;
                    spend(f, PARROT_COST, PARROT_COOLDOWN);
                    owner.getPersistentData().putLong(OWNER_WARD, now + PARROT_COOLDOWN);
                    com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(f.level(),
                            com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.familiarSkill(
                                    AkaishiForbiddenSounds.FAMILIAR_SKILL_WARD_SHIELD.get(), f.position(), 0.80F, 1.0F, true));
                });
    }

    private record Ward(FamiliarEntity familiar, float points) { }

    private static void spend(FamiliarEntity familiar, int cost, int ticks) {
        familiar.setSourceEnergy(familiar.sourceEnergy() - cost, familiar.sourceEnergyCapacity());
        familiar.soulState().time(COOLDOWN, FamiliarSoulBudget.now(familiar) + ticks);
    }
}
