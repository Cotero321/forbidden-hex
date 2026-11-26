package com.example.akaishi.forbidden.magic.rework;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/**
 * 净 first batch (2026-11-26, user Q3=A): vanilla wither, poison, slowness and weakness only; this mod's own
 * negatives are not in the table yet. Priority wither -> poison -> slowness -> weakness. Cost: wither 2 points,
 * others 1, plus 1 per amplifier level. In priority order every status whose cost still fits the remaining points is
 * removed whole (an unaffordable one is skipped, never partially removed). Only the points actually used are reserved;
 * nothing removable means the cast resists before reservation and spends nothing.
 */
public final class ReworkCleanse {
    public static final List<MobEffect> PRIORITY = List.of(MobEffects.WITHER, MobEffects.POISON,
            MobEffects.MOVEMENT_SLOWDOWN, MobEffects.WEAKNESS);

    public record Plan(List<MobEffect> removals, ExactValue cost) {}

    private ReworkCleanse() {}

    public static ExactValue cost(MobEffect effect, int amplifier) {
        return ExactValue.of((effect == MobEffects.WITHER ? 2L : 1L) + Math.max(0, amplifier));
    }

    /** Pure: null when nothing in the table can be removed with these points. */
    public static Plan plan(LivingEntity target, ExactValue points) {
        if (target == null || points == null || points.signum() <= 0) return null;
        ExactValue left = points, spent = ExactValue.ZERO;
        List<MobEffect> out = new ArrayList<>();
        for (MobEffect effect : PRIORITY) {
            var instance = target.getEffect(effect);
            if (instance == null) continue;
            ExactValue c = cost(effect, instance.getAmplifier());
            if (c.compareTo(left) > 0) continue;
            left = left.subtract(c);
            spent = spent.add(c);
            out.add(effect);
        }
        return out.isEmpty() ? null : new Plan(List.copyOf(out), spent);
    }

    public static int apply(LivingEntity target, Plan plan) {
        int removed = 0;
        for (MobEffect effect : plan.removals()) if (target.removeEffect(effect)) removed++;
        return removed;
    }
}
