package com.example.akaishi.forbidden.ritual.pact;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.MagicAttributes;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.extensions.common.IClientMobEffectExtensions;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;
import java.util.function.Consumer;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class RitualInfernalEmpower extends MobEffect {
    private static final int REFRESH_TICKS = 60;
    private static final int SECOND = 20;
    private static final String LAST_EXHAUSTION = "ForbiddenHexInfernalExhaustion";
    private static final String OWNED_STRENGTH = "ForbiddenHexInfernalStrength";
    private static final ThreadLocal<MobEffectInstance> GRANTING_STRENGTH = new ThreadLocal<>();
    private static final AttributeModifier SPELL_POWER = new AttributeModifier(
            UUID.fromString("ee242a5d-dfc0-4b2f-87cf-e6f6e84e6eff"), "infernal empowerment",
            0.15d, AttributeModifier.Operation.ADDITION);

    public RitualInfernalEmpower() {
        super(MobEffectCategory.BENEFICIAL, 0xD26B34);
        addAttributeModifier(Attributes.ATTACK_DAMAGE, "12e74e43-4263-49aa-bd7c-63c9b34053fe", 0.15d,
                AttributeModifier.Operation.MULTIPLY_BASE);
    }

    /** Call only after the field has paid for the current second. */
    public static int paidSecond(ServerLevel level, BlockPos core, int radius, MobEffect effect) {
        if (!(effect instanceof RitualInfernalEmpower empower)) return 0;
        Vec3 center = Vec3.atCenterOf(core);
        int refreshed = 0;
        for (Player player : level.players()) {
            if (player.distanceToSqr(center) <= (double) radius * radius && empower.refresh(player)) refreshed++;
        }
        return refreshed;
    }

    public boolean refresh(Player player) {
        if (!(player.level() instanceof ServerLevel level) || player.isSpectator() || !player.isAlive()) return false;
        MobEffectInstance instance = new MobEffectInstance(this, REFRESH_TICKS, 0, false, false, true);
        if (!player.addEffect(instance) && !player.hasEffect(this)) return false;
        giveStrength(player);

        var data = player.getPersistentData();
        long now = level.getGameTime();
        long age = now - data.getLong(LAST_EXHAUSTION);
        if (!data.contains(LAST_EXHAUSTION) || age < 0L || age >= SECOND) {
            player.causeFoodExhaustion(0.4f);
            data.putLong(LAST_EXHAUSTION, now);
        }
        return true;
    }

    private static void giveStrength(Player player) {
        var data = player.getPersistentData();
        MobEffectInstance current = player.getEffect(MobEffects.DAMAGE_BOOST);
        if (current != null && (!data.getBoolean(OWNED_STRENGTH) || current.getAmplifier() != 0)) return;
        MobEffectInstance incoming = new MobEffectInstance(MobEffects.DAMAGE_BOOST, REFRESH_TICKS, 0, false, false, true);
        GRANTING_STRENGTH.set(incoming);
        try {
            if (player.addEffect(incoming) && (current != null || player.getEffect(MobEffects.DAMAGE_BOOST) == incoming)) {
                data.putBoolean(OWNED_STRENGTH, true);
            }
        } finally {
            GRANTING_STRENGTH.remove();
        }
    }

    @SubscribeEvent
    public static void externalStrength(MobEffectEvent.Added event) {
        if (event.getEntity() instanceof Player player && !player.level().isClientSide
                && event.getEffectInstance().getEffect() == MobEffects.DAMAGE_BOOST
                && event.getEffectInstance() != GRANTING_STRENGTH.get()) {
            player.getPersistentData().remove(OWNED_STRENGTH);
        }
    }

    @Override
    public void addAttributeModifiers(LivingEntity entity, AttributeMap attributes, int amplifier) {
        super.addAttributeModifiers(entity, attributes, amplifier);
        AttributeInstance power = attributes.getInstance(MagicAttributes.SPELL_POWER.get());
        if (power != null && !power.hasModifier(SPELL_POWER)) power.addTransientModifier(SPELL_POWER);
    }

    @Override
    public void removeAttributeModifiers(LivingEntity entity, AttributeMap attributes, int amplifier) {
        super.removeAttributeModifiers(entity, attributes, amplifier);
        AttributeInstance power = attributes.getInstance(MagicAttributes.SPELL_POWER.get());
        if (power != null) power.removeModifier(SPELL_POWER);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        clear(event.getEntity());
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        clear(event.getEntity());
    }

    @SubscribeEvent
    public static void dimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
        clear(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.getEntity() instanceof Player player) clear(player);
    }

    private static void clear(Player player) {
        if (player.level().isClientSide) return;
        player.getActiveEffects().stream().map(MobEffectInstance::getEffect)
                .filter(RitualInfernalEmpower.class::isInstance).toList().forEach(player::removeEffect);
        var data = player.getPersistentData();
        if (data.getBoolean(OWNED_STRENGTH)) player.removeEffect(MobEffects.DAMAGE_BOOST);
        data.remove(OWNED_STRENGTH);
    }

    @Override
    public void initializeClient(Consumer<IClientMobEffectExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                consumer.accept(com.example.akaishi.forbidden.forge.client.visual.RitualStatusIcons.reuse(MobEffects.DAMAGE_BOOST)));
    }
}
