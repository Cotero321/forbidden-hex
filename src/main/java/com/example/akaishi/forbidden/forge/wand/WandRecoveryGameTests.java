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
        helper.assertTrue(WandTableValidator.inspect().isEmpty(), "129 part IDs/resource envelope failed: " + WandTableValidator.inspect());
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void held_only_recovery_is_once_per_player_source_and_tick(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        try {
            ItemStack main = wand("copper","wood","string");
            ItemStack off = wand("copper","wood","string");
            ItemStack stored = wand("copper","wood","string");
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
    public static void material_handle_regen_follows_catalog(GameTestHelper helper) {
        ServerPlayer player=player(helper);
        try {
            ItemStack main=wand("copper","sage_hide_active","string");
            player.setItemInHand(InteractionHand.MAIN_HAND,main);
            for(int tick=0;tick<100;tick++) WandSettlement.settleOne(player,tick);
            helper.assertTrue(WandItem.extra(main,MagicSource.WHITE)==0,"Recovered before the 5 second interval");
            WandSettlement.settleOne(player,100);
            for (MagicSource source:MagicSource.values())
                helper.assertTrue(Math.abs(WandItem.extra(main,source)-132f)<.01f,
                        "Apex handle REGEN_EFF 1.32 not applied to "+source+": "+WandItem.extra(main,source));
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
    public static void wand_spell_power_adds_to_gear_and_shares_cap(GameTestHelper helper) {
        ServerPlayer player=player(helper);
        try {
            var basic=com.example.akaishi.forbidden.magic.rework.ReworkWandProfile.of("forbidden_hex_wand_tip_copper",
                    "forbidden_hex_wand_handle_wood","forbidden_hex_wand_core_string");
            float base=com.example.akaishi.forbidden.magic.MagicAttributes.spellPower(player);
            float total=com.example.akaishi.forbidden.magic.ancient.AncientCastRuntime.totalSpellPower(player,basic);
            helper.assertTrue(Math.abs(total-(base+.056f))<.0001f,"Wand spell power not added to gear: "+base+" -> "+total);
            var apex=com.example.akaishi.forbidden.magic.rework.ReworkWandProfile.of("forbidden_hex_wand_tip_sage_alloy_active",
                    "forbidden_hex_wand_handle_star_dragon_hide_active","forbidden_hex_wand_core_sage_brocade_active");
            float capped=com.example.akaishi.forbidden.magic.ancient.AncientCastRuntime.totalSpellPower(player,apex);
            helper.assertTrue(capped<=(float)com.example.akaishi.forbidden.magic.MagicAttributes.MAX_SPELL_POWER
                    && Math.abs(capped-Math.min(1f,base+.548f))<.0001f,"Spell power cap not shared: "+capped);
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
