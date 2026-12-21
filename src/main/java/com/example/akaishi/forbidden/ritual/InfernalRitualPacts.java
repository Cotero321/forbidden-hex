package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class InfernalRitualPacts {
    private static final String WAGER = "ForbiddenHexRitualWagerUntil";
    private static final String PACT = "ForbiddenHexDeathPactUntil";
    private static final UUID EMPOWER = UUID.fromString("12e74e43-4263-49aa-bd7c-63c9b34053fe");
    private static final UUID DAMAGE = UUID.fromString("adbd548b-26cc-467b-b29a-f62180485127");
    private static final UUID SPEED = UUID.fromString("26140afc-3a4b-4814-8879-024683231b94");
    private static final UUID HEALTH = UUID.fromString("a89edde3-c27b-46c1-8d75-52ad8a3c8930");

    private InfernalRitualPacts() {}

    static @Nullable Component checkWager(Player actor) {
        if (actor.getPersistentData().contains(WAGER)) return InfernalRituals.message("wager_active");
        return SanityServiceImpl.instance().getSan(actor) < 30 ? InfernalRituals.message("san_low") : null;
    }

    static @Nullable Component startWager(Player actor) {
        if (actor.getPersistentData().contains(WAGER)) return InfernalRituals.message("wager_active");
        actor.getPersistentData().putLong(WAGER, actor.level().getGameTime() + 1200);
        wagerAttributes(actor);
        return null;
    }

    static @Nullable Component checkPact(Player actor) {
        if (actor.getPersistentData().contains(PACT)) return InfernalRituals.message("pact_active");
        return actor.getMaxHealth() <= 4 ? InfernalRituals.message("pact_health") : null;
    }

    static @Nullable Component startPact(Player actor) {
        Component problem = checkPact(actor);
        if (problem != null) return problem;
        actor.getPersistentData().putLong(PACT, actor.level().getGameTime() + 24000);
        modifier(actor.getAttribute(Attributes.MAX_HEALTH), HEALTH, "death pact", -4, AttributeModifier.Operation.ADDITION);
        actor.setHealth(Math.min(actor.getHealth(), actor.getMaxHealth()));
        return null;
    }

    private static void modifier(AttributeInstance instance, UUID id, String label, double amount, AttributeModifier.Operation operation) {
        if (instance == null) return;
        AttributeModifier current = instance.getModifier(id);
        if (current != null && current.getAmount() == amount) return;
        instance.removeModifier(id);
        if (amount != 0) instance.addTransientModifier(new AttributeModifier(id, label, amount, operation));
    }

    private static void wagerAttributes(Player actor) {
        AttributeInstance damage = actor.getAttribute(Attributes.ATTACK_DAMAGE);
        AttributeModifier empower = damage == null ? null : damage.getModifier(EMPOWER);
        modifier(damage, DAMAGE, "sanity wager", Math.max(0, .30 - (empower == null ? 0 : empower.getAmount())),
                AttributeModifier.Operation.MULTIPLY_BASE);
        modifier(actor.getAttribute(Attributes.ATTACK_SPEED), SPEED, "sanity wager", .20, AttributeModifier.Operation.MULTIPLY_BASE);
    }

    private static void endPact(Player actor) {
        actor.getPersistentData().remove(PACT);
        var health = actor.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.removeModifier(HEALTH);
    }

    private static void endWager(Player actor) {
        actor.getPersistentData().remove(WAGER);
        var damage = actor.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) damage.removeModifier(DAMAGE);
        var speed = actor.getAttribute(Attributes.ATTACK_SPEED);
        if (speed != null) speed.removeModifier(SPEED);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        Player actor = event.player;
        if (event.phase != TickEvent.Phase.END || actor.level().isClientSide) return;
        var data = actor.getPersistentData();
        long now = actor.level().getGameTime();
        if (data.contains(PACT) && data.getLong(PACT) <= now) endPact(actor);
        if (data.contains(WAGER)) {
            if (data.getLong(WAGER) > now) wagerAttributes(actor);
            else {
                endWager(actor);
                actor.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600));
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void interceptLethal(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof Player actor) || !(actor.level() instanceof ServerLevel level)
                || event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)
                || event.getAmount() < actor.getHealth() || event.getAmount() <= 0
                || actor.getPersistentData().getLong(PACT) <= level.getGameTime()) return;
        endPact(actor);
        event.setAmount(0);
        actor.setHealth(1);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, actor.getBoundingBox().inflate(4),
                target -> target.distanceToSqr(actor) <= 16 && InfernalRitualFields.hostile(target) && !actor.isAlliedTo(target))) {
            mob.knockback(1, actor.getX() - mob.getX(), actor.getZ() - mob.getZ());
        }
        actor.displayClientMessage(InfernalRituals.message("pact_saved"), true);
    }

    private static void clear(Player actor) {
        if (actor.level().isClientSide) return;
        endPact(actor);
        endWager(actor);
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) { clear(event.getEntity()); }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { clear(event.getEntity()); }
    @SubscribeEvent public static void died(LivingDeathEvent event) {
        if (event.getEntity() instanceof Player actor) clear(actor);
    }
}
