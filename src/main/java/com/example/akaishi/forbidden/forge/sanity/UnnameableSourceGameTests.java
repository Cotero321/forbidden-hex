package com.example.akaishi.forbidden.forge.sanity;

import com.example.akaishi.forbidden.api.sanity.SyncPayloadTool;
import com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.SanityState;
import com.example.akaishi.forbidden.unnameable.Unnameable;
import com.example.akaishi.forbidden.unnameable.UnnameableProfile;
import com.example.akaishi.forbidden.unnameable.UnnameableResolved;
import com.example.akaishi.forbidden.unnameable.UnnameableSourceSet;
import com.example.akaishi.forbidden.unnameable.UnnameableSources;
import com.example.akaishi.forbidden.unnameable.UnnameableSync;
import com.example.akaishi.forbidden.unnameable.UnnameableUneaseModel;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.Objects;

/**
 * 不可名状统一入口第 1 步（2026-11-26）的回归：强度模型曲线与上限、来源集合的多来源规则与落盘、
 * 同步载荷往返、统一入口保持原版合并规则且每秒刷新同一来源不重复打脏。
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class UnnameableSourceGameTests {
    private static final float EPS = 1e-3f;

    private UnnameableSourceGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void unnameableUneaseCurveRespectsStagesAndCeiling(GameTestHelper helper) {
        helper.assertTrue(UnnameableUneaseModel.unease(0f, 1f) == 0f, "No exposure must give zero unease");
        helper.assertTrue(near(UnnameableUneaseModel.unease(15f, 1f), 0.20f), "Latent end must be 0.20");
        helper.assertTrue(near(UnnameableUneaseModel.unease(60f, 1f), 0.55f), "Seeping end must be 0.55");
        helper.assertTrue(near(UnnameableUneaseModel.unease(180f, 1f), 0.90f), "Eroding end must be 0.90");
        float previous = -1f;
        for (float e = 0f; e <= 4000f; e += 7.5f) {
            float d = UnnameableUneaseModel.unease(e, 1f);
            helper.assertTrue(d >= previous - 1e-6f, "Unease decreased at E=" + e);
            helper.assertTrue(d <= 1f, "Unease exceeded 1 at E=" + e);
            helper.assertTrue(UnnameableUneaseModel.unease(e, 0.5f) <= 0.5f + 1e-6f, "Unease exceeded ceiling 0.5 at E=" + e);
            helper.assertTrue(UnnameableUneaseModel.unease(e, 0.7f) <= 0.7f + 1e-6f, "Unease exceeded ceiling 0.7 at E=" + e);
            previous = d;
        }
        helper.assertTrue(UnnameableUneaseModel.unease(Float.NaN, 1f) == 0f, "NaN exposure must give zero unease");
        helper.assertTrue(UnnameableUneaseModel.unease(100f, Float.NaN)
                <= UnnameableProfile.DEFAULT_CEILING + 1e-6f, "NaN ceiling must fall back to default");
        helper.assertTrue(UnnameableUneaseModel.stageOf(14.9f) == UnnameableUneaseModel.Stage.LATENT, "14.9s stage");
        helper.assertTrue(UnnameableUneaseModel.stageOf(15f) == UnnameableUneaseModel.Stage.SEEPING, "15s stage");
        helper.assertTrue(UnnameableUneaseModel.stageOf(60f) == UnnameableUneaseModel.Stage.ERODING, "60s stage");
        helper.assertTrue(UnnameableUneaseModel.stageOf(180f) == UnnameableUneaseModel.Stage.SATURATED, "180s stage");
        // Growth and decay
        helper.assertTrue(near(UnnameableUneaseModel.step(0f, true, 0, 1f), 1f), "Level I grows 1s per second");
        helper.assertTrue(near(UnnameableUneaseModel.step(0f, true, 3, 1f), 2.5f), "Level IV grows 2.5s per second");
        helper.assertTrue(near(UnnameableUneaseModel.step(40f, false, 0, 20f), 20f), "Half-life must be 20 seconds");
        helper.assertTrue(UnnameableUneaseModel.step(0.005f, false, 0, 0.05f) == 0f, "Tiny exposure must snap to zero");
        helper.assertTrue(UnnameableUneaseModel.step(10f, true, 0, Float.NaN) == 10f, "NaN dt must not change exposure");
        helper.assertTrue(UnnameableUneaseModel.step(1e9f, true, 3, 1f) <= UnnameableUneaseModel.MAX_EXPOSURE_SECONDS,
                "Exposure must be capped");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void unnameableSourceSetResolvesMultipleSources(GameTestHelper helper) {
        UnnameableSourceSet set = new UnnameableSourceSet();
        helper.assertTrue(!set.resolved().active(), "Empty set must be inactive");

        helper.assertTrue(set.apply(UnnameableSources.MOTHER_ALTAR, 2400), "First source must change the result");
        UnnameableResolved r = set.resolved();
        helper.assertTrue(r.active() && near(r.ceiling(), 1f), "Mother altar ceiling must be 1.0");
        helper.assertTrue(r.tint() == UnnameableSources.MOTHER_TINT, "Mother altar tint missing");
        helper.assertTrue(!r.combatSafe(), "Mother altar must not be combat safe");

        helper.assertTrue(set.apply(UnnameableSources.LOW_SANITY, 100), "New source must change the primary");
        r = set.resolved();
        helper.assertTrue(UnnameableSources.LOW_SANITY.equals(r.primary()), "Latest new source must be primary");
        helper.assertTrue(near(r.ceiling(), 1f), "Ceiling must be the highest of all sources");
        helper.assertTrue(r.tint() == 0, "Tint must follow the latest new source (low sanity has none)");

        // Refreshing an existing source every second must not change the result (no packet storm)
        helper.assertTrue(!set.apply(UnnameableSources.MOTHER_ALTAR, 2400), "Refreshing a source changed the result");
        helper.assertTrue(UnnameableSources.LOW_SANITY.equals(set.resolved().primary()), "Refresh reordered sources");
        helper.assertTrue(!set.apply(UnnameableSources.LOW_SANITY, 100), "Refreshing low sanity changed the result");

        // Expiry
        helper.assertTrue(set.tick(100), "Low sanity expiry must change the result");
        helper.assertTrue(set.remainingTicks(UnnameableSources.LOW_SANITY) == 0, "Low sanity did not expire");
        helper.assertTrue(UnnameableSources.MOTHER_ALTAR.equals(set.resolved().primary()), "Primary did not fall back");
        helper.assertTrue(set.remainingTicks(UnnameableSources.MOTHER_ALTAR) == 2300, "Altar remaining was wrong");
        helper.assertTrue(!set.tick(20), "Plain ticking must not change the result");

        // Onset exposure
        helper.assertTrue(set.apply(UnnameableSources.RITUAL_COMPLETE, 6000), "Ritual must change the result");
        r = set.resolved();
        helper.assertTrue(r.onsetSeq() == 1 && r.onsetExposureSeconds() == 60, "Ritual onset exposure missing");
        set.apply(UnnameableSources.RITUAL_COMPLETE, 6000);
        helper.assertTrue(set.resolved().onsetSeq() == 2, "Each ritual burst must advance the onset sequence");

        // Combat safe and unknown / null sources
        set.clear();
        set.apply(UnnameableSources.STRESS, 1200);
        helper.assertTrue(set.resolved().combatSafe(), "Stress must be combat safe");
        set.apply(UnnameableSources.MOTHER_ALTAR, 2400);
        helper.assertTrue(set.resolved().combatSafe(), "Any combat-safe source must make the result combat safe");
        set.clear();
        set.apply(new ResourceLocation("forbidden_hex", "not_registered"), 100);
        helper.assertTrue(near(set.resolved().ceiling(), UnnameableProfile.DEFAULT_CEILING), "Unknown source must use default");
        set.apply(null, 100);
        helper.assertTrue(set.remainingTicks(UnnameableSources.DEFAULT) == 100, "Null source must be recorded as default");
        helper.assertTrue(!set.apply(UnnameableSources.STRESS, 0), "Zero duration must be ignored");

        // Bounded size
        set.clear();
        for (int i = 0; i < UnnameableSourceSet.MAX_SOURCES + 5; i++) {
            set.apply(new ResourceLocation("forbidden_hex", "flood_" + i), 100);
        }
        helper.assertTrue(set.size() == UnnameableSourceSet.MAX_SOURCES, "Source set exceeded its bound: " + set.size());
        helper.assertTrue(set.remainingTicks(new ResourceLocation("forbidden_hex", "flood_0")) == 0, "Oldest was not evicted");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void unnameableSourceSetSurvivesSaveAndSkipsBadEntries(GameTestHelper helper) {
        UnnameableSourceSet set = new UnnameableSourceSet();
        set.apply(UnnameableSources.MOTHER_ALTAR, 2400);
        set.apply(UnnameableSources.AGAITOLOS_PHASE_THREE, 3600);
        CompoundTag tag = set.save();

        UnnameableSourceSet loaded = new UnnameableSourceSet();
        loaded.load(tag);
        helper.assertTrue(loaded.remainingTicks(UnnameableSources.MOTHER_ALTAR) == 2400, "Altar ticks lost on load");
        helper.assertTrue(UnnameableSources.AGAITOLOS_PHASE_THREE.equals(loaded.resolved().primary()), "Order lost on load");
        helper.assertTrue(loaded.resolved().tint() == UnnameableSources.AGAITOLOS_PHASE_THREE_TINT, "Tint lost on load");

        ListTag list = tag.getList("list", 10);
        CompoundTag bad = new CompoundTag();
        bad.putString("id", "Not A Valid Id!");
        bad.putInt("ticks", 100);
        list.add(bad);
        CompoundTag negative = new CompoundTag();
        negative.putString("id", "forbidden_hex:negative");
        negative.putInt("ticks", -5);
        list.add(negative);
        loaded.load(tag);
        helper.assertTrue(loaded.size() == 2, "Bad entries were not skipped: " + loaded.size());
        loaded.load(null);
        helper.assertTrue(loaded.isEmpty() && !loaded.resolved().active(), "Missing tag must give an empty set");

        // SanityState round-trip: empty set is not written
        var player = helper.makeMockPlayer();
        try {
            SanityState state = Objects.requireNonNull(SanityServiceImpl.state(player));
            state.unnameableSources().clear();
            helper.assertTrue(!state.save().contains("unnameable_sources"), "Empty source set must not be written");
            state.unnameableSources().apply(UnnameableSources.LOW_SANITY, 100);
            CompoundTag saved = state.save();
            state.unnameableSources().clear();
            state.load(saved);
            helper.assertTrue(state.unnameableSources().remainingTicks(UnnameableSources.LOW_SANITY) == 100,
                    "Sources did not survive SanityState save/load");
            state.unnameableSources().clear();
        } finally {
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void unnameableSyncPayloadRoundTrips(GameTestHelper helper) {
        helper.assertTrue(UnnameableSync.encode(UnnameableResolved.NONE).isEmpty(), "No source must encode an empty payload");
        helper.assertTrue(!UnnameableSync.decode(Map.of()).active(), "Empty payload must decode inactive");
        helper.assertTrue(!UnnameableSync.decode(null).active(), "Null payload must decode inactive");

        UnnameableSourceSet set = new UnnameableSourceSet();
        set.apply(UnnameableSources.AGAITOLOS, 3600);
        set.apply(UnnameableSources.RITUAL_COMPLETE, 6000);
        UnnameableResolved original = set.resolved();

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            int written = SyncPayloadTool.write(buf, UnnameableSync.encode(original));
            helper.assertTrue(written > 0, "Nothing was written to the payload");
            UnnameableResolved decoded = UnnameableSync.decode(SyncPayloadTool.read(buf));
            helper.assertTrue(decoded.active(), "Decoded result inactive");
            helper.assertTrue(near(decoded.ceiling(), original.ceiling()), "Ceiling lost: " + decoded.ceiling());
            helper.assertTrue(decoded.tint() == original.tint(), "Tint lost");
            helper.assertTrue(decoded.combatSafe() == original.combatSafe(), "Combat-safe flag lost");
            helper.assertTrue(decoded.onsetSeq() == original.onsetSeq(), "Onset sequence lost");
            helper.assertTrue(decoded.onsetExposureSeconds() == 60, "Onset exposure lost");
            helper.assertTrue(UnnameableSources.RITUAL_COMPLETE.equals(decoded.primary()),
                    "Primary source lost: " + decoded.primary());
        } finally {
            buf.release();
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void unnameableAfflictKeepsVanillaMergingAndDirtiesOnlyOnChange(GameTestHelper helper) {
        var player = helper.makeMockPlayer();
        try {
            var effect = AkaishiForbiddenEffects.UNNAMEABLE.get();
            SanityState state = Objects.requireNonNull(SanityServiceImpl.state(player));
            player.removeEffect(effect);
            state.unnameableSources().clear();
            state.markSynced(0L);

            helper.assertTrue(Unnameable.afflict(player, UnnameableSources.MOTHER_ALTAR, 2400, 2, true, false, true, null),
                    "Altar affliction was not applied");
            MobEffectInstance instance = player.getEffect(effect);
            helper.assertTrue(instance != null && instance.getAmplifier() == 2, "Altar must apply level III");
            helper.assertTrue(instance.isAmbient() && !instance.isVisible() && instance.showIcon(), "Altar flags changed");
            helper.assertTrue(state.syncDirty(), "New source did not mark sync dirty");

            state.markSynced(0L);
            Unnameable.afflict(player, UnnameableSources.MOTHER_ALTAR, 2400, 2, true, false, true, null);
            helper.assertTrue(!state.syncDirty(), "Refreshing the same source marked sync dirty");

            // Lower level from low sanity must not lower the existing level, but is still recorded
            Unnameable.afflict(player, UnnameableSources.LOW_SANITY, 100, 1, false, false, false, null);
            helper.assertTrue(player.getEffect(effect).getAmplifier() == 2, "Lower-level affliction lowered the level");
            helper.assertTrue(state.unnameableSources().remainingTicks(UnnameableSources.LOW_SANITY) == 100,
                    "Low sanity source was not recorded");
            helper.assertTrue(state.syncDirty(), "New low sanity source did not mark sync dirty");

            helper.assertTrue(!Unnameable.afflict(player, UnnameableSources.STRESS, 0, 1), "Zero duration was applied");

            // Effect removed (milk, command): pruning clears all sources
            player.removeEffect(effect);
            state.markSynced(0L);
            Unnameable.prune(player, Unnameable.PRUNE_PERIOD_TICKS);
            helper.assertTrue(state.unnameableSources().isEmpty(), "Sources were not cleared after the effect ended");
            helper.assertTrue(state.syncDirty(), "Clearing sources did not mark sync dirty");
            state.markSynced(0L);
            Unnameable.prune(player, Unnameable.PRUNE_PERIOD_TICKS);
            helper.assertTrue(!state.syncDirty(), "Pruning an empty set marked sync dirty");
        } finally {
            player.discard();
        }

        boolean threw = false;
        try {
            UnnameableSources.register(new UnnameableProfile(UnnameableSources.DEFAULT, 1f, 0, 0, false));
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        helper.assertTrue(threw, "The default profile must not be replaceable");
        helper.succeed();
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < EPS;
    }
}