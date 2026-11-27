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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Control batch regressions (2026-11-26): 缚/压/牵/斥/削 on 附 and 投, single target. Covers the R04 DR family
 * (1/.60/.35, 4th refused + 60 tick immunity + epoch revocation, expiry cleared once), the user's Q2 directions,
 * Q3 Boss half strength, Q4 persisted slots/DR across save-load, segmented displacement with wall stop and pull
 * standoff, "未实际到达不占DR", and pre-payment refusal of out-of-scope plans. Authority permits are fixtures.
 * Non-added entities are used where only state/attributes matter; added cows are ticked by the server, which drives
 * ReworkControl.tick through the lifecycle LivingTickEvent handler.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkControlGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final ReworkDirectCasts.Authority DIRECT=new ReworkDirectCasts.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private static final ReworkServerSessions.Checks PROJECT=new ReworkServerSessions.Checks(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,UUID target){return true;}
    };
    private record Rig(ServerPlayer player,ItemStack wand,Vec3 origin,BlockPos base,List<Entity> entities,List<BlockPos> blocks){}
    private ReworkControlGameTests(){}

    // ---------- pure state: slots, DR, persistence ----------

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void bind_slows_by_plan_and_bosses_take_half_strength(GameTestHelper h){
        Rig rig=rig(h,0);
        try{
            var effect=effect("附缚");long now=now(h);
            double ratio=num(effect.output().parameters().get("planned_strength_ratio"));
            h.assertTrue(ratio>0&&ratio<=.65,"缚 planned strength out of catalog range: "+ratio);
            Cow cow=loose(h);WitherBoss wither=EntityType.WITHER.create(h.getLevel());
            h.assertTrue(ReworkControl.boss(wither)&&!ReworkControl.boss(cow),"Boss detection wrong");
            var share=effect.output().ledgerBudget();
            h.assertTrue(ReworkControl.apply(rig.player(),effect,cow,share,null,new ReworkControl.Permits(),now)==ReworkControl.Outcome.APPLIED,"缚 did not land on a cow");
            h.assertTrue(ReworkControl.apply(rig.player(),effect,wither,share,null,new ReworkControl.Permits(),now)==ReworkControl.Outcome.APPLIED,"缚 did not land on a Boss (Q3=B: half, not immune)");
            close(h,slot(cow,"Slow").getDouble("Strength"),ratio,"Cow slow strength");
            close(h,slot(wither,"Slow").getDouble("Strength"),ratio*ReworkControl.BOSS_FACTOR,"Boss slow not halved");
            close(h,-cow.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(ReworkControl.SLOW_ID).getAmount(),ratio,"Slow modifier differs from slot");
            h.assertTrue(slot(cow,"Slow").getLong("End")-now==(long)Math.floor(effect.output().finalDurationTicks()),"Slow end tick is not now+duration");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void dr_family_gives_one_point_six_point_three_five_then_immunity(GameTestHelper h){
        Cow c=loose(h);long now=now(h);
        var cast=new ReworkControl.Permits();
        var p1=ReworkControl.permit(cast,c,now);
        h.assertTrue(!p1.rejected()&&p1.factor()==1,"First permit factor");
        h.assertTrue(ReworkControl.permit(cast,c,now)==p1&&state(c).getInt("Count")==1,"Same cast re-acquired a permit");
        var p2=ReworkControl.permit(new ReworkControl.Permits(),c,now+1);
        var p3=ReworkControl.permit(new ReworkControl.Permits(),c,now+2);
        close(h,p2.factor(),.60,"Second permit factor");close(h,p3.factor(),.35,"Third permit factor");
        h.assertTrue(ReworkControl.valid(c,p1,now+2),"Earlier permit invalid before immunity");
        var p4=ReworkControl.permit(new ReworkControl.Permits(),c,now+3);
        h.assertTrue(p4.rejected()&&p4.epoch()==p1.epoch()+1,"Fourth submission not refused/epoch not bumped");
        h.assertTrue(state(c).getBoolean("HasImmune")&&state(c).getLong("ImmuneUntil")==now+3+ReworkControl.IMMUNE_TICKS,"Immunity not 60 ticks");
        h.assertTrue(!ReworkControl.valid(c,p1,now+4)&&!ReworkControl.valid(c,p3,now+4),"Older permits survived the epoch change");
        h.assertTrue(ReworkControl.permit(new ReworkControl.Permits(),c,now+3+ReworkControl.IMMUNE_TICKS-1).rejected(),"Immune target accepted control");
        var p6=ReworkControl.permit(new ReworkControl.Permits(),c,now+3+ReworkControl.IMMUNE_TICKS);
        h.assertTrue(!p6.rejected()&&p6.factor()==1&&p6.epoch()==p4.epoch()&&!state(c).getBoolean("HasImmune"),"Expired immunity not cleared exactly once");
        h.assertTrue(ReworkControl.valid(c,p6,now+3+ReworkControl.IMMUNE_TICKS),"Post-immunity permit invalid");
        h.succeed();
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void entering_immunity_revokes_the_active_slow(GameTestHelper h){
        Cow c=loose(h);long now=now(h);UUID owner=UUID.randomUUID();
        h.assertTrue(ReworkControl.slow(c,owner,.45,100,now),"Fixture slow refused");
        for(int i=0;i<3;i++)ReworkControl.permit(new ReworkControl.Permits(),c,now);
        h.assertTrue(c.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(ReworkControl.SLOW_ID)!=null,"Slow removed too early");
        ReworkControl.permit(new ReworkControl.Permits(),c,now);
        h.assertTrue(c.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(ReworkControl.SLOW_ID)==null&&!state(c).contains("Slow"),"Immunity left the slow active");
        h.succeed();
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void reload_keeps_the_dr_window_and_reapplies_live_slots(GameTestHelper h){
        long now=now(h);UUID owner=UUID.randomUUID();
        Cow a=loose(h);a.getAttribute(Attributes.ARMOR).setBaseValue(10);
        ReworkControl.permit(new ReworkControl.Permits(),a,now);
        ReworkControl.permit(new ReworkControl.Permits(),a,now);
        h.assertTrue(ReworkControl.slow(a,owner,.45,100,now)&&ReworkControl.weaken(a,owner,8,100,now),"Fixture slots refused");
        close(h,a.getAttributeValue(Attributes.ARMOR),5,"削 not capped at 50%");
        CompoundTag saved=a.saveWithoutId(new CompoundTag());
        Cow b=EntityType.COW.create(h.getLevel());b.load(saved);
        h.assertTrue(b.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(ReworkControl.SLOW_ID)==null
                &&b.getAttribute(Attributes.ARMOR).getModifier(ReworkControl.WEAKEN_ID)==null,"Fixture premise: transient modifiers survived save");
        ReworkControl.tick(b);
        var slow=b.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(ReworkControl.SLOW_ID);
        h.assertTrue(slow!=null,"Live slow not re-applied after reload");close(h,-slow.getAmount(),.45,"Re-applied slow strength");
        close(h,b.getAttributeValue(Attributes.ARMOR),5,"Re-applied armor reduction");
        // D11: the reloaded target is still inside its window, so the 3rd permit is .35, not a fresh 1.
        close(h,ReworkControl.permit(new ReworkControl.Permits(),b,now+1).factor(),.35,"Reload refreshed the DR window");
        h.assertTrue(ReworkControl.permit(new ReworkControl.Permits(),b,now+ReworkControl.WINDOW_TICKS).factor()==1,"Window did not reset after 200 ticks");
        // Expired slots are cleared on the next tick, never re-applied.
        slot(b,"Slow").putLong("End",now(h)-1);slot(b,"Weaken").putLong("End",now(h)-1);ReworkControl.tick(b);
        h.assertTrue(b.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(ReworkControl.SLOW_ID)==null&&!state(b).contains("Slow"),"Expired slow kept");
        h.assertTrue(b.getAttribute(Attributes.ARMOR).getModifier(ReworkControl.WEAKEN_ID)==null&&!state(b).contains("Weaken"),"Expired armor reduction kept");
        close(h,b.getAttributeValue(Attributes.ARMOR),10,"Armor not restored");
        h.succeed();
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void weaken_caps_at_half_armor_and_never_stacks(GameTestHelper h){
        long now=now(h);UUID owner=UUID.randomUUID();
        Cow c=loose(h);c.getAttribute(Attributes.ARMOR).setBaseValue(10);
        h.assertTrue(ReworkControl.weaken(c,owner,8,60,now),"削 refused");close(h,c.getAttributeValue(Attributes.ARMOR),5,"50% cap");
        h.assertTrue(!ReworkControl.weaken(c,owner,3,60,now),"Weaker 削 replaced a stronger one");close(h,c.getAttributeValue(Attributes.ARMOR),5,"Weaker 削 stacked");
        h.assertTrue(ReworkControl.weaken(c,owner,9,120,now)&&slot(c,"Weaken").getLong("End")==now+120,"Equal 削 did not keep the later end");
        close(h,c.getAttributeValue(Attributes.ARMOR),5,"削 stacked beyond the cap");
        Cow bare=loose(h);
        h.assertTrue(!ReworkControl.weaken(bare,owner,4,60,now)&&bare.getAttributeValue(Attributes.ARMOR)>=0,"削 pushed armor below zero / landed on zero armor");
        h.succeed();
    }

    // ---------- world displacement ----------

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void push_moves_away_from_caster_in_half_block_segments(GameTestHelper h){
        Rig rig=rig(h,1);Cow c=cow(rig,3,0,0);var effect=effect("附斥");
        double expected=Math.min(ReworkControl.MAX_DISPLACEMENT_PER_TARGET,num(effect.output().ledgerBudget()));
        double x0=c.getX();
        h.assertTrue(ReworkControl.apply(rig.player(),effect,c,effect.output().ledgerBudget(),null,new ReworkControl.Permits(),now(h))==ReworkControl.Outcome.APPLIED,"斥 did not land");
        close(h,c.getX()-x0,ReworkControl.STEP_BLOCKS,"First segment is not one step");
        h.runAfterDelay(30,()->{try{
            close(h,c.getX()-x0,expected,"斥 total distance");
            h.assertTrue(Math.abs(c.getZ()-rig.origin().z)<1e-6&&!ReworkControl.moving(c),"斥 drifted sideways or never finished");
            h.succeed();
        }finally{cleanup(rig);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void push_stops_at_a_wall_and_discards_the_rest(GameTestHelper h){
        Rig rig=rig(h,2);Cow c=cow(rig,3,0,0);stone(rig,5,0,0);stone(rig,5,1,0);var effect=effect("附斥");double x0=c.getX();
        h.assertTrue(ReworkControl.apply(rig.player(),effect,c,effect.output().ledgerBudget(),null,new ReworkControl.Permits(),now(h))==ReworkControl.Outcome.APPLIED,"斥 did not land");
        h.runAfterDelay(30,()->{try{
            double moved=c.getX()-x0;
            h.assertTrue(moved>.9&&moved<1.06&&!ReworkControl.moving(c),"Wall did not stop 斥: "+moved);
            h.assertTrue(c.getBoundingBox().maxX<=rig.base().getX()+5+1e-6,"斥 entered the wall");
            h.succeed();
        }finally{cleanup(rig);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=30)
    public static void blocked_push_takes_no_dr_permit(GameTestHelper h){
        Rig rig=rig(h,3);Cow c=cow(rig,3,0,0);stone(rig,4,0,0);stone(rig,4,1,0);var effect=effect("附斥");
        try{
            var out=ReworkControl.apply(rig.player(),effect,c,effect.output().ledgerBudget(),null,new ReworkControl.Permits(),now(h));
            h.assertTrue(out==ReworkControl.Outcome.RESISTED,"Blocked 斥 reported "+out);
            h.assertTrue(!state(c).contains("Count")&&!state(c).getBoolean("HasWindow"),"Control that never arrived took a DR permit");
            h.assertTrue(ReworkControl.preview(new ReworkControl.Permits(),c,now(h)).factor()==1,"Next permit is not full strength");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void pull_moves_toward_caster_and_stops_at_standoff(GameTestHelper h){
        Rig rig=rig(h,4);Cow c=cow(rig,3,0,0);var effect=effect("附牵");
        h.assertTrue(ReworkControl.apply(rig.player(),effect,c,effect.output().ledgerBudget(),null,new ReworkControl.Permits(),now(h))==ReworkControl.Outcome.APPLIED,"牵 did not land");
        h.runAfterDelay(30,()->{try{
            double gap=Math.hypot(c.getX()-rig.player().getX(),c.getZ()-rig.player().getZ());
            close(h,gap,ReworkControl.PULL_STANDOFF,"牵 did not stop at the standoff");
            h.assertTrue(!ReworkControl.moving(c),"牵 never finished");
            h.succeed();
        }finally{cleanup(rig);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=30)
    public static void press_moves_down_within_cap_and_slows(GameTestHelper h){
        Rig rig=rig(h,5);Cow c=cow(rig,3,0,0);var effect=effect("附压");double y0=c.getY();
        try{
            double down=0;for(var comp:effect.output().components())if(comp.id().equals("downward"))down=num(comp.usable());
            h.assertTrue(effect.output().components().size()==2&&down>0,"压 components wrong");
            h.assertTrue(ReworkControl.apply(rig.player(),effect,c,effect.output().ledgerBudget(),null,new ReworkControl.Permits(),now(h))==ReworkControl.Outcome.APPLIED,"压 did not land");
            close(h,y0-c.getY(),Math.min(ReworkControl.MAX_DOWNWARD_PER_TARGET,down),"压 downward distance");
            double s=slot(c,"Slow").getDouble("Strength");
            h.assertTrue(s>0&&s<=.35+1e-9,"压 slow strength out of range: "+s);
            h.succeed();
        }finally{cleanup(rig);}
    }

    // ---------- executors ----------

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void attached_bind_pays_once_and_applies_slow(GameTestHelper h){
        Rig rig=rig(h,6);Cow c=cow(rig,3,0,0);
        var cast=ReworkDirectCasts.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("附缚"),c,DIRECT);
        if(cast==null){cleanup(rig);h.fail("附缚 failed admission");return;}
        h.runAfterDelay(cast.session().readyTick()-ReworkServerSessions.clock(rig.player()),()->{try{
            var result=ReworkDirectCasts.execute(cast);
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED,"附缚 status "+result.status());
            h.assertTrue(state(c).contains("Slow")&&c.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(ReworkControl.SLOW_ID)!=null,"附缚 left no slow");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"附缚 was free");
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.REPLAY&&state(c).getInt("Count")==1,"附缚 replayed / took a second permit");
            h.succeed();
        }finally{cleanup(rig);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void projected_push_follows_the_carrier_flight(GameTestHelper h){
        Rig rig=rig(h,7);Cow c=cow(rig,0,0,4);aim(rig,c.getBoundingBox().getCenter());double z0=c.getZ(),x0=c.getX();
        var cast=ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("投斥"),PROJECT);
        if(cast==null){cleanup(rig);h.fail("投斥 failed admission");return;}
        // The carrier leaves the right-hand wand outlet toward the crosshair, so its flight is not parallel to z.
        var exit=ReworkWandExit.exit(rig.player(),InteractionHand.MAIN_HAND,ReworkWorldAmounts.hp(cast.plan().effects().get(0).spatial().range()));
        Vec3 fly=new Vec3(exit.direction().x,0,exit.direction().z).normalize();
        for(int i=1;i<=40;i++)h.runAfterDelay(i,()->{if(!rig.player().isRemoved())ReworkProjectiles.tick(rig.player());});
        h.runAfterDelay(41,()->{try{
            h.assertTrue(cast.done()&&cast.launchedCarriers()==1,"投斥 carrier did not finish");
            double dx=c.getX()-x0,dz=c.getZ()-z0,along=dx*fly.x+dz*fly.z,side=Math.abs(dx*fly.z-dz*fly.x);
            h.assertTrue(along>1&&side<.05,"push not along the carrier flight: along="+along+" side="+side+" fly="+fly);
            h.assertTrue(Math.hypot(dx,dz)<=ReworkControl.MAX_DISPLACEMENT_PER_TARGET+1e-6,"push exceeded the 4 block cap: "+Math.hypot(dx,dz));
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"Launch was not prepaid");
            h.succeed();
        }finally{cleanup(rig);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void out_of_scope_control_plans_are_refused_before_payment(GameTestHelper h){
        Rig rig=rig(h,8);Cow c=cow(rig,3,0,0);
        try{
            long intent=1;
            // ASCII case index in messages: the Windows console garbles CJK in the test log.
            // 投断 is supported since the 断 batch (2026-11-27) and resists at contact (ReworkSeverSealGameTests);
            // 附断 on this cow still refuses before payment because nothing on it is removable (Q1=A).
            var projected=List.of("投缚叉","投缚散","投缚贯","投缚重","投牵散","投封叉","投封散","投封贯","投封重");
            for(int i=0;i<projected.size();i++)
                h.assertTrue(project(rig,intent++,projected.get(i))==null,"Out-of-scope projected plan admitted: P"+i+" (0=fork 1=scatter 2=pierce 3=weight 4=pull+scatter 5=seal+fork 6=seal+scatter 7=seal+pierce 8=seal+weight)");
            var attached=List.of("附断","附封");
            for(int i=0;i<attached.size();i++)
                h.assertTrue(direct(rig,intent++,attached.get(i),c)==null,"Out-of-scope attached plan admitted: A"+i+" (0=sever on a body with nothing removable 1=seal)");
            h.assertTrue(!MagicStates.state(rig.player()).reworkSessions().busy(),"Refused plan left a session");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"Refused plan paid");
            h.assertTrue(!c.getPersistentData().contains(ReworkControl.KEY),"Refused plan touched the target");
            h.succeed();
        }finally{cleanup(rig);}
    }

    // ---------- fixtures ----------

    private static Object project(Rig rig,long intent,String text){
        try{return ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,intent,request(text),PROJECT);}catch(IllegalArgumentException e){return null;}
    }
    private static Object direct(Rig rig,long intent,String text,LivingEntity target){
        try{return ReworkDirectCasts.begin(rig.player(),InteractionHand.MAIN_HAND,intent,request(text),target,DIRECT);}catch(IllegalArgumentException e){return null;}
    }
    private static ReworkCompiledPlan.Effect effect(String text){return ReworkPlanCompiler.compile(request(text)).effects().get(0);}
    private static ReworkPlanCompiler.Request request(String text){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static long now(GameTestHelper h){return h.getLevel().getServer().overworld().getGameTime();}
    private static CompoundTag state(LivingEntity e){return e.getPersistentData().getCompound(ReworkControl.KEY);}
    private static CompoundTag slot(LivingEntity e,String key){return state(e).getCompound(key);}
    private static double num(ExactValue v){
        return new java.math.BigDecimal(v.numerator()).divide(new java.math.BigDecimal(v.denominator()),java.math.MathContext.DECIMAL64).doubleValue();
    }
    /** A cow that is never added to the level: attributes and persistent data only. */
    private static Cow loose(GameTestHelper h){Cow c=EntityType.COW.create(h.getLevel());c.setNoAi(true);return c;}
    private static Rig rig(GameTestHelper h,int lane){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-control"));
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-3;x<=8;x++)for(int z=-4;z<=10;z++)surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        int safeY=Math.max(anchor.getY()+40,surface+6)+lane*8; // Clamp first, then offset.
        BlockPos base=new BlockPos(anchor.getX(),safeY,anchor.getZ());
        Vec3 origin=Vec3.atBottomCenterOf(base);p.moveTo(origin.x,origin.y,origin.z,0,0);
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        return new Rig(p,wand,origin,base,new ArrayList<>(),new ArrayList<>());
    }
    private static Cow cow(Rig rig,double dx,double dy,double dz){
        var level=rig.player().serverLevel();Cow cow=EntityType.COW.create(level);Vec3 at=rig.origin().add(dx,dy,dz);
        cow.moveTo(at.x,at.y,at.z,0,0);cow.setNoAi(true);cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);cow.setHealth(100);
        level.addFreshEntity(cow);rig.entities().add(cow);return cow;
    }
    private static void stone(Rig rig,int dx,int dy,int dz){
        BlockPos pos=rig.base().offset(dx,dy,dz);rig.player().serverLevel().setBlock(pos,Blocks.STONE.defaultBlockState(),3);rig.blocks().add(pos);
    }
    private static void aim(Rig rig,Vec3 point){
        var p=rig.player();Vec3 d=point.subtract(p.getEyePosition());double flat=Math.sqrt(d.x*d.x+d.z*d.z);
        float yaw=(float)(Mth.atan2(d.z,d.x)*(180/Math.PI))-90f,pitch=(float)-(Mth.atan2(d.y,flat)*(180/Math.PI));
        p.setYRot(yaw);p.setXRot(pitch);p.yRotO=yaw;p.xRotO=pitch;
        p.setYHeadRot(yaw);p.yHeadRotO=yaw;p.yBodyRot=yaw;p.yBodyRotO=yaw;
    }
    private static void cleanup(Rig rig){
        ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.BINDING_INVALID);
        rig.player().removeAllEffects();rig.player().discard();
        rig.entities().forEach(e->{if(e instanceof LivingEntity l)ReworkControl.forget(l);e.discard();});
        for(BlockPos pos:rig.blocks())rig.player().serverLevel().setBlock(pos,Blocks.AIR.defaultBlockState(),3);
    }
    private static void close(GameTestHelper h,double actual,double expected,String reason){
        h.assertTrue(Math.abs(actual-expected)<.01,reason+": "+actual+" != "+expected);
    }
}
