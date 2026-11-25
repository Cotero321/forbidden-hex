package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicPoolRegen;
import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.SanityState;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.wand.WandSettlement;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.math.BigInteger;
import java.util.UUID;

/** State/codec integration checks. Payment/refund callbacks and vanilla lifecycle are separate tests. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkExactStateGameTests {
    private ReworkExactStateGameTests() {}

    @GameTest(template = "brewing_empty")
    public static void san_hundred_cent_debits_survive_midway_save_and_hidden_default(GameTestHelper helper) {
        SanityState state = new SanityState();
        for (int i = 0; i < 100; i++) {
            state.setSanExact(state.sanExact().subtract(ExactValue.of(1, 100)));
            if (i == 36) {
                SanityState restored = new SanityState(); restored.load(state.save());
                helper.assertTrue(restored.sanExact().equals(v("99.63")), "Midway SAN save changed exact debit history");
                state = restored;
            }
        }
        helper.assertTrue(state.sanExact().equals(ExactValue.of(99)) && state.san() == 99,
                "100 debits of SAN/100 must subtract exactly one SAN");
        ExactValue residual = v("99.999999999");
        state.setSanExact(ExactValue.of(100)); state.markSynced(0);
        state.setSanExact(residual);
        helper.assertTrue(state.san() == 100 && state.syncDirty(), "Hidden exact SAN change failed to mark dirty");
        CompoundTag saved = state.save();
        helper.assertTrue(!saved.contains("san") && saved.contains("san_exact", Tag.TAG_COMPOUND),
                "Default-looking SAN omitted its exact residual");
        SanityState restored = new SanityState(); restored.load(saved); restored.clearTemporaries();
        helper.assertTrue(restored.sanExact().equals(residual), "Save/load or temporary cleanup erased exact SAN");
        CompoundTag conflictingLegacy = saved.copy(); conflictingLegacy.putFloat("san", 17);
        restored.load(conflictingLegacy);
        helper.assertTrue(restored.sanExact().equals(residual), "Legacy float overrode valid exact SAN");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void main_and_extra_default_float_projections_keep_saved_residuals(GameTestHelper helper) {
        ExactValue nearDefault = v("999.999999999");
        MagicState state = new MagicState();
        for (int i = 0; i < 3; i++) state.setPoolExact(i, nearDefault);
        CompoundTag saved = state.save();
        helper.assertTrue(state.poolLife() == 1000 && !saved.contains("pool_life")
                && saved.contains("pools_exact_v3", Tag.TAG_COMPOUND), "Default-looking main pool discarded residual");
        MagicState loaded = new MagicState(); loaded.load(saved); loaded.clearTemporaries();
        for (int i = 0; i < 3; i++) helper.assertTrue(loaded.poolExact(i).equals(nearDefault), "Main-pool NBT/cleanup residual changed");
        ItemStack wand = wand();
        ExactValue invisible = v("1e-50");
        WandItem.setExtraExact(wand, MagicSource.LIFE, invisible);
        helper.assertTrue(WandItem.extra(wand, MagicSource.LIFE) == 0
                && wand.getOrCreateTag().contains(WandItem.TAG_EXTRA_EXACT, Tag.TAG_COMPOUND),
                "Zero-looking extra pool discarded exact amount");
        ItemStack reloadedWand = ItemStack.of(wand.save(new CompoundTag()));
        helper.assertTrue(WandItem.extraExact(reloadedWand, MagicSource.LIFE).equals(invisible),
                "Real ItemStack save/load lost subnormal-display extra residual");
        reloadedWand.getOrCreateTag().putFloat(WandItem.TAG_EXTRA_PREFIX + MagicSource.LIFE.id(), 99);
        helper.assertTrue(WandItem.extraExact(reloadedWand, MagicSource.LIFE).equals(invisible),
                "Legacy extra float overrode exact account");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void legacy_recovery_and_capacity_clamps_preserve_exact_remainders(GameTestHelper helper) {
        var mock = helper.makeMockPlayer();
        try {
            MagicState main = new MagicState(); ExactValue start = v("499.999999999");
            for (int i = 0; i < 3; i++) main.setPoolExact(i, start);
            helper.assertTrue(MagicPoolRegen.regenOne(main, mock, false), "Main-pool recovery did not run");
            for (int i = 0; i < 3; i++) helper.assertTrue(main.poolExact(i).equals(start.add(ExactValue.of(10))),
                    "Legacy main recovery rebuilt account from float projection");
            main.setLevel(2); main.setLevel(1);
            main.setEquipmentCapacityMultiplier(1.4f); main.setEquipmentCapacityMultiplier(1f);
            for (int i = 0; i < 3; i++) helper.assertTrue(main.poolExact(i).equals(start.add(ExactValue.of(10))),
                    "Harmless capacity recalculation erased main residual");
        } finally { mock.discard(); }
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "exact-recovery"));
        try {
            player.getInventory().clearContent();
            MagicState state = MagicStates.state(player);
            helper.assertTrue(state != null, "Missing real player MagicState");
            state.load(new CompoundTag());
            ItemStack held = wand(); player.setItemInHand(InteractionHand.MAIN_HAND, held);
            ExactValue start = v("599.999999999");
            WandItem.setExtraExact(held, MagicSource.LIFE, start);
            for (int tick = 0; tick <= 100; tick++) WandSettlement.settleOne(player, tick);
            helper.assertTrue(WandItem.extraExact(held, MagicSource.LIFE).equals(start.add(ExactValue.of(100))),
                    "Real held-wand recovery/clamp erased extra residual");
            WandItem.clampExtraExact(held, MagicSource.LIFE, ExactValue.of(1150));
            helper.assertTrue(WandItem.extraExact(held, MagicSource.LIFE).equals(start.add(ExactValue.of(100))),
                    "Unneeded extra capacity clamp rebuilt float account");
        } finally { player.getInventory().clearContent(); player.discard(); }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void hp_external_delta_and_two_phase_max_drop_do_not_double_debit(GameTestHelper helper) {
        MagicState residual = new MagicState(); ExactValue paid = v("19.999999999");
        residual.recordHealthExact(paid, 20);
        MagicState restored = new MagicState(); restored.load(residual.save());
        helper.assertTrue(restored.healthExact(20, 20).equals(paid), "Health save/load rebuilt exact balance from float");
        helper.assertTrue(restored.healthExact(19, 20).equals(paid.subtract(ExactValue.ONE)), "External HP hurt discarded paid residual");
        helper.assertTrue(restored.healthExact(20, 20).equals(paid), "External HP heal discarded paid residual");
        MagicState maxDrop = new MagicState(); maxDrop.recordHealthExact(ExactValue.of(20), 20);
        helper.assertTrue(maxDrop.healthExact(20, 10).equals(ExactValue.of(10)), "Phase one max-health clamp failed");
        MagicState resumed = new MagicState(); resumed.load(maxDrop.save());
        helper.assertTrue(resumed.healthExact(10, 10).equals(ExactValue.of(10)),
                "Later vanilla float max clamp was charged again after save/load");
        helper.assertTrue(resumed.healthExact(9, 10).equals(ExactValue.of(9)), "Genuine hurt after max clamp did not debit exactly one");
        helper.assertTrue(resumed.healthExact(9, 10).equals(ExactValue.of(9)), "Unchanged vanilla float repeatedly debited health");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void exact_codec_limits_corruption_fallback_and_authoritative_roundtrip(GameTestHelper helper) {
        BigInteger maximum = BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE);
        ExactValue edge = ExactValue.of(BigInteger.ONE, maximum);
        helper.assertTrue(ExactResourceNbt.canPersist(edge) && !ExactResourceNbt.canPersist(null), "Persistence eligibility boundary");
        helper.assertTrue(ExactResourceNbt.readCompound(ExactResourceNbt.save(edge), ExactValue.of(7), null, null).equals(edge),
                "256-bit denominator failed exact NBT roundtrip");
        ExactValue hugeInteger = ExactValue.of(maximum, BigInteger.ONE);
        helper.assertTrue(ExactResourceNbt.readCompound(ExactResourceNbt.save(hugeInteger), ExactValue.ZERO, null, null).equals(hugeInteger),
                "Codec invented a gameplay upper limit");
        CompoundTag raw = new CompoundTag();
        for (String denominator : new String[]{"0", "-1", "1.0", "1e2", "+1", "x", "9".repeat(10000), BigInteger.ONE.shiftLeft(256).toString()}) {
            raw.putString("numerator", "1"); raw.putString("denominator", denominator);
            helper.assertTrue(ExactResourceNbt.readCompound(raw, ExactValue.of(7), ExactValue.ONE, ExactValue.of(5)).equals(ExactValue.of(5)),
                    "Invalid denominator did not use clamped fallback");
        }
        raw.putInt("numerator", 1); raw.putString("denominator", "2");
        helper.assertTrue(ExactResourceNbt.readCompound(raw, ExactValue.of(7), null, null).equals(ExactValue.of(7)), "Wrong NBT type accepted");
        helper.assertTrue(ExactResourceNbt.read(null, "amount", ExactValue.of(7), null, null).equals(ExactValue.of(7)), "Null parent fallback");
        CompoundTag parent = new CompoundTag(); parent.putFloat("legacy", 99);
        ExactResourceNbt.write(parent, "exact", edge);
        helper.assertTrue(ExactResourceNbt.read(parent, "exact", ExactValue.of(99), null, null).equals(edge), "Valid exact value lost authority");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void extreme_loaded_denominator_cannot_poison_later_account_arithmetic(GameTestHelper helper) {
        ExactValue edge = ExactValue.of(BigInteger.ONE, BigInteger.ONE.shiftLeft(255).add(BigInteger.ONE));
        ExactValue overflowed = edge.add(ExactValue.of(1, 100));
        helper.assertTrue(ExactResourceNbt.canPersist(edge) && !ExactResourceNbt.canPersist(overflowed), "Arithmetic persistence boundary setup");
        MagicState state = new MagicState(); state.setPoolExact(0, edge);
        MagicState loaded = new MagicState(); loaded.load(state.save());
        CompoundTag poolBefore = loaded.save();
        allowRejected(() -> loaded.addPoolExact(0, ExactValue.of(1, 100)));
        helper.assertTrue(loaded.poolExact(0).equals(edge) && loaded.save().equals(poolBefore), "Main arithmetic partially wrote an unpersistable balance");
        ItemStack extra = wand(); WandItem.setExtraExact(extra, MagicSource.LIFE, edge);
        ItemStack extraLoaded = ItemStack.of(extra.save(new CompoundTag())); CompoundTag extraBefore = extraLoaded.save(new CompoundTag());
        allowRejected(() -> WandItem.addExtraExact(extraLoaded, MagicSource.LIFE, ExactValue.of(1, 100)));
        helper.assertTrue(WandItem.extraExact(extraLoaded, MagicSource.LIFE).equals(edge)
                && extraLoaded.save(new CompoundTag()).equals(extraBefore), "Extra arithmetic partially wrote an unpersistable balance");
        SanityState san = new SanityState(); san.setSanExact(edge);
        SanityState sanLoaded = new SanityState(); sanLoaded.load(san.save()); CompoundTag sanBefore = sanLoaded.save();
        allowRejected(() -> sanLoaded.setSanExact(overflowed));
        helper.assertTrue(sanLoaded.sanExact().equals(edge) && sanLoaded.save().equals(sanBefore), "SAN arithmetic partially wrote an unpersistable balance");
        boolean refused = false;
        try { ExactResourceNbt.save(overflowed); } catch (IllegalArgumentException expected) { refused = true; }
        helper.assertTrue(refused, "Codec silently persisted an out-of-contract arithmetic result");
        helper.succeed();
    }
    private static void allowRejected(Runnable attempt) {
        try { attempt.run(); } catch (IllegalArgumentException expected) { /* explicit refusal is also legal */ }
    }
    private static ItemStack wand() {
        ItemStack stack = new ItemStack(AkaishiWandItems.wand.get());
        WandItem.setParts(stack, "forbidden_hex_wand_tip_copper", "forbidden_hex_wand_handle_wood", "forbidden_hex_wand_core_rate_rough");
        return stack;
    }
    private static ExactValue v(String value) { return ExactValue.decimal(value); }
}
