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

/** 旧循环握柄已随 WP4 退役；现行木握柄自然完成时不返还已付池点，也不折算 HP/SAN。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkCycleReturnGameTests {
    private ReworkCycleReturnGameTests() {}
    private record Rig(ServerPlayer player,ItemStack wand,InteractionHand hand,String handle) {}
    private static final String TIP="forbidden_hex_wand_tip_copper", CORE="forbidden_hex_wand_core_string";
    private static final String WOOD="forbidden_hex_wand_handle_wood";
    // Must exceed the full 愈 price (~106U): SAN has no main pool, so any shortfall is paid as SAN at price/100.
    private static final int EXTRA=1000;

    @GameTest(template="brewing_empty",timeoutTicks=200)
    public static void plain_handle_natural_completion_returns_nothing(GameTestHelper h){
        completion(h,WOOD);
    }

    private static void completion(GameTestHelper h,String handle){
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
                try { verdict[0]=judge(rig,session,packages,spent[0],settled[0]); }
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
    private static String judge(Rig rig,ReworkCastSessions.Session session,int packages,ExactValue spent,ExactValue settled){
        String facts=" [bought "+session.purchasedPackages()+"/"+packages+", spent "+spent+", settled "+settled
                +", now "+WandItem.extraExact(rig.wand(),MagicSource.SAN)+", stop "+session.stopReason()+"]";
        if (session.purchasedPackages()!=packages || spent.signum()<=0) return "Fixture did not buy every package from the wand pool"+facts;
        var paidBalance=ExactValue.of(EXTRA).subtract(spent);
        var expected=paidBalance;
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
