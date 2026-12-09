package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.brewing.BrewingFumePharmacology;
import com.example.akaishi.forbidden.magic.MagicAttributes;
import com.example.akaishi.forbidden.magic.MagicDamageTypes;
import java.util.UUID;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import static com.example.akaishi.forbidden.armor.ArmorTraitRuntime.*;

public final class ArmorTraitCombat {
    private static final UUID TOUGHNESS = UUID.fromString("022cb3aa-84e6-4cbd-a224-f60f0b91a112");
    private static final ThreadLocal<DamageSource> COUNTER = new ThreadLocal<>();
    private static final ThreadLocal<DirectHit> DIRECT_SPELL = new ThreadLocal<>();

    private static final class DirectHit {
        final LivingEntity victim;
        final DamageSource source;
        float primaryLoss;

        DirectHit(LivingEntity victim, DamageSource source) {
            this.victim = victim;
            this.source = source;
        }
    }

    public record SpellHit(boolean accepted, float primaryLoss) {}

    public static boolean isDirectSpell(DamageSource source) {
        var hit = DIRECT_SPELL.get();
        return hit != null && hit.source == source;
    }

    /** Only explicit ordinary direct deliveries enter here. Field, bleed and trigger pulses use their normal source. */
    public static SpellHit directSpell(LivingEntity victim, DamageSource source, float amount) {
        var previous = DIRECT_SPELL.get();
        float before = victim.getHealth();
        var hit = new DirectHit(victim, source);
        DIRECT_SPELL.set(hit);
        try {
            boolean accepted = victim.hurt(source, amount);
            // Custom entities may settle damage outside vanilla's health write.
            float primaryLoss = hit.primaryLoss > 0 ? hit.primaryLoss
                    : primaryDamage(victim, source, Math.max(0, before - victim.getHealth()));
            return new SpellHit(accepted, primaryLoss);
        } finally {
            if (previous == null) DIRECT_SPELL.remove(); else DIRECT_SPELL.set(previous);
        }
    }

    private ArmorTraitCombat() {}

    public static boolean counter(DamageSource source) { return source == COUNTER.get(); }

    public static boolean melee(DamageSource source) {
        return BrewingFumePharmacology.directMelee(source) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)
                && source.getEntity() instanceof LivingEntity && source.getDirectEntity() == source.getEntity();
    }

    private static boolean hostile(LivingEntity attacker, LivingEntity victim) {
        return attacker != victim && attacker.isAlive() && !attacker.isAlliedTo(victim)
                && !(attacker instanceof Player a && victim instanceof Player b && !a.canHarmPlayer(b));
    }

    public static float includeCharge(LivingEntity victim, DamageSource source, float damage) {
        if (damage <= 0 || counter(source) || !(source.getEntity() instanceof LivingEntity attacker)
                || !hostile(attacker, victim) || !hasArmor(attacker)) return damage;
        var s = state(attacker);
        s.chargeHit = null;
        if (!s.ready(ArmorTraitState.OUTPUT) || !victim.getUUID().equals(s.chargedTarget)) return damage;
        double charge = Math.min(cap("reactive_damage_hp_per_60ticks"), amount("蓄电", held(attacker, s, "蓄电")));
        if (charge <= 0) return damage;
        s.chargeHit = source;
        s.chargeVictim = victim.getUUID();
        s.pendingCharge = s.grants.get("蓄电");
        s.chargeShare = charge / (damage + charge);
        return damage + (float)charge;
    }

    /** Fraction of this single hit attributable to the original attack, for on-damage listeners. */
    public static float primaryDamage(LivingEntity victim, DamageSource source, float damage) {
        if (counter(source)) return 0;
        if (source.getEntity() instanceof LivingEntity attacker && hasArmor(attacker)) {
            var s = state(attacker);
            if (s.chargeHit == source && victim.getUUID().equals(s.chargeVictim)) return damage * (float)(1 - s.chargeShare);
        }
        return damage;
    }

    public static float mitigate(LivingEntity victim, DamageSource source, float damage) {
        if (damage <= 0 || !hasArmor(victim) || counter(source)) return damage;
        if (source.is(DamageTypeTags.IS_FIRE)) {
            double fire = Math.min(cap("fire_damage_reduction_pct"), amount(victim, "隔热") + amount(victim, "余温护层"));
            damage *= (float)(1 - fire / 100);
        }
        if (source.is(DamageTypes.FALL)) {
            var s = state(victim);
            double fall = secondary("踏风缓冲", held(victim, s, "踏风缓冲"));
            s.fallHit = source;
            s.pendingFall = s.grants.get("踏风缓冲");
            damage *= (float)(1 - fall / 100);
        }
        return damage;
    }

    /** Called by the existing spell-defense calculation, only for its non-psychic component. */
    public static float resistance(LivingEntity victim, DamageSource source) {
        float base = MagicAttributes.resistance(victim);
        if (!hasArmor(victim)) return base;
        var s = state(victim);
        double condition = victim.getHealth() < .5 * victim.getMaxHealth() ? amount(victim, "坚守") : 0;
        condition += secondary("余温护层", held(victim, s, "余温护层"));
        if (source.getEntity() instanceof LivingEntity attacker && attacker != victim && !counter(source)) {
            condition += amount("折光护幕", held(victim, s, "折光护幕"));
            s.wardHit = source;
            s.pendingWard = s.grants.get("折光护幕");
        }
        return (float)Math.min(MagicAttributes.MAX_RESISTANCE, base + Math.min(cap("situational_magic_resistance_pp"), condition) / 100);
    }

    /** Both vanilla health writers call this after wards, absorption, cancellation and the health write. */
    public static void afterHealthLoss(LivingEntity victim, DamageSource source, float loss) {
        if (victim.level().isClientSide || !(loss > 0) || counter(source)) return;
        DirectHit spell = DIRECT_SPELL.get();
        if (spell != null && spell.source == source && spell.victim == victim)
            spell.primaryLoss += primaryDamage(victim, source, loss);
        com.example.akaishi.forbidden.forge.weapon.ForgedWeaponCombat.recordHealthLoss(victim, source);
        if (source.getEntity() instanceof LivingEntity attacker && hasArmor(attacker)) {
            var a = state(attacker);
            if (source == a.chargeHit && victim.getUUID().equals(a.chargeVictim) && a.pendingCharge != null
                    && a.pendingCharge == a.grants.get("蓄电")) {
                a.grants.remove("蓄电");
                a.cool(attacker, ArmorTraitState.OUTPUT, 60);
            }
            a.pendingCharge = null;
        }
        if (!hasArmor(victim)) return;
        var s = state(victim);
        if (source == s.wardHit && s.pendingWard != null) s.grants.remove("折光护幕", s.pendingWard);
        if (source == s.fallHit && s.pendingFall != null && s.pendingFall == s.grants.get("踏风缓冲")) cancel(victim, s, "踏风缓冲");
        s.wardHit = s.fallHit = null;
        interrupt(victim, s);
        if (!victim.isAlive()) return;
        if (source.is(DamageTypeTags.IS_FIRE)) grant(victim, s, "余温护层", s.tick + duration("余温护层"), true);
        double reserve = amount("生体缓冲", held(victim, s, "生体缓冲"));
        if (reserve > 0 && heal(victim, s, reserve)) {
            s.grants.remove("生体缓冲");
        }
        if (melee(source) && source.getEntity() instanceof LivingEntity attacker && hostile(attacker, victim)) {
            if (s.brace >= 20) grant(victim, s, "卸力", s.tick + duration("卸力"), true);
            updateToughness(victim, s);
            if (grant(victim, s, "蓄电", s.tick + duration("蓄电"), true)) s.chargedTarget = attacker.getUUID();
            if (s.ready(ArmorTraitState.OUTPUT)) {
                double thunder = Math.min(cap("reactive_damage_hp_per_60ticks"), amount(victim, "雷鸣"));
                if (thunder > 0) {
                    s.cool(victim, ArmorTraitState.OUTPUT, 60);
                    var hit = victim.damageSources().thorns(victim);
                    var previous = COUNTER.get();
                    COUNTER.set(hit);
                    try { attacker.hurt(hit, (float)thunder); }
                    finally { if (previous == null) COUNTER.remove(); else COUNTER.set(previous); }
                }
            }
        }
    }

    static void clearToughness(LivingEntity wearer) {
        var attr = wearer.getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (attr != null && attr.getModifier(TOUGHNESS) != null) attr.removeModifier(TOUGHNESS);
    }

    static void updateToughness(LivingEntity wearer, ArmorTraitState s) {
        var attr = wearer.getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (attr == null) return;
        double value = secondary("卸力", held(wearer, s, "卸力"));
        var old = attr.getModifier(TOUGHNESS);
        if (old != null && old.getAmount() == value) return;
        if (old != null) attr.removeModifier(TOUGHNESS);
        if (value > 0) attr.addTransientModifier(new AttributeModifier(TOUGHNESS, "forbidden hex impact toughness",
                value, AttributeModifier.Operation.ADDITION));
    }

    private static double remainingHealing(ArmorTraitState s) {
        double used = s.healing.stream().mapToDouble(ArmorTraitState.Healing::amount).sum();
        return Math.max(0, cap("armor_healing_hp_per_200ticks") - used);
    }

    private static boolean heal(LivingEntity wearer, ArmorTraitState s, double amount) {
        double allowed = Math.min(remainingHealing(s), amount);
        if (allowed <= 0) return false;
        float before = wearer.getHealth();
        // Equipment recovery is an HP credit. Generic heal amplifiers and on-heal procs do not apply.
        float after = (float)Math.min(wearer.getMaxHealth(), before + allowed);
        if (after - before > allowed) after = Math.nextDown(after);
        if (after <= before) return false;
        wearer.setHealth(after);
        double gained = wearer.getHealth() - before;
        if (gained <= 0) return false;
        s.healing.add(new ArmorTraitState.Healing(s.tick, gained));
        return true;
    }

    static void recover(LivingEntity wearer, ArmorTraitState s) {
        double hp = 0;
        boolean full = wearer.getHealth() >= wearer.getMaxHealth();
        for (var entry : s.recoveryDue.entrySet()) {
            if (s.tick < entry.getValue()) continue;
            String name = entry.getKey();
            if (name.equals("藤脉导流") && s.vine < 40) continue;
            entry.setValue(s.tick + 200);
            if (full) {
                if (name.equals("生体缓冲")) grant(wearer, s, name, Long.MAX_VALUE, false);
            } else {
                hp += name.equals("藤脉导流") ? secondary(name, strength(wearer, name)) : amount(wearer, name);
            }
        }
        if (hp > 0) heal(wearer, s, hp);
    }
}
