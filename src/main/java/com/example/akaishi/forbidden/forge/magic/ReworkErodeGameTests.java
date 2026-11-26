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
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
 * 蚀 batch regressions (2026-11-26): 投蚀 single target. One contact commits B once and attaches one state that deals
 * B/4 at t=0/20/40/60 and expires at 80; 20% heal suppression that never stacks; one instance per caster (stronger
 * replaces, weaker resisted), at most 3 casters per target; reload skips missed pulses (D11); out-of-scope plans are
 * refused before payment. Added cows are ticked by the server, which drives ReworkErode.tick via LivingTickEvent.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkErodeGameTests {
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
    private ReworkErodeGameTests(){}

    @GameTest(template="brewing_empty",timeoutTicks=120)
    public static void erode_deals_a_quarter_every_twenty_ticks_then_expires(GameTestHelper h){
        Rig rig=rig(h,0);Cow c=cow(rig,3,0,0);var effect=effect("投蚀");
        float total=ReworkWorldAmounts.hp(effect.output().ledgerBudget()),pulse=total/4;
        h.assertTrue(effect.schedule().topology()==ReworkSchedule.Topology.ERODE&&effect.schedule().windowTicks()==80
                &&effect.schedule().pulses().size()==4,"投蚀 did not compile to the 80 tick / 4 pulse erode table");
        h.assertTrue(ReworkErode.attach(UUID.randomUUID(),null,c,effect.output().ledgerBudget(),ink(effect),80,now(h))==ReworkErode.Outcome.APPLIED,"Erode refused");
        close(h,100-c.getHealth(),pulse,"Pulse 0 is not B/4 at t=0");
        h.runAfterDelay(10,()->close(h,100-c.getHealth(),pulse,"An extra pulse ran before t=20"));
        h.runAfterDelay(30,()->close(h,100-c.getHealth(),2*pulse,"Pulse 1 missing at t=20"));
        h.runAfterDelay(70,()->close(h,100-c.getHealth(),4*pulse,"Four pulses did not sum to B by t=60"));
        h.runAfterDelay(90,()->{try{
            close(h,100-c.getHealth(),total,"Erode dealt more than B");
            h.assertTrue(!c.getPersistentData().contains(ReworkErode.KEY),"Expired erode state kept");
            close(h,ReworkErode.healFactor(c),1,"Expired erode still suppresses healing");
            h.succeed();
        }finally{cleanup(rig);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void heal_is_suppressed_twenty_percent_and_never_stacks(GameTestHelper h){
        Rig rig=rig(h,1);Cow c=cow(rig,3,0,0);var effect=effect("投蚀");long now=now(h);
        try{
            c.setHealth(50);c.heal(10);close(h,c.getHealth(),60,"Fixture premise: unsuppressed heal");
            for(int i=0;i<3;i++)ReworkErode.attach(UUID.randomUUID(),null,c,ExactValue.of(4),ink(effect),80,now);
            h.assertTrue(ReworkErode.instanceCount(c,now)==3,"Three casters did not each keep an instance");
            c.setHealth(50);c.heal(10);
            close(h,c.getHealth(),58,"Heal not suppressed by exactly 20% (layers multiplied?)");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void one_instance_per_caster_and_three_per_target(GameTestHelper h){
        Rig rig=rig(h,2);Cow c=cow(rig,3,0,0);var effect=effect("投蚀");long now=now(h);String ink=ink(effect);UUID a=UUID.randomUUID();
        try{
            h.assertTrue(ReworkErode.attach(a,null,c,ExactValue.of(8),ink,80,now)==ReworkErode.Outcome.APPLIED,"First erode refused");
            float hp=c.getHealth();
            h.assertTrue(ReworkErode.preview(a,c,4,now)==ReworkErode.Outcome.RESISTED
                    &&ReworkErode.attach(a,null,c,ExactValue.of(4),ink,80,now)==ReworkErode.Outcome.RESISTED,"Weaker same-caster erode replaced the stronger one");
            close(h,c.getHealth(),hp,"Resisted erode still dealt damage");
            close(h,pulse(c,a),2,"Weaker erode changed the live instance");
            h.assertTrue(ReworkErode.attach(a,null,c,ExactValue.of(16),ink,80,now)==ReworkErode.Outcome.APPLIED,"Stronger same-caster erode refused");
            h.assertTrue(ReworkErode.instanceCount(c,now)==1,"Same caster stacked a second instance");close(h,pulse(c,a),4,"Stronger erode did not replace");
            ReworkErode.attach(UUID.randomUUID(),null,c,ExactValue.of(4),ink,80,now);ReworkErode.attach(UUID.randomUUID(),null,c,ExactValue.of(4),ink,80,now);
            h.assertTrue(ReworkErode.instanceCount(c,now)==3,"Different casters did not reach 3 instances");
            UUID fourth=UUID.randomUUID();hp=c.getHealth();
            h.assertTrue(ReworkErode.attach(fourth,null,c,ExactValue.of(40),ink,80,now)==ReworkErode.Outcome.RESISTED,"Fourth caster's erode admitted");
            h.assertTrue(ReworkErode.instanceCount(c,now)==3&&pulse(c,a)==4f,"Fourth erode removed someone else's instance");
            close(h,c.getHealth(),hp,"Fourth erode dealt damage");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void reload_skips_missed_pulses_without_catching_up(GameTestHelper h){
        long now=now(h);var effect=effect("投蚀");UUID owner=UUID.randomUUID();
        Cow a=loose(h);
        h.assertTrue(ReworkErode.attach(owner,null,a,ExactValue.of(8),ink(effect),80,now)==ReworkErode.Outcome.APPLIED,"Fixture erode refused");
        close(h,100-a.getHealth(),2,"Pulse 0");
        Cow b=EntityType.COW.create(h.getLevel());b.load(a.saveWithoutId(new CompoundTag()));
        h.assertTrue(b.getPersistentData().contains(ReworkErode.KEY,Tag.TAG_LIST),"Erode state did not persist");
        // Unloaded for 45 ticks: pulses 1 (t=20) and 2 (t=40) were missed; pulse 3 (t=60) is still in the future.
        inst(b).putLong("Start",now-45);inst(b).putLong("End",now+35);
        float before=b.getHealth();ReworkErode.tick(b);
        close(h,b.getHealth(),before,"Missed pulses were caught up after reload");
        h.assertTrue(inst(b).getInt("Next")==3,"Missed pulses were not consumed: next="+inst(b).getInt("Next"));
        inst(b).putLong("Start",now-60);ReworkErode.tick(b);
        close(h,before-b.getHealth(),2,"The still-future pulse did not run on time");
        inst(b).putLong("End",now);ReworkErode.tick(b);
        h.assertTrue(!b.getPersistentData().contains(ReworkErode.KEY),"Expired state rebuilt from its original lifetime");
        h.succeed();
    }

    @GameTest(template="brewing_empty",timeoutTicks=160)
    public static void projected_erode_commits_once_and_attaches_one_state(GameTestHelper h){
        Rig rig=rig(h,3);Cow c=cow(rig,0,0,4);aim(rig,c.getBoundingBox().getCenter());
        var cast=ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("投蚀"),PROJECT);
        if(cast==null){cleanup(rig);h.fail("投蚀 failed admission");return;}
        String id=cast.plan().effects().get(0).word().id();
        float total=ReworkWorldAmounts.hp(cast.plan().effects().get(0).output().ledgerBudget());
        for(int i=1;i<=40;i++)h.runAfterDelay(i,()->{if(!rig.player().isRemoved())ReworkProjectiles.tick(rig.player());});
        h.runAfterDelay(41,()->{
            h.assertTrue(cast.done()&&cast.launchedCarriers()==1,"投蚀 carrier did not finish");
            var budget=cast.budget(id);
            h.assertTrue(budget!=null&&budget.conserved()&&budget.committed().equals(budget.initial()),"Contact did not commit the whole B once: "+budget);
            h.assertTrue(ReworkErode.instanceCount(c,now(h))==1,"投蚀 did not attach exactly one state");
            h.assertTrue(100-c.getHealth()>=total/4-.01,"Pulse 0 did not land at contact");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"Launch was not prepaid");
        });
        h.runAfterDelay(41+90,()->{try{
            close(h,100-c.getHealth(),total,"投蚀 total is not B");
            h.assertTrue(!c.getPersistentData().contains(ReworkErode.KEY),"投蚀 state outlived its window");
            h.succeed();
        }finally{cleanup(rig);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void out_of_scope_erode_plans_are_refused_before_payment(GameTestHelper h){
        Rig rig=rig(h,4);Cow c=cow(rig,3,0,0);
        try{
            long intent=1;
            // ASCII case index in messages: the Windows console garbles CJK in the test log.
            var projected=List.of("投蚀叉","投蚀散","投蚀贯","投蚀重","投蚀连");
            for(int i=0;i<projected.size();i++)
                h.assertTrue(project(rig,intent++,projected.get(i))==null,"Out-of-scope projected erode admitted: P"+i+" (0=fork 1=scatter 2=pierce 3=weight 4=burst)");
            h.assertTrue(direct(rig,intent++,"附蚀",c)==null,"Attached erode admitted: no attach-side erode consumer yet");
            h.assertTrue(!MagicStates.state(rig.player()).reworkSessions().busy(),"Refused plan left a session");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"Refused plan paid");
            h.assertTrue(!c.getPersistentData().contains(ReworkErode.KEY),"Refused plan touched the target");
            h.succeed();
        }finally{cleanup(rig);}
    }

    // ---------- fixtures ----------

    private static Object project(Rig rig,long intent,String text){
        try{return ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,intent,request(text),PROJECT);}catch(RuntimeException e){return null;}
    }
    private static Object direct(Rig rig,long intent,String text,LivingEntity target){
        try{return ReworkDirectCasts.begin(rig.player(),InteractionHand.MAIN_HAND,intent,request(text),target,DIRECT);}catch(RuntimeException e){return null;}
    }
    private static ReworkCompiledPlan.Effect effect(String text){return ReworkPlanCompiler.compile(request(text)).effects().get(0);}
    private static String ink(ReworkCompiledPlan.Effect effect){return effect.context().wordInk().id();}
    private static ReworkPlanCompiler.Request request(String text){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static long now(GameTestHelper h){return h.getLevel().getServer().overworld().getGameTime();}
    private static CompoundTag inst(LivingEntity e){return e.getPersistentData().getList(ReworkErode.KEY,Tag.TAG_COMPOUND).getCompound(0);}
    private static float pulse(LivingEntity e,UUID owner){
        ListTag list=e.getPersistentData().getList(ReworkErode.KEY,Tag.TAG_COMPOUND);
        for(int i=0;i<list.size();i++)if(list.getCompound(i).getUUID("Owner").equals(owner))return list.getCompound(i).getFloat("Pulse");
        return -1;
    }
    /** A cow that is never added to the level: persistent data and direct ticks only. */
    private static Cow loose(GameTestHelper h){
        Cow c=EntityType.COW.create(h.getLevel());c.setNoAi(true);
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);c.setHealth(100);return c;
    }
    private static Rig rig(GameTestHelper h,int lane){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-erode"));
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-3;x<=8;x++)for(int z=-4;z<=10;z++)surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        int safeY=Math.max(anchor.getY()+40,surface+6)+lane*8; // Clamp first, then offset.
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
    private static void aim(Rig rig,Vec3 point){
        var p=rig.player();Vec3 d=point.subtract(p.getEyePosition());double flat=Math.sqrt(d.x*d.x+d.z*d.z);
        float yaw=(float)(Mth.atan2(d.z,d.x)*(180/Math.PI))-90f,pitch=(float)-(Mth.atan2(d.y,flat)*(180/Math.PI));
        p.setYRot(yaw);p.setXRot(pitch);p.yRotO=yaw;p.xRotO=pitch;
        p.setYHeadRot(yaw);p.yHeadRotO=yaw;p.yBodyRot=yaw;p.yBodyRotO=yaw;
    }
    private static void cleanup(Rig rig){
        ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.BINDING_INVALID);
        rig.player().removeAllEffects();rig.player().discard();
        rig.entities().forEach(Entity::discard);
    }
    private static void close(GameTestHelper h,double actual,double expected,String reason){
        h.assertTrue(Math.abs(actual-expected)<.01,reason+": "+actual+" != "+expected);
    }
}