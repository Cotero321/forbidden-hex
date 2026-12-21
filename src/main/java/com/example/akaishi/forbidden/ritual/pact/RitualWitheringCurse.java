package com.example.akaishi.forbidden.ritual.pact;

import com.example.akaishi.AkaishiMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.extensions.common.IClientMobEffectExtensions;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.Consumer;
import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class RitualWitheringCurse extends MobEffect {
    public RitualWitheringCurse() {
        super(MobEffectCategory.HARMFUL, 0x50484F);
    }

    public static boolean apply(ServerLevel level, Player actor, LivingEntity target, MobEffect marker, int radius,
                                int durationTicks, Predicate<LivingEntity> permitted) {
        if (!(marker instanceof RitualWitheringCurse) || durationTicks <= 0
                || !RitualBoundWound.eligible(level, actor, target, radius) || !permitted.test(target)) return false;

        MobEffectInstance wither = new MobEffectInstance(MobEffects.WITHER, durationTicks, 0, false, false, true);
        MobEffectInstance curse = new MobEffectInstance(marker, durationTicks, 0, false, false, true);
        if (!target.canBeAffected(wither) || !target.canBeAffected(curse)) return false;
        boolean alreadyCursed = active(target);
        boolean alreadyWithered = target.hasEffect(MobEffects.WITHER);
        if (!alreadyCursed && !target.addEffect(curse, actor)) return false;
        if (!target.addEffect(wither, actor) && !alreadyWithered) {
            if (!alreadyCursed) target.removeEffect(marker);
            return false;
        }
        if (alreadyCursed) target.addEffect(curse, actor);
        return active(target);
    }

    public static boolean active(LivingEntity entity) {
        for (MobEffectInstance instance : entity.getActiveEffects()) {
            if (instance.getEffect() instanceof RitualWitheringCurse && !instance.endsWithin(0)) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void takeMoreDamage(LivingHurtEvent event) {
        if (!event.getEntity().level().isClientSide && event.getAmount() > 0f && active(event.getEntity())) {
            event.setAmount(event.getAmount() * 1.20f);
        }
    }

    @Override
    public void initializeClient(Consumer<IClientMobEffectExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                consumer.accept(com.example.akaishi.forbidden.forge.client.visual.RitualStatusIcons.reuse(MobEffects.WITHER)));
    }
}
