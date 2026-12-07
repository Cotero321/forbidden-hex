package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.familiar.FamiliarBookProtection;
import com.example.akaishi.forbidden.familiar.FamiliarCombatCommands;
import com.example.akaishi.forbidden.familiar.FamiliarSoulBudget;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class FamiliarBookCombatEvents {
    private FamiliarBookCombatEvents() { }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void arrow(ProjectileImpactEvent event) {
        if (event.getImpactResult() != ProjectileImpactEvent.ImpactResult.DEFAULT
                || !(event.getProjectile() instanceof Arrow arrow) || arrow.getType() != EntityType.ARROW
                || arrow.getColor() != -1 || !(arrow.getOwner() instanceof LivingEntity shooter)
                || !(event.getRayTraceResult() instanceof EntityHitResult hit) || !(hit.getEntity() instanceof ServerPlayer owner)) return;
        if (FamiliarBookProtection.intercept(owner, shooter)) {
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE);
            arrow.discard();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void shield(ShieldBlockEvent event) {
        if (event.getBlockedDamage() > 0 && !event.getEntity().level().isClientSide
                && event.getDamageSource().getDirectEntity() instanceof FamiliarEntity f) {
            FamiliarBookProtection.blocked(f, event.getEntity());
        }
    }

    @SubscribeEvent
    public static void raiseShield(LivingEntityUseItemEvent.Start event) {
        if (!event.getEntity().level().isClientSide && event.getItem().canPerformAction(ToolActions.SHIELD_BLOCK)
                && FamiliarBookProtection.shieldDisabled(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void jump(LivingEvent.LivingJumpEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) FamiliarCombatCommands.jump(player);
    }

    @SubscribeEvent
    public static void retarget(LivingChangeTargetEvent event) {
        var mob = event.getEntity();
        if (!(mob.level() instanceof ServerLevel level) || !mob.getPersistentData().hasUUID("fhFeintCat")
                || mob.getPersistentData().getLong("fhFeintUntil") <= FamiliarSoulBudget.now(mob)) return;
        if (level.getEntity(mob.getPersistentData().getUUID("fhFeintCat")) instanceof FamiliarEntity f && f.isAlive()) {
            event.setNewTarget(f);
        }
    }

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level)) return;
        var tag = e.getPersistentData();
        if (tag.contains("fhBookShieldDisabledUntil")) {
            if (!FamiliarBookProtection.shieldDisabled(e)) tag.remove("fhBookShieldDisabledUntil");
            else if (e.isBlocking() || e.getUseItem().canPerformAction(ToolActions.SHIELD_BLOCK)) e.stopUsingItem();
        }
        if (!(e instanceof Mob mob) || !tag.hasUUID("fhFeintCat")) return;
        var cat = level.getEntity(tag.getUUID("fhFeintCat"));
        if (cat instanceof FamiliarEntity f && f.isAlive() && tag.getLong("fhFeintUntil") > FamiliarSoulBudget.now(e)) return;
        tag.remove("fhFeintCat");
        tag.remove("fhFeintUntil");
        if (cat instanceof FamiliarEntity f && mob.getTarget() == cat && f.ownerId() != null) {
            var owner = level.getPlayerByUUID(f.ownerId());
            mob.setTarget(owner != null && mob.canAttack(owner) ? owner : null);
        }
    }
}
