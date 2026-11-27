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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 断 first batch and 封补全 (2026-11-27, user Q1=A, Q2=B, Q3=B, Q4=A).
 * <ul>
 * <li>断 priority 佑->护->屏->隐->标->影->封, one point per item, surplus unused; Boss / empty body / no points resist.</li>
 * <li>附断 and 投断 lift a live seal; 附断 on a body with nothing removable is refused before payment.</li>
 * <li>封: witch throw 1, witch drink 2 (also seals the throw), blaze shot 1; the highest reached threshold is spent.</li>
 * <li>Mixins: a sealed witch throws no potion and never starts drinking (and drinks again once the seal expires);
 * a sealed blaze with live AI spawns no small fireball while an unsealed control blaze does.</li>
 * </ul>
 * Not covered here: 标 removal (marks are read from the online player list, which fake players are not on) and 置断.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkSeverSealGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final ReworkDirectCasts.Authority DIRECT=new ReworkDirectCasts.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private static final ReworkServerSessions.Checks PROJECT=new ReworkServerSessions.Checks(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,UUID target){return true;}
    };
    private record Rig(ServerPlayer player,ItemStack wand,Vec3 origin,BlockPos base,List<Entity> entities){}
    private ReworkSeverSealGameTests(){}

    // ---------- 断 ----------

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void sever_priority_spends_one_point_per_item(GameTestHelper h){
        Rig rig=rig(h,0);ServerPlayer v=player(h,"rework-sever-victim");
        try{
            var s=MagicStates.state(v);long clk=ReworkServerSessions.clock(v);
            h.assertTrue(s.reworkWard().install(3,ExactValue.of(4),200,clk),"Fixture ward not installed");
            h.assertTrue(s.reworkScreen().install(v,4,ExactValue.of(4),1.5,2.0,200,clk),"Fixture screen not installed");
            h.assertTrue(s.reworkStealth().installConceal(5,200,clk),"Fixture concealment not installed");
            h.assertTrue(ReworkSeal.apply(rig.player(),v,ExactValue.of(2),400,now(h))==ReworkSeal.Outcome.APPLIED,"Fixture seal not applied");
            var all=List.of(ReworkSever.Item.WARD,ReworkSever.Item.SCREEN,ReworkSever.Item.CONCEAL,ReworkSever.Item.SEAL);
            h.assertTrue(ReworkSever.present(v).equals(EnumSet.copyOf(all)),"Present set "+ReworkSever.present(v));
            var one=ReworkSever.plan(v,ExactValue.ONE);
            h.assertTrue(one!=null&&one.removals().equals(List.of(ReworkSever.Item.WARD))&&one.cost().equals(ExactValue.ONE),"1 point plan "+one);
            var half=ReworkSever.plan(v,ExactValue.of(3,2));
            h.assertTrue(half!=null&&half.removals().size()==1&&half.cost().equals(ExactValue.ONE),"1.5 point plan "+half);
            var wide=ReworkSever.plan(v,ExactValue.of(9));
            h.assertTrue(wide!=null&&wide.removals().equals(all)&&wide.cost().equals(ExactValue.of(4)),"Surplus spent or order wrong: "+wide);
            var two=ReworkSever.plan(v,ExactValue.of(2));
            h.assertTrue(two!=null&&two.removals().equals(List.of(ReworkSever.Item.WARD,ReworkSever.Item.SCREEN))&&two.cost().equals(ExactValue.of(2)),"2 point plan "+two);
            h.assertTrue(ReworkSever.apply(v,two)==2,"2 point plan did not end two items");
            h.assertTrue(ReworkSever.present(v).equals(EnumSet.of(ReworkSever.Item.CONCEAL,ReworkSever.Item.SEAL)),"After 2 points "+ReworkSever.present(v));
            h.assertTrue(!s.reworkWard().snapshot(clk).active()&&!s.reworkScreen().live(clk)&&s.reworkStealth().concealed(clk),"Wrong states ended");
            h.succeed();
        }finally{v.getPersistentData().remove(ReworkSeal.KEY);var s=MagicStates.state(v);s.reworkWard().clear();s.reworkScreen().clear();s.reworkStealth().clear();v.discard();cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void sever_resists_bosses_empty_bodies_and_no_points(GameTestHelper h){
        Rig rig=rig(h,1);
        try{
            Cow c=cow(rig,3,0,0);EnderMan e=mob(rig,EntityType.ENDERMAN,-3,0,0,false);WitherBoss w=EntityType.WITHER.create(h.getLevel());
            h.assertTrue(ReworkSever.plan(c,ExactValue.of(9))==null,"Empty cow got a plan");
            h.assertTrue(ReworkSeal.apply(rig.player(),e,ExactValue.ONE,400,now(h))==ReworkSeal.Outcome.APPLIED,"Fixture seal not applied");
            h.assertTrue(ReworkSever.plan(e,ExactValue.ZERO)==null&&ReworkSever.plan(e,ExactValue.of(1,2))==null,"Sever below one point planned");
            h.assertTrue(ReworkSever.present(w).isEmpty()&&ReworkSever.plan(w,ExactValue.of(9))==null,"Boss accepted 断");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void attached_sever_lifts_a_seal_and_refuses_an_empty_body_unpaid(GameTestHelper h){
        Rig rig=rig(h,2);EnderMan e=mob(rig,EntityType.ENDERMAN,3,0,0,false);
        h.assertTrue(direct(rig,1,"附断",e)==null,"附断 on an unsealed Enderman was admitted");
        h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"Refused 附断 was charged");
        h.assertTrue(ReworkSeal.apply(rig.player(),e,ExactValue.ONE,400,now(h))==ReworkSeal.Outcome.APPLIED,"Fixture seal not applied");
        var cast=direct(rig,2,"附断",e);
        if(cast==null){cleanup(rig);h.fail("附断 on a sealed Enderman failed admission");return;}
        h.runAfterDelay(cast.session().readyTick()-ReworkServerSessions.clock(rig.player()),()->{try{
            var result=ReworkDirectCasts.execute(cast);
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED,"附断 status "+result.status());
            h.assertTrue(!ReworkSeal.active(e)&&!e.getPersistentData().contains(ReworkSeal.KEY),"附断 left the seal");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"附断 was free");
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.REPLAY,"附断 replayed");
            h.succeed();
        }finally{cleanup(rig);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void projected_sever_lifts_a_seal_on_contact(GameTestHelper h){
        Rig rig=rig(h,3);EnderMan e=mob(rig,EntityType.ENDERMAN,0,0,4,false);aim(rig,e.getBoundingBox().getCenter());
        if(ReworkSeal.apply(rig.player(),e,ExactValue.ONE,400,now(h))!=ReworkSeal.Outcome.APPLIED){cleanup(rig);h.fail("Fixture seal not applied");return;}
        var cast=ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("投断"),PROJECT);
        if(cast==null){cleanup(rig);h.fail("投断 failed admission");return;}
        for(int i=1;i<=40;i++)h.runAfterDelay(i,()->{if(!rig.player().isRemoved())ReworkProjectiles.tick(rig.player());});
        h.runAfterDelay(41,()->{try{
            h.assertTrue(cast.done()&&cast.launchedCarriers()==1,"投断 carrier did not finish");
            h.assertTrue(!ReworkSeal.active(e),"投断 did not lift the seal");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"Launch was not prepaid");
            h.succeed();
        }finally{cleanup(rig);}});
    }

    // ---------- 封补全 ----------

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void witch_reaches_the_drink_threshold_at_two_points_and_blaze_at_one(GameTestHelper h){
        Rig rig=rig(h,4);
        try{
            long now=now(h);
            Witch w1=mob(rig,EntityType.WITCH,3,0,0,false),w2=mob(rig,EntityType.WITCH,-3,0,0,false);Blaze b=mob(rig,EntityType.BLAZE,0,0,3,false);
            h.assertTrue(ExactValue.ONE.equals(ReworkSeal.preview(rig.player(),w1,ExactValue.ONE,40,now)),"Witch throw threshold is not 1");
            h.assertTrue(ExactValue.of(2).equals(ReworkSeal.preview(rig.player(),w1,ExactValue.of(2),40,now)),"Witch drink threshold is not 2");
            h.assertTrue(ExactValue.of(2).equals(ReworkSeal.preview(rig.player(),w1,ExactValue.of(3),40,now)),"Witch surplus reserved");
            h.assertTrue(ExactValue.ONE.equals(ReworkSeal.preview(rig.player(),w1,ExactValue.of(3,2),40,now)),"1.5 points on a witch must spend 1");
            h.assertTrue(ReworkSeal.preview(rig.player(),w1,ExactValue.of(1,2),40,now)==null,"Witch sealed below threshold");
            h.assertTrue(ExactValue.ONE.equals(ReworkSeal.preview(rig.player(),b,ExactValue.of(5),40,now)),"Blaze threshold is not 1 / surplus reserved");
            h.assertTrue(ReworkSeal.preview(rig.player(),b,ExactValue.of(1,2),40,now)==null,"Blaze sealed below threshold");
            h.assertTrue(ReworkSeal.apply(rig.player(),w1,ExactValue.ONE,40,now)==ReworkSeal.Outcome.APPLIED,"1 point witch seal did not land");
            h.assertTrue(ReworkSeal.sealed(w1,ReworkSeal.Ability.WITCH_THROW)&&!ReworkSeal.sealed(w1,ReworkSeal.Ability.WITCH_DRINK),"1 point must seal the throw only");
            h.assertTrue(ReworkSeal.apply(rig.player(),w1,ExactValue.of(2),80,now)==ReworkSeal.Outcome.APPLIED
                    &&ReworkSeal.sealed(w1,ReworkSeal.Ability.WITCH_DRINK),"Later 2 point reseal did not reach the drink");
            h.assertTrue(ReworkSeal.apply(rig.player(),w2,ExactValue.of(2),40,now)==ReworkSeal.Outcome.APPLIED,"2 point witch seal did not land");
            h.assertTrue(ReworkSeal.sealed(w2,ReworkSeal.Ability.WITCH_THROW)&&ReworkSeal.sealed(w2,ReworkSeal.Ability.WITCH_DRINK)
                    &&!ReworkSeal.sealed(w2,ReworkSeal.Ability.BLAZE_SHOOT),"2 points must seal throw and drink only");
            h.assertTrue(ReworkSeal.apply(rig.player(),b,ExactValue.ONE,40,now)==ReworkSeal.Outcome.APPLIED
                    &&ReworkSeal.sealed(b,ReworkSeal.Ability.BLAZE_SHOOT)&&!ReworkSeal.sealed(b,ReworkSeal.Ability.WITCH_THROW),"Blaze seal wrong ability");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void sealed_witch_throws_no_potion(GameTestHelper h){
        Rig rig=rig(h,5);
        try{
            Witch free=mob(rig,EntityType.WITCH,3,0,0,false),sealed=mob(rig,EntityType.WITCH,-3,0,0,false);Cow c=cow(rig,0,0,6);
            h.assertTrue(ReworkSeal.apply(rig.player(),sealed,ExactValue.ONE,400,now(h))==ReworkSeal.Outcome.APPLIED,"Fixture seal not applied");
            free.performRangedAttack(c,1f);sealed.performRangedAttack(c,1f);
            int f=potions(h,free),s=potions(h,sealed);
            h.assertTrue(f==1,"Unsealed witch threw "+f+" potions");
            h.assertTrue(s==0,"Sealed witch threw "+s+" potions");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void two_point_sealed_witch_never_starts_drinking_until_expiry(GameTestHelper h){
        Rig rig=rig(h,6);
        try{
            Witch free=mob(rig,EntityType.WITCH,3,0,0,false),sealed=mob(rig,EntityType.WITCH,-3,0,0,false);Cow c=cow(rig,0,0,6);
            long now=now(h);
            h.assertTrue(ReworkSeal.apply(rig.player(),sealed,ExactValue.of(2),400,now)==ReworkSeal.Outcome.APPLIED,"Fixture seal not applied");
            // On fire without fire resistance, each aiStep picks FIRE_RESISTANCE with chance 0.15 (miss 200x: ~1e-14).
            free.setRemainingFireTicks(2000);sealed.setRemainingFireTicks(2000);
            h.assertTrue(drinks(free,200),"Unsealed burning witch never started drinking");
            h.assertTrue(!drinks(sealed,200),"Sealed witch started drinking");
            sealed.performRangedAttack(c,1f);
            h.assertTrue(potions(h,sealed)==0,"2 point seal did not also seal the throw");
            sealed.getPersistentData().getCompound(ReworkSeal.KEY).putLong("Until",now-1);
            h.assertTrue(drinks(sealed,200),"Expired seal still stops drinking");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=240)
    public static void sealed_blaze_spawns_no_fireball_while_an_unsealed_one_does(GameTestHelper h){
        Rig a=rig(h,7),b=rig(h,10);
        // The blaze stands 6 blocks from the fake player and 12 from its cow, so it shoots whichever it targets.
        Blaze sealed=mob(a,EntityType.BLAZE,6,0,0,true),free=mob(b,EntityType.BLAZE,6,0,0,true);
        Cow ca=cow(a,6,0,12),cb=cow(b,6,0,12);
        if(ReworkSeal.apply(a.player(),sealed,ExactValue.ONE,1000,now(h))!=ReworkSeal.Outcome.APPLIED){cleanup(a);cleanup(b);h.fail("Fixture seal not applied");return;}
        Set<UUID> sealedShots=new HashSet<>(),freeShots=new HashSet<>();
        for(int i=1;i<=200;i++)h.runAfterDelay(i,()->{
            if(sealed.getTarget()==null)sealed.setTarget(ca);
            if(free.getTarget()==null)free.setTarget(cb);
            shots(h,sealed,sealedShots);shots(h,free,freeShots);
        });
        h.runAfterDelay(201,()->{try{
            h.assertTrue(!freeShots.isEmpty(),"Unsealed control blaze never shot in 200 ticks");
            h.assertTrue(sealedShots.isEmpty(),"Sealed blaze spawned "+sealedShots.size()+" fireballs");
            h.assertTrue(sealed.isAlive()&&!sealed.isNoAi()&&ReworkSeal.sealed(sealed,ReworkSeal.Ability.BLAZE_SHOOT),"Sealed blaze lost its AI or seal");
            h.succeed();
        }finally{cleanup(a);cleanup(b);}});
    }

    // ---------- fixtures (same shape as ReworkSealGameTests) ----------

    private static boolean drinks(Witch w,int calls){
        for(int i=0;i<calls;i++){w.aiStep();if(w.isDrinkingPotion())return true;}
        return false;
    }
    private static int potions(GameTestHelper h,Witch w){
        var found=h.getLevel().getEntitiesOfClass(ThrownPotion.class,w.getBoundingBox().inflate(6),p->p.getOwner()==w);
        found.forEach(Entity::discard);return found.size();
    }
    private static void shots(GameTestHelper h,Blaze blaze,Set<UUID> seen){
        h.getLevel().getEntitiesOfClass(SmallFireball.class,blaze.getBoundingBox().inflate(48),f->f.getOwner()==blaze).forEach(f->seen.add(f.getUUID()));
    }
    private static ReworkDirectCasts.Cast direct(Rig rig,long intent,String text,LivingEntity target){
        try{return ReworkDirectCasts.begin(rig.player(),InteractionHand.MAIN_HAND,intent,request(text),target,DIRECT);}catch(RuntimeException e){return null;}
    }
    private static ReworkPlanCompiler.Request request(String text){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static long now(GameTestHelper h){return h.getLevel().getServer().overworld().getGameTime();}
    private static ServerPlayer player(GameTestHelper h,String name){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        p.getPersistentData().remove(ReworkSeal.KEY);
        return p;
    }
    private static Rig rig(GameTestHelper h,int lane){
        var p=player(h,"rework-sever");
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-3;x<=10;x++)for(int z=-4;z<=14;z++)surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        int safeY=Math.max(anchor.getY()+40,surface+6)+lane*8;
        BlockPos base=new BlockPos(anchor.getX(),safeY,anchor.getZ());
        Vec3 origin=Vec3.atBottomCenterOf(base);p.moveTo(origin.x,origin.y,origin.z,0,0);
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        return new Rig(p,wand,origin,base,new ArrayList<>());
    }
    private static Cow cow(Rig rig,double dx,double dy,double dz){
        var level=rig.player().serverLevel();Cow cow=EntityType.COW.create(level);Vec3 at=rig.origin().add(dx,dy,dz);
        cow.moveTo(at.x,at.y,at.z,0,0);cow.setNoAi(true);cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);cow.setHealth(100);
        level.addFreshEntity(cow);rig.entities().add(cow);return cow;
    }
    private static <T extends Mob> T mob(Rig rig,EntityType<T> type,double dx,double dy,double dz,boolean ai){
        var level=rig.player().serverLevel();T m=type.create(level);Vec3 at=rig.origin().add(dx,dy,dz);
        m.moveTo(at.x,at.y,at.z,0,0);m.setNoAi(!ai);m.setNoGravity(true);m.setPersistenceRequired();
        level.addFreshEntity(m);rig.entities().add(m);return m;
    }
    private static void aim(Rig rig,Vec3 point){
        var p=rig.player();Vec3 d=point.subtract(p.getEyePosition());double flat=Math.sqrt(d.x*d.x+d.z*d.z);
        float yaw=(float)(Mth.atan2(d.z,d.x)*(180/Math.PI))-90f,pitch=(float)-(Mth.atan2(d.y,flat)*(180/Math.PI));
        p.setYRot(yaw);p.setXRot(pitch);p.yRotO=yaw;p.xRotO=pitch;
        p.setYHeadRot(yaw);p.yHeadRotO=yaw;p.yBodyRot=yaw;p.yBodyRotO=yaw;
    }
    private static void cleanup(Rig rig){
        ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.BINDING_INVALID);
        rig.player().getPersistentData().remove(ReworkSeal.KEY);
        rig.player().removeAllEffects();rig.player().discard();
        var level=rig.player().serverLevel();var box=new net.minecraft.world.phys.AABB(rig.origin(),rig.origin()).inflate(48);
        level.getEntitiesOfClass(SmallFireball.class,box).forEach(Entity::discard);
        level.getEntitiesOfClass(ThrownPotion.class,box).forEach(Entity::discard);
        rig.entities().forEach(e->{if(e instanceof LivingEntity l){ReworkControl.forget(l);l.getPersistentData().remove(ReworkSeal.KEY);}e.discard();});
    }
}
