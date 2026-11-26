package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.magic.*;
import com.example.akaishi.forbidden.magic.rework.*;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.wand.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 流 channel regressions (2026-11-25, first channel batch). Fake players are not ticked by the server, so each test
 * drives the owner tick once per game tick. FakePlayer is invulnerable, so 稳 is driven through
 * {@link ReworkChannels#hurt} directly; the LivingDamageEvent hook itself is not covered here.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkChannelGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final ReworkServerSessions.Checks FIXTURE=new ReworkServerSessions.Checks(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,UUID target){return true;}
    };
    private record Rig(ServerPlayer player,ItemStack wand,Vec3 origin,BlockPos base,List<Entity> entities,List<BlockPos> blocks){}
    private ReworkChannelGameTests(){}

    @GameTest(template="brewing_empty",timeoutTicks=160)
    public static void channel_line_buys_every_package_on_time_and_splits_each_pulse(GameTestHelper h){
        Rig rig=rig(h,20);Cow a=cow(rig,0,4),b=cow(rig,0,4.3);aim(rig,center(a));
        var cast=start(h,rig,"流击线");var plan=cast.plan();
        run(h,rig,100,null,()->{
            int packages=plan.price().packages().size();
            h.assertTrue(cast.packagesBought()==packages&&cast.firedPulses()==packages*2,"Packages/pulses: "+cast.packagesBought()+"/"+cast.firedPulses());
            h.assertTrue(cast.hits()==packages*4,"Each pulse should hit both targets: "+cast.hits());
            float expected=0;java.math.BigInteger paid=java.math.BigInteger.ZERO;
            for(int j=0;j<packages;j++){expected+=ReworkWorldAmounts.hp(plan.budgetsForPackage(j).get(0).amount());paid=paid.add(plan.price().packages().get(j).priceU());}
            float lost=(100-a.getHealth())+(100-b.getHealth());
            h.assertTrue(Math.abs(lost-expected)<.01f,"Spent "+lost+" HP, paid budget "+expected);
            h.assertTrue(Math.abs(a.getHealth()-b.getHealth())<.003f,"Split was not equal: "+a.getHealth()+" vs "+b.getHealth());
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000).subtract(ExactValue.of(paid,java.math.BigInteger.ONE))),"Wrong total charge");
            h.assertTrue(cast.session().state()==ReworkCastSessions.State.ENDED&&cast.session().stopReason()==ReworkCastSessions.Stop.COMPLETE,"Channel did not complete: "+cast.session().stopReason());
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=160)
    public static void wall_truncates_the_beam_and_spends_nothing_behind_it(GameTestHelper h){
        Rig rig=rig(h,21);Cow behind=cow(rig,0,5);stone(rig,0,0,2);stone(rig,0,1,2);aim(rig,center(behind));
        var cast=start(h,rig,"流击线");
        run(h,rig,100,null,()->{
            h.assertTrue(cast.firedPulses()>0&&cast.hits()==0&&behind.getHealth()==100,"Beam crossed the wall: hits="+cast.hits()+" hp="+behind.getHealth());
            h.assertTrue(cast.session().stopReason()==ReworkCastSessions.Stop.COMPLETE,"Wall changed the session end: "+cast.session().stopReason());
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=160)
    public static void release_after_first_pulse_buys_no_future_package(GameTestHelper h){
        Rig rig=rig(h,22);Cow a=cow(rig,0,4);aim(rig,center(a));
        var cast=start(h,rig,"流击线");var plan=cast.plan();boolean[] released={false};
        run(h,rig,100,()->{
            if(!released[0]&&cast.firedPulses()>=1){released[0]=true;ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.RELEASED);}
        },()->{
            h.assertTrue(released[0]&&cast.packagesBought()==1,"Release bought future packages: "+cast.packagesBought());
            h.assertTrue(cast.session().stopReason()==ReworkCastSessions.Stop.RELEASED,"Wrong stop: "+cast.session().stopReason());
            var price=ExactValue.of(plan.price().packages().get(0).priceU(),java.math.BigInteger.ONE);
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000).subtract(price)),"Release refunded or charged again");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=160)
    public static void steady_scales_hit_deflection_of_the_next_pulse_only(GameTestHelper h){
        Rig steadyRig=rig(h,23),plainRig=rig(h,24);
        aim(steadyRig,steadyRig.origin().add(0,1,8));aim(plainRig,plainRig.origin().add(0,1,8));
        var steady=start(h,steadyRig,"流击线稳");var plain=start(h,plainRig,"流击线");
        ReworkChannels.hurt(steadyRig.player(),2f);ReworkChannels.hurt(plainRig.player(),2f);
        ReworkChannels.hurt(steadyRig.player(),1f); // Smaller later hit must not add up.
        double[] first={-1,-1},second={-1,-1};
        for(int i=1;i<=100;i++)h.runAfterDelay(i,()->{
            ReworkChannels.tick(steadyRig.player());ReworkChannels.tick(plainRig.player());
            if(first[0]<0&&steady.firedPulses()==1)first[0]=steady.lastDeflectionDegrees();
            if(second[0]<0&&steady.firedPulses()==2)second[0]=steady.lastDeflectionDegrees();
            if(first[1]<0&&plain.firedPulses()==1)first[1]=plain.lastDeflectionDegrees();
            if(second[1]<0&&plain.firedPulses()==2)second[1]=plain.lastDeflectionDegrees();
        });
        h.runAfterDelay(101,()->{try{
            double raw=Math.min(ReworkChannelsAccess.MAX,2*ReworkChannelsAccess.PER_HP);
            h.assertTrue(Math.abs(first[0]-raw*.7)<1e-3&&Math.abs(first[1]-raw)<1e-3,"Deflection steady/plain: "+first[0]+"/"+first[1]);
            h.assertTrue(second[0]==0&&second[1]==0,"Deflection lasted past the next pulse");
            h.assertTrue(steady.packagesBought()==steady.plan().price().packages().size()
                    &&steady.session().stopReason()==ReworkCastSessions.Stop.COMPLETE,"Hit interrupted the channel: "+steady.session().stopReason());
            h.succeed();
        }finally{cleanup(steadyRig);cleanup(plainRig);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void unsupported_channel_plan_is_refused_before_payment(GameTestHelper h){
        Rig rig=rig(h,25);
        var cast=ReworkChannels.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("流愈线"),FIXTURE);
        run(h,rig,30,null,()->{
            h.assertTrue(cast==null,"Unsupported channel plan was admitted");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"Refused plan charged the wand");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=240)
    public static void sustain_extends_the_channel_to_six_packages_and_twelve_pulses(GameTestHelper h){
        Rig rig=rig(h,26);Cow a=cow(rig,0,4);aim(rig,center(a));
        // Six packages (1198) exceed this wand's extra-pool cap (1150); the remainder is paid from SAN at price/100.
        ExactValue before=funds(rig);ExactValue[] last={before};List<String> mismatches=new ArrayList<>();int[] seen={0};
        var cast=start(h,rig,"流击线续");var plan=cast.plan();
        run(h,rig,170,()->{
            if(cast.packagesBought()!=seen[0]){seen[0]=cast.packagesBought();ExactValue now=funds(rig);
                var price=ExactValue.of(plan.price().packages().get(seen[0]-1).priceU(),java.math.BigInteger.ONE);
                if(!last[0].subtract(now).equals(price))mismatches.add(seen[0]+":"+last[0].subtract(now)+"!="+price);
                last[0]=now;}
        },()->{
            int packages=plan.price().packages().size();
            h.assertTrue(packages==6,"Sustain did not freeze six packages: "+packages);
            h.assertTrue(cast.packagesBought()==6&&cast.firedPulses()==12&&cast.hits()==12,"Bought/pulses/hits: "+cast.packagesBought()+"/"+cast.firedPulses()+"/"+cast.hits());
            float expected=0;java.math.BigInteger paid=java.math.BigInteger.ZERO;
            for(int j=0;j<packages;j++){expected+=ReworkWorldAmounts.hp(plan.budgetsForPackage(j).get(0).amount());paid=paid.add(plan.price().packages().get(j).priceU());}
            h.assertTrue(Math.abs((100-a.getHealth())-expected)<.01f,"Spent "+(100-a.getHealth())+" HP, paid budget "+expected);
            h.assertTrue(mismatches.isEmpty(),"Per-package charge mismatch: "+mismatches);
            h.assertTrue(before.subtract(funds(rig)).equals(ExactValue.of(paid,java.math.BigInteger.ONE)),
                    "Wrong total charge across pools: spent="+before.subtract(funds(rig))+" paid="+paid);
            h.assertTrue(cast.session().stopReason()==ReworkCastSessions.Stop.COMPLETE,"Sustained channel did not complete: "+cast.session().stopReason());
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=160)
    public static void ramp_buys_rising_packages_and_spends_exactly_their_sum(GameTestHelper h){
        Rig rig=rig(h,27);Cow a=cow(rig,0,4);aim(rig,center(a));
        var cast=start(h,rig,"流击线渐");var plan=cast.plan();
        List<Float> perPackage0=new ArrayList<>(List.of(0f,0f,0f,0f,0f,0f));float[] lastHp={100};int[] lastPulses={0};
        run(h,rig,100,()->{
            // At most one pulse fires per tick (offsets 0/10 of each 20-tick package): charge its HP loss to its package.
            if(cast.firedPulses()!=lastPulses[0]){
                h.assertTrue(cast.firedPulses()==lastPulses[0]+1,"More than one pulse in a tick");
                int pkg=(cast.firedPulses()-1)/2;perPackage0.set(pkg,perPackage0.get(pkg)+(lastHp[0]-a.getHealth()));
                lastHp[0]=a.getHealth();lastPulses[0]=cast.firedPulses();
            }
        },()->{
            var perPackage=perPackage0.subList(0,Math.min(perPackage0.size(),cast.packagesBought()));
            int packages=plan.price().packages().size();
            h.assertTrue(packages==3&&cast.packagesBought()==3&&perPackage.size()==3&&cast.firedPulses()==6,"Packages "+packages+" bought "+cast.packagesBought()+" observed "+perPackage);
            float total=0;
            for(int j=0;j<packages;j++){
                float budget=ReworkWorldAmounts.hp(plan.budgetsForPackage(j).get(0).amount());total+=budget;
                if(j>0)h.assertTrue(plan.budgetsForPackage(j).get(0).amount().compareTo(plan.budgetsForPackage(j-1).get(0).amount())>0,"Ramp package "+j+" did not rise");
                h.assertTrue(Math.abs(perPackage.get(j)-budget)<.01f,"Package "+j+" spent "+perPackage.get(j)+" of "+budget);
            }
            h.assertTrue(Math.abs((100-a.getHealth())-total)<.01f,"Ramp total "+(100-a.getHealth())+" != "+total);
            h.assertTrue(cast.session().stopReason()==ReworkCastSessions.Stop.COMPLETE,"Ramped channel did not complete");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=160)
    public static void posted_damage_event_reaches_steady_through_the_lifecycle_hook(GameTestHelper h){
        Rig rig=rig(h,28);aim(rig,rig.origin().add(0,1,8));
        var cast=start(h,rig,"流击线稳");var p=rig.player();
        // FakePlayer never takes real damage, so post the same Forge event the server fires after armor/absorption.
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.entity.living.LivingDamageEvent(p,p.damageSources().generic(),0f));
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.entity.living.LivingDamageEvent(p,p.damageSources().generic(),2f));
        double[] first={-1};
        run(h,rig,100,()->{if(first[0]<0&&cast.firedPulses()==1)first[0]=cast.lastDeflectionDegrees();},()->{
            double expected=Math.min(ReworkChannelsAccess.MAX,2*ReworkChannelsAccess.PER_HP)*.7;
            h.assertTrue(Math.abs(first[0]-expected)<1e-3,"Event-driven deflection "+first[0]+" != "+expected);
            h.assertTrue(cast.packagesBought()==cast.plan().price().packages().size()&&cast.session().stopReason()==ReworkCastSessions.Stop.COMPLETE,
                    "Damage event interrupted the channel: "+cast.session().stopReason());
            h.succeed();
        });
    }

    /** Package-visible constants mirrored for assertions. */
    private static final class ReworkChannelsAccess { static final double MAX=6,PER_HP=1.5; }

    /** SAN has no main pool: after the wand extra pool, the remainder is paid as SAN at price/100 (MagicPayment.payExact). */
    private static ExactValue funds(Rig rig){
        ExactValue extra=WandItem.extraExact(rig.wand(),MagicSource.SAN);
        var sanity=SanityServiceImpl.state(rig.player());
        return sanity==null?extra:extra.add(sanity.sanExact().multiply(100));
    }
    private static Rig rig(GameTestHelper h,int lane){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-chan"));
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-3;x<=3;x++)for(int z=-4;z<=20;z++)surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        int safeY=Math.max(anchor.getY()+40,surface+6)+lane*8; // Clamp first, then offset: lanes never merge on high terrain.
        BlockPos base=new BlockPos(anchor.getX(),safeY,anchor.getZ());
        Vec3 origin=Vec3.atBottomCenterOf(base);p.moveTo(origin.x,origin.y,origin.z,0,0);
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        return new Rig(p,wand,origin,base,new ArrayList<>(),new ArrayList<>());
    }
    private static ReworkChannels.Cast start(GameTestHelper h,Rig rig,String text){
        var cast=ReworkChannels.begin(rig.player(),InteractionHand.MAIN_HAND,1,request(text),FIXTURE);
        if(cast==null){cleanup(rig);h.fail("Channel fixture failed admission: "+text);}
        return cast;
    }
    private static ReworkPlanCompiler.Request request(String text){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static void run(GameTestHelper h,Rig rig,int ticks,Runnable perTick,Runnable check){
        for(int i=1;i<=ticks;i++)h.runAfterDelay(i,()->{
            if(rig.player().isRemoved())return;
            ReworkChannels.tick(rig.player());
            if(perTick!=null)perTick.run();
        });
        h.runAfterDelay(ticks+1,()->{try{check.run();}finally{cleanup(rig);}});
    }
    private static Vec3 center(Entity e){return e.getBoundingBox().getCenter();}
    private static void aim(Rig rig,Vec3 point){
        var p=rig.player();Vec3 d=point.subtract(p.getEyePosition());double flat=Math.sqrt(d.x*d.x+d.z*d.z);
        float yaw=(float)(Mth.atan2(d.z,d.x)*(180/Math.PI))-90f,pitch=(float)-(Mth.atan2(d.y,flat)*(180/Math.PI));
        p.setYRot(yaw);p.setXRot(pitch);p.yRotO=yaw;p.xRotO=pitch;
        p.setYHeadRot(yaw);p.yHeadRotO=yaw;p.yBodyRot=yaw;p.yBodyRotO=yaw;
    }
    private static Cow cow(Rig rig,double dx,double dz){
        var level=rig.player().serverLevel();Cow cow=EntityType.COW.create(level);Vec3 at=rig.origin().add(dx,0,dz);
        cow.moveTo(at.x,at.y,at.z,0,0);cow.setNoAi(true);cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);cow.setHealth(100);
        level.addFreshEntity(cow);rig.entities().add(cow);return cow;
    }
    private static void stone(Rig rig,int dx,int dy,int dz){
        BlockPos pos=rig.base().offset(dx,dy,dz);rig.player().serverLevel().setBlock(pos,Blocks.STONE.defaultBlockState(),3);rig.blocks().add(pos);
    }
    private static void cleanup(Rig rig){
        ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.BINDING_INVALID);
        rig.player().removeAllEffects();rig.player().discard();rig.entities().forEach(Entity::discard);
        for(BlockPos pos:rig.blocks())rig.player().serverLevel().setBlock(pos,Blocks.AIR.defaultBlockState(),3);
    }
}
