package com.example.akaishi.forbidden.forge.sanity;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.SanityUnnameableDrain;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinRules;
import com.example.akaishi.forbidden.state.ForbiddenPlayerState;
import com.example.akaishi.forbidden.unnameable.Unnameable;
import com.example.akaishi.forbidden.unnameable.UnnameableSourceSet;
import com.example.akaishi.forbidden.unnameable.UnnameableSources;
import com.example.akaishi.forbidden.unnameable.UnnameableSync;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Objects;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class LowSanityUnnameableGameTests {
    private LowSanityUnnameableGameTests() {
    }

    @GameTest(template = "brewing_empty")
    public static void naturalUnnameableAdvancesAtFixedSanityAndRecoversWithHysteresis(GameTestHelper helper) {
        var sources = new UnnameableSourceSet();
        helper.assertTrue(!sources.tickLowSanity(20.01f, true), "Entry above 20 percent");
        helper.assertTrue(sources.tickLowSanity(20f, true), "Entry exactly at 20 percent did not synchronize");
        expectGrade(helper, sources, 1);
        tick(sources, 20f, 599);
        expectGrade(helper, sources, 1);
        helper.assertTrue(sources.tickLowSanity(20f, true), "Level II did not synchronize");
        expectGrade(helper, sources, 2);
        tick(sources, 20f, 1199);
        expectGrade(helper, sources, 2);
        helper.assertTrue(sources.tickLowSanity(20f, true), "Level III did not synchronize");
        expectGrade(helper, sources, 3);

        tick(sources, 21f, 99);
        sources.tickLowSanity(20f, true);
        sources.tickLowSanity(21f, true);
        expectGrade(helper, sources, 3);
        tick(sources, 21f, 99);
        expectGrade(helper, sources, 2);
        tick(sources, 22f, 1200);
        expectGrade(helper, sources, 2);
        tick(sources, 24f, 100);
        expectGrade(helper, sources, 1);
        tick(sources, 24f, 100);
        expectGrade(helper, sources, 1);
        tick(sources, 24.01f, 100);
        expectGrade(helper, sources, 0);
        helper.assertTrue(sources.isEmpty(), "Recovery left a natural source in the set");
        sources.tickLowSanity(20f, true);
        helper.assertTrue(sources.tickLowSanity(20f, false), "Disabled sanity retained the natural source");
        expectGrade(helper, sources, 0);
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void naturalUnnameableDeepSanitySpeedsUpWithoutSkippingOrReplaying(GameTestHelper helper) {
        var sources = new UnnameableSourceSet();
        sources.tickLowSanity(18f, true);
        tick(sources, 18f, 98);
        sources.apply(UnnameableSources.RITUAL_COMPLETE, 6000);
        int onset = sources.resolved().onsetSeq();
        helper.assertTrue(!sources.apply(UnnameableSources.LOW_SANITY, 100), "Renewal changed natural metadata");
        sources.tickLowSanity(0f, true);
        expectGrade(helper, sources, 1);
        sources.tickLowSanity(0f, true);
        expectGrade(helper, sources, 2);
        helper.assertTrue(sources.resolved().onsetSeq() == onset, "Natural level II replayed onset");
        tick(sources, 10f, 299);
        expectGrade(helper, sources, 2);
        sources.tickLowSanity(10f, true);
        expectGrade(helper, sources, 3);
        helper.assertTrue(sources.resolved().onsetSeq() == onset, "Natural level III replayed onset");
        helper.assertTrue(sources.resolved().primary().equals(UnnameableSources.RITUAL_COMPLETE),
                "Natural grade change reordered source priority");
        sources.clearTimedSources();
        expectGrade(helper, sources, 3);
        helper.assertTrue(sources.resolved().primary().equals(UnnameableSources.LOW_SANITY),
                "Clearing timed effects removed the natural source");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void naturalUnnameableRetainsItsClockOnLoadAndDimensionButRestartsOnDeath(GameTestHelper helper) {
        var player = helper.makeMockPlayer();
        var reconnect = helper.makeMockPlayer();
        var respawn = helper.makeMockPlayer();
        try {
            var state = Objects.requireNonNull(ForbiddenPlayerState.of(player));
            var sources = state.sanity().unnameableSources();
            state.sanity().setUnnameableExposure(1234);
            sources.tickLowSanity(10f, true);
            tick(sources, 10f, 99);
            ForbiddenPlayerState.changeDimension(new PlayerEvent.PlayerChangedDimensionEvent(player, Level.OVERWORLD, Level.NETHER));
            var reloaded = Objects.requireNonNull(ForbiddenPlayerState.of(reconnect));
            reloaded.load(state.save());
            var next = reloaded.sanity().unnameableSources();
            expectGrade(helper, next, 1);
            next.tickLowSanity(10f, true);
            expectGrade(helper, next, 2);
            expectGrade(helper, sources, 1);
            sources.tickLowSanity(10f, true);
            expectGrade(helper, sources, 2);

            ForbiddenPlayerState.clonePlayer(new PlayerEvent.Clone(respawn, player, true));
            var afterDeath = Objects.requireNonNull(SanityServiceImpl.state(respawn));
            expectGrade(helper, afterDeath.unnameableSources(), 0);
            helper.assertTrue(afterDeath.unnameableExposure() == 1234, "Death reset the persisted debit clock");
            afterDeath.unnameableSources().tickLowSanity(10f, true);
            expectGrade(helper, afterDeath.unnameableSources(), 1);

            var oldSource = new CompoundTag();
            oldSource.putString("id", UnnameableSources.LOW_SANITY.toString());
            oldSource.putInt("ticks", 80);
            var list = new ListTag();
            list.add(oldSource);
            var oldSet = new CompoundTag();
            oldSet.put("list", list);
            var oldState = new CompoundTag();
            oldState.put("unnameable_sources", oldSet);
            oldState.putInt("unnameable_exposure", 4321);
            afterDeath.load(oldState);
            expectGrade(helper, afterDeath.unnameableSources(), 0);
            helper.assertTrue(afterDeath.unnameableExposure() == 4321, "Old debit progress was lost");
            helper.assertTrue(afterDeath.unnameableSources().remainingTicks(UnnameableSources.LOW_SANITY) == 80,
                    "Old timed entry failed to load");
            afterDeath.unnameableSources().tickLowSanity(10f, true);
            expectGrade(helper, afterDeath.unnameableSources(), 1);
        } finally {
            player.discard();
            reconnect.discard();
            respawn.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void naturalUnnameableMergesWithRitualAndDrainsOnlyOnce(GameTestHelper helper) {
        var player = helper.makeMockPlayer();
        try {
            var state = Objects.requireNonNull(SanityServiceImpl.state(player));
            var sources = state.unnameableSources();
            SanityServices.get().setSan(player, 8);
            Unnameable.tickLowSanity(player);
            expectGrade(helper, sources, 1);
            helper.assertTrue(SanityBuiltinRules.hasUnnameable(player), "Natural entry missing from first-encounter predicate");
            helper.assertTrue(SanityUnnameableDrain.settle(player, state, 20) == 0f, "Natural I advanced debit");
            Unnameable.afflict(player, UnnameableSources.RITUAL_COMPLETE, 6000, 3);
            var ritual = player.getEffect(AkaishiForbiddenEffects.UNNAMEABLE.get());
            tick(sources, 8f, 400);
            expectGrade(helper, sources, 3);
            helper.assertTrue(Unnameable.amplifier(player, 3) == 3 && ritual != null && ritual.getDuration() == 6000,
                    "Natural progression overwrote ritual IV");
            state.setUnnameableExposure(5980);
            helper.assertTrue(SanityUnnameableDrain.settle(player, state, 20) == 3f,
                    "Simultaneous sources did not debit once at the effective grade IV");
            helper.assertTrue(state.unnameableExposure() == 0, "Debit clock retained an extra period");
            player.removeEffect(AkaishiForbiddenEffects.UNNAMEABLE.get());
            Unnameable.prune(player, 20);
            helper.assertTrue(Unnameable.amplifier(player, 3) == 2, "A cleared ritual masked natural III");
            state.setUnnameableExposure(5980);
            helper.assertTrue(SanityUnnameableDrain.settle(player, state, 20) == 2.5f, "Natural III failed to debit");
        } finally {
            player.discard();
        }
        helper.succeed();
    }

    private static void tick(UnnameableSourceSet sources, float percent, int ticks) {
        for (int i = 0; i < ticks; i++) {
            sources.tickLowSanity(percent, true);
        }
    }

    private static void expectGrade(GameTestHelper helper, UnnameableSourceSet sources, int expected) {
        var resolved = sources.resolved();
        helper.assertTrue(resolved.lowSanityGrade() == expected,
                "Expected natural grade " + expected + ", got " + resolved.lowSanityGrade());
        helper.assertTrue(UnnameableSync.decode(UnnameableSync.encode(resolved)).lowSanityGrade() == expected,
                "S2C grade differs from server grade");
    }
}
