package com.example.akaishi.forbidden.forge.armor;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.armor.ArmorTraitCombat;
import com.example.akaishi.forbidden.armor.ArmorTraitRuntime;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class ArmorTraitEvents {
    private ArmorTraitEvents() {}

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent event) {
        ArmorTraitRuntime.tick(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void attack(AttackEntityEvent event) {
        ArmorTraitRuntime.attacked(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void mobAttack(LivingAttackEvent event) {
        if (ArmorTraitCombat.melee(event.getSource()) && event.getSource().getEntity() instanceof LivingEntity attacker)
            ArmorTraitRuntime.attacked(attacker);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide() || event.getAmount() <= 0) return;
        float amount = event.getAmount();
        if (ArmorTraitCombat.melee(event.getSource()) || ArmorTraitCombat.isDirectSpell(event.getSource())
                && !event.getSource().is(com.example.akaishi.forbidden.magic.MagicDamageTypes.MAGIC_RESISTIBLE)) {
            amount = ArmorTraitCombat.includeCharge(event.getEntity(), event.getSource(), amount);
        }
        event.setAmount(ArmorTraitCombat.mitigate(event.getEntity(), event.getSource(), amount));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide()) ArmorTraitRuntime.clear(event.getEntity());
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!event.getEntity().level().isClientSide()) ArmorTraitRuntime.clear(event.getEntity());
    }

    @SubscribeEvent
    public static void left(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity wearer)
            ArmorTraitRuntime.clear(wearer);
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) {
        ArmorTraitRuntime.cloneCooldowns(event.getOriginal(), event.getEntity());
    }
}
