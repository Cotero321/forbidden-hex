package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicStates;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;

/**
 * 自身四词 (2026-11-26): transient self states for 强 and 反, owned by {@code MagicState} like the personal ward.
 *
 * <p>强 (user Q2=A): only the caster's own later rework spell damage on another target (击/爆/蚀 pulses, any rework
 * family damage type whose direct and causing entity is the caster) gains min(20%, remaining extra-output pool).
 * Native melee, ancient/legacy magic, healing, self damage, refunds and derived damage (thorns counter) are never
 * amplified. The pool is finite: once spent or expired the state is over.
 *
 * <p>反: a fixed 20 tick stance. Each qualifying hit taken is reduced by min(25%, remaining mitigation pool); the
 * first qualifying melee hit (player/mob attack whose direct and causing entity are the same living attacker) is
 * countered once with native thorns damage, so the counter cannot trigger 反 again and is not 强-amplified.
 * Thorns and invulnerability-bypassing damage are not mitigated. Life payment uses setHealth and never reaches here.
 *
 * <p>Replacement follows the ward rule: while a state is live, an equal or weaker new pool is refused (before
 * reservation by the direct-cast consumer) and never refreshes the old deadline. Nothing is serialized.
 */
public final class ReworkSelfBuffs {
    public static final ExactValue EMPOWER_RATIO = ExactValue.of(1, 5), RECOIL_RATIO = ExactValue.of(1, 4);

    public record Snapshot(long intent, long expires, ExactValue initial, ExactValue remaining,
                           ExactValue counter, boolean counterReady) {
        public boolean active(long now) { return now < expires && remaining.signum() > 0; }
    }

    private static final class Pool {
        private long intent, expires;
        private ExactValue initial = ExactValue.ZERO, remaining = ExactValue.ZERO, counter = ExactValue.ZERO;
        private boolean counterReady;
        boolean live(long now) { return now < expires; }
        boolean active(long now) { return live(now) && remaining.signum() > 0; }
        Snapshot snap() { return new Snapshot(intent, expires, initial, remaining, counter, counterReady); }
        void clear() {
            initial = ExactValue.ZERO; remaining = ExactValue.ZERO; counter = ExactValue.ZERO;
            counterReady = false; expires = 0;
        }
    }

    private final Pool empower = new Pool(), recoil = new Pool();

    public Snapshot empower() { return empower.snap(); }
    public Snapshot recoil() { return recoil.snap(); }

    public boolean canInstallEmpower(ExactValue pool, long now) { return admits(empower, pool, now); }
    public boolean canInstallRecoil(ExactValue pool, long now) { return admits(recoil, pool, now); }

    private static boolean admits(Pool p, ExactValue pool, long now) {
        return pool != null && pool.signum() > 0 && !(p.active(now) && pool.compareTo(p.remaining) <= 0);
    }

    public boolean installEmpower(long intent, ExactValue pool, int ticks, long now) {
        if (!admits(empower, pool, now) || ticks < 1 || ticks > 200) return false;
        set(empower, intent, pool, ticks, now);
        return true;
    }

    public boolean installRecoil(long intent, ExactValue pool, ExactValue counter, int ticks, long now) {
        if (!admits(recoil, pool, now) || ticks < 1 || ticks > 30 || counter == null || counter.signum() < 0) return false;
        set(recoil, intent, pool, ticks, now);
        recoil.counter = counter;
        recoil.counterReady = counter.signum() > 0;
        return true;
    }

    private static void set(Pool p, long intent, ExactValue pool, int ticks, long now) {
        if (now < 0 || now > Long.MAX_VALUE - ticks) throw new IllegalArgumentException("Invalid self state clock");
        p.intent = intent; p.initial = pool; p.remaining = pool; p.expires = now + ticks;
    }

    /** Rounds the boosted result DOWN, so the binary32 gain never exceeds the exact remaining pool. */
    public float amplify(float damage, long now) {
        if (!Float.isFinite(damage) || damage <= 0 || !empower.active(now)) return damage;
        ExactValue in = ReworkWorldAmounts.binary(damage);
        ExactValue target = in.add(in.multiply(EMPOWER_RATIO).min(empower.remaining));
        float out = ReworkWorldAmounts.hp(target);
        if (ReworkWorldAmounts.binary(out).compareTo(target) > 0) out = Math.nextDown(out);
        ExactValue used = ReworkWorldAmounts.binary(out).subtract(in);
        if (used.signum() <= 0) return damage;
        empower.remaining = empower.remaining.subtract(used);
        return out;
    }

    /** Rounds the residual UP, so the binary32 reduction never exceeds the exact remaining pool. */
    public float mitigate(float damage, long now) {
        if (!Float.isFinite(damage) || damage <= 0 || !recoil.active(now)) return damage;
        ExactValue in = ReworkWorldAmounts.binary(damage);
        ExactValue residual = in.subtract(in.multiply(RECOIL_RATIO).min(recoil.remaining));
        float out = ReworkWorldAmounts.hp(residual);
        if (ReworkWorldAmounts.binary(out).compareTo(residual) < 0) out = Math.nextUp(out);
        ExactValue used = in.subtract(ReworkWorldAmounts.binary(out));
        if (used.signum() <= 0) return damage;
        recoil.remaining = recoil.remaining.subtract(used);
        return out;
    }

    /** The single counter of the live stance, or null. Consumed once even if the counter hit is later refused. */
    public ExactValue takeCounter(long now) {
        if (!recoil.live(now) || !recoil.counterReady) return null;
        recoil.counterReady = false;
        return recoil.counter;
    }

    public void clear() { empower.clear(); recoil.clear(); }

    public static boolean reworkDamage(DamageSource source) {
        return source != null && source.typeHolder().unwrapKey().map(ReworkDamageTypes.INK_TYPES::containsValue).orElse(false);
    }

    /** 强 hook (LivingHurtEvent). */
    public static float empowered(LivingEntity target, DamageSource source, float amount) {
        if (!(source.getEntity() instanceof ServerPlayer caster) || source.getDirectEntity() != caster || target == caster
                || !reworkDamage(source)) return amount;
        var state = MagicStates.state(caster);
        float out = state == null ? amount : state.reworkSelfBuffs().amplify(amount, ReworkServerSessions.clock(caster));
        if (out > amount) ReworkCastFx.sound(caster.serverLevel(), caster.getBoundingBox().getCenter(), ReworkCastFx.Sound.EMPOWER_SPENT);
        return out;
    }

    /** 反 hook (LivingDamageEvent, before the personal ward). */
    public static float recoiled(ServerPlayer player, DamageSource source, float amount) {
        if (!(amount > 0) || source.is(DamageTypes.THORNS) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return amount;
        var state = MagicStates.state(player);
        if (state == null) return amount;
        var buffs = state.reworkSelfBuffs();
        long now = ReworkServerSessions.clock(player);
        float out = buffs.mitigate(amount, now);
        if (out < amount) ReworkCastFx.sound(player.serverLevel(), player.getBoundingBox().getCenter(), ReworkCastFx.Sound.RECOIL_REDUCE);
        if (source.getEntity() instanceof LivingEntity attacker && source.getDirectEntity() == attacker && attacker != player
                && attacker.isAlive() && (source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO))) {
            ExactValue counter = buffs.takeCounter(now);
            if (counter != null && attacker.hurt(player.damageSources().thorns(player), ReworkWorldAmounts.hp(counter)))
                ReworkCastFx.sound(player.serverLevel(), attacker.getBoundingBox().getCenter(), ReworkCastFx.Sound.RECOIL_RETALIATE);
        }
        return out;
    }
}
