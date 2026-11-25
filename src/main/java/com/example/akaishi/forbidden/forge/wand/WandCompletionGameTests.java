package com.example.akaishi.forbidden.forge.wand;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.cast.MagicPayHooks;
import com.example.akaishi.forbidden.magic.cast.MagicPayment;
import com.example.akaishi.forbidden.magic.cast.PaymentReceipt;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.wand.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.List;
import java.util.UUID;

/** Real payment and installed wand hook; no replacement of production services. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class WandCompletionGameTests {
    private WandCompletionGameTests() {}

    @GameTest(template="brewing_empty")
    public static void san_only_returns_actual_extra_once_to_original_wand(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        try {
            ItemStack original = wand();
            var account = account(player, original, MagicSource.SAN, .25f);
            WandItem.setExtra(original, MagicSource.SAN, 40);
            SanityServices.get().setSan(player, 70);
            var receipt = MagicPayment.pay(player, MagicSource.SAN, 100, account);
            helper.assertTrue(receipt != null && receipt.extraPaid() == 40 && receipt.mainPaid() == 60,
                    "SAN split payment failed");
            helper.assertTrue(Math.abs(SanityServices.get().getSan(player) - 69.4f) < .0001f,
                    "SAN remainder was not paid");
            ItemStack swapped = wand();
            player.setItemInHand(InteractionHand.MAIN_HAND, swapped);
            var hook = MagicPayHooks.get();
            hook.onCastEnded(player, List.of(receipt, receipt), receipt, true, 0);
            hook.onCastEnded(player, List.of(receipt), receipt, true, 0);
            helper.assertTrue(WandItem.extra(original, MagicSource.SAN) == 10
                    && WandItem.extra(swapped, MagicSource.SAN) == 0, "SAN minted pool points or returned twice/to swapped wand");
            MagicPayment.refund(player, receipt, 1);
            helper.assertTrue(WandItem.extra(original, MagicSource.SAN) == 10
                    && Math.abs(SanityServices.get().getSan(player) - 69.4f) < .0001f,
                    "Completed receipt allowed a later rollback");
        } finally { clean(player); }
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void direct_san_cannot_create_any_pool_principal(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        try {
            ItemStack original = wand();
            var account = account(player, original, MagicSource.SAN, .25f);
            SanityServices.get().setSan(player, 70);
            var receipt = MagicPayment.pay(player, MagicSource.SAN, 100, account);
            helper.assertTrue(receipt != null && receipt.poolPrincipal() == 0, "Direct SAN became pool principal");
            MagicPayHooks.get().onCastEnded(player, List.of(receipt), receipt, true, 0);
            helper.assertTrue(WandItem.extra(original, MagicSource.SAN) == 0, "Direct SAN generated extra balance");
        } finally { clean(player); }
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void life_main_pool_returns_but_health_is_not_counted_again(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        try {
            ItemStack original = wand();
            var account = account(player, original, MagicSource.LIFE, .9f);
            WandItem.setExtra(original, MagicSource.LIFE, 40);
            MagicStates.state(player).setPool(MagicStates.POOL_LIFE, 500);
            var receipt = MagicPayment.pay(player, MagicSource.LIFE, 100, account);
            helper.assertTrue(receipt != null && receipt.mainPaid() == 60 && receipt.healthPaid() == .3f,
                    "Life main pool and HP were not actually paid");
            helper.assertTrue(MagicStates.state(player).pool(MagicStates.POOL_LIFE) == 440,
                    "Life main pool was not deducted");
            float health = player.getHealth();
            MagicPayHooks.get().onCastEnded(player, List.of(receipt), receipt, true, 0);
            helper.assertTrue(WandItem.extra(original, MagicSource.LIFE) == 25 && player.getHealth() == health,
                    "Life principal omitted, HP counted twice, or completion exceeded25%");
        } finally { clean(player); }
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void refunded_package_cannot_also_return_on_completion(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        try {
            ItemStack original = wand();
            var account = account(player, original, MagicSource.WHITE, .25f);
            WandItem.setExtra(original, MagicSource.WHITE, 100);
            var receipt = MagicPayment.pay(player, MagicSource.WHITE, 100, account);
            helper.assertTrue(receipt != null, "White payment failed");
            MagicPayment.refund(player, receipt, 0); // A no-op must not consume the real refund.
            MagicPayment.refund(player, receipt, 1);
            MagicPayment.refund(player, receipt, 1);
            MagicPayHooks.get().onCastEnded(player, List.of(receipt), receipt, true, 0);
            helper.assertTrue(WandItem.extra(original, MagicSource.WHITE) == 100, "Refund plus completion minted balance");
        } finally { clean(player); }
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void carrier_write_callback_cannot_reenter_completion_return(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        try {
            ItemStack original = wand();
            var delegate = account(player, original, MagicSource.WHITE, .25f);
            WandItem.setExtra(original, MagicSource.WHITE, 100);
            PaymentReceipt[] paid = {null};
            boolean[] reentered = {false};
            PaymentReceipt.CarrierAccount callbackAccount = new PaymentReceipt.CarrierAccount() {
                public ItemStack carrier() { return original; }
                public float available() { return delegate.available(); }
                public float refundRatio() { return delegate.refundRatio(); }
                public void setBalance(float amount) {
                    delegate.setBalance(amount);
                    if (paid[0] != null && !reentered[0]) {
                        reentered[0] = true;
                        MagicPayHooks.get().onCastEnded(player, List.of(paid[0]), paid[0], true, 0);
                    }
                }
            };
            paid[0] = MagicPayment.pay(player, MagicSource.WHITE, 100, callbackAccount);
            helper.assertTrue(paid[0] != null, "Callback-account payment failed");
            MagicPayHooks.get().onCastEnded(player, List.of(paid[0]), paid[0], true, 0);
            helper.assertTrue(reentered[0] && WandItem.extra(original, MagicSource.WHITE) == 25,
                    "Actual carrier-write callback duplicated completion return");
        } finally { clean(player); }
        helper.succeed();
    }

    private static ServerPlayer player(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "wand-return"));
        player.getInventory().clearContent(); player.setHealth(20);
        if (MagicStates.state(player) == null) throw new IllegalStateException("Missing magic state");
        MagicStates.state(player).load(new net.minecraft.nbt.CompoundTag());
        return player;
    }
    private static ItemStack wand() {
        var wand = new ItemStack(AkaishiWandItems.wand.get());
        WandItem.setParts(wand, "forbidden_hex_wand_tip_copper", "forbidden_hex_wand_handle_cycle",
                "forbidden_hex_wand_core_rate_rough");
        return wand;
    }
    private static PaymentReceipt.CarrierAccount account(ServerPlayer player, ItemStack wand, MagicSource source, float ratio) {
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        WandSessionLinks.link(player.getUUID(), wand, source, ratio);
        var hook = MagicPayHooks.get();
        if (hook == null) throw new IllegalStateException("Missing installed wand hook");
        return hook.paymentAccount(player, source);
    }
    private static void clean(ServerPlayer player) {
        WandSessionLinks.unlink(player.getUUID()); player.getInventory().clearContent(); player.discard();
    }
}
