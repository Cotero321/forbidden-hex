package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.rework.ReworkCastSessions;
import com.example.akaishi.forbidden.magic.rework.ReworkServerSessions;
import com.example.akaishi.forbidden.magic.MagicStates;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** No static session map. Clone cancels before save in ForbiddenPlayerState itself. */
@Mod.EventBusSubscriber(modid=AkaishiMod.MOD_ID)
public final class ReworkSessionLifecycle {
    private ReworkSessionLifecycle() {}
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if(event.getEntity() instanceof ServerPlayer observer && event.getTarget() instanceof ServerPlayer owner) {
            var state=MagicStates.state(owner);
            if(state!=null) com.example.akaishi.forbidden.magic.visual.WardVisualEvents.syncTo(owner,observer,state.reworkWard());
        }
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent event){
        if (event.phase==TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
            com.example.akaishi.forbidden.magic.rework.ReworkWardZones.tick(player.getUUID(), player.serverLevel().getServer().overworld().getGameTime());
            var state=MagicStates.state(player);
            if (state!=null) {
                state.reworkWard().expire(ReworkServerSessions.clock(player));
                com.example.akaishi.forbidden.magic.visual.WardVisualEvents.flush(player,state.reworkWard(),net.minecraft.world.phys.Vec3.ZERO);
            }
            try { ReworkServerSessions.advance(player); }
            catch (RuntimeException error) {
                org.slf4j.LoggerFactory.getLogger(ReworkSessionLifecycle.class).error("Rework session tick failed for {}",player.getUUID(),error);
                ReworkServerSessions.cancel(player,ReworkCastSessions.Stop.ERROR);
            }
        }
    }
    /** 稳: effective damage taken while a 流 cast is live deflects its next pulse (ReworkChannels). */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void damaged(net.minecraftforge.event.entity.living.LivingDamageEvent event){
        if (event.getEntity() instanceof ServerPlayer player && event.getAmount()>0)
            com.example.akaishi.forbidden.magic.rework.ReworkChannels.hurt(player,event.getAmount());
    }
    /** Control slots: expiry, reload re-apply and segmented displacement run on the target's own server tick. */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void controlTick(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event){
        if (!event.getEntity().level().isClientSide()) {
            com.example.akaishi.forbidden.magic.rework.ReworkControl.tick(event.getEntity());
            com.example.akaishi.forbidden.magic.rework.ReworkErode.tick(event.getEntity());
            com.example.akaishi.forbidden.magic.rework.ReworkSeal.tick(event.getEntity());
        }
    }
    /** 屏 (2026-11-27): a registered hostile projectile whose move this tick crosses a live screen before its hit point
     * is stopped there; arrows read the impact result, throwables/hurting projectiles the cancel flag. */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGH)
    public static void screenImpact(net.minecraftforge.event.entity.ProjectileImpactEvent event){
        var projectile=event.getProjectile();
        if (projectile.level().isClientSide()) return;
        var ray=event.getRayTraceResult();
        if (com.example.akaishi.forbidden.magic.rework.ReworkScreen.interceptImpact(projectile,ray==null?null:ray.getLocation())) {
            event.setImpactResult(net.minecraftforge.event.entity.ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE);
            event.setCanceled(true);
        }
    }
    /** 置护 (batch 2, Q2=A): allies that are not players (players run through ReworkPersonalWardMixin). */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void placedWard(net.minecraftforge.event.entity.living.LivingDamageEvent event){
        if (!event.getEntity().level().isClientSide() && !(event.getEntity() instanceof net.minecraft.world.entity.player.Player)
                && event.getAmount()>0)
            event.setAmount(com.example.akaishi.forbidden.magic.rework.ReworkWardZones.absorb(event.getEntity(),event.getAmount()));
    }
    /** 屏: projectiles that crossed a live screen this tick without hitting anything (level tick END). */
    @SubscribeEvent public static void screenTick(TickEvent.LevelTickEvent event){
        if (event.phase==TickEvent.Phase.END && event.level instanceof net.minecraft.server.level.ServerLevel level)
            com.example.akaishi.forbidden.magic.rework.ReworkScreen.tickLevel(level);
    }
    /** 蚀: 20% healing suppression while any erode state is live on the target; never multiplied by layers. */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOW)
    public static void erodeHeal(net.minecraftforge.event.entity.living.LivingHealEvent event){
        if (event.getEntity().level().isClientSide()) return;
        float factor=com.example.akaishi.forbidden.magic.rework.ReworkErode.healFactor(event.getEntity());
        if (factor<1f) event.setAmount(event.getAmount()*factor);
    }
    /** 强 (2026-11-26, Q2=A): the caster's own later rework spell damage on another target, from the finite pool. */
    @SubscribeEvent public static void empowerHurt(net.minecraftforge.event.entity.living.LivingHurtEvent event){
        if (!event.getEntity().level().isClientSide() && event.getAmount()>0)
            event.setAmount(com.example.akaishi.forbidden.magic.rework.ReworkSelfBuffs.empowered(event.getEntity(),event.getSource(),event.getAmount()));
    }
    /** 反: 25% stance mitigation before the 流 deflection reader (LOWEST) and the personal ward; one melee counter. */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOW)
    public static void recoilDamage(net.minecraftforge.event.entity.living.LivingDamageEvent event){
        if (event.getEntity() instanceof ServerPlayer player && event.getAmount()>0)
            event.setAmount(com.example.akaishi.forbidden.magic.rework.ReworkSelfBuffs.recoiled(player,event.getSource(),event.getAmount()));
    }
    /** 封: a sealed Enderman cannot teleport (Forge ender-teleport hook: random, water/daylight and hurt escapes). */
    @SubscribeEvent public static void sealTeleport(net.minecraftforge.event.entity.EntityTeleportEvent.EnderEntity event){
        if (event.getEntity() instanceof net.minecraft.world.entity.LivingEntity living && !living.level().isClientSide()
                && com.example.akaishi.forbidden.magic.rework.ReworkSeal.sealed(living,com.example.akaishi.forbidden.magic.rework.ReworkSeal.Ability.ENDER_TELEPORT))
            event.setCanceled(true);
    }
    /** 隐 (2026-11-26, Q2=A): new mob acquisitions see a concealed player at x0.5; Bosses/current aggro unaffected. */
    @SubscribeEvent public static void concealVisibility(net.minecraftforge.event.entity.living.LivingEvent.LivingVisibilityEvent event){
        if (!event.getEntity().level().isClientSide()) {
            float factor=com.example.akaishi.forbidden.magic.rework.ReworkStealth.visibility(event.getEntity(),event.getLookingEntity());
            if (factor<1f) event.modifyVisibility(factor);
        }
    }
    /** 隐: attacking anything exposes the attacker. */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void concealAttack(net.minecraftforge.event.entity.living.LivingAttackEvent event){
        if (!event.getEntity().level().isClientSide() && !event.isCanceled()
                && event.getSource().getEntity() instanceof net.minecraft.world.entity.LivingEntity attacker && attacker!=event.getEntity())
            com.example.akaishi.forbidden.magic.rework.ReworkStealth.exposeIfConcealed(attacker);
    }
    /** 隐: effective damage taken exposes the victim. */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void concealDamaged(net.minecraftforge.event.entity.living.LivingDamageEvent event){
        if (!event.getEntity().level().isClientSide() && event.getAmount()>0)
            com.example.akaishi.forbidden.magic.rework.ReworkStealth.exposeIfConcealed(event.getEntity());
    }
    /** A target leaving its level ends in-flight displacement; persisted DR/slot state stays with the entity. */
    @SubscribeEvent public static void controlLeave(net.minecraftforge.event.entity.EntityLeaveLevelEvent event){
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof net.minecraft.world.entity.LivingEntity living)
            com.example.akaishi.forbidden.magic.rework.ReworkControl.forget(living);
    }
    /** 影 (2026-11-27, Q4=A): a goal-driven, non-boss mob newly locking a caster whose live decoy is within 16 blocks
     * of the mob turns to the decoy instead. Brain-driven mobs (piglins, wardens, ...) are left alone. */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOW)
    public static void decoyTarget(net.minecraftforge.event.entity.living.LivingChangeTargetEvent event){
        if (event.getEntity().level().isClientSide() || !(event.getEntity() instanceof net.minecraft.world.entity.Mob mob)
                || event.getTargetType()!=net.minecraftforge.event.entity.living.LivingChangeTargetEvent.LivingTargetType.MOB_TARGET) return;
        var decoy=com.example.akaishi.forbidden.magic.rework.ReworkDecoys.redirect(mob,event.getNewTarget());
        if (decoy!=null) event.setNewTarget(decoy);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){invalidate(event.getEntity());}
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event){invalidate(event.getEntity());}
    @SubscribeEvent public static void death(LivingDeathEvent event){
        if (event.getEntity() instanceof ServerPlayer player) invalidate(player);
    }
    @SubscribeEvent public static void stopping(ServerStoppingEvent event){
        for (ServerPlayer player:event.getServer().getPlayerList().getPlayers()) invalidate(player);
    }
    private static void invalidate(net.minecraft.world.entity.player.Player player) {
        if (!(player instanceof ServerPlayer)) return;
        var state=MagicStates.state(player);
        if (state!=null) {
            state.reworkSelfBuffs().clear();
            state.reworkStealth().clear();
            state.reworkGuardLink().clear();
            state.reworkMarks().clear();
            state.reworkScreen().clear();
            state.reworkDecoys().clear();
            state.reworkWard().clear();
            com.example.akaishi.forbidden.magic.visual.WardVisualEvents.flush((ServerPlayer)player,state.reworkWard(),net.minecraft.world.phys.Vec3.ZERO);
        }
        // 置护 / 置屏 / 屏笼 (batch 2): placed states never outlive their owner binding.
        com.example.akaishi.forbidden.magic.rework.ReworkWardZones.clear(player.getUUID());
        com.example.akaishi.forbidden.magic.rework.ReworkPlacedScreens.clear(player.getUUID());
        ReworkServerSessions.cancel(player,ReworkCastSessions.Stop.BINDING_INVALID);
    }
}
