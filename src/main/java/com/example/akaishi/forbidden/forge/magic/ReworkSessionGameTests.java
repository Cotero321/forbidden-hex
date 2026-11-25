package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.sanity.*;
import com.example.akaishi.forbidden.magic.*;
import com.example.akaishi.forbidden.magic.cast.MagicCastManager;
import com.example.akaishi.forbidden.magic.rework.*;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.state.ForbiddenPlayerState;
import com.example.akaishi.forbidden.wand.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.*;

/** Real player state/native wand accounts and lifecycle; no fake world-effect success claim. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkSessionGameTests {
    private ReworkSessionGameTests() {}
    private record Rig(ServerPlayer player,ItemStack wand,InteractionHand hand) {}
    private static final String TIP="forbidden_hex_wand_tip_copper", HANDLE="forbidden_hex_wand_handle_wood", CORE="forbidden_hex_wand_core_rate_rough";
    private static final String HEAL="forbidden_hex:word_heal", STRIKE="forbidden_hex:word_strike";

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void native_package_and_node_replays_do_not_pay_or_spend_twice(GameTestHelper h){
        Rig rig=rig(h,InteractionHand.MAIN_HAND,1000);
        var request=request("愈","san"); var expected=ReworkPlanCompiler.compile(request);
        var session=start(rig,request); h.assertTrue(session!=null,"Native session was rejected");
        h.assertTrue(MagicCastManager.isCasting(rig.player())&&!MagicCastManager.isLegacyCasting(rig.player()),"New foreground not shared with old entry");
        atReady(h,rig,session,()->{
            var grant=ReworkServerSessions.purchase(rig.player(),session);
            h.assertTrue(grant!=null&&ReworkServerSessions.purchase(rig.player(),session)==null,"Duplicate package published");
            var balance=ExactValue.of(1000).subtract(ExactValue.of(expected.price().packages().get(0).priceU(),java.math.BigInteger.ONE));
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(balance),"Native quote was repriced/paid twice");
            var engine=MagicStates.state(rig.player()).reworkSessions(); long now=ReworkServerSessions.clock(rig.player());
            var amount=grant.snapshot(HEAL).initial();
            var ticket=engine.reserve(grant,HEAL,0,0,rig.player().getUUID(),amount,now);
            h.assertTrue(ticket!=null&&engine.commit(ticket,now)&&!engine.commit(ticket,now),"Node replay spent twice");
            h.assertTrue(grant.snapshot(HEAL).conserved()&&grant.snapshot(HEAL).committed().equals(amount),"Native paid budget not conserved");
            h.succeed();
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void san_callback_cancel_returns_only_to_original_wand(GameTestHelper h){
        Rig rig=rig(h,InteractionHand.MAIN_HAND,40); var session=start(rig,request("愈","san"));
        ItemStack[] replacement={null}; boolean[] called={false};
        var registration=SanityCallbacks.registerValueListener((who,stat,old,value,source)->{
            if(who!=rig.player()||stat!=SanityStat.SAN||called[0])return;
            called[0]=true; replacement[0]=rig.wand().copy(); rig.player().setItemInHand(rig.hand(),replacement[0]);
            ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.RELEASED);
        });
        h.runAfterDelay(session.readyTick()-ReworkServerSessions.clock(rig.player()),()->{
            try{
                h.assertTrue(ReworkServerSessions.purchase(rig.player(),session)==null&&called[0],"Cancelled payment published payload");
                h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(40)),"Original wand lost refund");
                h.assertTrue(WandItem.extraExact(replacement[0],MagicSource.SAN).signum()==0,"Refund went to identical replacement");
                h.assertTrue(SanityServiceImpl.state(rig.player()).sanExact().equals(ExactValue.of(100)),"SAN rollback incomplete");
                h.assertTrue(MagicStates.state(rig.player()).reworkCooldowns().snapshot().entries().isEmpty(),"Cancelled unsubmitted heal acquired effect CD");
                h.succeed();
            }finally{registration.unregister();cleanup(rig);}
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void callback_cooldown_write_is_preserved_when_reservation_goes_stale(GameTestHelper h){
        Rig rig=rig(h,InteractionHand.MAIN_HAND,0); var session=start(rig,request("愈","san")); boolean[] called={false};
        var registration=SanityCallbacks.registerValueListener((who,stat,old,value,source)->{
            if(who!=rig.player()||stat!=SanityStat.SAN||called[0])return;
            called[0]=true; MagicStates.state(rig.player()).reworkCooldowns().extendRecoveryLock(ReworkServerSessions.clock(rig.player()),100);
        });
        h.runAfterDelay(session.readyTick()-ReworkServerSessions.clock(rig.player()),()->{
            try{
                h.assertTrue(ReworkServerSessions.purchase(rig.player(),session)==null&&called[0],"Stale CD ticket published budget");
                var cd=MagicStates.state(rig.player()).reworkCooldowns().snapshot();
                h.assertTrue(cd.entries().isEmpty()&&cd.sharedLockDeadlineTick()==session.readyTick()+100,"Rollback erased independent cooldown");
                h.assertTrue(SanityServiceImpl.state(rig.player()).sanExact().equals(ExactValue.of(100)),"Stale transaction was not refunded");
                h.succeed();
            }finally{registration.unregister();cleanup(rig);}
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void identical_replacement_during_windup_cannot_claim_session(GameTestHelper h){
        Rig rig=rig(h,InteractionHand.MAIN_HAND,1000); var session=start(rig,request("愈","san"));
        rig.player().setItemInHand(rig.hand(),rig.wand().copy());
        atReady(h,rig,session,()->{
            h.assertTrue(ReworkServerSessions.purchase(rig.player(),session)==null,"Identical NBT claimed original session");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"Invalid binding paid original");
            h.assertTrue(!MagicStates.state(rig.player()).reworkSessions().busy(),"Invalid binding retained foreground"); h.succeed();
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void release_discards_unspent_channel_budget_without_future_charge(GameTestHelper h){
        Rig rig=rig(h,InteractionHand.MAIN_HAND,1000); var req=request("流击线","san"); var expected=ReworkPlanCompiler.compile(req);
        var session=start(rig,req);
        atReady(h,rig,session,()->{
            var grant=ReworkServerSessions.purchase(rig.player(),session); h.assertTrue(grant!=null,"Channel first package failed");
            h.assertTrue(grant.snapshot(STRIKE).initial().equals(expected.budgetsForPackage(0).get(0).amount()),"Caller SAN fraction changed authoritative output");
            ((WandItem)rig.wand().getItem()).releaseUsing(rig.wand(),rig.player().level(),rig.player(),0);
            long deadline=MagicStates.state(rig.player()).reworkCooldowns().snapshot().entries().get(0).deadlineTick();
            ((WandItem)rig.wand().getItem()).releaseUsing(rig.wand(),rig.player().level(),rig.player(),0);
            h.assertTrue(grant.closed()&&grant.snapshot(STRIKE).discarded().equals(grant.snapshot(STRIKE).initial()),"Release left payload alive");
            h.assertTrue(ReworkServerSessions.purchase(rig.player(),session)==null,"Release purchased future package");
            h.assertTrue(MagicStates.state(rig.player()).reworkCooldowns().snapshot().entries().get(0).deadlineTick()==deadline,"Repeated release extended CD");
            var paid=ExactValue.of(expected.price().packages().get(0).priceU(),java.math.BigInteger.ONE);
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000).subtract(paid)),"Released package was refunded or paid again"); h.succeed();
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void clone_cancels_before_copy_and_does_not_copy_runtime(GameTestHelper h){
        Rig a=rig(h,InteractionHand.MAIN_HAND,1000), b=rig(h,InteractionHand.MAIN_HAND,1000);
        var sa=start(a,request("流击线","san")); var sb=start(b,request("流击线","san"));
        h.runAfterDelay(sa.readyTick()-ReworkServerSessions.clock(a.player()),()->{
            try{
                for(int i=0;i<2;i++){
                    Rig original=i==0?a:b; var session=i==0?sa:sb; Rig target=rig(h,InteractionHand.MAIN_HAND,0);
                    try{
                        h.assertTrue(ReworkServerSessions.purchase(original.player(),session)!=null,"Clone fixture failed to pay");
                        ForbiddenPlayerState.clonePlayer(new PlayerEvent.Clone(target.player(),original.player(),i==1));
                        var copied=ForbiddenPlayerState.of(target.player()).magic();
                        h.assertTrue(session.state()==ReworkCastSessions.State.ENDED&&!copied.reworkSessions().busy(),"Clone copied live session");
                        h.assertTrue(!copied.reworkCooldowns().snapshot().entries().isEmpty()
                                &&copied.reworkCooldowns().snapshot().sharedLockDeadlineTick()>=session.readyTick()+6,"Clone lost cancellation CD/recovery");
                    }finally{cleanup(target);}
                }
                h.succeed();
            }finally{cleanup(a);cleanup(b);}
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void two_players_and_offhand_keep_separate_wand_accounts(GameTestHelper h){
        Rig a=rig(h,InteractionHand.MAIN_HAND,1000),b=rig(h,InteractionHand.OFF_HAND,700);
        var req=request("愈","san");var sa=start(a,req);var sb=start(b,req);
        h.runAfterDelay(sa.readyTick()-ReworkServerSessions.clock(a.player()),()->{
            try{
                h.assertTrue(ReworkServerSessions.purchase(a.player(),sa)!=null&&ReworkServerSessions.purchase(b.player(),sb)!=null,"One hand/player was rejected");
                boolean rejected=false;try{ReworkServerSessions.purchase(a.player(),sb);}catch(IllegalArgumentException expected){rejected=true;}
                h.assertTrue(rejected,"Foreign player claimed a session");
                var delta=WandItem.extraExact(a.wand(),MagicSource.SAN).subtract(WandItem.extraExact(b.wand(),MagicSource.SAN));
                h.assertTrue(delta.equals(ExactValue.of(300)),"Player or hand accounts mixed");h.succeed();
            }finally{cleanup(a);cleanup(b);}
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void life_floor_failure_has_no_paid_budget_or_success_cd(GameTestHelper h){
        Rig rig=rig(h,InteractionHand.MAIN_HAND,0);rig.player().setHealth(1);var session=start(rig,request("愈","life"));
        atReady(h,rig,session,()->{
            h.assertTrue(ReworkServerSessions.purchase(rig.player(),session)==null,"LIFE crossed one HP");
            h.assertTrue(rig.player().getHealth()==1&&MagicStates.state(rig.player()).poolExact(0).equals(ExactValue.of(1000)),"Unpaid failure changed resources");
            h.assertTrue(MagicStates.state(rig.player()).reworkCooldowns().snapshot().entries().isEmpty(),"Unpaid failure acquired success CD");h.succeed();
        });
    }
    @GameTest(template="brewing_empty")
    public static void admission_and_unimplemented_consumers_reject_before_payment(GameTestHelper h){
        Rig rig=rig(h,InteractionHand.MAIN_HAND,1000);
        try{
            var denied=new ReworkServerSessions.Checks(){public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return false;}
                public boolean target(ServerPlayer p,String effect,UUID id){return false;}};
            h.assertTrue(ReworkServerSessions.begin(rig.player(),rig.hand(),1,request("愈","san"),denied)==null,"Missing permission admitted");
            boolean rejected=false;try{start(rig,request("击","san"));}catch(IllegalArgumentException expected){rejected=true;}
            h.assertTrue(rejected&&!MagicStates.state(rig.player()).reworkSessions().busy(),"Missing contact executor was admitted");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"Rejected admission paid");h.succeed();
        }finally{cleanup(rig);}
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void permission_callback_cannot_replace_wand_after_payment_validation(GameTestHelper h){
        Rig rig=rig(h,InteractionHand.MAIN_HAND,1000);int[] calls={0};
        var session=ReworkServerSessions.begin(rig.player(),rig.hand(),1,request("愈","san"),new ReworkServerSessions.Checks(){
            public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){
                if(++calls[0]==3)p.setItemInHand(rig.hand(),rig.wand().copy());return true;
            }
            public boolean target(ServerPlayer p,String effect,UUID target){return true;}
        });
        atReady(h,rig,session,()->{
            h.assertTrue(ReworkServerSessions.purchase(rig.player(),session)==null&&calls[0]==3,"Stale post-permission binding committed");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"Unsubmitted payment not refunded to old instance");
            h.assertTrue(MagicStates.state(rig.player()).reworkCooldowns().snapshot().entries().isEmpty(),"Stale binding wrote success CD");h.succeed();
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void clone_inside_paid_admission_hands_unsubmitted_refund_to_new_body(GameTestHelper h){
        Rig rig=rig(h,InteractionHand.MAIN_HAND,0);int[] calls={0};ServerPlayer[] target={null};
        var session=ReworkServerSessions.begin(rig.player(),rig.hand(),1,request("流击线","san"),new ReworkServerSessions.Checks(){
            public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){
                if(++calls[0]==3){
                    target[0]=cloneBody(rig);
                    ForbiddenPlayerState.clonePlayer(new PlayerEvent.Clone(target[0],p,false));
                }
                return true;
            }
            public boolean target(ServerPlayer p,String effect,UUID id){return true;}
        });
        h.runAfterDelay(session.readyTick()-ReworkServerSessions.clock(rig.player()),()->{
            try{
                h.assertTrue(ReworkServerSessions.purchase(rig.player(),session)==null&&target[0]!=null,"Clone during paid admission published grant");
                var copied=MagicStates.state(target[0]);
                h.assertTrue(SanityServiceImpl.state(target[0]).sanExact().equals(ExactValue.of(100)),"Clone lost pending SAN refund");
                h.assertTrue(!copied.reworkSessions().busy()&&session.state()==ReworkCastSessions.State.ENDED,"Clone resumed old execution or leaked refund owner");
                h.assertTrue(copied.reworkCooldowns().snapshot().sharedLockDeadlineTick()>=session.readyTick()+6,"Clone lost paid-channel cancellation recovery");h.succeed();
            }finally{cleanup(rig);if(target[0]!=null)target[0].discard();}
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void clone_transfers_pending_native_refund_while_old_payment_gate_is_busy(GameTestHelper h){
        Rig rig=rig(h,InteractionHand.MAIN_HAND,0);var engine=MagicStates.state(rig.player()).reworkSessions();
        var session=start(rig,request("流击线","san"));boolean[] called={false};
        var registration=SanityCallbacks.registerValueListener((who,stat,old,value,source)->{
            if(who!=rig.player()||stat!=SanityStat.SAN||called[0])return;
            called[0]=true;rig.player().invalidateCaps();
        });
        h.runAfterDelay(session.readyTick()-ReworkServerSessions.clock(rig.player()),()->{
            ServerPlayer[] target={null};
            try{
                h.assertTrue(engine.purchase(session,ReworkServerSessions.clock(rig.player()))==null&&called[0]
                        &&session.state()==ReworkCastSessions.State.ROLLBACK_PENDING,"Fixture failed to retain unavailable-state refund");
                com.example.akaishi.forbidden.magic.cast.MagicPayment.completeAtomically(rig.player(),()->{
                    target[0]=cloneBody(rig);
                    ForbiddenPlayerState.clonePlayer(new PlayerEvent.Clone(target[0],rig.player(),false));
                });
                h.assertTrue(target[0]!=null&&MagicStates.state(target[0]).reworkSessions().busy(),"Pending settlement disappeared at clone");
                ReworkServerSessions.advance(target[0]);
                h.assertTrue(!MagicStates.state(target[0]).reworkSessions().busy()
                        &&SanityServiceImpl.state(target[0]).sanExact().equals(ExactValue.of(100)),"New body failed to settle original pending refund");h.succeed();
            }finally{registration.unregister();cleanup(rig);if(target[0]!=null)target[0].discard();}
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void clone_refunds_proven_original_slot_copy(GameTestHelper h){
        cloneCarrierRefund(h,false);
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void clone_keeps_detached_original_receipt_off_replacement(GameTestHelper h){
        cloneCarrierRefund(h,true);
    }
    private static void cloneCarrierRefund(GameTestHelper h,boolean replaceBeforeClone){
        Rig rig=rig(h,InteractionHand.MAIN_HAND,40);int[] calls={0};ServerPlayer[] target={null};
        var session=ReworkServerSessions.begin(rig.player(),rig.hand(),1,request("愈","san"),new ReworkServerSessions.Checks(){
            public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){
                if(++calls[0]==3){
                    h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).signum()==0,"Fixture did not debit original carrier before clone");
                    if(replaceBeforeClone)p.setItemInHand(rig.hand(),rig.wand().copy());
                    target[0]=cloneBody(rig);
                    ForbiddenPlayerState.clonePlayer(new PlayerEvent.Clone(target[0],p,false));
                }
                return true;
            }
            public boolean target(ServerPlayer p,String effect,UUID id){return true;}
        });
        h.runAfterDelay(session.readyTick()-ReworkServerSessions.clock(rig.player()),()->{
            try{
                h.assertTrue(ReworkServerSessions.purchase(rig.player(),session)==null&&calls[0]==3&&target[0]!=null,"Clone refund fixture published a grant");
                ItemStack copied=target[0].getItemInHand(rig.hand());
                h.assertTrue(WandItem.extraExact(copied,MagicSource.SAN).equals(ExactValue.of(replaceBeforeClone?0:40)),"Clone refund credited an unproven replacement or missed original slot copy");
                h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(replaceBeforeClone?40:0)),"Receipt was refunded to both original and cloned carriers");
                h.assertTrue(SanityServiceImpl.state(target[0]).sanExact().equals(ExactValue.of(100))
                        &&!MagicStates.state(target[0]).reworkSessions().busy(),"Clone failed to settle SAN or release settlement ownership");h.succeed();
            }finally{cleanup(rig);if(target[0]!=null)target[0].discard();}
        });
    }
    private static ServerPlayer cloneBody(Rig original){
        var p=new ServerPlayer(original.player().getServer(),original.player().serverLevel(),
                new GameProfile(original.player().getUUID(),"session-clone"));
        p.setItemInHand(original.hand(),original.player().getItemInHand(original.hand()).copy());
        p.getInventory().selected=original.player().getInventory().selected;
        return p;
    }
    private static void atReady(GameTestHelper h,Rig rig,ReworkCastSessions.Session session,Runnable body){
        h.runAfterDelay(session.readyTick()-ReworkServerSessions.clock(rig.player()),()->{try{body.run();}finally{cleanup(rig);}});
    }
    private static ReworkCastSessions.Session start(Rig rig,ReworkPlanCompiler.Request request){
        return ReworkServerSessions.begin(rig.player(),rig.hand(),1,request,new ReworkServerSessions.Checks(){
            public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
            public boolean target(ServerPlayer p,String effect,UUID id){return id.equals(p.getUUID());}
        });
    }
    private static ReworkPlanCompiler.Request request(String text,String source){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),source,Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static Rig rig(GameTestHelper h,InteractionHand hand,int extra){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-session"));
        p.getInventory().clearContent();p.setHealth(20);MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());
        SanityServices.get().setSan(p,100);
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(hand,wand);WandItem.setExtra(wand,MagicSource.SAN,extra);
        return new Rig(p,wand,hand);
    }
    private static void cleanup(Rig rig){ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.RELEASED);rig.player().discard();}
}
