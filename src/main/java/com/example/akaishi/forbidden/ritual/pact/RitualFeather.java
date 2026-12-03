package com.example.akaishi.forbidden.ritual.pact;

import com.example.akaishi.AkaishiMod;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.extensions.common.IClientMobEffectExtensions;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.Consumer;

/** Owns the synchronized visual marker; vanilla owns the independently merged Slow Falling effect. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class RitualFeather extends MobEffect {
    public RitualFeather() {
        super(MobEffectCategory.BENEFICIAL, 0xA383CC);
    }

    public static boolean apply(LivingEntity target, Player actor, MobEffect marker, int durationTicks) {
        if (!(target.level() instanceof ServerLevel) || actor.level() != target.level() || durationTicks <= 0
                || !(marker instanceof RitualFeather)
                || LifePact.checkTarget(target, actor.getUUID(), true) != LifePact.Status.OK) return false;

        MobEffectInstance slow = new MobEffectInstance(MobEffects.SLOW_FALLING, durationTicks, 0, false, false, true);
        if (!target.canBeAffected(slow)) return false;
        MobEffectInstance appearance = new MobEffectInstance(marker, durationTicks, 0, false, false, false);
        if (!target.canBeAffected(appearance)) return false;

        // Let vanilla preserve any independent stronger or longer application, including its hidden-effect chain.
        target.addEffect(slow, actor);
        if (!target.hasEffect(MobEffects.SLOW_FALLING)) return false;
        target.addEffect(appearance, actor);
        return active(target.getEffect(marker));
    }

    public static boolean active(MobEffectInstance instance) {
        return instance != null && instance.getEffect() instanceof RitualFeather && !instance.endsWithin(0);
    }

    @Override
    public void addAttributeModifiers(LivingEntity entity, AttributeMap attributes, int amplifier) {
        super.addAttributeModifiers(entity, attributes, amplifier);
        MobEffectInstance instance = entity.getEffect(this);
        if (entity.level() instanceof ServerLevel level && active(instance)) {
            // Vanilla informs the affected player, but not players already tracking that entity.
            level.getChunkSource().broadcast(entity, new ClientboundUpdateMobEffectPacket(entity.getId(), instance));
        }
    }

    @Override
    public void removeAttributeModifiers(LivingEntity entity, AttributeMap attributes, int amplifier) {
        super.removeAttributeModifiers(entity, attributes, amplifier);
        if (entity.level() instanceof ServerLevel level) {
            level.getChunkSource().broadcast(entity, new ClientboundRemoveMobEffectPacket(entity.getId(), this));
        }
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer)
                || !(event.getTarget() instanceof LivingEntity target)) return;
        for (MobEffectInstance instance : target.getActiveEffects()) {
            if (active(instance)) {
                viewer.connection.send(new ClientboundUpdateMobEffectPacket(target.getId(), instance));
            }
        }
    }

    @Override
    public void initializeClient(Consumer<IClientMobEffectExtensions> consumer) {
        consumer.accept(new IClientMobEffectExtensions() {
            @Override
            public boolean isVisibleInInventory(MobEffectInstance instance) {
                return false;
            }
        });
    }
}
