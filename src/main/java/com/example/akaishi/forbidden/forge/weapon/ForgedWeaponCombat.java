package com.example.akaishi.forbidden.forge.weapon;

import com.example.akaishi.forbidden.action.core.ActionBuiltins;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.weapon.ForgedWeaponItem;
import com.example.akaishi.forbidden.weapon.WeaponForgeAssembly;
import com.example.akaishi.forbidden.weapon.WeaponStats;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.IdentityHashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class ForgedWeaponCombat {
    private static final String REPAIR_CREDIT = "WeaponRepairCredit";
    private record Swing(Entity target, ItemStack stack, boolean sprinting) {}
    private record Wear(LivingEntity target, ItemStack stack, double avoid, double repair) {}
    private static final Map<ServerPlayer, Swing> SWINGS = new IdentityHashMap<>();
    private static final Map<ServerPlayer, Wear> WEAR = new IdentityHashMap<>();
    private static final ThreadLocal<Hit> CURRENT = new ThreadLocal<>();

    /** 停服后统一清理锻造武器挥击/耐久追踪及迎击移动历史缓存。 */
    public static void clearAllServerState() {
        SWINGS.clear();
        WEAR.clear();
        CURRENT.remove();
        WeaponApproach.clearServerState();
    }

    private static class Hit {
        final LivingEntity victim;
        final DamageSource source;
        final double damageBonus;
        ShieldBlockEvent shield;
        boolean bonusConsumed;
        boolean lostHealth;

        Hit(LivingEntity victim, DamageSource source, double damageBonus) {
            this.victim = victim;
            this.source = source;
            this.damageBonus = damageBonus;
        }

        boolean blocked() { return shield != null && !shield.isCanceled() && shield.getBlockedDamage() > 0; }
        boolean fullyBlocked() { return blocked() && shield.getBlockedDamage() >= shield.getOriginalBlockedDamage(); }
    }

    private ForgedWeaponCombat() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void begin(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        WEAR.remove(player);
        SWINGS.remove(player);
        ItemStack stack = player.getMainHandItem();
        if (stack.getItem() instanceof ForgedWeaponItem) {
            SWINGS.put(player, new Swing(event.getTarget(), stack, player.isSprinting()));
        }
    }

    @SubscribeEvent
    public static void endTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            SWINGS.clear();
            WEAR.clear();
        }
    }

    /** Called at the existing Player.attack wrapper, solely around its primary Entity.hurt invocation. */
    public static boolean primaryHit(Entity target, DamageSource source, float damage, Operation<Boolean> hurt,
                                     float attackStrength) {
        if (!(source.getDirectEntity() instanceof ServerPlayer player)) {
            return hurt.call(target, source, damage);
        }
        LivingEntity victim = resolveVictim(player, target);
        if (victim == null) {
            return hurt.call(target, source, damage);
        }
        Swing swing = SWINGS.remove(player);
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof ForgedWeaponItem weapon)) return hurt.call(target, source, damage);
        WeaponStats stats = weapon.stats(stack);
        if (stats.durability() <= 1) return hurt.call(target, source, damage);

        boolean full = attackStrength == 1F;
        boolean realSwing = swing != null && (swing.target == target || swing.target == victim)
                && swing.stack == stack && !(player instanceof FakePlayer);
        boolean charged = realSwing && full;
        boolean hammer = full && weapon.recipe() == WeaponForgeAssembly.WARHAMMER && !victim.isDamageSourceBlocked(source);
        boolean shieldUser = victim.isUsingItem() && victim.getUseItem().canPerformAction(ToolActions.SHIELD_BLOCK);
        double bonus = charged ? stats.conditionalDamage(swing.sprinting,
                stats.trait("迎击") > 0 && WeaponApproach.approached(victim, player),
                victim.getAttributeValue(Attributes.ARMOR), victim.getHealth() <= victim.getMaxHealth() / 2) : 0;
        Hit previous = CURRENT.get();
        Hit hit = new Hit(victim, source, bonus);
        float health = victim.getHealth(), absorption = victim.getAbsorptionAmount();
        boolean accepted;
        CURRENT.set(hit);
        try {
            accepted = hurt.call(target, source, damage);
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
        if (accepted && !hit.fullyBlocked()
                && (hit.lostHealth || victim.getHealth() < health || victim.getAbsorptionAmount() < absorption)) {
            double impact = charged ? stats.impact(hammer, shieldUser && !hit.blocked()) : hammer ? WeaponStats.HEAVY_STRIKE : 0;
            if (impact > 0) {
                float yaw = player.getYRot() * Mth.DEG_TO_RAD;
                var before = victim.getDeltaMovement();
                victim.knockback(impact, Mth.sin(yaw), -Mth.cos(yaw));
                if (victim instanceof ServerPlayer && !before.equals(victim.getDeltaMovement())) victim.hurtMarked = true;
            }
            if (hammer) {
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(player.serverLevel(),
                        com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.playerWeaponImpact(
                                AkaishiForbiddenSounds.WEAPON_FORGED_WARHAMMER_SLAM.get(), victim.position(), 0.78F, 1.0F, true));
            } else if (charged && weapon.recipe() == WeaponForgeAssembly.SWORD) {
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(player.serverLevel(),
                        com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.playerWeaponImpact(
                                AkaishiForbiddenSounds.WEAPON_FORGED_SWORD_SLASH.get(), victim.position(), 0.68F, 1.0F, false));
            } else if (charged && weapon.recipe() == WeaponForgeAssembly.SPEAR) {
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(player.serverLevel(),
                        com.example.akaishi.forbidden.sound.composer.EntityCombatAudioComposer.playerWeaponImpact(
                                AkaishiForbiddenSounds.WEAPON_FORGED_SPEAR_THRUST.get(), victim.position(), 0.70F, 1.0F, false));
            }
            ActionSpec hitSpec = switch (weapon.recipe()) {
                case SWORD -> ActionBuiltins.FORGED_SWORD_SLASH;
                case SPEAR -> ActionBuiltins.FORGED_SPEAR_THRUST;
                case WARHAMMER -> ActionBuiltins.FORGED_WARHAMMER_SLAM;
            };
            ActionNetwork.playerController(player).tryStart(
                    hitSpec, player.serverLevel().getGameTime(), 1.0, hammer ? 1 : 0);
            if (realSwing) WEAR.put(player, new Wear(victim, stack, stats.trait("护刃") / 100,
                    charged ? stats.repairFraction() : 0));
        }
        return accepted;
    }

    private static LivingEntity resolveVictim(ServerPlayer player, Entity target) {
        if (target instanceof LivingEntity living) return living;
        if (target instanceof net.minecraftforge.entity.PartEntity<?> part
                && part.getParent() instanceof LivingEntity parent) return parent;
        if (target instanceof com.example.akaishi.forbidden.boss.chimera.ChimeraHeadHitbox head
                && head.ownerId() != null
                && player.serverLevel().getEntity(head.ownerId()) instanceof LivingEntity owner) return owner;
        return null;
    }

    public static void recordHealthLoss(LivingEntity victim, DamageSource source) {
        Hit hit = CURRENT.get();
        if (hit != null && hit.victim == victim && hit.source == source) hit.lostHealth = true;
    }

    @SubscribeEvent(receiveCanceled = true)
    public static void shield(ShieldBlockEvent event) {
        Hit hit = CURRENT.get();
        if (hit != null && hit.source == event.getDamageSource() && hit.victim == event.getEntity()) hit.shield = event;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hurt(LivingHurtEvent event) {
        Hit hit = CURRENT.get();
        if (hit != null && !hit.bonusConsumed && hit.source == event.getSource() && hit.victim == event.getEntity()
                && !hit.fullyBlocked() && event.getAmount() > 0) {
            hit.bonusConsumed = true;
            event.setAmount((float) (event.getAmount() * (1 + hit.damageBonus)));
        }
    }

    /** Vanilla calls hurtEnemy after the primary hit and retaliation. Settle only on that same stack. */
    public static void applyWear(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        Wear wear = attacker instanceof ServerPlayer player ? WEAR.remove(player) : null;
        if (wear != null && (wear.stack != stack || wear.target != target)) wear = null;
        if (wear != null && wear.avoid > 0 && attacker.getRandom().nextDouble() < wear.avoid) return;
        int before = stack.getDamageValue();
        stack.hurtAndBreak(1, attacker, entity -> entity.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        if (stack.isEmpty()) {
            stack.removeTagKey(REPAIR_CREDIT);
            return;
        }
        int loss = stack.getDamageValue() - before;
        if (wear == null || wear.repair <= 0 || loss <= 0) return;
        var tag = stack.getOrCreateTag();
        double credit = tag.getDouble(REPAIR_CREDIT);
        if (!(credit >= 0 && credit < 1)) credit = 0;
        credit += loss * wear.repair;
        int repair = (int) Math.floor(credit + 1e-12);
        if (repair > 0) stack.setDamageValue(Math.max(0, stack.getDamageValue() - repair));
        tag.putDouble(REPAIR_CREDIT, Math.max(0, credit - repair));
    }
}
