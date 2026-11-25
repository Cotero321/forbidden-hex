package com.example.akaishi.forbidden.forge.wand;

import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.cast.MagicPayHooks;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.magic.rework.ReworkFoundationSelfCheck;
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
import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class WandRecoveryGameTests {
    private WandRecoveryGameTests() {}

    @GameTest(template="brewing_empty")
    public static void rework_java_numeric_and_resource_contracts(GameTestHelper helper) {
        helper.assertTrue(ReworkFoundationSelfCheck.inspect().isEmpty(), "Rework Java numeric/clock self-check failed");
        helper.assertTrue(WandTableValidator.inspect().isEmpty(), "68 part IDs/resource envelope failed: " + WandTableValidator.inspect());
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void held_only_recovery_is_once_per_player_source_and_tick(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        try {
            ItemStack main = wand("copper","wood","rate_rough");
            ItemStack off = wand("copper","wood","rate_rough");
            ItemStack stored = wand("copper","wood","rate_rough");
            player.setItemInHand(InteractionHand.MAIN_HAND, main);
            player.setItemInHand(InteractionHand.OFF_HAND, off);
            player.getInventory().setItem(5,stored);
            for (int tick=0;tick<100;tick++) WandSettlement.settleOne(player,tick);
            helper.assertTrue(WandItem.extra(main,MagicSource.LIFE)==0, "Early recovery before 100 ticks");
            WandSettlement.settleOne(player,100);WandSettlement.settleOne(player,100);
            for (MagicSource source:MagicSource.values()) {
                helper.assertTrue(WandItem.extra(main,source)==100, "Not exactly one source payment");
                helper.assertTrue(WandItem.extra(off,source)==0 && WandItem.extra(stored,source)==0, "Inventory/offhand duplicate recovery");
                WandItem.setExtra(main,source,1150);
            }
            for(int tick=101;tick<=200;tick++) WandSettlement.settleOne(player,tick);
            helper.assertTrue(WandItem.extra(off,MagicSource.LIFE)==100, "Full main hand did not yield to offhand");
            helper.assertTrue(WandItem.extra(stored,MagicSource.LIFE)==0, "Stored wand charged");
        } finally { clean(player); }
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void tidal_50_tick_and_recipient_source_are_exact(GameTestHelper helper) {
        ServerPlayer player=player(helper);
        try {
            ItemStack main=wand("copper","white_perfect","tidal");
            player.setItemInHand(InteractionHand.MAIN_HAND,main);
            for(int tick=0;tick<50;tick++) WandSettlement.settleOne(player,tick);
            helper.assertTrue(WandItem.extra(main,MagicSource.WHITE)==0,"Tidal recovered before tick50");
            WandSettlement.settleOne(player,50);
            helper.assertTrue(WandItem.extra(main,MagicSource.WHITE)==250,"Matching source efficiency not capped at250");
            helper.assertTrue(Math.abs(WandItem.extra(main,MagicSource.DARK)-170)<.01,"Nonmatching handle borrowed source efficiency");
            // 时间戳跳跃只有一次在线调用，不能追补经过的历史跳。
            WandSettlement.settleOne(player,10000);
            helper.assertTrue(WandItem.extra(main,MagicSource.WHITE)==250,"Jumped server tick backfilled recovery");
        } finally { clean(player); }
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void recovery_progress_survives_save_load_and_death_cleanup(GameTestHelper helper) {
        MagicState original=new MagicState();original.extraRecoveryClock(MagicSource.WHITE).loadRemaining(37);
        MagicState restored=new MagicState();restored.load(original.save());restored.clearTemporaries();
        helper.assertTrue(restored.extraRecoveryClock(MagicSource.WHITE).remaining()==37,"Death/reload reset recovery progress");
        helper.assertTrue(restored.beginExtraRecoveryTick(0) && !restored.beginExtraRecoveryTick(0),"Tick0 dedup failed");
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void dual_wield_compares_complete_passive_bundles(GameTestHelper helper) {
        ServerPlayer player=player(helper);
        try {
            ItemStack perpetual=wand("copper","wood","perpetual");
            player.setItemInHand(InteractionHand.MAIN_HAND,perpetual);
            var hook=MagicPayHooks.get();helper.assertTrue(hook!=null,"Wand hook not installed");
            helper.assertTrue(hook.mainRegenMultiplier(player)==1.5f,"Empty perpetual bundle should be1.5");
            player.setItemInHand(InteractionHand.OFF_HAND,wand("copper","wood","rate_rough"));
            helper.assertTrue(hook.mainRegenMultiplier(player)==1.5f,"Borrowed base1 and perpetual flag to get2");
            player.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
            WandItem.setExtra(perpetual,MagicSource.WHITE,1);
            helper.assertTrue(hook.mainRegenMultiplier(player)==.75f,"Nonempty perpetual lost its own penalty");
            WandItem.setExtra(perpetual,MagicSource.WHITE,Float.NaN);
            helper.assertTrue(WandItem.extra(perpetual,MagicSource.WHITE)==0,"Nonfinite balance survived");
            perpetual.getOrCreateTag().putFloat(WandItem.TAG_EXTRA_PREFIX+MagicSource.WHITE.id(),Float.POSITIVE_INFINITY);
            helper.assertTrue(WandItem.extra(perpetual,MagicSource.WHITE)==0,"Corrupt saved balance read as usable funds");
            WandItem.setExtra(perpetual,MagicSource.WHITE,0);
            helper.assertTrue(perpetual.getTag().getFloat(WandItem.TAG_EXTRA_PREFIX+MagicSource.WHITE.id())==0,"Corrupt raw balance not repaired");
        } finally { clean(player); }
        helper.succeed();
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer p=FakePlayerFactory.get(helper.getLevel(),new GameProfile(UUID.randomUUID(),"wand-rework"));
        p.getInventory().clearContent();p.setHealth(20);p.getInventory().selected=0;
        MagicState state=MagicStates.state(p);
        if (state==null) throw new IllegalStateException("Missing real player magic state");
        state.load(new net.minecraft.nbt.CompoundTag());
        return p;
    }
    private static ItemStack wand(String tip,String handle,String core) {
        ItemStack wand=new ItemStack(AkaishiWandItems.wand.get());
        WandItem.setParts(wand,"forbidden_hex_wand_tip_"+tip,"forbidden_hex_wand_handle_"+handle,"forbidden_hex_wand_core_"+core);
        return wand;
    }
    private static void clean(ServerPlayer player) {
        player.getInventory().clearContent();player.discard();
    }
}
