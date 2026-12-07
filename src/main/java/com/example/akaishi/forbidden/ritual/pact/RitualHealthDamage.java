package com.example.akaishi.forbidden.ritual.pact;

import com.example.akaishi.AkaishiMod;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/** Preserve each ritual's planned cap while using the standard damage and protection chain. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class RitualHealthDamage {
    private RitualHealthDamage() {}

    static DamageSource source(ServerLevel level, ResourceKey<DamageType> type, @Nullable Entity actor, LivingEntity victim, float limit) {
        return new LimitedSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type),
                actor, limit, victim.getAbsorptionAmount());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeMitigation(LivingHurtEvent event) {
        if (event.getSource() instanceof LimitedSource source) {
            event.setAmount(capped(event.getAmount(), source.limit));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterMitigation(LivingDamageEvent event) {
        if (event.getSource() instanceof LimitedSource source) {
            float absorptionLost = Math.max(0f, source.absorptionBefore - event.getEntity().getAbsorptionAmount());
            event.setAmount(capped(event.getAmount(), Math.max(0f, source.limit - absorptionLost)));
        }
    }

    private static float capped(float amount, float limit) {
        return amount > 0f ? Math.min(amount, limit) : 0f;
    }

    private static final class LimitedSource extends DamageSource {
        private final float limit;
        private final float absorptionBefore;

        private LimitedSource(Holder<DamageType> type, @Nullable Entity actor, float limit, float absorptionBefore) {
            super(type, actor);
            this.limit = limit;
            this.absorptionBefore = absorptionBefore;
        }
    }
}
