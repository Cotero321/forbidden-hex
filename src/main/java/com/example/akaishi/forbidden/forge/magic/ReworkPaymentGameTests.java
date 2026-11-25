package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.sanity.*;
import com.example.akaishi.forbidden.magic.*;
import com.example.akaishi.forbidden.magic.cast.*;
import com.example.akaishi.forbidden.magic.rework.*;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.state.ForbiddenPlayerState;
import com.example.akaishi.forbidden.wand.*;
import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.mojang.authlib.GameProfile;
import java.math.BigInteger;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.event.entity.player.PlayerEvent;

/** Production payment, state and callbacks, including deliberately failing addon accounts. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkPaymentGameTests {
    private ReworkPaymentGameTests() {}

    @GameTest(template="brewing_empty")
    public static void repeated_one_u_san_and_life_survive_mid_payment_save(GameTestHelper h) {
        var p = player(h);
        try {
            SanityServices.get().setSan(p, 10);
            for (int i=0; i<200; i++) {
                if (i<100) h.assertTrue(pay(p, MagicSource.SAN, 1, null) != null, "One U SAN rejected");
                h.assertTrue(pay(p, MagicSource.LIFE, 1, null) != null, "One U LIFE rejected");
                if (i==49) {
                    var san = SanityServiceImpl.state(p);
                    san.load(san.save());
                    var magic = MagicStates.state(p);
                    magic.load(magic.save());
                }
            }
            h.assertTrue(SanityServiceImpl.state(p).sanExact().equals(ExactValue.of(9)), "100U SAN drifted");
            h.assertTrue(MagicStates.state(p).healthExact(p.getHealth(), p.getMaxHealth()).equals(ExactValue.of(19)),
                    "200U HP drifted across save");
            h.assertTrue(MagicStates.state(p).poolExact(0).equals(ExactValue.of(800)), "LIFE main drifted");
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void san_notification_sees_commit_rejects_nested_pay_and_keeps_external_delta(GameTestHelper h) {
        var p = player(h); var a = new Account(40);
        PaymentReceipt[] nested = {null}; boolean[] observed = {false}; boolean[] entered = {false};
        SanityServices.get().setSan(p, 10);
        var registration = SanityCallbacks.registerValueListener((who, stat, old, value, source) -> {
            if (who != p || stat != SanityStat.SAN || entered[0]) return;
            entered[0] = true;
            observed[0] = a.balance.signum()==0 && SanityServiceImpl.state(p).sanExact().equals(ExactValue.decimal("9.4"));
            nested[0] = pay(p, MagicSource.SAN, 100, a);
            SanityServices.get().addSan(p, -1);
        });
        try {
            var receipt = pay(p, MagicSource.SAN, 100, a);
            h.assertTrue(receipt != null && observed[0] && nested[0] == null, "Notification precommit or nested payment accepted");
            h.assertTrue(SanityServiceImpl.state(p).sanExact().equals(ExactValue.decimal("8.4")), "Callback debit was overwritten");
        } finally { registration.unregister(); p.discard(); }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void life_one_hp_floor_is_exact_and_failure_changes_no_balances(GameTestHelper h) {
        var p = player(h); var a = new Account(40);
        try {
            p.setHealth(1);
            h.assertTrue(pay(p, MagicSource.LIFE, 100, a)==null, "LIFE crossed 1HP floor");
            h.assertTrue(a.balance.equals(ExactValue.of(40)) && MagicStates.state(p).poolExact(0).equals(ExactValue.of(1000))
                    && p.getHealth()==1, "Rejected payment changed balances");
            p.setHealth(2);
            var paid = pay(p, MagicSource.LIFE, 200, null);
            h.assertTrue(paid != null && p.getHealth()==1, "Exact 1HP endpoint rejected");
            h.assertTrue(pay(p, MagicSource.LIFE, 1, null)==null, "Fraction crossed floor");
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void carrier_callback_damage_is_preserved_before_life_debit(GameTestHelper h) {
        var p = player(h); var a = new Account(40);
        try {
            p.setHealth(10); a.beforeWrite = () -> p.setHealth(p.getHealth()-2);
            var paid = pay(p, MagicSource.LIFE, 100, a);
            h.assertTrue(paid != null && MagicStates.state(p).healthExact(p.getHealth(),p.getMaxHealth()).equals(ExactValue.decimal("7.7")),
                    "Carrier callback damage overwritten by stale HP");
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void carrier_callback_insufficient_life_rolls_back_only_own_debits(GameTestHelper h) {
        var p = player(h); var a = new Account(40);
        try {
            a.beforeWrite = () -> p.setHealth(1);
            h.assertTrue(pay(p, MagicSource.LIFE, 100, a)==null, "Stale HP authorized payment");
            h.assertTrue(a.balance.equals(ExactValue.of(40)) && MagicStates.state(p).poolExact(0).equals(ExactValue.of(1000))
                    && p.getHealth()==1, "Rollback erased external HP or lost pool debit");
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void carrier_callback_insufficient_san_cannot_create_paid_receipt(GameTestHelper h) {
        var p = player(h); var a = new Account(40);
        try {
            SanityServices.get().setSan(p,10); a.beforeWrite=()->SanityServices.get().setSan(p,0);
            h.assertTrue(pay(p,MagicSource.SAN,100,a)==null, "Stale SAN authorized unpaid receipt");
            h.assertTrue(a.balance.equals(ExactValue.of(40)) && SanityServiceImpl.state(p).sanExact().signum()==0,
                    "Rollback restored old SAN snapshot or lost extra");
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void refund_failed_before_write_retries_only_pending_channel_with_original_ratio(GameTestHelper h) {
        refundFailure(h, false);
    }
    @GameTest(template="brewing_empty")
    public static void refund_failed_after_write_is_not_credited_twice(GameTestHelper h) {
        refundFailure(h, true);
    }
    private static void refundFailure(GameTestHelper h, boolean after) {
        var p=player(h); var a=new Account(40);
        try {
            var paid=pay(p,MagicSource.LIFE,100,a); h.assertTrue(paid!=null,"Setup payment failed");
            a.failBefore=!after; a.failAfter=after;
            MagicPayment.refund(p,paid,.5f);
            h.assertTrue(MagicStates.state(p).poolExact(0).equals(ExactValue.of(970))
                    && MagicStates.state(p).healthExact(p.getHealth(),p.getMaxHealth()).equals(ExactValue.decimal("19.85")),
                    "One failing channel prevented independent refund");
            MagicPayment.refund(p,paid,1); MagicPayment.refund(p,paid,1);
            h.assertTrue(a.balance.equals(ExactValue.of(20)) && MagicStates.state(p).poolExact(0).equals(ExactValue.of(970)),
                    "Retry duplicated completed channel or changed frozen refund ratio");
            h.assertTrue(!paid.hasUncertainRefund(),"Deterministic failure marked ambiguous");
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void refund_cannot_be_redirected_to_another_payer(GameTestHelper h) {
        var p=player(h); var other=player(h);
        try {
            var paid=pay(p,MagicSource.WHITE,100,null);
            MagicPayment.refund(other,paid,1);
            h.assertTrue(MagicStates.state(other).poolExact(2).equals(ExactValue.of(1000)),"Refund redirected");
            MagicPayment.refund(p,paid,1);
            h.assertTrue(MagicStates.state(p).poolExact(2).equals(ExactValue.of(1000)),"Wrong payer consumed refund");
        } finally { p.discard(); other.discard(); }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void completion_credit_blocks_callback_payment_before_account_write(GameTestHelper h) {
        var p=player(h); var a=new Account(200); PaymentReceipt[] nested={null}; boolean[] called={false};
        try {
            var paid=pay(p,MagicSource.WHITE,100,a); h.assertTrue(paid!=null,"Setup payment failed");
            a.beforeWrite=()-> {called[0]=true; nested[0]=pay(p,MagicSource.WHITE,50,a);};
            MagicPayHooks.get().onCastEnded(p,List.of(paid),paid,true,0);
            h.assertTrue(called[0] && nested[0]==null && a.balance.equals(ExactValue.of(125)),
                    "Completion overwrote nested payment");
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void quoted_price_does_not_apply_equipment_or_life_discount_again(GameTestHelper h) {
        var p=player(h);
        try {
            var attribute=p.getAttribute(MagicAttributes.MANA_COST_REDUCTION.get());
            h.assertTrue(attribute!=null,"Missing cost attribute"); attribute.setBaseValue(.036);
            var paid=pay(p,MagicSource.LIFE,100,null);
            h.assertTrue(paid!=null && paid.mainPaidExact().equals(ExactValue.of(100))
                    && paid.healthPaidExact().equals(ExactValue.decimal("0.5")),"Quoted price was repriced");
        } finally { p.discard(); }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void unpersistable_target_is_rejected_before_any_payment_write(GameTestHelper h) {
        var p=player(h); var a=new Account(40);
        try {
            var tiny=ExactValue.of(BigInteger.ONE,BigInteger.ONE.shiftLeft(255).add(BigInteger.ONE));
            MagicStates.state(p).setPoolExact(0,tiny);
            SanityServiceImpl.state(p).setSanExact(ExactValue.ONE.add(tiny));
            h.assertTrue(pay(p,MagicSource.SAN,41,a)==null && a.balance.equals(ExactValue.of(40)),"Bad exact vector partially debited");
            MagicStates.state(p).save(); SanityServiceImpl.state(p).save();
        } finally { p.discard(); }
        h.succeed();
    }

    private static PaymentReceipt pay(ServerPlayer p, MagicSource source, int cost, Account account) {
        return MagicPayment.payQuoted(p,source,BigInteger.valueOf(cost),account);
    }
    @GameTest(template="brewing_empty")
    public static void rejected_account_write_cannot_be_mistaken_for_a_refundable_debit(GameTestHelper h) {
        var p=player(h);
        try {
            var writes=new java.util.ArrayList<Float>();
            var account=new PaymentReceipt.CarrierAccount() {
                public ItemStack carrier(){return ItemStack.EMPTY;}
                public float available(){return 40;}
                public void setBalance(float value){writes.add(value);} // Explicit rejection, with no debit.
                public float refundRatio(){return 0;}
            };
            h.assertTrue(MagicPayment.pay(p,MagicSource.LIFE,100,account)==null,"Rejected write authorized cast");
            h.assertTrue(writes.equals(List.of(0f)) && account.available()==40 && MagicStates.state(p).poolExact(0).equals(ExactValue.of(1000))
                    && p.getHealth()==20,"Rejected carrier debit generated a rollback credit");
        } finally {p.discard();}
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void death_clone_resets_only_hp_projection_and_live_clone_keeps_residual(GameTestHelper h) {
        for(boolean death:new boolean[]{false,true}) {
            var original=player(h); var target=player(h);
            try {
                var source=ForbiddenPlayerState.of(original);
                source.magic().recordHealthExact(ExactValue.decimal("19.995"),20);
                source.magic().setPoolExact(0,ExactValue.decimal("999.995"));
                source.sanity().setSanExact(ExactValue.decimal("99.995"));
                original.invalidateCaps();
                ForbiddenPlayerState.clonePlayer(new PlayerEvent.Clone(target,original,death));
                var copied=ForbiddenPlayerState.of(target);
                h.assertTrue(copied.magic().healthExact(20,20).equals(death?ExactValue.of(20):ExactValue.decimal("19.995")),
                        "Clone retained dead-body HP or lost live-body residual");
                h.assertTrue(copied.magic().poolExact(0).equals(ExactValue.decimal("999.995"))
                        && copied.sanity().sanExact().equals(ExactValue.decimal("99.995")),"Clone erased resource residuals");
            } finally {original.discard();target.discard();}
        }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void exact_extra_changes_do_not_invalidate_live_wand_core_selection(GameTestHelper h) {
        var p=player(h);
        try {
            var wand=new ItemStack(AkaishiWandItems.wand.get());
            p.setItemInHand(InteractionHand.MAIN_HAND,wand);
            p.getInventory().setItem(1,new ItemStack(AkaishiMagicItems.core(MagicSource.LIFE).get()));
            var snapshot=WandSelectionService.open(p);
            h.assertTrue(snapshot!=null,"Selector failed to open");
            var balance=ExactValue.decimal("13.500000001");
            WandItem.setExtraExact(wand,MagicSource.LIFE,balance);
            h.assertTrue(WandSelectionService.confirm(p,snapshot.token(),1).success()
                    && WandItem.extraExact(wand,MagicSource.LIFE).equals(balance),"Exact recovery invalidated token or restored stale balance");
        } finally {WandSelectionService.clear(p);p.discard();}
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void equipped_capacity_snapshot_preserves_full_and_partial_saved_balances(GameTestHelper h) {
        for(var balance:List.of(ExactValue.of(1400),ExactValue.decimal("1300.000000001"))) {
            var source=new MagicState(); source.setEquipmentCapacityMultiplier(1.4f);
            for(int i=0;i<3;i++) source.setPoolExact(i,balance.subtract(ExactValue.of(i)));
            var saved=source.save(); var restored=new MagicState();restored.load(saved);
            restored.load(restored.save());
            for(int i=0;i<3;i++) h.assertTrue(restored.poolExact(i).equals(balance.subtract(ExactValue.of(i))),
                    "Equipment capacity was lost before actual equipment refresh");
            restored.setEquipmentCapacityMultiplier(1.4f);
            h.assertTrue(restored.poolExact(0).equals(balance),"Same equipment refresh erased saved balance");
            restored.setEquipmentCapacityMultiplier(1f);
            h.assertTrue(restored.poolExact(0).equals(ExactValue.of(1000)),"Saved snapshot granted capacity after equipment removed");
            restored.setEquipmentCapacityMultiplier(1.4f);
            h.assertTrue(restored.poolExact(0).equals(ExactValue.of(1000)),"Reequip restored clamped funds");
        }
        var original=player(h);var target=player(h);
        try {
            original.getAttribute(MagicAttributes.MANA_CAPACITY.get()).setBaseValue(.4);
            target.getAttribute(MagicAttributes.MANA_CAPACITY.get()).setBaseValue(.4);
            MagicStates.state(original).setPoolExact(0,ExactValue.of(1400));
            original.invalidateCaps();
            ForbiddenPlayerState.clonePlayer(new PlayerEvent.Clone(target,original,false));
            h.assertTrue(MagicStates.state(target).poolExact(0).equals(ExactValue.of(1400)),"Real capability clone lost equipment balance");
        } finally {original.discard();target.discard();}
        var corrupt=new CompoundTag(); corrupt.putFloat("saved_capacity_multiplier_v3",Float.NaN);
        var recovered=new MagicState();recovered.load(corrupt);
        h.assertTrue(recovered.poolCapacity()==1000,"Invalid capacity snapshot accepted");
        corrupt.putFloat("saved_capacity_multiplier_v3",200);
        recovered.load(corrupt);recovered.setEquipmentCapacityMultiplier(1f);
        h.assertTrue(recovered.poolExact(0).equals(ExactValue.of(1000)),"Forged snapshot bypassed equipment refresh");
        h.succeed();
    }
    private static ServerPlayer player(GameTestHelper h) {
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"exact-payment"));
        p.getInventory().clearContent(); p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag()); SanityServiceImpl.state(p).load(new CompoundTag());
        return p;
    }
    private static final class Account implements PaymentReceipt.CarrierAccount {
        ExactValue balance; Runnable beforeWrite; boolean failBefore,failAfter;
        Account(int initial) {balance=ExactValue.of(initial);}
        public ItemStack carrier(){return ItemStack.EMPTY;}
        public float available(){return LegacyResourceProjection.projectForDisplay(balance);}
        public ExactValue availableExact(){return balance;}
        public boolean supportsExactBalance(){return true;}
        public float refundRatio(){return .25f;}
        public void setBalance(float value){setBalanceExact(LegacyResourceProjection.importFiniteFloat(value));}
        public void setBalanceExact(ExactValue value){
            if(failBefore){failBefore=false;throw new IllegalStateException("Expected fail before write");}
            var callback=beforeWrite; beforeWrite=null; if(callback!=null)callback.run();
            balance=value;
            if(failAfter){failAfter=false;throw new IllegalStateException("Expected fail after write");}
        }
    }
}
