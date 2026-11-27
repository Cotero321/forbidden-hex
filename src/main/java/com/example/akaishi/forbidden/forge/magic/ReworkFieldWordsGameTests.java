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
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Batch 3 (2026-11-27, Q1..Q3 = A): 置旋/置涛/置雨 field carriers for 击/蚀/愈/汲/缚, 缚 R03 slices, 附旋. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkFieldWordsGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final int ANCHOR_DZ=6;
    private static final ReworkPlacements.Authority FIXTURE=new ReworkPlacements.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private static final ReworkDirectCasts.Authority ATTACH_FIXTURE=new ReworkDirectCasts.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private record Rig(ServerPlayer player,ItemStack wand,Vec3 origin,BlockPos base,List<Entity> entities,List<BlockPos> blocks){}
    private ReworkFieldWordsGameTests(){}

    // ---------------- 旋 ----------------

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void place_vortex_strike_pulses_every_body_inside(GameTestHelper h){
        Rig rig=rig(h,0);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow a=cow(rig,at.add(1,0,0)),b=cow(rig,at.add(-1,0,0)),far=cow(rig,at.add(4,0,0));
        float[] afterFirst={0};
        var cast=start(h,rig,"置击旋");
        drive(h,rig,cast,42,k->{if(k==2)afterFirst[0]=a.getHealth();},()->{
            var r=cast.outcome();
            h.assertTrue(cast.done()&&r!=null&&r.status()==ReworkPlacements.Status.APPLIED,"Vortex did not settle: "+r);
            h.assertTrue(afterFirst[0]<100,"Pulse 0 did not run on the paid tick");
            h.assertTrue(a.getHealth()<afterFirst[0],"Later pulses did not hit again");
            h.assertTrue(b.getHealth()<100,"Second body inside was missed");
            h.assertTrue(far.getHealth()==100,"Body outside the cylinder was hit");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void place_vortex_empty_pulses_are_discarded_not_lent(GameTestHelper h){
        Rig rig=rig(h,1);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow late=cow(rig,at.add(5,0,0));
        var cast=start(h,rig,"置击旋");
        drive(h,rig,cast,42,k->{if(k==25){Vec3 in=at.add(1,0,0);late.moveTo(in.x,in.y,in.z,0,0);}},()->{
            var r=cast.outcome();
            var budget=cast.plan().effects().get(0).output().ledgerBudget();
            h.assertTrue(r!=null&&r.spent().signum()>0&&late.getHealth()<100,"Late body was not hit: "+r);
            h.assertTrue(r.spent().compareTo(budget)<0,"Empty pulses lent their share to later ones: "+r.spent()+" of "+budget);
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void place_vortex_heal_reaches_allies_only(GameTestHelper h){
        Rig rig=rig(h,2);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Wolf ally=wolf(rig,at.add(1,0,0));Cow enemy=cow(rig,at.add(-1,0,0));enemy.setHealth(50);
        var cast=start(h,rig,"置愈旋");
        drive(h,rig,cast,42,k->{},()->{
            h.assertTrue(ally.getHealth()>10,"Ally was not healed: "+ally.getHealth());
            h.assertTrue(enemy.getHealth()==50,"Heal field reached a non-ally");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void place_vortex_erode_suppresses_healing_without_an_erode_state(GameTestHelper h){
        Rig rig=rig(h,3);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow c=cow(rig,at.add(1,0,0));
        boolean[] seen={false};
        var cast=start(h,rig,"置蚀旋");
        drive(h,rig,cast,42,k->{
            if(k==2){
                long now=ReworkServerSessions.clock(rig.player());
                seen[0]=c.getHealth()<100&&ReworkErode.healFactor(c)<1f&&ReworkErode.instanceCount(c,now)==0;
            }
        },()->{
            h.assertTrue(seen[0],"Field erode did not hurt + suppress healing as a field mark: hp="+c.getHealth());
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void place_vortex_bind_slice_ends_when_the_body_leaves(GameTestHelper h){
        Rig rig=rig(h,4);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow c=cow(rig,at.add(1,0,0));
        boolean[] inside={false},afterLeave={true};
        var cast=start(h,rig,"置缚旋");
        drive(h,rig,cast,8,k->{
            if(k==2)inside[0]=slowed(c);
            if(k==3){Vec3 out=at.add(5,0,0);c.moveTo(out.x,out.y,out.z,0,0);}
            if(k==5)afterLeave[0]=slowed(c);
        },()->{
            h.assertTrue(inside[0],"Body inside the bind field was not slowed");
            h.assertTrue(!afterLeave[0],"Slice survived leaving the field");
            h.succeed();
        });
    }

    /** 汲's catalog deliveries are 投流附挥 (no 置), so the field cap is proven on 附汲旋; 置汲旋 is refused below. */
    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void attach_vortex_siphon_restores_within_the_session_cap(GameTestHelper h){
        Rig rig=rig(h,5);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow anchor=cow(rig,at),c=cow(rig,at.add(1,0,0));
        aim(rig,anchor.getBoundingBox().getCenter());
        ReworkAttachedFields.Cast cast;
        try{cast=ReworkAttachedFields.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("附汲旋"),anchor,ATTACH_FIXTURE);}
        catch(RuntimeException e){cleanup(rig);throw e;}
        if(cast==null){cleanup(rig);h.fail("Attach siphon vortex failed admission");return;}
        var f=cast;
        rig.player().setHealth(10);
        long delay=Math.max(0,f.session().readyTick()-ReworkServerSessions.clock(rig.player()));
        driveRaw(h,rig,delay,()->ReworkAttachedFields.execute(f).status(),42,k->{},()->{
            float hp=rig.player().getHealth();
            h.assertTrue(c.getHealth()<100,"Siphon field did not hurt");
            h.assertTrue(hp>10,"Caster was not restored: "+hp);
            h.assertTrue(hp<=12.001f,"Restore exceeded the 2 HP session cap: "+hp);
            h.succeed();
        });
    }

    // ---------------- 雨 / 涛 ----------------

    @GameTest(template="brewing_empty",timeoutTicks=160)
    public static void place_rain_drops_settle_on_the_body_below(GameTestHelper h){
        Rig rig=rig(h,6);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow c=cow(rig,at);Cow far=cow(rig,at.add(4,0,0));
        var cast=start(h,rig,"置击雨");
        drive(h,rig,cast,90,k->{},()->{
            var r=cast.outcome();
            h.assertTrue(cast.done()&&r!=null&&r.status()==ReworkPlacements.Status.APPLIED,"Rain did not settle: "+r);
            h.assertTrue(c.getHealth()<100,"Drops missed the body under the anchor");
            h.assertTrue(far.getHealth()==100,"Drop reached a body outside the pattern");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void place_wave_advances_along_the_facing_and_touches_once(GameTestHelper h){
        Rig rig=rig(h,7);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow ahead=cow(rig,at.add(0,0,3)),behind=cow(rig,at.add(0,0,-3)),aside=cow(rig,at.add(4,0,3));
        float[] firstHit={-1};
        var cast=start(h,rig,"置击涛");
        drive(h,rig,cast,42,k->{if(firstHit[0]<0&&ahead.getHealth()<100)firstHit[0]=ahead.getHealth();},()->{
            h.assertTrue(ahead.getHealth()<100,"Wave missed the body ahead: facing="+cast.facing());
            h.assertTrue(ahead.getHealth()==firstHit[0],"Wave touched the same body twice");
            h.assertTrue(behind.getHealth()==100,"Wave ran backwards");
            h.assertTrue(aside.getHealth()==100,"Wave was wider than its band");
            h.succeed();
        });
    }

    // ---------------- 附旋 ----------------

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void attach_vortex_follows_the_body_and_ends_with_it(GameTestHelper h){
        Rig rig=rig(h,8);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow anchor=cow(rig,at),near=cow(rig,at.add(1,0,0)),moved=cow(rig,at.add(4,0,0));
        aim(rig,anchor.getBoundingBox().getCenter());
        ReworkAttachedFields.Cast cast;
        try{cast=ReworkAttachedFields.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("附击旋"),anchor,ATTACH_FIXTURE);}
        catch(RuntimeException e){cleanup(rig);throw e;}
        if(cast==null){cleanup(rig);h.fail("Attach vortex failed admission");return;}
        var c=cast;
        long delay=Math.max(0,c.session().readyTick()-ReworkServerSessions.clock(rig.player()));
        driveRaw(h,rig,delay,()->ReworkAttachedFields.execute(c).status(),18,k->{
            // The body walks next to the far cow: the next pulses must reach it, centred on the body.
            if(k==5){Vec3 to=at.add(3,0,0);anchor.moveTo(to.x,to.y,to.z,0,0);}
            if(k==15)anchor.discard();
        },()->{
            h.assertTrue(near.getHealth()<100,"Pulse 0 missed the body next to the anchor");
            h.assertTrue(moved.getHealth()<100,"Field did not follow the attached body");
            h.assertTrue(c.done()&&c.outcome()!=null,"Field did not end with its body");
            h.succeed();
        });
    }

    // ---------------- refusals ----------------

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void fields_refuse_shapes_outside_the_decisions(GameTestHelper h){
        Rig rig=rig(h,9);Vec3 at=aimAnchor(rig,ANCHOR_DZ);cow(rig,at.add(1,0,0));
        try{
            // 置汲*: 汲's catalog delivery matrix (投流附挥) has no 置 — refused by the normalizer, nothing charged.
            for(String text:List.of("置击旋疾","置击雨滞","置击旋延","置净旋","置压旋","置汲旋","置汲雨"))refused(h,rig,text,"Outside batch 3");
            h.succeed();
        }finally{cleanup(rig);}
    }

    // ---------------- fixtures ----------------

    private static boolean slowed(LivingEntity e){
        var speed=e.getAttribute(Attributes.MOVEMENT_SPEED);return speed!=null&&speed.getValue()<speed.getBaseValue()-1e-9;
    }
    private static Rig rig(GameTestHelper h,int lane){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-field3"));
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-7;x<=7;x++)for(int z=-2;z<=18;z++)surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        int safeY=Math.max(anchor.getY()+260,surface+6)+lane*7;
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
        if(cast==null){cleanup(rig);h.fail("Field fixture failed admission: "+text);}
        return cast;
    }
    private static void refused(GameTestHelper h,Rig rig,String text,String why){
        double before=balance(rig);ReworkPlacements.Cast cast=null;
        try{cast=ReworkPlacements.begin(rig.player(),InteractionHand.MAIN_HAND,1,request(text),FIXTURE);}
        catch(IllegalArgumentException compileRefusal){/* Refused by the compiler: also nothing paid. */}
        h.assertTrue(cast==null,why+": admitted "+text);
        h.assertTrue(balance(rig)==before,why+": charged "+text);
    }
    /** Ready tick: execute (must launch the field carrier); then {@code ticks} owner ticks, then the check. */
    private static void drive(GameTestHelper h,Rig rig,ReworkPlacements.Cast cast,int ticks,IntConsumer mid,Runnable check){
        long delay=Math.max(0,cast.session().readyTick()-ReworkServerSessions.clock(rig.player()));
        driveRaw(h,rig,delay,()->ReworkPlacements.execute(cast).status(),ticks,mid,check);
    }
    private static void driveRaw(GameTestHelper h,Rig rig,long delay,Supplier<ReworkPlacements.Status> exec,int ticks,IntConsumer mid,Runnable check){
        h.runAfterDelay(delay,()->{
            var status=exec.get();
            if(status!=ReworkPlacements.Status.LAUNCHED){cleanup(rig);h.fail("Field did not launch: "+status);}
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
    private static void stone(Rig rig,int dx,int dy,int dz){
        BlockPos pos=rig.base().offset(dx,dy,dz);rig.player().serverLevel().setBlock(pos,Blocks.STONE.defaultBlockState(),3);rig.blocks().add(pos);
    }
    private static void cleanup(Rig rig){
        ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.BINDING_INVALID);
        rig.player().removeAllEffects();rig.player().discard();rig.entities().forEach(Entity::discard);
        for(BlockPos pos:rig.blocks())rig.player().serverLevel().setBlock(pos,Blocks.AIR.defaultBlockState(),3);
    }
}
