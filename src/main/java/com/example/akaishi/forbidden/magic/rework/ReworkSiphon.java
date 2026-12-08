package com.example.akaishi.forbidden.magic.rework;

import java.math.BigDecimal;
import java.math.MathContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;

/**
 * 汲 (2026-11-27, Q1=A/Q2=A): after a rework 击-like hurt, the caster recovers the frozen ratio (catalog .25) of the
 * life the target actually lost. getHealth() excludes absorption, and a refused/invulnerable hurt loses nothing, so
 * shields and invulnerability never count. The whole cast session shares one cap (catalog 2 HP); only HP really
 * restored to the caster is charged against it, so a full-health caster spends none of it. Allies are already
 * refused by the executors' relationship rules; armor stands, the caster itself and derived damage never heal.
 */
public final class ReworkSiphon {
    private ReworkSiphon() {}

    /** Targets whose life loss may feed 汲 at all (non-creatures never do). */
    public static boolean feeds(ServerPlayer caster, LivingEntity target) {
        return target != null && target != caster && !(target instanceof ArmorStand);
    }

    /**
     * Heals the caster from one settled hurt and returns the HP actually restored (0 when nothing was restored).
     * {@code healedSoFar} is what this cast session has already restored; the result never exceeds cap minus that.
     */
    public static float restore(ServerPlayer caster, ReworkCompiledPlan.Effect effect, LivingEntity target, float lifeLost, float healedSoFar) {
        if (!(lifeLost > 0) || !feeds(caster, target) || !caster.isAlive()) return 0;
        var parameters = effect.output().parameters();
        double ratio = number(parameters.get("heal_actual_damage_ratio"));
        double cap = number(parameters.get("session_heal_cap_hp"));
        float room = (float) cap - healedSoFar;
        float want = Math.min((float) (lifeLost * ratio), room);
        if (!(want > 0)) return 0;
        float before = caster.getHealth();
        caster.heal(want);
        // 蚀 suppression (LivingHealEvent) may cut the heal; only the real gain is charged against the cap.
        float restored = Math.max(0, Math.min(want, caster.getHealth() - before));
        if (restored > 0)
            ReworkCastFx.sound(caster, caster.serverLevel(), caster.getBoundingBox().getCenter(), ReworkCastFx.Sound.SIPHON_RESTORE);
        return restored;
    }

    private static double number(ExactValue v) {
        if (v == null) return 0;
        return new BigDecimal(v.numerator()).divide(new BigDecimal(v.denominator()), MathContext.DECIMAL64).doubleValue();
    }
}
