package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.magic.MagicAttributes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

import static com.example.akaishi.forbidden.armor.ArmorTraitRuntime.*;

public final class ArmorTraitEffects {
    private ArmorTraitEffects() {}

    /** Stored on each active/hidden effect instance and carried through vanilla copy, merge and save. */
    public interface Budget {
        int forbiddenHex$budget();
        void forbiddenHex$budget(int remaining);
        void forbiddenHex$duration(int duration);
        MobEffectInstance forbiddenHex$hidden();
    }

    public static boolean eligible(MobEffect type) {
        return type == MobEffects.POISON || type == MobEffects.WITHER || type == MobEffects.BLINDNESS
                || type == MobEffects.DARKNESS || type == MobEffects.WEAKNESS || type == MobEffects.MOVEMENT_SLOWDOWN;
    }

    public static int limit(int ticks) {
        return (int)Math.floor(ticks * cap("negative_duration_shortening_pct") / 100);
    }

    public static int shortened(LivingEntity wearer, MobEffectInstance incoming) {
        int original = incoming.getDuration();
        var type = incoming.getEffect();
        double pct = 100 * MagicAttributes.negativeDurationShortening(wearer);
        if (type == MobEffects.POISON || type == MobEffects.WITHER) pct += amount(wearer, "抗蚀");
        if (type == MobEffects.BLINDNESS || type == MobEffects.DARKNESS) pct += amount(wearer, "明识") + amount(wearer, "灵视适应");
        int removed = Math.min(limit(original), (int)Math.round(original * pct / 100));
        return Math.max(1, original - removed);
    }

    static void pulse(LivingEntity wearer, ArmorTraitState s) {
        double perPulse = amount(wearer, "排异脉冲");
        MobEffectInstance best = null;
        if (perPulse > 0) {
            for (var effect : wearer.getActiveEffects()) {
                if (!eligible(effect.getEffect()) || effect.getDuration() <= 1 || ((Budget)effect).forbiddenHex$budget() <= 0) continue;
                if (best == null || effect.getDuration() > best.getDuration() || effect.getDuration() == best.getDuration()
                        && BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect()).toString()
                        .compareTo(BuiltInRegistries.MOB_EFFECT.getKey(best.getEffect()).toString()) < 0) best = effect;
            }
        }
        if (best == null) {
            s.pulse = 0;
            s.pulseFraction = 0;
            return;
        }
        if (++s.pulse < 10) return;
        s.pulse = -10;
        double amount = perPulse + s.pulseFraction;
        int whole = (int) Math.floor(amount);
        s.pulseFraction = amount - whole;
        Budget budget = (Budget)best;
        int remove = Math.min(whole, Math.min(best.getDuration() - 1, budget.forbiddenHex$budget()));
        if (remove <= 0) return;
        budget.forbiddenHex$budget(budget.forbiddenHex$budget() - remove);
        budget.forbiddenHex$duration(best.getDuration() - remove);
        ((ServerLevel)wearer.level()).getChunkSource().broadcastAndSend(wearer,
                new ClientboundUpdateMobEffectPacket(wearer.getId(), best));
    }
}
