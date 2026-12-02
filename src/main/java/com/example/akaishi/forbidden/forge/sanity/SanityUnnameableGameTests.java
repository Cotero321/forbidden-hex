package com.example.akaishi.forbidden.forge.sanity;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects;
import com.example.akaishi.forbidden.sanity.SanityPenalties;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.SanityUnnameableDrain;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 不可名状扣理智改写（2026-11-26）的回归：III 级起扣、5 分钟累计跨暴露不清零、扣量 1 + 0.5×等级、
 * 低理智等级映射、计时落盘往返。
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class SanityUnnameableGameTests {
    private static final float EPS = 1e-3f;

    private SanityUnnameableGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void unnameableDrainFormulaAndLowSanMapping(GameTestHelper helper) {
        helper.assertTrue(SanityUnnameableDrain.amountForAmplifier(0) == 0f, "Level I must not drain SAN");
        helper.assertTrue(SanityUnnameableDrain.amountForAmplifier(1) == 0f, "Level II must not drain SAN");
        helper.assertTrue(Math.abs(SanityUnnameableDrain.amountForAmplifier(2) - 2.5f) < EPS, "Level III must drain 2.5");
        helper.assertTrue(Math.abs(SanityUnnameableDrain.amountForAmplifier(3) - 3.0f) < EPS, "Level IV must drain 3");
        helper.assertTrue(SanityUnnameableDrain.PERIOD_TICKS == 6000, "Drain period must be 5 minutes");
        helper.assertTrue(SanityPenalties.lowSanUnnameableAmplifier(25f) == -1, "Above 20% must not apply unnameable");
        helper.assertTrue(SanityPenalties.lowSanUnnameableAmplifier(20f) == 1, "At 20% must apply level II");
        helper.assertTrue(SanityPenalties.lowSanUnnameableAmplifier(15f) == 1, "At 15% must apply level II");
        helper.assertTrue(SanityPenalties.lowSanUnnameableAmplifier(10f) == 2, "At 10% must apply level III");
        helper.assertTrue(SanityPenalties.lowSanUnnameableAmplifier(0f) == 2, "At 0% must apply level III");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void unnameableDrainOnlyFromLevelThreeAndAccumulatesAcrossExposures(GameTestHelper helper) {
        var player = helper.makeMockPlayer();
        try {
            var unnameable = AkaishiForbiddenEffects.UNNAMEABLE.get();
            var state = java.util.Objects.requireNonNull(SanityServiceImpl.state(player));
            var api = SanityServices.get();
            api.setSan(player, 70);
            api.setProtection(player, 0);
            state.setUnnameableExposure(0);

            // Level II: no timer progress and no deduction
            player.addEffect(new MobEffectInstance(unnameable, 20000, 1));
            helper.assertTrue(SanityUnnameableDrain.settle(player, state, 6000) == 0f, "Level II drained SAN");
            helper.assertTrue(state.unnameableExposure() == 0, "Level II advanced the drain timer");
            player.removeEffect(unnameable);

            // Level III: advance 5980 ticks without reaching the period
            player.addEffect(new MobEffectInstance(unnameable, 20000, 2));
            helper.assertTrue(SanityUnnameableDrain.settle(player, state, 5980) == 0f, "Drained before 5 minutes");
            helper.assertTrue(state.unnameableExposure() == 5980, "Timer did not accumulate at level III");

            // Effect removed: timer pauses without resetting
            player.removeEffect(unnameable);
            helper.assertTrue(SanityUnnameableDrain.settle(player, state, 20) == 0f, "Drained without the effect");
            helper.assertTrue(state.unnameableExposure() == 5980, "Timer reset when the effect ended");

            // Re-exposure at III: crossing 6000 deducts 2.5 and keeps the remainder
            player.addEffect(new MobEffectInstance(unnameable, 20000, 2));
            float drained = SanityUnnameableDrain.settle(player, state, 40);
            helper.assertTrue(Math.abs(drained - 2.5f) < EPS, "Level III period did not drain 2.5, got " + drained);
            helper.assertTrue(Math.abs(state.san() - 67.5f) < EPS, "SAN after drain was " + state.san());
            helper.assertTrue(state.unnameableExposure() == 20, "Remainder was not carried over: " + state.unnameableExposure());

            // Save round-trip
            state.setUnnameableExposure(1234);
            CompoundTag tag = state.save();
            state.setUnnameableExposure(0);
            state.load(tag);
            helper.assertTrue(state.unnameableExposure() == 1234, "Drain timer did not survive save/load");
            state.setUnnameableExposure(0);
            CompoundTag empty = state.save();
            helper.assertTrue(!empty.contains("unnameable_exposure"), "Zero timer must not be written");
        } finally {
            player.discard();
        }
        helper.succeed();
    }
}