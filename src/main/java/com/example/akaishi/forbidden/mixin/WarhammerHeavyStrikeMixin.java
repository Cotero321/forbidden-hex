package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.weapon.ForgedWeaponItem;
import com.example.akaishi.forbidden.weapon.WeaponForgeAssembly;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class WarhammerHeavyStrikeMixin {
    // Forge 47.4.10 stores attack strength sampled at 0.5 ticks in float slot 4.
    // This invocation is the primary melee hit. Sweep targets use LivingEntity.hurt.
    @WrapOperation(method = "attack(Lnet/minecraft/world/entity/Entity;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean forbiddenHex$warhammerStrike(Entity target, DamageSource source, float damage,
            Operation<Boolean> hurt, @Local(index = 4) float attackStrength) {
        if (attackStrength != 1.0F || !(source.getDirectEntity() instanceof ServerPlayer attacker)
                || !(target instanceof LivingEntity victim)) return hurt.call(target, source, damage);

        ItemStack stack = attacker.getMainHandItem();
        if (!(stack.getItem() instanceof ForgedWeaponItem weapon) || weapon.recipe() != WeaponForgeAssembly.WARHAMMER
                || !ForgedWeaponItem.hasAssemblyData(stack) || victim.isDamageSourceBlocked(source)) {
            return hurt.call(target, source, damage);
        }

        float health = victim.getHealth();
        float absorption = victim.getAbsorptionAmount();
        boolean hit = hurt.call(target, source, damage);
        if (hit && (victim.getHealth() < health || victim.getAbsorptionAmount() < absorption)) {
            float yaw = attacker.getYRot() * Mth.DEG_TO_RAD;
            Vec3 before = victim.getDeltaMovement();
            victim.knockback(0.35D, Mth.sin(yaw), -Mth.cos(yaw));
            // Player.attack synchronizes the victim's velocity after this call, including PvP.
            if (victim instanceof ServerPlayer && !before.equals(victim.getDeltaMovement())) victim.hurtMarked = true;
            attacker.serverLevel().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                    SoundEvents.IRON_GOLEM_ATTACK, SoundSource.PLAYERS, 0.7F, 0.85F);
        }
        return hit;
    }
}
