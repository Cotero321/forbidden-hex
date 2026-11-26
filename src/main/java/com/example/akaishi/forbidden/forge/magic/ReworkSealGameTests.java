package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.magic.*;
import com.example.akaishi.forbidden.magic.ancient.AncientStatuses;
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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 封 first batch regressions (2026-11-26, user decisions all A): threshold table (Enderman teleport 1 point, player
 * casting 2 points), Boss and out-of-table resistance, fixed 40/80 tick duration, no-later re-seal refused, expiry
 * cleared on tick, sealed Enderman teleport cancelled, sealed player interrupted and refused new casts, and a real
 * 投封 carrier landing on an Enderman. Authority permits are fixtures.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkSealGameTests {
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
    private ReworkSealGameTests(){}

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void seal_compiles_fixed_duration_and_reaches_the_player_threshold(GameTestHelper h){
        var plain=effect("投封");
        h.assertTrue(plain.output().finalDurationTicks()==40,"投封 duration "+plain.output().finalDurationTicks());
        h.assertTrue(plain.output().ledgerBudget().compareTo(ReworkSeal.Ability.PLAYER_CAST.threshold())>=0,
                "Test wand cannot reach the player threshold: "+num(plain.output().ledgerBudget()));
        ReworkCompiledPlan.Effect sustained;
        try{sustained=effect("投封续");}catch(RuntimeException e){h.fail("投封续 did not compile: "+e.getMessage());return;}
        h.assertTrue(sustained.output().finalDurationTicks()==80,"投封续 duration "+sustained.output().finalDurationTicks());
        h.succeed();
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void threshold_table_bosses_and_unknown_targets(GameTestHelper h){
        Rig rig=rig(h,0);
        try{
            long now=now(h);
            EnderMan e=ender(rig,3,0,0);Cow c=loose(h);WitherBoss w=EntityType.WITHER.create(h.getLevel());
            ServerPlayer p=player(h,"rework-seal-target");
            h.assertTrue(ReworkSeal.preview(rig.player(),e,ExactValue.ONE,40,now).equals(ExactValue.ONE),"Enderman threshold is not 1");
            h.assertTrue(ReworkSeal.preview(rig.player(),e,ExactValue.of(1,2),40,now)==null,"Enderman sealed below threshold");
            h.assertTrue(ReworkSeal.preview(rig.player(),p,ExactValue.of(3),40,now).equals(ExactValue.of(2)),"Player threshold is not 2 / surplus reserved");
            h.assertTrue(ReworkSeal.preview(rig.player(),p,ExactValue.of(3,2),40,now)==null,"Player sealed below threshold");
            h.assertTrue(ReworkSeal.preview(rig.player(),c,ExactValue.of(8),40,now)==null,"Out-of-table cow accepted");
            h.assertTrue(ReworkSeal.preview(rig.player(),w,ExactValue.of(8),40,now)==null,"Boss accepted");
            h.assertTrue(ReworkSeal.preview(rig.player(),rig.player(),ExactValue.of(8),40,now)==null,"Caster sealed itself");
            h.assertTrue(ReworkSeal.apply(rig.player(),c,ExactValue.of(8),40,now)==ReworkSeal.Outcome.RESISTED
                    &&!c.getPersistentData().contains(ReworkSeal.KEY),"Resisted seal touched the cow");
            p.discard();
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void reseal_needs_a_later_end_and_expiry_clears_once(GameTestHelper h){
        Rig rig=rig(h,1);
        try{
            long now=now(h);EnderMan e=ender(rig,3,0,0);
            h.assertTrue(ReworkSeal.apply(rig.player(),e,ExactValue.ONE,40,now)==ReworkSeal.Outcome.APPLIED,"First seal did not land");
            h.assertTrue(state(e).getLong("Until")==now+40,"End tick not absolute now+40");
            h.assertTrue(ReworkSeal.apply(rig.player(),e,ExactValue.of(8),40,now)==ReworkSeal.Outcome.RESISTED,"Same-end reseal landed");
            h.assertTrue(ReworkSeal.apply(rig.player(),e,ExactValue.ONE,80,now)==ReworkSeal.Outcome.APPLIED
                    &&state(e).getLong("Until")==now+80,"Later reseal did not replace the end tick (must not add)");
            h.assertTrue(ReworkSeal.sealed(e,ReworkSeal.Ability.ENDER_TELEPORT)&&!ReworkSeal.castSealed(e),"Wrong ability sealed");
            state(e).putLong("Until",now-1);
            h.assertTrue(!ReworkSeal.sealed(e,ReworkSeal.Ability.ENDER_TELEPORT),"Expired seal still active");
            ReworkSeal.tick(e);
            h.assertTrue(!e.getPersistentData().contains(ReworkSeal.KEY),"Expired seal not cleared on tick");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void sealed_enderman_cannot_teleport(GameTestHelper h){
        Rig rig=rig(h,2);
        try{
            EnderMan e=ender(rig,3,0,0);
            var free=new EntityTeleportEvent.EnderEntity(e,e.getX()+8,e.getY(),e.getZ());
            h.assertTrue(!MinecraftForge.EVENT_BUS.post(free),"Unsealed Enderman teleport was cancelled");
            h.assertTrue(ReworkSeal.apply(rig.player(),e,ExactValue.ONE,40,now(h))==ReworkSeal.Outcome.APPLIED,"Seal did not land");
            var sealed=new EntityTeleportEvent.EnderEntity(e,e.getX()+8,e.getY(),e.getZ());
            h.assertTrue(MinecraftForge.EVENT_BUS.post(sealed),"Sealed Enderman teleport was not cancelled");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=30)
    public static void sealed_player_is_interrupted_and_cannot_start_casts(GameTestHelper h){
        Rig caster=rig(h,3),victim=rig(h,4);Cow c=cow(victim,3,0,0);
        try{
            var cast=ReworkDirectCasts.begin(victim.player(),InteractionHand.MAIN_HAND,1,request("附缚"),c,DIRECT);
            h.assertTrue(cast!=null&&MagicStates.state(victim.player()).reworkSessions().busy(),"Victim cast did not start");
            h.assertTrue(ReworkSeal.apply(caster.player(),victim.player(),ExactValue.of(2),40,now(h))==ReworkSeal.Outcome.APPLIED,"Player seal did not land");
            h.assertTrue(!MagicStates.state(victim.player()).reworkSessions().busy(),"Seal did not interrupt the running cast");
            h.assertTrue(AncientStatuses.castBlocked(victim.player()),"Sealed player not cast-blocked");
            var again=ReworkDirectCasts.begin(victim.player(),InteractionHand.MAIN_HAND,2,request("附缚"),c,DIRECT);
            h.assertTrue(again==null&&!MagicStates.state(victim.player()).reworkSessions().busy(),"Sealed player started a new cast");
            state(victim.player()).putLong("Until",now(h)-1);
            h.assertTrue(!AncientStatuses.castBlocked(victim.player()),"Expired seal still blocks casting");
            h.succeed();
        }finally{cleanup(caster);cleanup(victim);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void projected_seal_lands_on_an_enderman_and_resists_a_cow(GameTestHelper h){
        Rig rig=rig(h,5);EnderMan e=ender(rig,0,0,4);aim(rig,e.getBoundingBox().getCenter());
        var cast=ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("投封"),PROJECT);
        if(cast==null){cleanup(rig);h.fail("投封 failed admission");return;}
        for(int i=1;i<=40;i++)h.runAfterDelay(i,()->{if(!rig.player().isRemoved())ReworkProjectiles.tick(rig.player());});
        h.runAfterDelay(41,()->{try{
            h.assertTrue(cast.done()&&cast.launchedCarriers()==1,"投封 carrier did not finish");
            h.assertTrue(ReworkSeal.sealed(e,ReworkSeal.Ability.ENDER_TELEPORT),"投封 did not seal the Enderman");
            long left=state(e).getLong("Until")-now(h);
            h.assertTrue(left>0&&left<=40,"Seal end tick out of the 40 tick window: "+left);
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"Launch was not prepaid");
            h.succeed();
        }finally{cleanup(rig);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void projected_seal_on_an_out_of_table_target_leaves_no_state(GameTestHelper h){
        Rig rig=rig(h,6);Cow c=cow(rig,0,0,4);aim(rig,c.getBoundingBox().getCenter());
        var cast=ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("投封"),PROJECT);
        if(cast==null){cleanup(rig);h.fail("投封 failed admission");return;}
        for(int i=1;i<=40;i++)h.runAfterDelay(i,()->{if(!rig.player().isRemoved())ReworkProjectiles.tick(rig.player());});
        h.runAfterDelay(41,()->{try{
            h.assertTrue(cast.done(),"投封 carrier did not finish");
            h.assertTrue(!c.getPersistentData().contains(ReworkSeal.KEY),"Out-of-table cow was sealed");
            h.succeed();
        }finally{cleanup(rig);}});
    }

    // ---------- fixtures (same shape as ReworkControlGameTests) ----------

    private static ReworkCompiledPlan.Effect effect(String text){return ReworkPlanCompiler.compile(request(text)).effects().get(0);}
    private static ReworkPlanCompiler.Request request(String text){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static long now(GameTestHelper h){return h.getLevel().getServer().overworld().getGameTime();}
    private static CompoundTag state(LivingEntity e){return e.getPersistentData().getCompound(ReworkSeal.KEY);}
    private static double num(ExactValue v){
        return new java.math.BigDecimal(v.numerator()).divide(new java.math.BigDecimal(v.denominator()),java.math.MathContext.DECIMAL64).doubleValue();
    }
    private static Cow loose(GameTestHelper h){Cow c=EntityType.COW.create(h.getLevel());c.setNoAi(true);return c;}
    private static ServerPlayer player(GameTestHelper h,String name){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),name));
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        p.getPersistentData().remove(ReworkSeal.KEY);
        return p;
    }
    private static Rig rig(GameTestHelper h,int lane){
        var p=player(h,"rework-seal");
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-3;x<=8;x++)for(int z=-4;z<=10;z++)surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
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
    private static EnderMan ender(Rig rig,double dx,double dy,double dz){
        var level=rig.player().serverLevel();EnderMan e=EntityType.ENDERMAN.create(level);Vec3 at=rig.origin().add(dx,dy,dz);
        e.moveTo(at.x,at.y,at.z,0,0);e.setNoAi(true);e.setNoGravity(true);
        level.addFreshEntity(e);rig.entities().add(e);return e;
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
        rig.entities().forEach(e->{if(e instanceof LivingEntity l)ReworkControl.forget(l);e.discard();});
    }
}
