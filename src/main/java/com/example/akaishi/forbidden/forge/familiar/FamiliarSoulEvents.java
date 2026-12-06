package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.familiar.*;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

import java.util.Comparator;

/** Forge bridge only; all personality state and budgets live in common services. */
@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class FamiliarSoulEvents {
    private static final String PROGRESSION_CREDIT = "forbidden_hex_familiar_kill_credit";
    private static final double PROGRESSION_TARGET_RANGE_SQR = 16 * 16;
    private static final int FAMILIAR_KILL_EXPERIENCE = 6;
    private static final int OWNER_KILL_EXPERIENCE = 4;
    private static final String PENDING_EFFECTS = "forbidden_hex_soul_shorten_effects";
    private static final ThreadLocal<Boolean> REAPPLYING = ThreadLocal.withInitial(() -> false);
    private FamiliarSoulEvents() { }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.getAmount() <= 0 || !FamiliarSoulAbilityService.direct(event.getSource())) return;
        LivingEntity target = event.getEntity();
        if (event.getSource().getEntity() instanceof FamiliarEntity f)
            event.setAmount(event.getAmount() * (float) FamiliarSoulAbilityService.attackDamageMultiplier(f, target));
        else if (event.getSource().getEntity() instanceof Player p
                && FamiliarSoulAbilityService.nearby(p).stream().anyMatch(f -> FamiliarSoulAbilityService.isEnemy(f, target)))
            event.setAmount(event.getAmount() * (float) (1 + FamiliarSoulAbilityService.ownerStrike(p)));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void bookAegis(LivingHurtEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner && event.getAmount() > 0)
            FamiliarBookProtection.beforeDamage(owner, event.getSource());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || event.getAmount() <= 0) return;
        LivingEntity attacker = event.getSource().getEntity() instanceof LivingEntity e ? e : null;
        boolean direct = FamiliarSoulAbilityService.direct(event.getSource());
        float amount = event.getAmount();
        if (direct && attacker != null) amount *= (float) (1 - FamiliarSoulAbilityService.reduction(victim, attacker));
        if (direct && attacker != null && victim instanceof Player owner) {
            FamiliarTemplateSkillService.protectOwner(owner, attacker, amount);
        }
        FamiliarBond.hostileExchange(victim, attacker, amount);
        amount = FamiliarSoulBudget.absorb(victim, amount, attacker);
        if (victim instanceof ServerPlayer owner) amount = FamiliarBookProtection.share(owner, event.getSource(), attacker, amount);
        FamiliarBookProtection.damaged(victim, event.getSource(), amount);
        event.setAmount(amount);
        if (attacker instanceof FamiliarEntity familiar && amount > 0) FamiliarBond.familiarHit(familiar, victim);
        if (amount <= 0 || !direct || attacker == null) return;
        FamiliarSoulAbilityService.damaged(victim, attacker);
        if (attacker instanceof FamiliarEntity f) FamiliarSoulAbilityService.onSuccessfulAttack(f, victim, Math.min(amount, victim.getHealth()));
        else if (attacker instanceof Player p) FamiliarSoulAbilityService.ownerHit(p, victim);
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide && event.getSource().getEntity() instanceof Player p)
            FamiliarSoulAbilityService.ownerKill(p, event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void awardFamiliarExperience(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        FamiliarBond.defeated(victim, event.getSource().getEntity());
        if (victim.level().isClientSide || !(victim instanceof Enemy) || victim.isAlive()
                || victim instanceof TamableAnimal pet && pet.isTame()
                || victim.getPersistentData().getBoolean(PROGRESSION_CREDIT)) return;

        var killer = event.getSource().getEntity();
        FamiliarEntity familiar;
        ServerPlayer owner;
        int points;
        if (killer instanceof FamiliarEntity attacker && attacker.ownerId() != null
                && victim.level().getPlayerByUUID(attacker.ownerId()) instanceof ServerPlayer player) {
            familiar = attacker;
            owner = player;
            points = FAMILIAR_KILL_EXPERIENCE;
        } else if (killer instanceof ServerPlayer player) {
            owner = player;
            familiar = FamiliarSoulAbilityService.nearby(owner).stream()
                    .filter(candidate -> canEarnExperience(candidate, victim))
                    .min(Comparator.comparingDouble((FamiliarEntity candidate) -> candidate.distanceToSqr(owner))
                            .thenComparing(FamiliarEntity::getUUID))
                    .orElse(null);
            points = OWNER_KILL_EXPERIENCE;
        } else return;

        if (familiar == null || !owner.isAlive() || owner instanceof FakePlayer || victim.isAlliedTo(owner)
                || !canEarnExperience(familiar, victim)) return;
        int previousLevel = familiar.levelValue();
        if (!familiar.gainExperience(points)) return;
        victim.getPersistentData().putBoolean(PROGRESSION_CREDIT, true);
        var contract = FamiliarRuntimeService.findContractForEntity(owner, familiar.getUUID());
        if (contract != null) {
            var data = FamiliarContractItem.readData(contract);
            if (data.active() && !data.deathPending() && data.familiarId().equals(familiar.familiarId())) {
                data.setLevel(familiar.levelValue());
                data.setExperience(familiar.experience());
                FamiliarContractItem.writeData(contract, data);
                owner.getInventory().setChanged();
            }
        }
        if (familiar.levelValue() > previousLevel) {
            owner.displayClientMessage(Component.translatable("familiar.forbidden_hex.progression.level_up",
                    familiar.getDisplayName(), familiar.levelValue()), true);
        }
    }

    private static boolean canEarnExperience(FamiliarEntity familiar, LivingEntity victim) {
        return familiar.isAlive() && !familiar.deathPending() && familiar.template().isConfigured()
                && familiar.levelValue() < FamiliarData.MAX_LEVEL
                && familiar.level() == victim.level() && familiar.distanceToSqr(victim) <= PROGRESSION_TARGET_RANGE_SQR
                && !victim.isAlliedTo(familiar);
    }

    @SubscribeEvent
    public static void drops(LivingDropsEvent event) {
        if (event.getEntity().level().isClientSide || !(event.getEntity() instanceof net.minecraft.world.entity.monster.Enemy)) return;
        Player player = event.getSource().getEntity() instanceof Player p ? p : null;
        if (event.getSource().getEntity() instanceof FamiliarEntity f && f.ownerId() != null)
            player = f.level().getPlayerByUUID(f.ownerId());
        if (player == null || event.getEntity().isAlliedTo(player)) return;
        java.util.UUID owner = player.getUUID();
        event.getDrops().forEach(item -> item.getPersistentData().putUUID(FamiliarSoulAbilityService.DROP_OWNER, owner));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pickup(PlayerEvent.ItemPickupEvent event) {
        if (!event.getEntity().level().isClientSide && !event.getStack().isEmpty())
            FamiliarSoulAbilityService.pickup(event.getEntity(), event.getOriginalEntity());
    }

    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && !event.player.level().isClientSide) {
            FamiliarSoulAbilityService.pickupRange(event.player);
            FamiliarBookProtection.landed(event.player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void applicable(MobEffectEvent.Applicable event) {
        if (!event.getEntity().level().isClientSide && FamiliarSoulAbilityService.cleanseable(event.getEffectInstance().getEffect())
                && FamiliarSoulAbilityService.immune(event.getEntity(), event.getEffectInstance().getEffect())) event.setResult(Event.Result.DENY);
    }

    @SubscribeEvent
    public static void effectAdded(MobEffectEvent.Added event) {
        if (REAPPLYING.get() || event.getEntity().level().isClientSide || !(event.getEntity() instanceof FamiliarEntity f)) return;
        MobEffectInstance effect = event.getEffectInstance();
        if (!FamiliarSoulAbilityService.cleanseable(effect.getEffect()) || effect.isInfiniteDuration()) return;
        double reduction = FamiliarSoulAbilityService.durationReduction(f);
        if (reduction <= 0) return;
        CompoundTag pending = f.getPersistentData().getCompound(PENDING_EFFECTS);
        pending.putInt(BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect()).toString(),
                Math.max(1, (int) Math.floor(effect.getDuration() * (1 - reduction))));
        f.getPersistentData().put(PENDING_EFFECTS, pending);
    }

    @SubscribeEvent
    public static void livingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide) return;
        FamiliarSoulAbilityService.tickBuffs(e);
        if (e instanceof FamiliarEntity f) FamiliarSoulAbilityService.afterDamageTick(f);
        CompoundTag pending = e.getPersistentData().getCompound(PENDING_EFFECTS);
        if (pending.isEmpty()) return;
        e.getPersistentData().remove(PENDING_EFFECTS);
        REAPPLYING.set(true);
        try {
            for (String key : pending.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                if (id == null) continue;
                MobEffect effect = BuiltInRegistries.MOB_EFFECT.get(id);
                MobEffectInstance current = e.getEffect(effect);
                if (current == null || current.getDuration() <= pending.getInt(key)) continue;
                MobEffectInstance replacement = new MobEffectInstance(effect, pending.getInt(key), current.getAmplifier(),
                        current.isAmbient(), current.isVisible(), current.showIcon());
                e.removeEffect(effect);
                e.addEffect(replacement);
            }
        } finally { REAPPLYING.remove(); }
    }
}
