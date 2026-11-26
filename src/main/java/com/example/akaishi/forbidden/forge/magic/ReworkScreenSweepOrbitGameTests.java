package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.magic.*;
import com.example.akaishi.forbidden.magic.rework.*;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.wand.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 屏/挥/绕 regressions (2026-11-27, user Q1..Q4 all A), acceptance rows T11 and T15.
 * <ul>
 * <li>T15 屏: a hostile registered projectile crossing the front face is stopped for its fixed IP price; with too
 * little IP it flies on and IP is unchanged; the caster's own projectile passes; an unregistered projectile is never
 * claimed; a 绕+屏 carrier intercepts from one shared pool.</li>
 * <li>T11 挥/绕: 挥 checks the wall before any body; 绕+击+叉 splits the same B over three carriers (never more in
 * total) and each target settles once; 绕 with any other effect is refused before payment.</li>
 * </ul>
 * Authority is a fixture; projectile interception is driven through the impact entry point the Forge handler calls.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkScreenSweepOrbitGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final ReworkDirectCasts.Authority FIXTURE=new ReworkDirectCasts.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private static final ReworkServerSessions.Checks CARRIER=new ReworkServerSessions.Checks(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,UUID target){return true;}
    };
    /** A level-registered real player (interception scans level.players()) plus everything to undo. */
    private record Rig(ServerPlayer player,ItemStack wand,Vec3 origin,List<Entity> entities,List<Runnable> undo){
        MagicState state(){return MagicStates.state(player);}
        ReworkScreen screen(){return state().reworkScreen();}
        long now(){return ReworkServerSessions.clock(player);}
    }
    private ReworkScreenSweepOrbitGameTests(){}

    // ---------- compile shapes ----------

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void screen_sweep_orbit_compile_to_their_contract_shapes(GameTestHelper h){
        var screen=plan("屏");var e=screen.effects().get(0);
        h.assertTrue(screen.syntax().mainDelivery()==MainDelivery.FRONT&&e.spatial().footprint()==ReworkSpatialPlan.Footprint.SCREEN
                &&e.spatial().branches()==1&&e.output().finalDurationTicks()>=80,"屏 shape ticks="+e.output().finalDurationTicks());
        var sweep=plan("挥击").effects().get(0);
        h.assertTrue(sweep.spatial().targetCapacity()==1&&sweep.schedule().anchor()==ReworkSchedule.Anchor.CAST_COMMIT
                &&sweep.schedule().pulses().size()==1,"挥击 shape");
        var orbit=plan("绕击").effects().get(0);var fork=plan("绕击叉").effects().get(0);var longer=plan("绕击续").effects().get(0);
        h.assertTrue(orbit.spatial().branches()==2&&orbit.spatial().targetCapacity()==2&&orbit.schedule().windowTicks()==80,
                "绕击 branches="+orbit.spatial().branches()+" window="+orbit.schedule().windowTicks());
        h.assertTrue(fork.spatial().branches()==3&&fork.spatial().targetCapacity()==3,"绕击叉 branches="+fork.spatial().branches());
        h.assertTrue(longer.schedule().windowTicks()==160,"绕击续 window="+longer.schedule().windowTicks());
        var ring=plan("绕屏");
        h.assertTrue(ring.syntax().mainDelivery()==MainDelivery.ORBIT&&ring.effects().get(0).spatial().branches()==2,"绕屏 shape");
        h.succeed();
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void orbit_with_other_effects_and_wrong_executors_is_refused_before_payment(GameTestHelper h){
        Rig r=rig(h,0,true);
        try{
            Cow cow=cow(r,0,0,2);
            for(String text:List.of("绕缚","绕治","绕击重"))
                h.assertTrue(carrier(r,text,1)==null&&direct(r,text,cow,2)==null,"Unsupported 绕 admitted: "+text);
            h.assertTrue(direct(r,"绕击",cow,3)==null,"Direct executor admitted 绕击");
            h.assertTrue(carrier(r,"绕屏",4)==null,"Carrier executor admitted 绕屏");
            h.assertTrue(WandItem.extraExact(r.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"A refused plan was charged");
            h.succeed();
        }finally{cleanup(h,r);}
    }
    // ---------- T15 屏 ----------

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void screen_stops_hostile_registered_projectiles_for_their_price(GameTestHelper h){
        Rig r=rig(h,1,true);aimYaw(r,0);Zombie z=zombie(r,3,0,4);var cast=direct(r,"屏",r.player(),1);
        atReady(h,r,cast,()->{
            var res=ReworkDirectCasts.execute(cast);var s=r.screen();
            h.assertTrue(res.status()==ReworkDirectCasts.Status.APPLIED&&s.live(r.now())&&s.carriers()==0,"屏 not installed: "+res.status());
            Vec3 c=s.center(),n=s.normal(),up=new Vec3(0,s.height()/2,0);ExactValue ip=s.remaining();
            var hostile=arrow(r,z,c.add(n.scale(3)).add(up));
            h.assertTrue(ReworkScreen.interceptImpact(hostile,c.subtract(n).add(up))&&hostile.isRemoved(),"Hostile arrow not stopped");
            h.assertTrue(s.remaining().equals(ip.subtract(ExactValue.of(2)))&&s.intercepted()==1,"Arrow did not cost exactly 2 IP");
            ip=s.remaining();
            var own=arrow(r,r.player(),c.add(n.scale(3)).add(up));
            h.assertTrue(!ReworkScreen.interceptImpact(own,c.subtract(n).add(up))&&!own.isRemoved(),"Caster's own arrow stopped");
            var behind=arrow(r,z,c.subtract(n.scale(2)).add(up));
            h.assertTrue(!ReworkScreen.interceptImpact(behind,c.add(n.scale(2)).add(up))&&!behind.isRemoved(),"Back-side arrow stopped");
            Vec3 side=new Vec3(-n.z,0,n.x).scale(s.halfWidth()+1);
            var wide=arrow(r,z,c.add(n.scale(3)).add(up).add(side));
            h.assertTrue(!ReworkScreen.interceptImpact(wide,c.subtract(n).add(up).add(side)),"Arrow outside the width stopped");
            Projectile pearl=EntityType.ENDER_PEARL.create(h.getLevel());pearl.setOwner(z);place(pearl,c.add(n.scale(3)).add(up));
            h.assertTrue(ReworkScreen.cost(pearl)==0&&!ReworkScreen.interceptImpact(pearl,c.subtract(n).add(up))&&!pearl.isRemoved(),
                    "Unregistered projectile claimed as supported");
            h.assertTrue(s.remaining().equals(ip),"A passing projectile changed IP");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void screen_lets_a_projectile_through_when_ip_is_short(GameTestHelper h){
        Rig r=rig(h,2,true);aimYaw(r,0);Zombie z=zombie(r,3,0,4);var cast=direct(r,"屏",r.player(),1);
        atReady(h,r,cast,()->{
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.APPLIED,"屏 not installed");
            var s=r.screen();Vec3 c=s.center(),n=s.normal(),up=new Vec3(0,s.height()/2,0);
            ExactValue skull=ExactValue.of(6);
            for(int guard=0;guard<500&&s.remaining().compareTo(skull)>=0;guard++)
                h.assertTrue(ReworkScreen.interceptImpact(arrow(r,z,c.add(n.scale(3)).add(up)),c.subtract(n).add(up)),"Arrow "+guard+" not stopped");
            h.assertTrue(s.live(r.now())&&s.remaining().signum()>0&&s.remaining().compareTo(skull)<0,
                    "Fixture did not reach 0<IP<6: "+ReworkWorldAmounts.hp(s.remaining()));
            ExactValue ip=s.remaining();
            Projectile w=EntityType.WITHER_SKULL.create(h.getLevel());w.setOwner(z);place(w,c.add(n.scale(3)).add(up));
            h.assertTrue(!ReworkScreen.interceptImpact(w,c.subtract(n).add(up))&&!w.isRemoved(),"Short-IP wither skull was stopped");
            h.assertTrue(s.remaining().equals(ip)&&s.live(r.now()),"Short IP changed or ended the screen");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void orbit_screen_carriers_intercept_from_one_shared_pool(GameTestHelper h){
        Rig r=rig(h,3,true);aimYaw(r,0);Zombie z=zombie(r,4,0,0);var cast=direct(r,"绕屏",r.player(),1);
        double radius=ReworkWorldAmounts.hp(plan("绕屏").effects().get(0).spatial().range());
        atReady(h,r,cast,()->{
            var res=ReworkDirectCasts.execute(cast);var s=r.screen();
            h.assertTrue(res.status()==ReworkDirectCasts.Status.APPLIED&&s.live(r.now())&&s.carriers()==2,
                    "绕屏 not installed as two carriers: "+res.status()+" carriers="+s.carriers());
            // Same tick as the install: carrier 0 is on the commit look (+Z), carrier 1 opposite.
            Vec3 feet=r.player().position(),n=new Vec3(0,0,1),up=new Vec3(0,Math.min(.5,s.height()/2),0);ExactValue ip=s.remaining();
            var a0=arrow(r,z,feet.add(n.scale(radius+3)).add(up));
            h.assertTrue(ReworkScreen.interceptImpact(a0,feet.add(n.scale(radius-.3)).add(up)),"Carrier 0 did not intercept");
            var a1=arrow(r,z,feet.subtract(n.scale(radius+3)).add(up));
            h.assertTrue(ReworkScreen.interceptImpact(a1,feet.subtract(n.scale(radius-.3)).add(up)),"Carrier 1 did not intercept");
            h.assertTrue(s.remaining().equals(ip.subtract(ExactValue.of(4))),"Carriers did not spend one shared pool");
            Vec3 x=new Vec3(1,0,0);var gap=arrow(r,z,feet.add(x.scale(radius+3)).add(up));
            h.assertTrue(!ReworkScreen.interceptImpact(gap,feet.add(x.scale(radius-.3)).add(up)),"Arrow through the gap between carriers stopped");
            h.succeed();
        });
    }

    // ---------- T11 挥 ----------

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void sweep_checks_the_wall_before_any_body(GameTestHelper h){
        Rig r=rig(h,4,false);aimYaw(r,0);Cow cow=cow(r,0,0,2);var level=h.getLevel();
        BlockPos base=BlockPos.containing(r.origin()).south();
        for(int x=-2;x<=2;x++)for(int y=0;y<=2;y++)setBlock(r,base.offset(x,y,0),Blocks.STONE.defaultBlockState());
        var cast=carrier(r,"挥击",1);
        runCarrier(h,r,cast,40,()->{
            h.assertTrue(cast.launchedCarriers()==1,"挥 did not launch (wall must not refuse the cast)");
            h.assertTrue(cow.getHealth()==100,"挥 hit through the wall: "+cow.getHealth());
            h.assertTrue(WandItem.extraExact(r.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"挥 launch was not prepaid");
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void sweep_settles_only_the_first_legal_target(GameTestHelper h){
        Rig r=rig(h,5,false);aimYaw(r,0);Cow left=cow(r,1.3,0,1.3),right=cow(r,-1.3,0,1.3);
        var cast=carrier(r,"挥击",1);
        runCarrier(h,r,cast,40,()->{
            int damaged=(left.getHealth()<100?1:0)+(right.getHealth()<100?1:0);
            h.assertTrue(cast.launchedCarriers()==1&&damaged==1,"挥 capacity 1 settled "+damaged+" targets");
        });
    }
    // ---------- T11 绕 ----------

    @GameTest(template="brewing_empty",timeoutTicks=160)
    public static void orbit_settles_each_target_once_per_cast_for_one_carrier_share(GameTestHelper h){
        Rig r=rig(h,6,false);aimYaw(r,0);
        double radius=ReworkWorldAmounts.hp(plan("绕击").effects().get(0).spatial().range());
        Cow cow=cow(r,0,0,radius);var cast=carrier(r,"绕击",1);
        runCarrier(h,r,cast,110,()->{
            h.assertTrue(cast.launchedCarriers()==2,"绕击 launched "+cast.launchedCarriers()+" carriers");
            float share=ReworkWorldAmounts.hp(cast.budget(id("绕击")).initial().divide(2));
            near(h,100-cow.getHealth(),share,"Cow did not take exactly one carrier share (once per cast)");
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=160)
    public static void orbit_fork_splits_the_same_budget_over_three_carriers(GameTestHelper h){
        Rig r=rig(h,7,false);aimYaw(r,0);
        double radius=ReworkWorldAmounts.hp(plan("绕击叉").effects().get(0).spatial().range());
        List<Cow> cows=new ArrayList<>();
        for(int i=0;i<3;i++){double a=Math.PI/2+2*Math.PI*i/3;cows.add(cow(r,Math.cos(a)*radius,0,Math.sin(a)*radius));}
        var cast=carrier(r,"绕击叉",1);
        runCarrier(h,r,cast,110,()->{
            h.assertTrue(cast.launchedCarriers()==3,"绕击叉 launched "+cast.launchedCarriers()+" carriers");
            ExactValue initial=cast.budget(id("绕击叉")).initial();float share=ReworkWorldAmounts.hp(initial.divide(3)),total=0;
            for(Cow c:cows){near(h,100-c.getHealth(),share,"A fork carrier did not settle exactly B/3");total+=100-c.getHealth();}
            h.assertTrue(total<=ReworkWorldAmounts.hp(initial)+.01f,"Three carriers settled more than B: "+total);
        });
    }

    // ---------- fixtures ----------

    private static ReworkCompiledPlan plan(String text){return ReworkPlanCompiler.compile(request(text));}
    private static String id(String text){return plan(text).effects().get(0).word().id();}
    private static ReworkPlanCompiler.Request request(String text){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static ReworkDirectCasts.Cast direct(Rig r,String text,LivingEntity target,long intent){
        try{return ReworkDirectCasts.begin(r.player(),InteractionHand.MAIN_HAND,intent,request(text),target,FIXTURE);}
        catch(RuntimeException refused){return null;}
    }
    private static ReworkProjectiles.Cast carrier(Rig r,String text,long intent){
        try{return ReworkProjectiles.begin(r.player(),InteractionHand.MAIN_HAND,intent,request(text),CARRIER);}
        catch(RuntimeException refused){return null;}
    }
    /**
     * registered=true: a real ServerPlayer added to level.players() (屏 interception scans that list).
     * registered=false: a FakePlayer, as in the other carrier tests. Lanes are 8 blocks apart in height.
     */
    private static Rig rig(GameTestHelper h,int lane,boolean registered){
        var level=h.getLevel();ServerPlayer p;
        if(registered){
            p=new ServerPlayer(level.getServer(),level,new GameProfile(UUID.randomUUID(),"rework-screen"));
            p.connection=new ServerGamePacketListenerImpl(p.getServer(),new Connection(PacketFlow.SERVERBOUND),p){
                @Override public void send(Packet<?> packet) {}
                @Override public void send(Packet<?> packet,net.minecraft.network.PacketSendListener listener) {}
            };
        }else p=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"rework-sweep"));
        p.getInventory().clearContent();p.removeAllEffects();
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-4;x<=4;x++)for(int z=-4;z<=6;z++)surface=Math.max(surface,level.getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        Vec3 origin=Vec3.atBottomCenterOf(new BlockPos(anchor.getX(),Math.max(anchor.getY()+40,surface+6)+lane*8,anchor.getZ()));
        p.moveTo(origin.x,origin.y,origin.z,0,0);p.setNoGravity(true);
        if(registered){for(int i=0;i<61;i++)p.tick();p.moveTo(origin.x,origin.y,origin.z,0,0);}
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);p.setHealth(100);p.invulnerableTime=0;
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        MagicStates.state(p).reworkScreen().clear();
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        Rig r=new Rig(p,wand,origin,new ArrayList<>(),new ArrayList<>());
        if(registered){level.addNewPlayer(p);r.undo().add(()->level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED));}
        return r;
    }
    private static void aimYaw(Rig r,float yaw){
        var p=r.player();p.setYRot(yaw);p.setXRot(0);p.yRotO=yaw;p.xRotO=0;
        p.setYHeadRot(yaw);p.yHeadRotO=yaw;p.yBodyRot=yaw;p.yBodyRotO=yaw;
    }
    private static Cow cow(Rig r,double dx,double dy,double dz){
        var level=r.player().serverLevel();Cow cow=EntityType.COW.create(level);Vec3 at=r.origin().add(dx,dy,dz);
        cow.moveTo(at.x,at.y,at.z,0,0);cow.setNoAi(true);cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);cow.setHealth(100);
        level.addFreshEntity(cow);r.entities().add(cow);return cow;
    }
    private static Zombie zombie(Rig r,double dx,double dy,double dz){
        var level=r.player().serverLevel();Zombie z=EntityType.ZOMBIE.create(level);Vec3 at=r.origin().add(dx,dy,dz);
        z.moveTo(at.x,at.y,at.z,0,0);z.setNoAi(true);z.setNoGravity(true);z.setSilent(true);z.setPersistenceRequired();
        level.addFreshEntity(z);r.entities().add(z);return z;
    }
    /** A real vanilla arrow fired by {@code shooter}, held still at {@code at}; interception is driven explicitly. */
    private static Projectile arrow(Rig r,LivingEntity shooter,Vec3 at){
        var a=new net.minecraft.world.entity.projectile.Arrow(r.player().serverLevel(),shooter);
        a.setNoGravity(true);place(a,at);r.player().serverLevel().addFreshEntity(a);r.entities().add(a);return a;
    }
    private static void place(Projectile p,Vec3 at){p.setPos(at.x,at.y,at.z);p.xo=at.x;p.yo=at.y;p.zo=at.z;p.setDeltaMovement(Vec3.ZERO);}
    private static void setBlock(Rig r,BlockPos pos,BlockState state){
        var level=r.player().serverLevel();BlockState old=level.getBlockState(pos);
        level.setBlockAndUpdate(pos,state);r.undo().add(()->level.setBlockAndUpdate(pos,old));
    }
    private static void atReady(GameTestHelper h,Rig r,ReworkDirectCasts.Cast cast,Runnable body){
        if(cast==null){cleanup(h,r);h.fail("Fixture cast not admitted");return;}
        h.runAfterDelay(cast.session().readyTick()-r.now(),()->{try{body.run();}finally{cleanup(h,r);}});
    }
    /** Drives the owner tick for {@code ticks} ticks, then runs the assertions and succeeds. */
    private static void runCarrier(GameTestHelper h,Rig r,ReworkProjectiles.Cast cast,int ticks,Runnable body){
        if(cast==null){cleanup(h,r);h.fail("Carrier cast not admitted");return;}
        for(int i=1;i<=ticks;i++)h.runAfterDelay(i,()->{if(!r.player().isRemoved())ReworkProjectiles.tick(r.player());});
        h.runAfterDelay(ticks+1,()->{try{
            h.assertTrue(cast.done(),"Carrier did not finish within "+ticks+" ticks");
            body.run();h.succeed();
        }finally{cleanup(h,r);}});
    }
    private static void cleanup(GameTestHelper h,Rig r){
        ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.BINDING_INVALID);
        r.screen().clear();r.player().removeAllEffects();
        r.entities().forEach(Entity::discard);
        for(int i=r.undo().size()-1;i>=0;i--)r.undo().get(i).run();
        if(!r.player().isRemoved())r.player().discard();
    }
    private static void near(GameTestHelper h,float actual,float expected,String reason){
        h.assertTrue(Math.abs(actual-expected)<.01f,reason+": "+actual+" != "+expected);
    }
}