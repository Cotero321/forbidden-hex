package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkServerSessions;
import com.example.akaishi.forbidden.magic.rework.ReworkTriggers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Player overrides actuallyHurt. Native armor, magic and gold hearts have already run.
 * Read the pool only after ALL LivingDamage subscribers (including nested damage) return.
 * No raw setHealth/life-payment interception, no global ForgeHooks replacement.
 */
@Mixin(Player.class)
public abstract class ReworkPersonalWardMixin {
    @WrapOperation(method="actuallyHurt",at=@At(value="INVOKE",target="Lnet/minecraftforge/common/ForgeHooks;onLivingDamage(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)F",remap=false))
    private float forbidden_hex$personalWard(LivingEntity victim, DamageSource source, float amount, Operation<Float> livingDamage) {
        float finalDamage=livingDamage.call(victim,source,amount);
        if (!(victim instanceof ServerPlayer player) || !player.isAlive() || player.isRemoved()) return finalDamage;
        var state=MagicStates.state(player);
        float residual=state==null?finalDamage:com.example.akaishi.forbidden.magic.visual.WardVisualEvents.absorb(
                player,state.reworkWard(),source,finalDamage,ReworkServerSessions.clock(player));
        // 置护 (batch 2, Q2=A): an anchored shared pool covers what this player's own ward left.
        residual=com.example.akaishi.forbidden.magic.rework.ReworkWardZones.absorb(player,residual);
        // 佑 (2026-11-26): the linked caster carries its share of what is left after this player's own ward.
        residual=com.example.akaishi.forbidden.magic.rework.ReworkGuardLink.settle(player,source,residual);
        com.example.akaishi.forbidden.magic.rework.ReworkWandCasting.chargeHurt(player,residual);
        ReworkTriggers.effectiveHit(player,source,residual);
        return residual;
    }
}
