package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.soul.SoulAffinity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.*;
import java.util.function.Consumer;

/** Server-authoritative familiar personalities. No mode changes and no vanilla potion-level scaling. */
public final class FamiliarSoulAbilityService {
    private static final String COMBAT = "forbidden_hex_soul_combat_until";
    private static final String BUFFS = "forbidden_hex_soul_buffs";
    private static final UUID SPEED = UUID.fromString("ea20fb74-bc76-44d9-a080-e3fef501dbd0");
    private static final UUID KNOCKBACK = UUID.fromString("ea20fb74-bc76-44d9-a080-e3fef501dbd1");
    private static final UUID SLOW = UUID.fromString("ea20fb74-bc76-44d9-a080-e3fef501dbd2");
    public static final String DROP_OWNER = "forbidden_hex_soul_drop_owner";
    private static final Set<MobEffect> CLEANSE = Set.of(MobEffects.POISON, MobEffects.WITHER,
            MobEffects.MOVEMENT_SLOWDOWN, MobEffects.WEAKNESS, MobEffects.BLINDNESS,
            MobEffects.CONFUSION, MobEffects.HUNGER, MobEffects.DIG_SLOWDOWN);
    private FamiliarSoulAbilityService() { }

    private record Soul(SoulAffinity affinity, int tier, double factor) {
        boolean auxiliary() { return tier >= 2; }
        double amount(double first, double last) { return (tier == 3 ? last : first) * factor; }
        String key(String suffix) { return affinity.id() + ":" + suffix; }
    }
    private static List<Soul> souls(FamiliarEntity f) {
        SoulAffinity main = SoulAffinity.byId(f.affinity()).orElse(null);
        if (main == null) return List.of();
        SoulAffinity echo = SoulAffinity.byId(f.secondAffinity()).orElse(null);
        Soul primary = new Soul(main, f.resonanceTier(), 1);
        if (echo == null || echo == main || echo.isVirtue() != main.isVirtue()) return List.of(primary);
        return List.of(primary, new Soul(echo, f.secondResonanceTier(), .5));
    }
    private static long now(LivingEntity e) { return FamiliarSoulBudget.now(e); }
    private static Player owner(FamiliarEntity f) {
        return f.ownerId() == null ? null : f.level().getPlayerByUUID(f.ownerId());
    }
    private static boolean operational(FamiliarEntity f) {
        Player p = owner(f);
        return !f.level().isClientSide && f.isAlive() && f.hunger() > 0 && f.mood() >= 20 && p != null && p.isAlive();
    }
    private static boolean support(FamiliarEntity f, Player p) {
        return operational(f) && p != null && p.isAlive() && p.level() == f.level() && f.distanceToSqr(p) <= 64;
    }
    public static List<FamiliarEntity> nearby(Player p) {
        if (p.level().isClientSide) return List.of();
        return p.level().getEntitiesOfClass(FamiliarEntity.class, p.getBoundingBox().inflate(8),
                f -> p.getUUID().equals(f.ownerId()) && support(f, p));
    }
    public static boolean isEnemy(FamiliarEntity f, LivingEntity target) {
        Player p = owner(f);
        if (target == null || p == null || !target.isAlive() || target == p || target == f
                || target instanceof FamiliarEntity || target instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isTame()
                || target.isAlliedTo(p) || target.isAlliedTo(f)) return false;
        if (target instanceof Player player) return p.canHarmPlayer(player) &&
                (p.getLastHurtByMob() == target || p.getLastHurtMob() == target);
        return target instanceof Enemy || target instanceof Mob mob && (mob.getTarget() == p || mob.getTarget() == f)
                || p.getLastHurtByMob() == target || f.getLastHurtByMob() == target;
    }
    public static boolean direct(DamageSource source) {
        Entity actor = source.getEntity(), immediate = source.getDirectEntity();
        return actor instanceof LivingEntity && (immediate == actor || immediate instanceof Projectile)
                && !source.is(DamageTypes.THORNS);
    }
    public static void combat(LivingEntity e) { e.getPersistentData().putLong(COMBAT, now(e) + 200); }
    private static boolean inCombat(FamiliarEntity f) {
        Player p = owner(f);
        return f.getPersistentData().getLong(COMBAT) > now(f)
                || p != null && p.getPersistentData().getLong(COMBAT) > now(f)
                || f.getTarget() != null && isEnemy(f, f.getTarget());
    }
    private static boolean parrot(FamiliarEntity f) { return f.template() == FamiliarTemplateId.PARROT; }
    private static boolean claim(FamiliarEntity f, Soul s, String key, int ticks) {
        return f.soulState().claim(s.key(key), now(f), ticks);
    }
    private static boolean markMatches(FamiliarEntity f, Soul s, LivingEntity target) {
        return f.soulState().time(s.key("markUntil")) > now(f)
                && f.soulState().text(s.key("target")).equals(target.getUUID().toString());
    }
    private static void mark(FamiliarEntity f, Soul s, LivingEntity target, int ticks) {
        f.soulState().text(s.key("target"), target.getUUID().toString());
        f.soulState().time(s.key("markUntil"), now(f) + ticks);
    }

    public static void tick(FamiliarEntity f) {
        if (!operational(f) || !f.soulState().claim("tick", now(f), 20)) return;
        Player p = owner(f);
        boolean together = support(f, p), fighting = inCombat(f);
        for (Soul s : souls(f)) {
            if (s.affinity() == SoulAffinity.PRIDE && f.getHealth() > f.getMaxHealth() * .8 && s.auxiliary())
                buff(f, "knockback", s.amount(.1, .2), 25);
            switch (s.affinity()) {
                case SLOTH -> {
                    if (fighting || f.soulState().time(s.key("restSince")) == 0) f.soulState().time(s.key("restSince"), now(f));
                    else if (s.auxiliary() && now(f) - f.soulState().time(s.key("restSince")) >= 100
                            && f.getHealth() < f.getMaxHealth() && claim(f, s, "restHeal", 200))
                        FamiliarSoulBudget.heal(f, (float) s.amount(1, 2));
                }
                case CHARITY -> {
                    if (!together || !f.soulState().ready(s.key("charity"), now(f))) break;
                    f.level().getEntitiesOfClass(LivingEntity.class, f.getBoundingBox().inflate(6),
                            e -> e != f && e.isAlive() && f.distanceToSqr(e) <= 36 && e.getHealth() < e.getMaxHealth()
                                    && (e == p || e.isAlliedTo(p) || e instanceof FamiliarEntity ally && p.getUUID().equals(ally.ownerId())))
                            .stream().min(Comparator.comparingDouble(e -> e.getHealth() / e.getMaxHealth())).ifPresent(e -> {
                                if (!FamiliarSoulBudget.claim(e, "charity", 300)) return;
                                claim(f, s, "charity", 300);
                                if (FamiliarSoulBudget.heal(e, (float) s.amount(2, 4)) > 0 && s.auxiliary())
                                    FamiliarSoulBudget.shield(e, (float) s.amount(2, 4));
                            });
                }
                case CHASTITY -> {
                    if (together && s.auxiliary() && f.soulState().ready(s.key("cleanse"), now(f))) {
                        MobEffectInstance effect = p.getActiveEffects().stream().filter(e -> CLEANSE.contains(e.getEffect())).findFirst().orElse(null);
                        if (effect != null && FamiliarSoulBudget.claim(p, "cleanse", 600) && claim(f, s, "cleanse", 600)) {
                            p.removeEffect(effect.getEffect());
                            if (s.tier() == 3) immune(p, effect.getEffect(), 60);
                        }
                    }
                }
                case PATIENCE -> {
                    if (!together || !fighting) { f.soulState().count(s.key("layers"), 0); f.soulState().time(s.key("charge"), now(f) + 120); }
                    else if (f.soulState().time(s.key("charge")) == 0) f.soulState().time(s.key("charge"), now(f) + 120);
                    else if (claim(f, s, "charge", 120)) f.soulState().count(s.key("layers"), Math.min(3, f.soulState().count(s.key("layers")) + 1));
                }
                case KINDNESS -> {
                    long due = f.soulState().time(s.key("healDue"));
                    if (due > 0 && due <= now(f)) {
                        f.soulState().time(s.key("healDue"), 0);
                        if (together && p.isAlive()) {
                            FamiliarSoulBudget.HealingResult result = FamiliarSoulBudget.healWithOverflow(p, (float) s.amount(2, 4));
                            if (s.auxiliary() && result.overflow() > 0)
                                FamiliarSoulBudget.shield(p, Math.min((float) s.amount(2, 4), result.overflow()));
                        }
                    }
                }
                default -> { }
            }
        }
    }

    /** Applied once to the original direct-damage event, not as a second hurt call. */
    public static double attackDamageMultiplier(FamiliarEntity f, LivingEntity target) {
        if (!operational(f) || parrot(f) || !isEnemy(f, target)) return 1;
        double bonus = 0;
        for (Soul s : souls(f)) {
            switch (s.affinity()) {
                case PRIDE -> { if (f.getHealth() > .8 * f.getMaxHealth()) bonus += s.amount(.04, .08); }
                case ENVY -> { if (target.getHealth() / target.getMaxHealth() > f.getHealth() / f.getMaxHealth()) bonus += s.amount(.06, .10); }
                case WRATH -> { if (f.soulState().time(s.key("rageUntil")) > now(f)) bonus += s.amount(.04, .08); }
                case DILIGENCE -> { if (s.auxiliary() && f.soulState().time(s.key("strikeUntil")) > now(f)) {
                    bonus += s.amount(.06, .12); f.soulState().time(s.key("strikeUntil"), 0);
                } }
                default -> { }
            }
        }
        return 1 + Math.min(.12, bonus);
    }
    /** Compatibility for non-context UI callers; actual attacks require a target. */
    public static double attackDamageMultiplier(FamiliarEntity f) { return 1; }

    public static double attackSpeedBonus(FamiliarEntity f) {
        if (!operational(f) || parrot(f)) return 0;
        double bonus = 0;
        for (Soul s : souls(f)) if (s.affinity() == SoulAffinity.WRATH && s.auxiliary()
                && f.soulState().time(s.key("rageUntil")) > now(f)) bonus += s.amount(.04, .08);
        return Math.min(.1, bonus);
    }
    public static double hungerMultiplier(FamiliarEntity f, boolean idle) {
        double reduction = 0;
        if (operational(f)) for (Soul s : souls(f)) {
            if (s.affinity() == SoulAffinity.SLOTH && !inCombat(f)) reduction += s.amount(.20, .35);
            if (s.affinity() == SoulAffinity.TEMPERANCE && (idle || s.auxiliary())) reduction += s.amount(.10, .20);
        }
        return 1 - Math.min(.5, reduction);
    }

    public static void onSuccessfulAttack(FamiliarEntity f, LivingEntity target, float actualDamage) {
        if (!operational(f) || actualDamage <= 0 || !isEnemy(f, target)) return;
        combat(f);
        for (Soul s : souls(f)) {
            if (s.affinity() == SoulAffinity.ENVY && s.auxiliary() &&
                    target.getHealth() / target.getMaxHealth() > f.getHealth() / f.getMaxHealth() && claim(f, s, "mark", 240)) mark(f, s, target, 120);
            if (s.affinity() == SoulAffinity.LUST) control(f, s, target);
            if (s.affinity() == SoulAffinity.GLUTTONY && claim(f, s, "feed", 240)) feed(f, s);
            if (s.affinity() == SoulAffinity.DILIGENCE) action(f, s, f);
        }
    }
    private static void feed(FamiliarEntity f, Soul s) {
        FamiliarSoulBudget.HealingResult result = FamiliarSoulBudget.healWithOverflow(f, (float) s.amount(2, 4));
        if (s.auxiliary() && result.overflow() > 0)
            FamiliarSoulBudget.shield(f, Math.min((float) s.amount(2, 4), result.overflow()));
    }
    private static void control(FamiliarEntity f, Soul s, LivingEntity target) {
        if (!f.hasLineOfSight(target) || f.distanceToSqr(target) > 64
                || !f.soulState().ready(s.key("control"), now(f)) || !FamiliarSoulBudget.claim(target, "control", 240)) return;
        claim(f, s, "control", 240);
        // Bosses may still carry the offensive mark, but never bypass their control immunity.
        if (target.canChangeDimensions() && !(target instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon)
                && !(target instanceof net.minecraft.world.entity.boss.wither.WitherBoss)
                && !(target instanceof com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity)
                && !(target instanceof com.example.akaishi.forbidden.boss.chimera.ChimeraEntity))
            buff(target, "slow", s.amount(.15, .25), s.tier() == 3 ? 60 : 40);
        if (s.auxiliary()) mark(f, s, target, 60);
    }
    private static void action(FamiliarEntity f, Soul s, LivingEntity recipient) {
        if (!f.soulState().claim(s.key("actionTick"), now(f), 20)) return;
        if (now(f) - f.soulState().time(s.key("lastAction")) > 160) f.soulState().count(s.key("actions"), 0);
        f.soulState().time(s.key("lastAction"), now(f));
        int count = f.soulState().count(s.key("actions")) + 1;
        if (count >= 3 && f.soulState().ready(s.key("diligence"), now(f)) && FamiliarSoulBudget.claim(recipient, "diligence", 240)) {
            claim(f, s, "diligence", 240);
            f.soulState().count(s.key("actions"), 0);
            buff(recipient, "speed", s.amount(.05, .10), s.tier() == 3 ? 100 : 80);
            if (s.auxiliary()) f.soulState().time(s.key("strikeUntil"), now(f) + 100);
        } else f.soulState().count(s.key("actions"), Math.min(3, count));
    }

    public static double reduction(LivingEntity victim, LivingEntity attacker) {
        double reduction = 0;
        if (victim instanceof FamiliarEntity f && operational(f)) for (Soul s : souls(f)) {
            if (s.affinity() == SoulAffinity.PRIDE && parrot(f) && f.getHealth() > f.getMaxHealth() * .8) reduction += s.amount(.04, .08);
            if (s.affinity() == SoulAffinity.ENVY && markMatches(f, s, attacker)) reduction += s.amount(.03, .05);
            if (s.affinity() == SoulAffinity.LUST && markMatches(f, s, attacker)) reduction += s.amount(.04, .06);
        }
        if (victim instanceof Player p) for (FamiliarEntity f : nearby(p)) for (Soul s : souls(f)) {
            if ((s.affinity() == SoulAffinity.ENVY && parrot(f) || s.affinity() == SoulAffinity.LUST && parrot(f))
                    && markMatches(f, s, attacker)) reduction += s.amount(s.affinity() == SoulAffinity.ENVY ? .03 : .04, s.affinity() == SoulAffinity.ENVY ? .05 : .06);
        }
        reduction = Math.min(.10, reduction);
        if (victim instanceof Player p) for (FamiliarEntity f : nearby(p)) for (Soul s : souls(f)) {
            if (!isEnemy(f, attacker)) continue;
            if (s.affinity() == SoulAffinity.HUMILITY && p.getHealth() < p.getMaxHealth() * .3
                    && f.soulState().ready(s.key("humility"), now(f)) && FamiliarSoulBudget.claim(p, "humility", 600)) {
                claim(f, s, "humility", 600); reduction += s.amount(.10, .20);
                if (s.auxiliary()) f.soulState().time(s.key("shieldAfter"), now(f) + 1);
            }
            if (s.affinity() == SoulAffinity.PATIENCE && f.soulState().count(s.key("layers")) > 0
                    && FamiliarSoulBudget.claim(p, "patience", 1)) {
                f.soulState().count(s.key("layers"), f.soulState().count(s.key("layers")) - 1);
                reduction += s.amount(.04, .08);
                if (s.auxiliary()) buff(p, "knockback", s.amount(.20, .40), 60);
            }
        }
        return Math.min(.20, reduction);
    }
    public static void damaged(LivingEntity victim, LivingEntity attacker) {
        if (victim instanceof FamiliarEntity f && operational(f) && isEnemy(f, attacker)) {
            combat(f);
            for (Soul s : souls(f)) if (s.affinity() == SoulAffinity.WRATH && !parrot(f) && claim(f, s, "rage", 240))
                f.soulState().time(s.key("rageUntil"), now(f) + 120);
        }
        if (victim instanceof Player p) for (FamiliarEntity f : nearby(p)) if (isEnemy(f, attacker)) {
            combat(p); combat(f);
            for (Soul s : souls(f)) {
                if (s.affinity() == SoulAffinity.WRATH && parrot(f) && f.soulState().ready(s.key("rage"), now(f))
                        && FamiliarSoulBudget.claim(p, "parrotRage", 300)) {
                    claim(f, s, "rage", 300); f.soulState().time(s.key("strikeUntil"), now(f) + 120);
                }
                if (s.affinity() == SoulAffinity.KINDNESS && f.soulState().ready(s.key("kindness"), now(f))
                        && FamiliarSoulBudget.claim(p, "kindness", 300)) {
                    claim(f, s, "kindness", 300); f.soulState().time(s.key("healDue"), now(f) + 40);
                }
            }
        }
    }
    public static void afterDamageTick(FamiliarEntity f) {
        if (!operational(f)) return;
        for (Soul s : souls(f)) if (s.affinity() == SoulAffinity.HUMILITY && s.auxiliary()) {
            long due = f.soulState().time(s.key("shieldAfter"));
            if (due > 0 && due <= now(f)) {
                f.soulState().time(s.key("shieldAfter"), 0);
                FamiliarSoulBudget.shield(f, (float) s.amount(2, 4));
            }
        }
    }
    public static double ownerStrike(Player p) {
        double bonus = 0;
        for (FamiliarEntity f : nearby(p)) if (parrot(f)) for (Soul s : souls(f))
            if ((s.affinity() == SoulAffinity.WRATH || s.affinity() == SoulAffinity.DILIGENCE)
                    && f.soulState().time(s.key("strikeUntil")) > now(f)) {
                bonus += s.affinity() == SoulAffinity.WRATH ? s.amount(.04, .08) : s.amount(.06, .12);
                f.soulState().time(s.key("strikeUntil"), 0);
            }
        return Math.min(.12, bonus);
    }
    public static void ownerHit(Player p, LivingEntity target) {
        for (FamiliarEntity f : nearby(p)) if (parrot(f) && isEnemy(f, target) && f.hasLineOfSight(target)) {
            combat(f); combat(p);
            for (Soul s : souls(f)) {
                if (s.affinity() == SoulAffinity.ENVY && target.getHealth() / target.getMaxHealth() > p.getHealth() / p.getMaxHealth()
                        && claim(f, s, "mark", 240)) mark(f, s, target, 120);
                if (s.affinity() == SoulAffinity.LUST) control(f, s, target);
            }
        }
    }
    public static void ownerCast(Player p) {
        for (FamiliarEntity f : nearby(p)) if (parrot(f)) for (Soul s : souls(f))
            if (s.affinity() == SoulAffinity.DILIGENCE) action(f, s, p);
    }
    public static void ownerKill(Player p, LivingEntity target) {
        for (FamiliarEntity f : nearby(p)) if (parrot(f) && isEnemyDead(f, target)) for (Soul s : souls(f))
            if (s.affinity() == SoulAffinity.GLUTTONY && claim(f, s, "feed", 300)) feed(f, s);
    }
    private static boolean isEnemyDead(FamiliarEntity f, LivingEntity target) {
        return target instanceof Enemy && !(target instanceof FamiliarEntity) && !target.isAlliedTo(owner(f));
    }

    public static void pickup(Player p, ItemEntity item) {
        if (!item.getPersistentData().hasUUID(DROP_OWNER) || !p.getUUID().equals(item.getPersistentData().getUUID(DROP_OWNER))) return;
        for (FamiliarEntity f : nearby(p)) for (Soul s : souls(f)) if (s.affinity() == SoulAffinity.GREED && s.auxiliary()
                && f.soulState().ready(s.key("loot"), now(f)) && FamiliarSoulBudget.claim(f, "loot", 400)) {
            claim(f, s, "loot", 400); FamiliarSoulBudget.shield(f, (float) s.amount(2, 4));
        }
    }
    public static void pickupRange(Player p) {
        if (p.tickCount % 5 != 0) return;
        double range = 0;
        for (FamiliarEntity f : nearby(p)) for (Soul s : souls(f)) if (s.affinity() == SoulAffinity.GREED) range = Math.max(range, s.amount(1, 2));
        if (range <= 0) return;
        for (ItemEntity item : p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(range + 1),
                e -> e.isAlive() && e.getPersistentData().hasUUID(DROP_OWNER)
                        && p.getUUID().equals(e.getPersistentData().getUUID(DROP_OWNER)))) {
            if (p.distanceToSqr(item) <= (range + 1) * (range + 1)) item.playerTouch(p);
        }
    }

    public static boolean cleanseable(MobEffect effect) { return CLEANSE.contains(effect); }
    public static double durationReduction(FamiliarEntity f) {
        double amount = 0;
        if (operational(f)) for (Soul s : souls(f)) if (s.affinity() == SoulAffinity.CHASTITY) amount += s.amount(.1, .2);
        return Math.min(.2, amount);
    }
    private static void immune(LivingEntity e, MobEffect effect, int ticks) {
        e.getPersistentData().putString("forbidden_hex_soul_immune", BuiltInRegistries.MOB_EFFECT.getKey(effect).toString());
        e.getPersistentData().putLong("forbidden_hex_soul_immune_until", now(e) + ticks);
    }
    public static boolean immune(LivingEntity e, MobEffect effect) {
        return e.getPersistentData().getLong("forbidden_hex_soul_immune_until") > now(e)
                && e.getPersistentData().getString("forbidden_hex_soul_immune").equals(BuiltInRegistries.MOB_EFFECT.getKey(effect).toString());
    }
    private static CompoundTag buffs(LivingEntity e) {
        if (!e.getPersistentData().contains(BUFFS)) e.getPersistentData().put(BUFFS, new CompoundTag());
        return e.getPersistentData().getCompound(BUFFS);
    }
    private static void buff(LivingEntity e, String key, double value, int ticks) {
        CompoundTag tag = buffs(e);
        if (tag.getLong(key + "Until") > now(e) && tag.getDouble(key) >= value) return;
        tag.putDouble(key, value); tag.putLong(key + "Until", now(e) + ticks);
    }
    public static void tickBuffs(LivingEntity e) {
        if (e.level().isClientSide || !e.getPersistentData().contains(BUFFS)) return;
        CompoundTag b = buffs(e);
        modifier(e, Attributes.MOVEMENT_SPEED, SPEED, "familiar soul speed", b.getLong("speedUntil") > now(e) ? b.getDouble("speed") : 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(e, Attributes.MOVEMENT_SPEED, SLOW, "familiar soul slow", b.getLong("slowUntil") > now(e) ? -b.getDouble("slow") : 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(e, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK, "familiar soul stability", b.getLong("knockbackUntil") > now(e) ? b.getDouble("knockback") : 0, AttributeModifier.Operation.ADDITION);
    }
    private static void modifier(LivingEntity e, Attribute attr, UUID id, String name, double value, AttributeModifier.Operation op) {
        AttributeInstance a = e.getAttribute(attr);
        if (a == null) return;
        AttributeModifier previous = a.getModifier(id);
        if (previous != null && previous.getAmount() == value) return;
        if (previous != null) a.removeModifier(id);
        if (value != 0) a.addTransientModifier(new AttributeModifier(id, name, value, op));
    }
}
