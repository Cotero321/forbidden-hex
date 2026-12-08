package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.magic.*;
import com.example.akaishi.forbidden.magic.rework.*;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.wand.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import java.util.function.IntConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 置扩词 batch 2 (2026-11-27, Q1..Q4 = A): 蚀/缚/净 snapshots, 幕/线, 延/坠/升, 护 area pool, 置屏, 屏笼, 缚笼. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkPlacementWordsGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final int ANCHOR_DZ=6;
    private static final ReworkPlacements.Authority FIXTURE=new ReworkPlacements.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private record Rig(ServerPlayer player,ItemStack wand,Vec3 origin,BlockPos base,List<Entity> entities,List<BlockPos> blocks){}
    private ReworkPlacementWordsGameTests(){}

    // ---------------- Q1=A snapshots ----------------

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_erode_volume_attaches_one_state_per_target(GameTestHelper h){
        Rig rig=rig(h,0);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow a=cow(rig,at.add(1,0,0)),b=cow(rig,at.add(-1,0,0));
        var cast=start(h,rig,"置蚀域");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);long now=ReworkServerSessions.clock(rig.player());
            h.assertTrue(r.status()==ReworkPlacements.Status.APPLIED&&r.targets()==2,"Erode snapshot did not land on both: "+r);
            h.assertTrue(ReworkErode.instanceCount(a,now)==1&&ReworkErode.instanceCount(b,now)==1,"Each target must carry one erode state");
            h.assertTrue(a.getHealth()<100&&b.getHealth()<100,"Pulse 0 did not run on the ready tick");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_bind_volume_slows_every_selected_target(GameTestHelper h){
        Rig rig=rig(h,1);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow a=cow(rig,at.add(1,0,0)),b=cow(rig,at.add(-1,0,0));
        var cast=start(h,rig,"置缚域");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(r.status()==ReworkPlacements.Status.APPLIED&&r.targets()==2,"Bind snapshot did not land on both: "+r);
            h.assertTrue(slowed(a)&&slowed(b),"A selected target was not slowed");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_cleanse_volume_cleans_allies_only(GameTestHelper h){
        Rig rig=rig(h,2);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Wolf ally=wolf(rig,at.add(1,0,0));Cow enemy=cow(rig,at.add(-1,0,0));
        ally.addEffect(new MobEffectInstance(MobEffects.POISON,400,0));enemy.addEffect(new MobEffectInstance(MobEffects.POISON,400,0));
        var cast=start(h,rig,"置净域");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(r.status()==ReworkPlacements.Status.APPLIED&&r.targets()==1,"Cleanse did not land on the ally: "+r);
            h.assertTrue(!ally.hasEffect(MobEffects.POISON),"Ally poison not removed");
            h.assertTrue(enemy.hasEffect(MobEffects.POISON),"Cleanse reached a non-ally");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void place_snapshots_refuse_an_empty_selection_before_payment(GameTestHelper h){
        Rig rig=rig(h,3);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        try{
            refused(h,rig,"置蚀域","Empty erode field");
            refused(h,rig,"置缚域","Empty bind field");
            wolf(rig,at.add(1,0,0));refused(h,rig,"置净域","Ally with nothing removable");
            h.succeed();
        }finally{cleanup(rig);}
    }

    // ---------------- Q4=A geometry ----------------

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_curtain_is_a_thin_band_across_the_casters_facing(GameTestHelper h){
        Rig rig=rig(h,4);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow across=cow(rig,at.add(1.5,0,0)),behind=cow(rig,at.add(0,0,1.2));
        var cast=start(h,rig,"置击幕");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(across.getHealth()<100,"Curtain missed a body along its width: "+r+" facing="+cast.facing());
            h.assertTrue(behind.getHealth()==100,"Curtain hit a body beyond its thickness");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_line_runs_along_the_casters_facing(GameTestHelper h){
        Rig rig=rig(h,5);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow along=cow(rig,at.add(0,0,-3)),aside=cow(rig,at.add(1.0,0,0));
        var cast=start(h,rig,"置击线");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(along.getHealth()<100,"Line missed a body on its axis: "+r+" facing="+cast.facing());
            h.assertTrue(aside.getHealth()==100,"Line hit a body off its axis");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_rise_reaches_three_blocks_above_the_support(GameTestHelper h){
        Rig rig=rig(h,6);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow high=cow(rig,at.add(0,2.2,0)); // Above the 2-block point column, inside the 3-block rise column.
        var cast=start(h,rig,"置击升");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(r.targets()==1&&high.getHealth()<100,"Rise missed the high target: "+r);
            h.succeed();
        });
    }

    // ---------------- Q4=A 延/坠 ----------------

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void place_delay_settles_twenty_ticks_after_payment(GameTestHelper h){
        Rig rig=rig(h,7);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow c=cow(rig,at.add(1,0,0));double before=balance(rig);
        var cast=start(h,rig,"置击域延");
        drive(h,rig,cast,24,k->{
            if(k==10)h.assertTrue(c.getHealth()==100,"Delay fired early");
            if(k==10)h.assertTrue(balance(rig)<before,"Delay was not prepaid");
        },()->{
            var r=cast.outcome();
            h.assertTrue(cast.done()&&r!=null&&r.status()==ReworkPlacements.Status.APPLIED,"Delay did not settle: "+r);
            h.assertTrue(c.getHealth()<100,"Delayed strike missed");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void place_delay_empty_field_at_fire_is_not_refunded(GameTestHelper h){
        Rig rig=rig(h,8);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow c=cow(rig,at.add(1,0,0));double[] paid={0};
        var cast=start(h,rig,"置击域延");
        drive(h,rig,cast,24,k->{
            if(k==2){paid[0]=balance(rig);Vec3 away=at.add(4,0,0);c.moveTo(away.x,away.y,away.z,0,0);}
        },()->{
            var r=cast.outcome();
            h.assertTrue(r!=null&&r.status()==ReworkPlacements.Status.EMPTY,"Empty field was not an empty settlement: "+r);
            h.assertTrue(balance(rig)==paid[0],"Prepaid delay was refunded");
            h.assertTrue(c.getHealth()==100,"A body outside the field was hit");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void place_blast_fall_detonates_where_the_carrier_lands(GameTestHelper h){
        Rig rig=rig(h,9);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow c=cow(rig,at);
        var cast=start(h,rig,"置爆坠");
        drive(h,rig,cast,14,k->{},()->{
            var r=cast.outcome();
            h.assertTrue(cast.done()&&r!=null&&r.status()==ReworkPlacements.Status.APPLIED,"Fall blast did not settle: "+r);
            h.assertTrue(c.getHealth()<100,"Fall blast missed the target under the anchor");
            h.succeed();
        });
    }

    // ---------------- Q2=A 护, Q3=A 屏/笼 ----------------

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_ward_pool_protects_allies_only_while_inside(GameTestHelper h){
        Rig rig=rig(h,10);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Wolf ally=wolf(rig,at.add(.5,0,0));
        var cast=start(h,rig,"置护域");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);long now=ReworkServerSessions.clock(rig.player());
            var zone=ReworkWardZones.zone(rig.player().getUUID());
            h.assertTrue(r.status()==ReworkPlacements.Status.APPLIED&&zone!=null&&zone.live(now),"Ward pool not installed: "+r);
            ExactValue full=zone.remaining(now);
            ally.hurt(rig.player().serverLevel().damageSources().generic(),2);
            h.assertTrue(ally.getHealth()==10,"Pool did not absorb inside: "+ally.getHealth());
            h.assertTrue(zone.remaining(now).compareTo(full)<0,"Pool was not debited");
            Vec3 out=at.add(3,0,0);ally.moveTo(out.x,out.y,out.z,0,0);ally.invulnerableTime=0;
            ally.hurt(rig.player().serverLevel().damageSources().generic(),2);
            h.assertTrue(ally.getHealth()<10,"Pool still protected a body outside the area");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_screen_stops_inbound_hostile_arrows_with_its_own_pool(GameTestHelper h){
        Rig rig=rig(h,11);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow shooter=cow(rig,at.add(0,0,4));
        var cast=start(h,rig,"置屏");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);long now=ReworkServerSessions.clock(rig.player());
            var screen=ReworkPlacedScreens.plane(rig.player().getUUID());
            h.assertTrue(r.status()==ReworkPlacements.Status.APPLIED&&screen!=null&&screen.live(now),"Placed screen not installed: "+r);
            h.assertTrue(!MagicStates.state(rig.player()).reworkScreen().live(now),"Placed screen took the caster's own screen slot");
            Vec3 n=cast.facing(),up=new Vec3(0,1,0);ExactValue full=screen.remaining();
            var arrow=arrow(rig,shooter,at.add(n.scale(3)).add(up));
            h.assertTrue(ReworkScreen.interceptImpact(arrow,at.subtract(n).add(up))&&arrow.isRemoved(),"Inbound arrow not stopped");
            h.assertTrue(screen.remaining().equals(full.subtract(ExactValue.of(2))),"Arrow price not debited");
            var back=arrow(rig,shooter,at.subtract(n.scale(2)).add(up));
            h.assertTrue(!ReworkScreen.interceptImpact(back,at.add(n.scale(2)).add(up))&&!back.isRemoved(),"Back-side arrow stopped");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_screen_cage_stops_only_arrows_entering_from_outside(GameTestHelper h){
        Rig rig=rig(h,12);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow shooter=cow(rig,at.add(0,0,4));
        var cast=start(h,rig,"置屏笼");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);long now=ReworkServerSessions.clock(rig.player());
            var cage=ReworkPlacedScreens.cage(rig.player().getUUID());
            h.assertTrue(r.status()==ReworkPlacements.Status.APPLIED&&cage!=null&&cage.live(now),"Screen cage not installed: "+r);
            Vec3 up=new Vec3(0,1,0);
            var in=arrow(rig,shooter,at.add(0,1,3.5));
            h.assertTrue(ReworkScreen.interceptImpact(in,at.add(up))&&in.isRemoved(),"Arrow entering the cage not stopped");
            var outward=arrow(rig,shooter,at.add(0,1,.5));
            h.assertTrue(!ReworkScreen.interceptImpact(outward,at.add(0,1,4))&&!outward.isRemoved(),"Outbound arrow stopped");
            h.assertTrue(cage.intercepted()==1,"Cage interception count wrong");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_bind_cage_slows_only_bodies_touching_the_shell(GameTestHelper h){
        Rig rig=rig(h,13);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow edge=cow(rig,at.add(2,0,0)),inside=cow(rig,at);
        var cast=start(h,rig,"置缚笼");
        drive(h,rig,cast,4,k->{},()->{
            h.assertTrue(slowed(edge),"Body on the shell was not slowed");
            h.assertTrue(!slowed(inside),"Body fully inside the cage was slowed");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void place_refuses_batch_two_shapes_outside_the_decisions(GameTestHelper h){
        Rig rig=rig(h,14);Vec3 at=aimAnchor(rig,ANCHOR_DZ);cow(rig,at);
        try{
            for(String text:List.of("置击笼","置护","置护域延","置屏延","置蚀坠","置蚀升"))refused(h,rig,text,"Outside batch 2");
            h.succeed();
        }finally{cleanup(rig);}
    }

    // ---------------- fixtures ----------------

    @GameTest(template="brewing_empty",timeoutTicks=90)
    public static void placed_blast_echoes_on_the_same_anchor_after_twenty_ticks(GameTestHelper h){
        Rig rig=rig(h,17);
        Vec3 anchor=aimAnchor(rig,ANCHOR_DZ);
        Cow first=cow(rig,anchor.add(.5,0,0)), later=cow(rig,anchor.add(4,0,0));
        var cast=start(h,rig,"置爆回");
        Vec3 firstPos=first.position(), laterPos=later.position();
        long[] secondHit={-1};
        drive(h,rig,cast,35,k->{
            if(k==1){
                h.assertTrue(first.getHealth()<100&&later.getHealth()==100,"Initial placed blast missed its anchor");
                first.setPos(laterPos);
                later.setPos(firstPos);
            }
            if(secondHit[0]<0&&later.getHealth()<100)secondHit[0]=ReworkServerSessions.clock(rig.player());
        },()->{
            h.assertTrue(cast.done()&&cast.outcome().targets()==2,"Both echo pulses did not settle");
            h.assertTrue(secondHit[0]-cast.carrier().start()==20,"Placed echo did not fire twenty ticks later");
            h.assertTrue(Math.abs(first.getHealth()-later.getHealth())<.003,"Placed echo changed damage or location");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=90)
    public static void single_placed_echo_never_selects_a_replacement(GameTestHelper h){
        Rig rig=rig(h,18);
        Vec3 anchor=aimAnchor(rig,ANCHOR_DZ);
        Cow first=cow(rig,anchor.add(.5,0,0)), later=cow(rig,anchor.add(4,0,0));
        var cast=start(h,rig,"你置爆回");
        Vec3 firstPos=first.position(), laterPos=later.position();
        drive(h,rig,cast,35,k->{
            if(k==1){
                h.assertTrue(first.getHealth()<100 && later.getHealth()==100,"Initial single blast missed");
                first.setPos(laterPos);
                later.setPos(firstPos);
            }
        },()->{
            h.assertTrue(cast.done() && cast.outcome().targets()==1 && later.getHealth()==100,
                    "Placed single-target echo changed recipient");
            h.succeed();
        });
    }

    private static boolean slowed(LivingEntity e){
        var speed=e.getAttribute(Attributes.MOVEMENT_SPEED);return speed!=null&&speed.getValue()<speed.getBaseValue()-1e-9;
    }
    private static Rig rig(GameTestHelper h,int lane){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-place2"));
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-7;x<=7;x++)for(int z=-2;z<=18;z++)surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        int safeY=Math.max(anchor.getY()+200,surface+6)+lane*6;
        BlockPos base=new BlockPos(anchor.getX(),safeY,anchor.getZ());
        Vec3 origin=Vec3.atBottomCenterOf(base);p.moveTo(origin.x,origin.y,origin.z,0,0);
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        var rig=new Rig(p,wand,origin,base,new ArrayList<>(),new ArrayList<>());
        for(int x=-6;x<=6;x++)for(int z=-1;z<=17;z++)stone(rig,x,-1,z);
        return rig;
    }
    private static Vec3 aimAnchor(Rig rig,int dz){
        Vec3 top=Vec3.atBottomCenterOf(rig.base().offset(0,0,dz));
        aim(rig,top.add(0,-.01,0));return top;
    }
    private static ReworkPlacements.Cast start(GameTestHelper h,Rig rig,String text){
        ReworkPlacements.Cast cast;
        try{cast=ReworkPlacements.begin(rig.player(),InteractionHand.MAIN_HAND,1,request(text),FIXTURE);}
        catch(RuntimeException e){cleanup(rig);throw e;}
        if(cast==null){cleanup(rig);h.fail("Place fixture failed admission: "+text);}
        return cast;
    }
    private static void refused(GameTestHelper h,Rig rig,String text,String why){
        double before=balance(rig);ReworkPlacements.Cast cast=null;
        try{cast=ReworkPlacements.begin(rig.player(),InteractionHand.MAIN_HAND,1,request(text),FIXTURE);}
        catch(IllegalArgumentException compileRefusal){/* Refused by the compiler: also nothing paid. */}
        h.assertTrue(cast==null,why+": admitted "+text);
        h.assertTrue(balance(rig)==before,why+": charged "+text);
    }
    private static void atReady(GameTestHelper h,Rig rig,ReworkPlacements.Cast cast,Runnable check){
        long delay=Math.max(0,cast.session().readyTick()-ReworkServerSessions.clock(rig.player()));
        h.runAfterDelay(delay,()->{try{check.run();}finally{cleanup(rig);}});
    }
    /** Ready tick: execute (must launch the anchor carrier); then {@code ticks} owner ticks, then the check. */
    private static void drive(GameTestHelper h,Rig rig,ReworkPlacements.Cast cast,int ticks,IntConsumer mid,Runnable check){
        long delay=Math.max(0,cast.session().readyTick()-ReworkServerSessions.clock(rig.player()));
        h.runAfterDelay(delay,()->{
            var r=ReworkPlacements.execute(cast);
            if(r.status()!=ReworkPlacements.Status.LAUNCHED){cleanup(rig);h.fail("Carrier did not launch: "+r);}
        });
        for(int i=1;i<=ticks;i++){int k=i;h.runAfterDelay(delay+i,()->{
            if(rig.player().isRemoved())return;
            try{ReworkServerSessions.advance(rig.player());mid.accept(k);}catch(RuntimeException e){cleanup(rig);throw e;}
        });}
        h.runAfterDelay(delay+ticks+1,()->{try{check.run();}finally{cleanup(rig);}});
    }
    private static ReworkPlanCompiler.Request request(String text){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static double balance(Rig rig){return WandItem.extra(rig.wand(),MagicSource.SAN);}
    private static void aim(Rig rig,Vec3 point){
        var p=rig.player();Vec3 d=point.subtract(p.getEyePosition());double flat=Math.sqrt(d.x*d.x+d.z*d.z);
        float yaw=(float)(Mth.atan2(d.z,d.x)*(180/Math.PI))-90f,pitch=(float)-(Mth.atan2(d.y,flat)*(180/Math.PI));
        p.setYRot(yaw);p.setXRot(pitch);p.yRotO=yaw;p.xRotO=pitch;
        p.setYHeadRot(yaw);p.yHeadRotO=yaw;p.yBodyRot=yaw;p.yBodyRotO=yaw;
    }
    private static Cow cow(Rig rig,Vec3 at){
        var level=rig.player().serverLevel();Cow cow=EntityType.COW.create(level);
        cow.moveTo(at.x,at.y,at.z,0,0);cow.setNoAi(true);cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);cow.setHealth(100);
        level.addFreshEntity(cow);rig.entities().add(cow);return cow;
    }
    private static Wolf wolf(Rig rig,Vec3 at){
        var level=rig.player().serverLevel();Wolf wolf=EntityType.WOLF.create(level);
        wolf.moveTo(at.x,at.y,at.z,0,0);wolf.setNoAi(true);wolf.setNoGravity(true);
        wolf.setTame(true);wolf.setOwnerUUID(rig.player().getUUID());
        wolf.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);wolf.setHealth(10);
        level.addFreshEntity(wolf);rig.entities().add(wolf);return wolf;
    }
    private static Projectile arrow(Rig rig,LivingEntity shooter,Vec3 at){
        var a=new Arrow(rig.player().serverLevel(),shooter);
        a.setNoGravity(true);a.setPos(at.x,at.y,at.z);a.xo=at.x;a.yo=at.y;a.zo=at.z;a.setDeltaMovement(Vec3.ZERO);
        rig.player().serverLevel().addFreshEntity(a);rig.entities().add(a);return a;
    }
    private static void stone(Rig rig,int dx,int dy,int dz){
        BlockPos pos=rig.base().offset(dx,dy,dz);rig.player().serverLevel().setBlock(pos,Blocks.STONE.defaultBlockState(),3);rig.blocks().add(pos);
    }
    private static void cleanup(Rig rig){
        ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.BINDING_INVALID);
        ReworkWardZones.clear(rig.player().getUUID());ReworkPlacedScreens.clear(rig.player().getUUID());
        rig.player().removeAllEffects();rig.player().discard();rig.entities().forEach(Entity::discard);
        for(BlockPos pos:rig.blocks())rig.player().serverLevel().setBlock(pos,Blocks.AIR.defaultBlockState(),3);
    }
}
