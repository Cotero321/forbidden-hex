package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.*;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.wand.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.*;

/** 循环握柄完成返还（2026-11-27）：只在自然完成时、只回原杖、只按实际提交池点、至多一次；HP/SAN 不折算。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkCycleReturnGameTests {
    private ReworkCycleReturnGameTests() {}
    private record Rig(ServerPlayer player,ItemStack wand,InteractionHand hand,String handle) {}
    private static final String TIP="forbidden_hex_wand_tip_copper", CORE="forbidden_hex_wand_core_rate_rough";
    private static final String CYCLE="forbidden_hex_wand_handle_cycle", WOOD="forbidden_hex_wand_handle_wood";
    // Must exceed the full 愈 price (~106U): SAN has no main pool, so any shortfall is paid as SAN at price/100.
    private static final int EXTRA=1000;

    @GameTest(template="brewing_empty",timeoutTicks=200)
    public static void cycle_handle_returns_a_quarter_of_paid_pool_once_at_natural_completion(GameTestHelper h){
        completion(h,CYCLE,true);
    }
    @GameTest(template="brewing_empty",timeoutTicks=200)
    public static void plain_handle_natural_completion_returns_nothing(GameTestHelper h){
        completion(h,WOOD,false);
    }
    @GameTest(template="brewing_empty",timeoutTicks=200)
    public static void cycle_handle_cancel_after_payment_gets_no_completion_return(GameTestHelper h){
        Rig rig=rig(h,CYCLE); var session=start(rig,request(rig,"愈","san"));
        h.assertTrue(session!=null,"Cycle-handle attached session was rejected");
        h.runAfterDelay(session.readyTick()-ReworkServerSessions.clock(rig.player()),()->{
            try{
                h.assertTrue(ReworkServerSessions.purchase(rig.player(),session)!=null,"Package 0 was not bought");
                var afterPay=WandItem.extraExact(rig.wand(),MagicSource.SAN);
                h.assertTrue(afterPay.compareTo(ExactValue.of(EXTRA))<0,"Fixture paid nothing from the wand pool");
                ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.RELEASED);
                ReworkServerSessions.advance(rig.player());
                h.assertTrue(session.state()==ReworkCastSessions.State.ENDED,"Cancelled session still live");
                h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(afterPay),"Cancel credited a completion return");
                h.succeed();
            }finally{cleanup(rig);}
        });
    }
    @GameTest(template="brewing_empty")
    public static void cycle_handle_released_carrier_is_refused_before_payment(GameTestHelper h){
        Rig rig=rig(h,CYCLE);
        try{
            boolean rejected=false;
            try{ReworkServerSessions.beginDetached(rig.player(),rig.hand(),1,request(rig,"投击","san"),allow());}
            catch(IllegalArgumentException expected){rejected=true;}
            h.assertTrue(rejected&&!MagicStates.state(rig.player()).reworkSessions().busy(),"Released carrier on cycle handle was admitted");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(EXTRA)),"Refused plan charged the wand");
            h.assertTrue(SanityServiceImpl.state(rig.player()).sanExact().equals(ExactValue.of(100)),"Refused plan charged SAN");
            h.succeed();
        }finally{cleanup(rig);}
    }
    @GameTest(template="brewing_empty")
    public static void cycle_ratio_takes_the_strongest_part_capped_at_a_quarter(GameTestHelper h){
        var cycle=ReworkPlanCompiler.compile(ReworkPlanCompilerSelfCheck.request("愈",ReworkWandProfile.of(TIP,CYCLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of()));
        var wood=ReworkPlanCompiler.compile(ReworkPlanCompilerSelfCheck.request("愈",ReworkWandProfile.of(TIP,WOOD,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of()));
        h.assertTrue(ReworkServerSessions.cycleRefundRatio(cycle).equals(ExactValue.of(1,4)),"Cycle handle ratio is not 1/4");
        h.assertTrue(ReworkServerSessions.cycleRefundRatio(wood).signum()==0,"Plain handle gained a cycle ratio");
        h.succeed();
    }

    private static void completion(GameTestHelper h,String handle,boolean expectReturn){
        Rig rig=rig(h,handle); var request=request(rig,"愈","san");
        int packages=ReworkPlanCompiler.compile(request).price().packages().size();
        var session=start(rig,request); h.assertTrue(session!=null,"Attached session was rejected");
        ExactValue[] spent={ExactValue.ZERO}; ExactValue[] settled={null}; int[] stableTicks={0}; String[] verdict={null};
        h.onEachTick(()->{
            if (verdict[0]!=null) return;
            if (settled[0]!=null) {
                ReworkServerSessions.advance(rig.player());
                if (++stableTicks[0]<5) return;
                // Judge once and clean up once: succeedWhen retries its predicate every tick, so it must not discard the player.
                try { verdict[0]=judge(rig,session,packages,spent[0],settled[0],expectReturn); }
                catch (RuntimeException error) { verdict[0]="Judge threw "+error; }
                finally { cleanup(rig); }
                return;
            }
            // Each package is bought exactly on readyTick+index*20; a later tick cancels with MISSED_TICK.
            long now=ReworkServerSessions.clock(rig.player());
            if (session.state()!=ReworkCastSessions.State.ENDED && session.purchasedPackages()<packages
                    && now==session.readyTick()+session.purchasedPackages()*20L) {
                var before=WandItem.extraExact(rig.wand(),MagicSource.SAN);
                if (ReworkServerSessions.purchase(rig.player(),session)!=null)
                    spent[0]=spent[0].add(before.subtract(WandItem.extraExact(rig.wand(),MagicSource.SAN)));
            }
            ReworkServerSessions.advance(rig.player());
            if (session.state()==ReworkCastSessions.State.ENDED) settled[0]=WandItem.extraExact(rig.wand(),MagicSource.SAN);
        });
        // Only reads the verdict string; never touches the player, so retrying it every tick is safe.
        h.succeedWhen(()->{
            h.assertTrue(verdict[0]!=null,"Session has not settled yet");
            h.assertTrue(verdict[0].isEmpty(),verdict[0]);
        });
    }
    /** Returns "" on pass, otherwise the first failed check with the numbers needed to diagnose it. */
    private static String judge(Rig rig,ReworkCastSessions.Session session,int packages,ExactValue spent,ExactValue settled,boolean expectReturn){
        String facts=" [bought "+session.purchasedPackages()+"/"+packages+", spent "+spent+", settled "+settled
                +", now "+WandItem.extraExact(rig.wand(),MagicSource.SAN)+", stop "+session.stopReason()+"]";
        if (session.purchasedPackages()!=packages || spent.signum()<=0) return "Fixture did not buy every package from the wand pool"+facts;
        var paidBalance=ExactValue.of(EXTRA).subtract(spent);
        var expected=expectReturn?paidBalance.add(spent.multiply(ExactValue.of(1,4))):paidBalance;
        if (!settled.equals(expected)) return "Completion return gave "+settled+", expected "+expected+facts;
        if (!WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(settled)) return "Return was credited again after completion"+facts;
        var san=SanityServiceImpl.state(rig.player());
        if (san==null || !san.sanExact().equals(ExactValue.of(100))) return "SAN was spent or converted: "+(san==null?"no state":san.sanExact())+facts;
        return "";
    }
    private static ReworkCastSessions.Session start(Rig rig,ReworkPlanCompiler.Request request){
        return ReworkServerSessions.begin(rig.player(),rig.hand(),1,request,allow());
    }
    private static ReworkServerSessions.Checks allow(){
        return new ReworkServerSessions.Checks(){
            public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
            public boolean target(ServerPlayer p,String effect,UUID id){return id.equals(p.getUUID());}
        };
    }
    private static ReworkPlanCompiler.Request request(Rig rig,String text,String source){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,rig.handle(),CORE),source,Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static Rig rig(GameTestHelper h,String handle){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-cycle"));
        p.getInventory().clearContent();p.setHealth(20);MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());
        SanityServices.get().setSan(p,100);
        ItemStack wand=AkaishiWandItems.createWand(TIP,handle,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,EXTRA);
        return new Rig(p,wand,InteractionHand.MAIN_HAND,handle);
    }
    private static void cleanup(Rig rig){ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.RELEASED);rig.player().discard();}
}