package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer;
import com.example.akaishi.forbidden.sound.composer.ModSoundRouter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

import static com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill.*;
import static com.example.akaishi.forbidden.familiar.FamiliarBookSkillService.*;

final class FamiliarBookSpells {
    private static final String BRAND = "forbidden_hex_familiar_ember_brand";

    private FamiliarBookSpells() { }

    static boolean legal(FamiliarEntity f, Player owner, LivingEntity target) {
        return FamiliarBehaviorService.validTarget(f, owner, target);
    }

    static boolean cast(FamiliarEntity f, Player owner, LivingEntity target, FamiliarBookSkill skill) {
        if (!f.hasLineOfSight(target)) return false;
        double power = f.spellPower();
        if (skill == EMBER_BRAND) {
            if (f.distanceToSqr(target) > 49) return false;
            CompoundTag brand = new CompoundTag();
            brand.putUUID("Caster", f.getUUID());
            brand.putUUID("Target", target.getUUID());
            brand.putLong("Until", FamiliarSoulBudget.now(f) + 80);
            brand.putFloat("Damage", (float) (2 + 4 * power));
            owner.getPersistentData().put(BRAND, brand);
            spend(f, skill);
            ModSoundRouter.broadcast(f.level(), EntityCombatAudioComposer.familiarAction(
                    AkaishiForbiddenSounds.FAMILIAR_SKILL_EMBER_BRAND.get(), target.position(), 0.65F, 1.12F));
            return true;
        }
        LivingEntity first = null;
        if (skill == CRYSTAL_FAN) {
            Vec3 facing = f.getLookAngle();
            List<LivingEntity> fan = f.level().getEntitiesOfClass(LivingEntity.class, f.getBoundingBox().inflate(6),
                    e -> f.distanceToSqr(e) <= 36 && legal(f, owner, e) && f.hasLineOfSight(e)
                            && e.getBoundingBox().getCenter().subtract(f.getEyePosition()).normalize().dot(facing) >= Math.cos(Math.PI / 6));
            if (fan.size() < 2) return false;
            fan.sort(nearestTo(f));
            for (int i = 0; i < Math.min(3, fan.size()); i++) {
                if (hit(f, fan.get(i), (float) (1 + 4 * power)) && first == null) first = fan.get(i);
            }
            if (first != null) {
                ModSoundRouter.broadcast(f.level(), EntityCombatAudioComposer.familiarAction(
                        AkaishiForbiddenSounds.FAMILIAR_SKILL_CRYSTAL_FAN.get(), f.position(), 0.78F, 1.0F));
            }
        } else if (skill == TIDAL_ECHO && f.isInWater() && f.distanceToSqr(target) <= 64) {
            float damage = (float) (2 + 8 * power);
            if (!hit(f, target, damage)) return false;
            first = target;
            ModSoundRouter.broadcast(f.level(), EntityCombatAudioComposer.familiarAction(
                    AkaishiForbiddenSounds.FAMILIAR_SKILL_CRYSTAL_FAN.get(), target.position(), 0.75F, 0.84F));
            if (target.isInWater()) {
                f.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(3),
                        e -> e != target && e.isInWater() && target.distanceToSqr(e) <= 9
                                && legal(f, owner, e) && target.hasLineOfSight(e)).stream()
                        .min(nearestTo(target)).ifPresent(e -> rawHit(f, e, damage * .5f));
            }
        }
        if (first == null) return false;
        spend(f, skill);
        afterCast(f, first);
        return true;
    }

    static Comparator<LivingEntity> nearestTo(LivingEntity center) {
        return Comparator.comparingDouble((LivingEntity e) -> center.distanceToSqr(e)).thenComparing(LivingEntity::getUUID);
    }

    private static boolean rawHit(FamiliarEntity f, LivingEntity target, float damage) {
        float before = target.getHealth() + target.getAbsorptionAmount();
        return target.hurt(f.damageSources().indirectMagic(null, f), damage)
                && target.getHealth() + target.getAbsorptionAmount() < before;
    }

    static boolean hit(FamiliarEntity f, LivingEntity target, float damage) {
        boolean focused = f.hasEquippedSkill(STILL_FOCUS) && f.combatActions().focusUntil > FamiliarSoulBudget.now(f);
        if (!rawHit(f, target, focused ? damage * 1.25f : damage)) return false;
        if (focused) f.combatActions().focusUntil = 0;
        return true;
    }

    static void afterCast(FamiliarEntity f, LivingEntity first) {
        if (!ready(f, TWIN_SOUL_REPRISE)) return;
        if (f.template() == FamiliarTemplateId.PARROT && f.mode() == FamiliarMode.GUARD
                && f.sourceEnergy() < TWIN_SOUL_REPRISE.cost() + FamiliarTemplateSkillService.PARROT_COST) return;
        spend(f, TWIN_SOUL_REPRISE);
        f.combatActions().repriseTarget = first.getUUID();
        f.combatActions().repriseAt = FamiliarSoulBudget.now(f) + 15;
        f.combatActions().repriseDamage = (float) (1 + 5 * f.spellPower());
    }

    static void ownerHit(Player owner, LivingEntity target) {
        CompoundTag brand = owner.getPersistentData().getCompound(BRAND);
        if (!brand.hasUUID("Target") || !brand.getUUID("Target").equals(target.getUUID())) return;
        owner.getPersistentData().remove(BRAND);
        if (brand.getLong("Until") <= FamiliarSoulBudget.now(owner) || !(owner.level() instanceof ServerLevel level)
                || !(level.getEntity(brand.getUUID("Caster")) instanceof FamiliarEntity f)
                || !f.isOwnedBy(owner) || !f.hasEquippedSkill(EMBER_BRAND) || !legal(f, owner, target)) return;
        // Finish the owner's damage transaction before applying a separate credited hit.
        f.combatActions().detonationTarget = target.getUUID();
        f.combatActions().detonationDamage = brand.getFloat("Damage");
    }

    static void expireBrand(Player owner) {
        var data = owner.getPersistentData();
        if (data.contains(BRAND) && data.getCompound(BRAND).getLong("Until") <= FamiliarSoulBudget.now(owner)) data.remove(BRAND);
    }

    static void tick(FamiliarEntity f, Player owner) {
        var state = f.combatActions();
        ServerLevel level = (ServerLevel) f.level();
        long now = FamiliarSoulBudget.now(f);
        if (state.detonationTarget != null) {
            var e = level.getEntity(state.detonationTarget);
            state.detonationTarget = null;
            if (e instanceof LivingEntity target && legal(f, owner, target) && f.hasEquippedSkill(EMBER_BRAND)) {
                // The direct hit just set vanilla's hurt immunity. Preserve its remaining window and the damage
                // that window is measured against, so follow-up hits are not compared to the brand damage.
                var access = (com.example.akaishi.forbidden.mixin.AncientLivingDamageAccess) target;
                int previous = target.invulnerableTime;
                float previousHurt = access.forbiddenHex$lastHurt();
                target.invulnerableTime = 0;
                try {
                    if (rawHit(f, target, state.detonationDamage)) {
                        ModSoundRouter.broadcast(level, EntityCombatAudioComposer.familiarSkill(
                                AkaishiForbiddenSounds.FAMILIAR_SKILL_EMBER_BRAND.get(), target.position(), 0.82F, 0.90F, true));
                    }
                }
                finally {
                    target.invulnerableTime = previous;
                    access.forbiddenHex$lastHurt(previousHurt);
                }
            }
        }
        if (state.repriseTarget != null && now >= state.repriseAt) {
            var e = level.getEntity(state.repriseTarget);
            state.repriseTarget = null;
            // Already paid at cast: a missed tick (owner briefly unavailable) still delivers within a short window.
            if (now - state.repriseAt <= 10 && f.hasEquippedSkill(TWIN_SOUL_REPRISE) && e instanceof LivingEntity target
                    && legal(f, owner, target) && f.distanceToSqr(target) <= 64 && f.hasLineOfSight(target)) {
                if (rawHit(f, target, state.repriseDamage)) {
                    ModSoundRouter.broadcast(level, EntityCombatAudioComposer.familiarAction(
                            AkaishiForbiddenSounds.FAMILIAR_SKILL_SPIRIT_BOLT.get(), target.position(), 0.68F, 0.88F));
                }
            }
        }
    }
}
