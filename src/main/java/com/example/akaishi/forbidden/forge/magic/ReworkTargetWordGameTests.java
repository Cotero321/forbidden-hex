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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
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
 * v3_3 指向词 我/你/他 (2026-11-27, user decisions), acceptance rows T29a–f of 指向词补充_v3_3.md.
 * <ul>
 * <li>T29a: 我 with a delivery word, two target words, or 你/他 without a delivery are compile errors, never charged.</li>
 * <li>T29b: 投你爆 settles only the body the carrier met; no splash, same frozen spatial plan (range/radius/capacity).</li>
 * <li>T29c: 投他爆 beside the caster: the target settles, the caster is untouched.</li>
 * <li>T29d: 我愈 equals 愈 on the caster: same plan words, price, cooldown and outcome.</li>
 * <li>T29e: 他 whose only object is the caster resists before payment (附他愈 on self, 置他击域 over empty ground).</li>
 * <li>T29f: 我断 (断 batch Q2=B) ends only the caster's own 屏/影; with neither live it is refused before payment.</li>
 * </ul>
 * Authority is a fixture; carriers are driven through the owner tick.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkTargetWordGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final String BLAST="forbidden_hex:word_blast";
    private static final ReworkDirectCasts.Authority FIXTURE=new ReworkDirectCasts.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private static final ReworkPlacements.Authority PLACE=new ReworkPlacements.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private static final ReworkServerSessions.Checks CARRIER=new ReworkServerSessions.Checks(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,UUID target){return true;}
    };
    private record Rig(ServerPlayer player,ItemStack wand,Vec3 origin,List<Entity> entities){
        long now(){return ReworkServerSessions.clock(player);}
    }
    private ReworkTargetWordGameTests(){}

    // ---------- T29a grammar ----------

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void target_word_grammar_errors_are_refused_before_payment(GameTestHelper h){
        Rig r=rig(h,0);
        try{
            Cow cow=cow(r,0,0,3);long intent=1;
            for(String text:List.of("我投愈","我附愈","我你愈","他你击","他愈","你感","我置愈域","我折影","你投击散","你绕击")){
                boolean compiled;
                try{plan(text);compiled=true;}catch(IllegalArgumentException refused){compiled=false;}
                h.assertTrue(!compiled,"Compiled a target-word error: "+text);
                h.assertTrue(direct(r,text,r.player(),intent++)==null&&direct(r,text,cow,intent++)==null
                        &&carrier(r,text,intent++)==null&&place(r,text,intent++)==null,"Admitted a target-word error: "+text);
            }
            h.assertTrue(WandItem.extraExact(r.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"A refused target-word plan was charged");
            h.succeed();
        }finally{cleanup(r);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void target_words_never_change_the_frozen_plan(GameTestHelper h){
        for(String[] pair:List.of(new String[]{"我愈","愈"},new String[]{"投他击","投击"},new String[]{"投你爆","投爆"},new String[]{"附你击","附击"})){
            var with=plan(pair[0]);var without=plan(pair[1]);
            h.assertTrue(with.syntax().normalizedWords().equals(without.syntax().normalizedWords())
                    &&with.syntax().effectiveWordCount()==without.syntax().effectiveWordCount(),pair[0]+" bought a plan word");
            h.assertTrue(with.syntax().mainDelivery()==without.syntax().mainDelivery(),pair[0]+" changed the delivery");
            h.assertTrue(with.effects().get(0).spatial().equals(without.effects().get(0).spatial()),pair[0]+" changed range/radius/capacity");
            h.assertTrue(with.cooldownTicks()==without.cooldownTicks()
                    &&with.price().packages().get(0).priceU().equals(without.price().packages().get(0).priceU()),pair[0]+" changed price or cooldown");
        }
        h.assertTrue(plan("我愈").syntax().mainDelivery()==MainDelivery.SELF,"我愈 is not 自身");
        h.assertTrue(plan("我感").syntax().mainDelivery()==MainDelivery.SELF_PULSE,"我感 lost its self pulse");
        h.succeed();
    }

    // ---------- T29b 你 ----------

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void you_blast_settles_only_the_body_it_met(GameTestHelper h){
        Rig r=rig(h,0);Cow first=cow(r,0,0,4),behind=cow(r,0,0,5.5);
        aim(r,first.getBoundingBox().getCenter());
        var cast=carrier(r,"投你爆",1);
        runCarrier(h,r,cast,40,()->{
            var b=cast.budget(BLAST);
            h.assertTrue(first.getHealth()<100,"你 blast did not settle on the body it met");
            h.assertTrue(behind.getHealth()==100,"你 blast splashed onto a second body: "+behind.getHealth());
            h.assertTrue(b.conserved()&&Math.abs(100-first.getHealth()-ReworkWorldAmounts.hp(b.committed()))<.01f
                    &&b.committed().compareTo(b.initial())<=0,"你 blast spent more than its paid share");
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void you_place_volume_keeps_only_the_nearest_body(GameTestHelper h){
        Rig r=rig(h,0);var level=r.player().serverLevel();
        BlockPos support=BlockPos.containing(r.origin()).offset(0,-2,4);
        level.setBlock(support,Blocks.STONE.defaultBlockState(),3);
        Vec3 top=Vec3.atBottomCenterOf(support.above());aim(r,top.add(0,-.01,0));
        Vec3 rel=top.subtract(r.origin());
        Cow nearer=cow(r,rel.x+.6,rel.y,rel.z),farther=cow(r,rel.x-1.2,rel.y,rel.z);
        var cast=place(r,"置你击域",1);
        if(cast==null){level.setBlock(support,Blocks.AIR.defaultBlockState(),3);cleanup(r);h.fail("置你击域 not admitted");return;}
        h.runAfterDelay(Math.max(0,cast.session().readyTick()-r.now()),()->{try{
            var res=ReworkPlacements.execute(cast);
            h.assertTrue(res.status()==ReworkPlacements.Status.APPLIED&&res.targets()==1,"你 volume did not settle exactly one: "+res);
            h.assertTrue(nearer.getHealth()<100&&farther.getHealth()==100,"你 volume hit the wrong body: "+nearer.getHealth()+" / "+farther.getHealth());
            near(h,100-nearer.getHealth(),ReworkWorldAmounts.hp(res.spent()),"你 volume did not give the whole pulse to the one body");
            h.succeed();
        }finally{level.setBlock(support,Blocks.AIR.defaultBlockState(),3);cleanup(r);}});
    }

    // ---------- T29c 他 ----------

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void other_blast_beside_the_caster_leaves_the_caster_untouched(GameTestHelper h){
        Rig r=rig(h,0);Cow cow=cow(r,0,0,2.5);
        aim(r,cow.getBoundingBox().getCenter());
        var cast=carrier(r,"投他爆",1);
        runCarrier(h,r,cast,40,()->{
            h.assertTrue(cow.getHealth()<100,"他 blast did not settle on the other body");
            h.assertTrue(r.player().getHealth()==100,"他 blast hurt the caster: "+r.player().getHealth());
        });
    }

    // ---------- T29d 我 ----------

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void self_heal_equals_the_default_self_heal(GameTestHelper h){
        Rig r=rig(h,0);r.player().setHealth(50);
        var cast=direct(r,"我愈",r.player(),1);
        atReady(h,r,cast,()->{
            var res=ReworkDirectCasts.execute(cast);
            h.assertTrue(res.status()==ReworkDirectCasts.Status.APPLIED&&r.player().getHealth()>50,"我愈 did not heal the caster: "+res.status());
            h.assertTrue(WandItem.extraExact(r.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"我愈 was not paid");
            h.succeed();
        });
    }

    // ---------- T29e 他 with only the caster ----------

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void other_with_only_the_caster_resists_before_payment(GameTestHelper h){
        Rig r=rig(h,0);var level=r.player().serverLevel();
        BlockPos support=BlockPos.containing(r.origin()).offset(0,-2,4);
        level.setBlock(support,Blocks.STONE.defaultBlockState(),3);
        try{
            h.assertTrue(direct(r,"附愈",r.player(),1)!=null,"Fixture: 附愈 on the caster is the default and must be admitted");
            ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.BINDING_INVALID);
            var before=WandItem.extraExact(r.wand(),MagicSource.SAN);
            h.assertTrue(direct(r,"附他愈",r.player(),2)==null,"附他愈 admitted the caster as its object");
            aim(r,Vec3.atBottomCenterOf(support.above()).add(0,-.01,0));
            h.assertTrue(place(r,"置他击域",3)==null,"置他击域 over empty ground was admitted");
            h.assertTrue(WandItem.extraExact(r.wand(),MagicSource.SAN).equals(before),"An empty 他 was charged");
            h.succeed();
        }finally{level.setBlock(support,Blocks.AIR.defaultBlockState(),3);cleanup(r);}
    }

    // ---------- T29f 我断 ----------

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void self_sever_with_nothing_of_its_own_is_refused_before_payment(GameTestHelper h){
        Rig r=rig(h,0);
        try{
            h.assertTrue(direct(r,"我断",r.player(),1)==null&&carrier(r,"我断",2)==null,"我断 with no own 屏/影 was admitted");
            h.assertTrue(WandItem.extraExact(r.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"A refused 我断 was charged");
            h.succeed();
        }finally{cleanup(r);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void self_sever_ends_the_casters_own_screen(GameTestHelper h){
        Rig r=rig(h,1);
        var screen=MagicStates.state(r.player()).reworkScreen();
        if(!screen.install(r.player(),7,ExactValue.of(4),1.5,2.0,200,ReworkServerSessions.clock(r.player()))){cleanup(r);h.fail("Fixture screen not installed");return;}
        var cast=direct(r,"我断",r.player(),1);
        atReady(h,r,cast,()->{
            var result=ReworkDirectCasts.execute(cast);
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED,"我断 status "+result.status());
            h.assertTrue(!MagicStates.state(r.player()).reworkScreen().live(ReworkServerSessions.clock(r.player())),"我断 left the caster's own screen");
            h.assertTrue(WandItem.extraExact(r.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"我断 was free");
            h.succeed();
        });
    }

    // ---------- helpers (copied from ReworkSiphonDecoyGameTests) ----------

    private static ReworkCompiledPlan plan(String text){return ReworkPlanCompiler.compile(request(text));}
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
    private static ReworkPlacements.Cast place(Rig r,String text,long intent){
        try{return ReworkPlacements.begin(r.player(),InteractionHand.MAIN_HAND,intent,request(text),PLACE);}
        catch(RuntimeException refused){return null;}
    }
    private static Rig rig(GameTestHelper h,int lane){
        var level=h.getLevel();ServerPlayer p=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"rework-target"));
        p.getInventory().clearContent();p.removeAllEffects();
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-4;x<=4;x++)for(int z=-4;z<=6;z++)surface=Math.max(surface,level.getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        Vec3 origin=Vec3.atBottomCenterOf(new BlockPos(anchor.getX(),Math.max(anchor.getY()+40,surface+6)+lane*8,anchor.getZ()));
        p.moveTo(origin.x,origin.y,origin.z,0,0);p.setNoGravity(true);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);p.setHealth(100);p.invulnerableTime=0;
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        return new Rig(p,wand,origin,new ArrayList<>());
    }
    private static void aim(Rig r,Vec3 point){
        var p=r.player();Vec3 d=point.subtract(p.getEyePosition());double flat=Math.sqrt(d.x*d.x+d.z*d.z);
        float yaw=(float)(Mth.atan2(d.z,d.x)*(180/Math.PI))-90f,pitch=(float)-(Mth.atan2(d.y,flat)*(180/Math.PI));
        p.setYRot(yaw);p.setXRot(pitch);p.yRotO=yaw;p.xRotO=pitch;
        p.setYHeadRot(yaw);p.yHeadRotO=yaw;p.yBodyRot=yaw;p.yBodyRotO=yaw;
    }
    private static Cow cow(Rig r,double dx,double dy,double dz){
        var level=r.player().serverLevel();Cow cow=EntityType.COW.create(level);Vec3 at=r.origin().add(dx,dy,dz);
        cow.moveTo(at.x,at.y,at.z,0,0);cow.setNoAi(true);cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);cow.setHealth(100);
        level.addFreshEntity(cow);r.entities().add(cow);return cow;
    }
    private static void atReady(GameTestHelper h,Rig r,ReworkDirectCasts.Cast cast,Runnable body){
        if(cast==null){cleanup(r);h.fail("Fixture cast not admitted");return;}
        h.runAfterDelay(cast.session().readyTick()-r.now(),()->{try{body.run();}finally{cleanup(r);}});
    }
    /** Drives the owner tick for {@code ticks} ticks, then runs the assertions and succeeds. */
    private static void runCarrier(GameTestHelper h,Rig r,ReworkProjectiles.Cast cast,int ticks,Runnable body){
        if(cast==null){cleanup(r);h.fail("Carrier cast not admitted");return;}
        for(int i=1;i<=ticks;i++)h.runAfterDelay(i,()->{if(!r.player().isRemoved())ReworkProjectiles.tick(r.player());});
        h.runAfterDelay(ticks+1,()->{try{
            h.assertTrue(cast.done(),"Carrier did not finish within "+ticks+" ticks");
            body.run();h.succeed();
        }finally{cleanup(r);}});
    }
    private static void cleanup(Rig r){
        var magic=MagicStates.state(r.player());if(magic!=null)magic.reworkDecoys().clear();
        ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.BINDING_INVALID);
        r.player().removeAllEffects();r.entities().forEach(Entity::discard);
        if(!r.player().isRemoved())r.player().discard();
    }
    private static void near(GameTestHelper h,float actual,float expected,String reason){
        h.assertTrue(Math.abs(actual-expected)<.01f,reason+": "+actual+" != "+expected);
    }
}
