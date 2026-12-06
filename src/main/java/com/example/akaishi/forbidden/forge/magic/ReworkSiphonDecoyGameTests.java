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
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 汲 regressions (2026-11-27, user Q1=A/Q2=A), acceptance row T18.
 * <ul>
 * <li>投/附/挥+汲 are admitted; 旋/雨/涛/流+汲 and 汲+重 are refused before payment (流+汲 waits for the 流 batch).</li>
 * <li>The caster recovers 25% of the life the target actually lost; absorption, refused/invulnerable targets, allies
 * and armor stands never feed it.</li>
 * <li>One 2 HP cap per cast session, charged only by HP really restored: a full-health caster spends none of it.</li>
 * </ul>
 * 影 regressions (2026-11-27, user Q3=A/Q4=A), rows T20/T21: 置影/附影 install one decoy per owner (a second is
 * refused before payment), hits cost it nothing, locked mobs within 16 blocks turn to it and come back at expiry,
 * an invalid owner clears them.
 * Authority is a fixture; carriers are driven through the owner tick.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkSiphonDecoyGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_string";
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
    private ReworkSiphonDecoyGameTests(){}

    // ---------- T18 汲: admission ----------

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void siphon_compiles_to_project_by_default_and_is_admitted_only_on_its_deliveries(GameTestHelper h){
        Rig r=rig(h,0);
        try{
            var bare=plan("汲");
            h.assertTrue(bare.syntax().mainDelivery()==MainDelivery.PROJECT,"Bare 汲 did not default to 投: "+bare.syntax().mainDelivery());
            var params=bare.effects().get(0).output().parameters();
            h.assertTrue(params.get("heal_actual_damage_ratio").equals(ExactValue.of(1,4))&&params.get("session_heal_cap_hp").equals(ExactValue.of(2)),
                    "Siphon parameters drifted: "+params);
            Cow cow=cow(r,0,0,3);
            h.assertTrue(carrier(r,"投汲",1)!=null,"投汲 refused");
            ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.BINDING_INVALID);
            h.assertTrue(carrier(r,"挥汲",2)!=null,"挥汲 refused");
            ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.BINDING_INVALID);
            h.assertTrue(direct(r,"附汲",cow,3)!=null,"附汲 refused");
            ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.BINDING_INVALID);
            h.assertTrue(WandItem.extraExact(r.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"Admission alone charged the wand");
            h.succeed();
        }finally{cleanup(r);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void siphon_on_fields_and_channel_is_refused_before_payment(GameTestHelper h){
        Rig r=rig(h,1);
        try{
            Cow cow=cow(r,0,0,3);long intent=1;
            for(String text:List.of("旋汲","雨汲","涛汲","流汲","流汲线","挥汲重","投汲重","附汲叉"))
                h.assertTrue(carrier(r,text,intent++)==null&&direct(r,text,cow,intent++)==null,"Unsupported 汲 admitted: "+text);
            h.assertTrue(direct(r,"投汲",cow,intent++)==null,"Direct executor admitted 投汲");
            h.assertTrue(carrier(r,"附汲",intent)==null,"Carrier executor admitted 附汲");
            h.assertTrue(WandItem.extraExact(r.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"A refused plan was charged");
            h.succeed();
        }finally{cleanup(r);}
    }

    // ---------- T18 汲: restore amount ----------

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void attached_siphon_restores_a_quarter_of_the_actual_life_lost(GameTestHelper h){
        Rig r=rig(h,2);Cow cow=cow(r,0,0,3);r.player().setHealth(50);
        var cast=direct(r,"附汲",cow,1);
        atReady(h,r,cast,()->{
            var res=ReworkDirectCasts.execute(cast);
            float lost=100-cow.getHealth(),gained=r.player().getHealth()-50;
            h.assertTrue(res.status()==ReworkDirectCasts.Status.APPLIED&&lost>0,"附汲 did not hurt: "+res.status());
            near(h,gained,Math.min(lost*.25f,2),"附汲 restored the wrong amount (lost "+lost+")");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void projected_siphon_restores_from_its_one_contact(GameTestHelper h){
        Rig r=rig(h,3);Cow cow=cow(r,0,0,4);aim(r,cow.getBoundingBox().getCenter());r.player().setHealth(50);
        var cast=carrier(r,"投汲",1);
        runCarrier(h,r,cast,40,()->{
            float lost=100-cow.getHealth(),gained=r.player().getHealth()-50;
            h.assertTrue(lost>0,"投汲 did not land");
            near(h,gained,Math.min(lost*.25f,2),"投汲 restored the wrong amount (lost "+lost+")");
            near(h,cast.siphonHealed(),gained,"Session counter differs from the real gain");
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void swept_siphon_restores_once_for_its_single_target(GameTestHelper h){
        Rig r=rig(h,4);aimYaw(r,0);Cow left=cow(r,1.3,0,1.3),right=cow(r,-1.3,0,1.3);r.player().setHealth(50);
        var cast=carrier(r,"挥汲",1);
        runCarrier(h,r,cast,40,()->{
            float lost=(100-left.getHealth())+(100-right.getHealth()),gained=r.player().getHealth()-50;
            int damaged=(left.getHealth()<100?1:0)+(right.getHealth()<100?1:0);
            h.assertTrue(damaged==1,"挥汲 capacity 1 settled "+damaged+" targets");
            near(h,gained,Math.min(lost*.25f,2),"挥汲 restored the wrong amount (lost "+lost+")");
            near(h,cast.siphonHealed(),gained,"Session counter differs from the real gain");
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void full_health_caster_is_not_healed_and_spends_no_cap(GameTestHelper h){
        Rig r=rig(h,5);Cow cow=cow(r,0,0,4);aim(r,cow.getBoundingBox().getCenter());
        var cast=carrier(r,"投汲",1);
        runCarrier(h,r,cast,40,()->{
            h.assertTrue(cow.getHealth()<100,"投汲 did not land");
            h.assertTrue(r.player().getHealth()==100&&cast.siphonHealed()==0,"Full-health caster charged the cap: "+cast.siphonHealed());
        });
    }
    // ---------- T18 汲: what never feeds it ----------

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void one_session_cap_is_two_hp_of_real_restore(GameTestHelper h){
        Rig r=rig(h,6);
        try{
            Cow cow=cow(r,0,0,3);var effect=plan("汲").effects().get(0);r.player().setHealth(50);
            near(h,ReworkSiphon.restore(r.player(),effect,cow,4,0),1,"Quarter of 4 HP not restored");
            near(h,ReworkSiphon.restore(r.player(),effect,cow,40,1.5f),.5f,"Cap room not respected");
            near(h,ReworkSiphon.restore(r.player(),effect,cow,40,2),0,"Spent cap restored again");
            near(h,r.player().getHealth(),51.5f,"Caster gained a different total");
            r.player().setHealth(99.9f);
            near(h,ReworkSiphon.restore(r.player(),effect,cow,40,0),.1f,"Charged more than the real gain near full health");
            h.succeed();
        }finally{cleanup(r);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void armor_stands_and_the_caster_never_feed_siphon(GameTestHelper h){
        Rig r=rig(h,7);
        try{
            var effect=plan("汲").effects().get(0);r.player().setHealth(50);
            ArmorStand stand=EntityType.ARMOR_STAND.create(r.player().serverLevel());Vec3 at=r.origin().add(0,0,3);
            stand.moveTo(at.x,at.y,at.z,0,0);r.player().serverLevel().addFreshEntity(stand);r.entities().add(stand);
            h.assertTrue(!ReworkSiphon.feeds(r.player(),stand)&&!ReworkSiphon.feeds(r.player(),r.player()),"Non-creature or self feeds 汲");
            h.assertTrue(ReworkSiphon.restore(r.player(),effect,stand,8,0)==0&&ReworkSiphon.restore(r.player(),effect,r.player(),8,0)==0
                    &&r.player().getHealth()==50,"Armor stand or self-payment healed the caster");
            h.succeed();
        }finally{cleanup(r);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void absorbed_damage_restores_nothing(GameTestHelper h){
        Rig r=rig(h,8);Cow cow=cow(r,0,0,3);cow.setAbsorptionAmount(50);r.player().setHealth(50);
        var cast=direct(r,"附汲",cow,1);
        atReady(h,r,cast,()->{
            ReworkDirectCasts.execute(cast);
            h.assertTrue(cow.getAbsorptionAmount()<50&&cow.getHealth()==100,"Hit did not land on absorption only");
            h.assertTrue(r.player().getHealth()==50,"Absorption fed 汲: "+r.player().getHealth());
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void invulnerable_target_restores_nothing(GameTestHelper h){
        Rig r=rig(h,9);Cow cow=cow(r,0,0,3);cow.setInvulnerable(true);r.player().setHealth(50);
        var cast=direct(r,"附汲",cow,1);
        if(cast==null){cleanup(r);h.assertTrue(r.player().getHealth()==50,"Refused cast healed");h.succeed();return;}
        atReady(h,r,cast,()->{
            ReworkDirectCasts.execute(cast);
            h.assertTrue(cow.getHealth()==100&&r.player().getHealth()==50,"Invulnerable target fed 汲");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void projected_siphon_never_feeds_on_an_ally(GameTestHelper h){
        Rig r=rig(h,10);Wolf pet=wolf(r,0,0,4);aim(r,pet.getBoundingBox().getCenter());r.player().setHealth(50);
        var cast=carrier(r,"投汲",1);
        if(cast==null){cleanup(r);h.fail("投汲 not admitted");return;}
        for(int i=1;i<=40;i++)h.runAfterDelay(i,()->{if(!r.player().isRemoved())ReworkProjectiles.tick(r.player());});
        h.runAfterDelay(41,()->{try{
            h.assertTrue(pet.getHealth()==20&&r.player().getHealth()==50&&cast.siphonHealed()==0,
                    "Ally hit or fed 汲: pet="+pet.getHealth()+" caster="+r.player().getHealth());
            h.succeed();
        }finally{cleanup(r);}});
    }

    // ---------- T20/T21 影 ----------

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void decoy_compiles_to_one_lifetime_state_on_place_and_attach(GameTestHelper h){
        var bare=plan("影");
        h.assertTrue(bare.syntax().mainDelivery()==MainDelivery.PLACE,"Bare 影 did not default to 置: "+bare.syntax().mainDelivery());
        // The fixture wand stretches declared lifetimes (附佑/强 80, 投标 268 for 200): check the range, not 60 exactly.
        int plain=plan("附影").effects().get(0).output().finalDurationTicks();
        for(String text:List.of("影","置影","附影")){
            var e=plan(text).effects().get(0);int ticks=e.output().finalDurationTicks();
            h.assertTrue(e.schedule().topology()==ReworkSchedule.Topology.STATE_ONCE&&ticks>=60&&ticks<=ReworkDecoys.MAX_TICKS
                    &&e.output().components().size()==1,text+" compiled to "+e.schedule().topology()+"/"+ticks);
        }
        var sustainedOutput=plan("附影续").effects().get(0).output();
        int sustained=sustainedOutput.finalDurationTicks(),sustainedBase=sustainedOutput.baseDurationTicks();
        h.assertTrue(sustainedBase>=plain&&sustained==Math.min(ReworkDecoys.MAX_TICKS,2*sustainedBase)
                &&sustainedOutput.components().size()==1,"续 did not grow only the lifetime: "+plain+"/"+sustainedBase+" -> "+sustained);
        h.succeed();
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void decoy_templates_and_other_shapes_are_refused_before_payment(GameTestHelper h){
        Rig r=rig(h,0);
        try{
            long intent=1;
            for(String text:List.of("折影","置影触爆","附影叉","置影域","投影"))
                h.assertTrue(direct(r,text,r.player(),intent++)==null&&place(r,text,intent++)==null&&carrier(r,text,intent++)==null,
                        "Unsupported 影 admitted: "+text);
            h.assertTrue(WandItem.extraExact(r.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"A refused 影 was charged");
            h.succeed();
        }finally{cleanup(r);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=200)
    public static void attached_decoy_stands_at_the_feet_and_a_second_is_refused_before_payment(GameTestHelper h){
        Rig r=rig(h,0);Vec3 feet=r.player().position();
        int cooldown=plan("附影续").cooldownTicks();
        var cast=direct(r,"附影续",r.player(),1);
        if(cast==null){cleanup(r);h.fail("附影续 not admitted");return;}
        if(cooldown+4>=plan("附影续").effects().get(0).output().finalDurationTicks()){cleanup(r);h.fail("Cooldown "+cooldown+" leaves no room to test the one-decoy cap");return;}
        long ready=cast.session().readyTick()-r.now();
        ReworkDecoyEntity[] d={null};
        h.runAfterDelay(ready,()->{
            var res=ReworkDirectCasts.execute(cast);d[0]=decoy(r);
            if(res.status()!=ReworkDirectCasts.Status.APPLIED||d[0]==null){cleanup(r);h.fail("附影 did not install: "+res.status());return;}
            d[0].setNoGravity(true);
            if(d[0].position().distanceTo(feet)>.01){cleanup(r);h.fail("Decoy not at the caster's feet: "+d[0].position());return;}
            ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.BINDING_INVALID);
        });
        h.runAfterDelay(ready+cooldown+4,()->{try{
            h.assertTrue(d[0]!=null&&decoy(r)==d[0],"The first decoy ended before its lifetime");
            var before=WandItem.extraExact(r.wand(),MagicSource.SAN);
            h.assertTrue(direct(r,"附影",r.player(),2)==null,"A second decoy was admitted while one lives");
            h.assertTrue(WandItem.extraExact(r.wand(),MagicSource.SAN).equals(before),"The refused second decoy was charged");
            h.assertTrue(decoy(r)==d[0]&&!d[0].isRemoved(),"The refusal replaced the old decoy");
            MagicStates.state(r.player()).reworkDecoys().clear();
            h.assertTrue(d[0].isRemoved(),"Clearing the owner state left the decoy");
            h.assertTrue(direct(r,"附影",r.player(),3)!=null,"附影 refused after the first decoy was cleared");
            h.succeed();
        }finally{cleanup(r);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void placed_decoy_stands_on_the_anchor_top_face(GameTestHelper h){
        Rig r=rig(h,0);var level=r.player().serverLevel();
        BlockPos support=BlockPos.containing(r.origin()).offset(0,-2,4);
        level.setBlock(support,Blocks.STONE.defaultBlockState(),3);
        Vec3 top=Vec3.atBottomCenterOf(support.above());aim(r,top.add(0,-.01,0));
        var cast=place(r,"置影",1);
        if(cast==null){level.setBlock(support,Blocks.AIR.defaultBlockState(),3);cleanup(r);h.fail("置影 not admitted");return;}
        h.runAfterDelay(Math.max(0,cast.session().readyTick()-r.now()),()->{try{
            var res=ReworkPlacements.execute(cast);var d=decoy(r);
            h.assertTrue(res.status()==ReworkPlacements.Status.APPLIED&&d!=null,"置影 did not install: "+res.status());
            Vec3 at=d.position();
            h.assertTrue(Math.abs(at.y-top.y)<.01&&Math.abs(at.x-top.x)<=.5&&Math.abs(at.z-top.z)<=.5,
                    "Decoy not on the anchor top face: "+at+" vs "+top);
            h.succeed();
        }finally{level.setBlock(support,Blocks.AIR.defaultBlockState(),3);cleanup(r);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=260)
    public static void decoy_takes_over_aggro_on_the_caster_and_hands_it_back_at_expiry(GameTestHelper h){
        Rig r=rig(h,0);
        Wolf locked=angry(r,3,0,0),late=angry(r,-3,0,0),far=angry(r,0,0,20),calm=angry(r,0,0,-3);
        locked.setTarget(r.player());far.setTarget(r.player());
        var cast=direct(r,"附影",r.player(),1);
        if(cast==null){cleanup(r);h.fail("附影 not admitted");return;}
        long ready=cast.session().readyTick()-r.now();
        ReworkDecoyEntity[] d={null};
        h.runAfterDelay(ready,()->{
            var res=ReworkDirectCasts.execute(cast);d[0]=decoy(r);
            String bad=res.status()!=ReworkDirectCasts.Status.APPLIED||d[0]==null?"附影 did not install: "+res.status()
                    :locked.getTarget()!=d[0]?"A mob locked on the caster kept the caster"
                    :far.getTarget()!=r.player()?"A mob beyond 16 blocks was redirected"
                    :calm.getTarget()!=null?"An unlocked neutral mob was given a target":null;
            if(bad==null){
                d[0].setNoGravity(true);
                late.setTarget(r.player());
                if(late.getTarget()!=d[0])bad="A new lock during the decoy's life reached the caster";
            }
            if(bad!=null){d[0]=null;cleanup(r);h.fail(bad);}
        });
        int life=plan("附影").effects().get(0).output().finalDurationTicks();
        h.runAfterDelay(ready+life+5,()->{try{
            h.assertTrue(d[0]!=null,"Setup failed");
            h.assertTrue(d[0].isRemoved()&&decoy(r)==null,"Decoy outlived its "+life+" ticks");
            LivingEntity back=locked.canAttack(r.player())?r.player():null;
            h.assertTrue(locked.getTarget()==back&&late.getTarget()==back,
                    "Expiry did not hand aggro back (expected "+back+"): "+locked.getTarget()+" / "+late.getTarget());
            h.assertTrue(far.getTarget()==r.player(),"Expiry touched a mob it never redirected");
            h.succeed();
        }finally{cleanup(r);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void decoy_ignores_hits_and_owner_logout_clears_it_and_its_aggro(GameTestHelper h){
        Rig r=rig(h,0);Wolf locked=angry(r,3,0,0);locked.setTarget(r.player());r.player().setHealth(50);
        var cast=direct(r,"附影",r.player(),1);
        atReady(h,r,cast,()->{
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.APPLIED,"附影 did not install");
            var d=decoy(r);
            h.assertTrue(d!=null&&locked.getTarget()==d,"Decoy did not take the lock");
            float health=d.getHealth();
            h.assertTrue(!d.hurt(r.player().damageSources().playerAttack(r.player()),50)&&d.getHealth()==health&&!d.isRemoved(),
                    "A hit cost the decoy life or ended it");
            h.assertTrue(r.player().getHealth()==50,"Hitting the decoy fed the caster");
            ReworkSessionLifecycle.logout(new net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(r.player()));
            h.assertTrue(d.isRemoved()&&decoy(r)==null,"Logout left the decoy");
            h.assertTrue(locked.getTarget()==null,"Logout handed aggro back to an invalid owner: "+locked.getTarget());
            h.succeed();
        });
    }
    // ---------- helpers ----------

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
    /** A FakePlayer with 100 HP, SAN 100 and a 1000-SAN wand; lanes are 8 blocks apart in height. */
    private static Rig rig(GameTestHelper h,int lane){
        var level=h.getLevel();ServerPlayer p=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"rework-siphon"));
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
    private static void aimYaw(Rig r,float yaw){
        var p=r.player();p.setYRot(yaw);p.setXRot(0);p.yRotO=yaw;p.xRotO=0;
        p.setYHeadRot(yaw);p.yHeadRotO=yaw;p.yBodyRot=yaw;p.yBodyRotO=yaw;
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
    private static Wolf wolf(Rig r,double dx,double dy,double dz){
        var level=r.player().serverLevel();Wolf wolf=EntityType.WOLF.create(level);Vec3 at=r.origin().add(dx,dy,dz);
        wolf.moveTo(at.x,at.y,at.z,0,0);wolf.setNoAi(true);wolf.setNoGravity(true);
        wolf.setTame(true);wolf.setOwnerUUID(r.player().getUUID());
        wolf.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);wolf.setHealth(20);
        level.addFreshEntity(wolf);r.entities().add(wolf);return wolf;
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
    private static ReworkPlacements.Cast place(Rig r,String text,long intent){
        try{return ReworkPlacements.begin(r.player(),InteractionHand.MAIN_HAND,intent,request(text),PLACE);}
        catch(RuntimeException refused){return null;}
    }
    private static ReworkDecoyEntity decoy(Rig r){return MagicStates.state(r.player()).reworkDecoys().live(r.player(),r.now());}
    /** Untamed, AI-less wolf: its target is whatever the test sets, so redirection is the only change. */
    private static Wolf angry(Rig r,double dx,double dy,double dz){
        var level=r.player().serverLevel();Wolf wolf=EntityType.WOLF.create(level);Vec3 at=r.origin().add(dx,dy,dz);
        wolf.moveTo(at.x,at.y,at.z,0,0);wolf.setNoAi(true);wolf.setNoGravity(true);
        level.addFreshEntity(wolf);r.entities().add(wolf);return wolf;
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
