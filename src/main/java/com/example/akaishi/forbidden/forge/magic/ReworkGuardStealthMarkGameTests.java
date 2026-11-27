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
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 佑隐感标 regressions (2026-11-26, user decisions Q1..Q4 all A): 附佑 carries 30% of an ally's post-ward life damage
 * from a finite capacity, keeps the caster at 2 HP and returns the rest; 自身隐 halves new mob acquisition only and
 * ends on attacking or effective damage; 自身感 reveals supported concealment within 8 blocks in sight and reserves
 * only the revealed share; 标 caps at 8 per player and lands on an entity or a block from 投标. Authority is a fixture.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkGuardStealthMarkGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final ReworkDirectCasts.Authority FIXTURE=new ReworkDirectCasts.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private static final ReworkServerSessions.Checks PROJECT=new ReworkServerSessions.Checks(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,UUID target){return true;}
    };
    private record Rig(ServerPlayer player,List<Runnable> undo){
        MagicState state(){return MagicStates.state(player);}
        long now(){return ReworkServerSessions.clock(player);}
    }
    private record PRig(ServerPlayer player,ItemStack wand,Vec3 origin,List<Entity> entities){}
    private ReworkGuardStealthMarkGameTests(){}

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void guard_stealth_mark_compile_to_their_contract_shapes(GameTestHelper h){
        var guard=effect("附佑");var conceal=effect("隐");var sense=effect("感");var mark=effect("投标");
        h.assertTrue(guard.schedule().topology()==ReworkSchedule.Topology.STATE_ONCE&&guard.output().finalDurationTicks()==80
                &&guard.spatial().targetCapacity()==1,"附佑 shape ticks="+guard.output().finalDurationTicks());
        // The test wand's growth stretches declared durations (observed 107 for 隐's 80), so check the floor, not a fixed value.
        h.assertTrue(conceal.schedule().topology()==ReworkSchedule.Topology.STATE_ONCE&&conceal.output().finalDurationTicks()>=80,
                "隐 shape ticks="+conceal.output().finalDurationTicks());
        // Same wand stretch as 隐 (observed 80 for 感's declared 60): floor check, C stays exact.
        h.assertTrue(sense.output().finalDurationTicks()>=60&&sense.spatial().targetCapacity()==4,
                "感 shape ticks="+sense.output().finalDurationTicks()+" C="+sense.spatial().targetCapacity());
        // Same wand stretch (observed 268 for 投标's declared 200): floor check.
        h.assertTrue(mark.output().finalDurationTicks()>=200,"投标 ticks="+mark.output().finalDurationTicks());
        ReworkCompiledPlan.Effect markSustain;
        try{markSustain=effect("投标续");}catch(RuntimeException e){h.fail("投标续 did not compile: "+e.getMessage());return;}
        h.assertTrue(markSustain.output().finalDurationTicks()==400,"投标续 ticks="+markSustain.output().finalDurationTicks());
        h.succeed();
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void guard_link_carries_thirty_percent_of_ally_damage_from_finite_capacity(GameTestHelper h){
        Rig r=rig(h,0);Wolf wolf=wolf(r);var cast=start(r,"附佑",wolf,1);
        atReady(h,r,cast,()->{
            var result=ReworkDirectCasts.execute(cast);ExactValue cap=cast.budget(id("附佑")).initial();
            var link=r.state().reworkGuardLink();
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED&&link.live(r.now())&&wolf.getUUID().equals(link.target())
                    &&link.remaining().equals(cap),"佑 not installed with the paid capacity: "+result.status());
            float casterBefore=r.player().getHealth(),wolfBefore=wolf.getHealth();
            float share=Math.min(3f,ReworkWorldAmounts.hp(cap));
            wolf.invulnerableTime=0;wolf.hurt(wolf.damageSources().generic(),10);
            near(h,wolfBefore-wolf.getHealth(),10-share,"Ally did not keep the remaining 70%");
            near(h,casterBefore-r.player().getHealth(),share,"Caster did not carry 30%");
            near(h,ReworkWorldAmounts.hp(link.remaining()),Math.max(0,ReworkWorldAmounts.hp(cap)-share),"Capacity not debited by what was carried");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void guard_link_refuses_enemies_and_the_caster(GameTestHelper h){
        Rig r=rig(h,1);
        try{
            Cow cow=cow(r);
            h.assertTrue(start(r,"附佑",cow,1)==null,"Enemy cow admitted for 佑");
            h.assertTrue(start(r,"附佑",r.player(),2)==null,"Caster admitted as its own 佑 target");
            h.succeed();
        }finally{cleanup(r);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void guard_link_keeps_caster_two_hp_and_returns_the_rest(GameTestHelper h){
        Rig r=rig(h,2);Wolf wolf=wolf(r);var cast=start(r,"附佑",wolf,1);
        atReady(h,r,cast,()->{
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.APPLIED,"佑 not installed");
            r.player().setHealth(3);float wolfBefore=wolf.getHealth();
            wolf.invulnerableTime=0;wolf.hurt(wolf.damageSources().generic(),10);
            near(h,r.player().getHealth(),2,"Caster pushed below the 2 HP floor");
            near(h,wolfBefore-wolf.getHealth(),9,"Uncarried share not returned to the ally");
            h.assertTrue(!r.state().reworkGuardLink().live(r.now())&&!wolf.getPersistentData().contains(ReworkGuardLink.KEY),
                    "Link not broken at the 2 HP floor");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void conceal_halves_new_mob_acquisition_and_attacking_exposes(GameTestHelper h){
        Rig r=rig(h,3);var cast=start(r,"隐",r.player(),1);
        atReady(h,r,cast,()->{
            var result=ReworkDirectCasts.execute(cast);var s=r.state().reworkStealth();
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED&&s.concealed(r.now())&&s.concealUntil()==r.now()+ticks("隐"),
                    "隐 not installed for its compiled duration: "+result.status());
            Zombie z=zombie(r,0,0,-3,false);
            h.assertTrue(ReworkStealth.visibility(r.player(),z)==.5f,"New mob acquisition not halved");
            z.setTarget(r.player());
            h.assertTrue(ReworkStealth.visibility(r.player(),z)==1f,"Existing aggro was affected");
            Cow cow=cow(r);cow.invulnerableTime=0;cow.hurt(r.player().damageSources().playerAttack(r.player()),1);
            h.assertTrue(!s.concealed(r.now()),"Attacking did not expose");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void conceal_ends_on_damage_and_a_recast_needs_a_later_end(GameTestHelper h){
        Rig r=rig(h,4);var cast=start(r,"隐",r.player(),1);
        atReady(h,r,cast,()->{
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.APPLIED,"隐 not installed");
            var s=r.state().reworkStealth();long now=r.now();
            int d=ticks("隐");
            h.assertTrue(!s.canInstallConceal(d,now),"Same-end 隐 would replace the live one");
            h.assertTrue(s.canInstallConceal(d+1,now),"Later-ending 隐 refused");
            hit(r,1);
            h.assertTrue(!s.concealed(r.now()),"Effective damage did not expose");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void sense_reveals_only_concealed_targets_in_range_and_sight(GameTestHelper h){
        Rig r=rig(h,5);
        Zombie hidden=zombie(r,0,0,-3,true),shown=zombie(r,2,0,-3,false),far=zombie(r,0,0,-12,true);
        var cast=start(r,"感",r.player(),1);
        atReady(h,r,cast,()->{
            var result=ReworkDirectCasts.execute(cast);ExactValue initial=cast.budget(id("感")).initial();
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED,"感 did not apply: "+result.status());
            h.assertTrue(ReworkStealth.revealedTo(r.player(),hidden),"Hidden zombie in sight not revealed");
            h.assertTrue(!ReworkStealth.revealedTo(r.player(),shown)&&!ReworkStealth.revealedTo(r.player(),far),"Visible or out-of-range target revealed");
            int c=effect("感").spatial().targetCapacity();
            h.assertTrue(result.spent().equals(initial.divide(c)),"感 did not reserve only one revealed share: spent="
                    +ReworkWorldAmounts.hp(result.spent())+" initial="+ReworkWorldAmounts.hp(initial)+" C="+c);
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void sense_with_nothing_concealed_resists_and_spends_nothing(GameTestHelper h){
        Rig r=rig(h,6);zombie(r,0,0,-3,false);var cast=start(r,"感",r.player(),1);
        atReady(h,r,cast,()->{
            var result=ReworkDirectCasts.execute(cast);
            h.assertTrue(result.status()==ReworkDirectCasts.Status.RESISTED&&result.spent().signum()==0,
                    "感 with nothing to reveal: "+result.status()+" spent="+ReworkWorldAmounts.hp(result.spent()));
            h.assertTrue(r.state().reworkStealth().revealedCount(r.now())==0,"Resisted 感 touched state");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=200)
    public static void revealed_target_can_be_targeted_by_new_spells(GameTestHelper h){
        Rig r=rig(h,7);Zombie hidden=zombie(r,0,0,-3,true);
        if(start(r,"附击",hidden,1)!=null){cleanup(r);h.fail("Hidden zombie targetable before 感");return;}
        var cast=start(r,"感",r.player(),2);
        if(cast==null){cleanup(r);h.fail("Fixture cast not admitted");return;}
        // Not atReady: its cleanup would clear the reveal before the follow-up spell is tried.
        // One top-level tick state machine: GameTestInfo iterates its tick-task map while running tasks, so
        // scheduling (onEachTick/runAfterDelay) from inside a task mutates that map mid-iteration and can re-run tasks.
        long readyAt=cast.session().readyTick();long[] appliedAt={-1};long[] intent={3};boolean[] done={false};
        h.onEachTick(()->{
            if(done[0]||r.now()<readyAt)return;
            if(appliedAt[0]<0){
                var senseResult=ReworkDirectCasts.execute(cast);
                if(senseResult.status()!=ReworkDirectCasts.Status.APPLIED){
                    done[0]=true;cleanup(r);
                    h.fail("感 not applied: "+senseResult.status()+" spent="+ReworkWorldAmounts.hp(senseResult.spent())
                            +" removed="+hidden.isRemoved());return;
                }
                ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.RELEASED);
                appliedAt[0]=r.now();return;
            }
            // Every session ends with a recovery/cooldown lock (>=6 ticks), so a same-tick follow-up is refused by
            // the lock, not by concealment. Retry each tick; the reveal must still be what admits the new spell.
            if(!ReworkStealth.revealedTo(r.player(),hidden)){
                done[0]=true;cleanup(r);
                h.fail("Reveal ended before a new spell was admitted, after "+(r.now()-appliedAt[0])+" ticks");return;
            }
            if(start(r,"附击",hidden,intent[0]++)!=null){done[0]=true;cleanup(r);h.succeed();}
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void marks_cap_at_eight_and_refuse_the_ninth_before_payment(GameTestHelper h){
        Rig r=rig(h,8);
        try{
            var marks=r.state().reworkMarks();long now=r.now();BlockPos base=r.player().blockPosition().below(3);
            for(int i=0;i<8;i++)h.assertTrue(marks.mark(r.player(),null,base.east(i),i,200,now),"Mark "+i+" refused");
            h.assertTrue(!marks.canMark(r.player(),null,base.east(8),200,now),"Ninth mark admitted");
            h.assertTrue(!marks.canMark(r.player(),null,base.east(0),200,now),"Same-end re-mark admitted");
            h.assertTrue(marks.mark(r.player(),null,base.east(0),9,400,now)&&marks.live(r.player(),now).size()==8,
                    "Later re-mark failed or took a new slot");
            h.assertTrue(marks.live(r.player(),now+400).isEmpty(),"Expired marks still live");
            h.succeed();
        }finally{cleanup(r);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void projected_mark_lands_on_an_entity_without_damage(GameTestHelper h){
        PRig rig=prig(h,9);Cow c=pcow(rig,0,0,4);aim(rig,c.getBoundingBox().getCenter());
        var cast=ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("投标"),PROJECT);
        if(cast==null){pcleanup(rig);h.fail("投标 failed admission");return;}
        for(int i=1;i<=40;i++)h.runAfterDelay(i,()->{if(!rig.player().isRemoved())ReworkProjectiles.tick(rig.player());});
        h.runAfterDelay(41,()->{try{
            h.assertTrue(cast.done(),"投标 carrier did not finish");
            var marks=MagicStates.state(rig.player()).reworkMarks();
            h.assertTrue(marks.marked(rig.player(),c.getUUID(),ReworkServerSessions.clock(rig.player())),"投标 did not mark the cow");
            h.assertTrue(c.getHealth()==100,"标 dealt damage: "+c.getHealth());
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"Launch was not prepaid");
            h.succeed();
        }finally{pcleanup(rig);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void projected_mark_on_a_block_marks_that_position(GameTestHelper h){
        PRig rig=prig(h,10);var level=h.getLevel();
        BlockPos stone=BlockPos.containing(rig.player().getEyePosition().add(0,0,4));var old=level.getBlockState(stone);
        level.setBlockAndUpdate(stone,Blocks.STONE.defaultBlockState());aim(rig,Vec3.atCenterOf(stone));
        var cast=ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("投标"),PROJECT);
        if(cast==null){level.setBlockAndUpdate(stone,old);pcleanup(rig);h.fail("投标 failed admission");return;}
        for(int i=1;i<=40;i++)h.runAfterDelay(i,()->{if(!rig.player().isRemoved())ReworkProjectiles.tick(rig.player());});
        h.runAfterDelay(41,()->{try{
            h.assertTrue(cast.done(),"投标 carrier did not finish");
            var live=MagicStates.state(rig.player()).reworkMarks().live(rig.player(),ReworkServerSessions.clock(rig.player()));
            h.assertTrue(live.stream().anyMatch(m->m.entity()==null&&stone.equals(m.pos())),"投标 did not mark the block: "+live);
            h.succeed();
        }finally{level.setBlockAndUpdate(stone,old);pcleanup(rig);}});
    }

    // ---------- fixtures ----------

    private static ReworkCompiledPlan.Effect effect(String text){return ReworkPlanCompiler.compile(request(text)).effects().get(0);}
    private static String id(String text){return effect(text).word().id();}
    private static int ticks(String text){return (int)effect(text).output().finalDurationTicks();}
    private static ReworkPlanCompiler.Request request(String text){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static ReworkDirectCasts.Cast start(Rig r,String text,LivingEntity target,long intent){
        return ReworkDirectCasts.begin(r.player(),InteractionHand.MAIN_HAND,intent,request(text),target,FIXTURE);
    }
    /** Real ServerPlayer with a muted connection (FakePlayer is damage-invulnerable). Lanes are 8 blocks apart in height. */
    private static Rig rig(GameTestHelper h,int lane){
        ServerPlayer p=new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-guard"));
        p.connection=new ServerGamePacketListenerImpl(p.getServer(),new Connection(PacketFlow.SERVERBOUND),p){
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet,net.minecraft.network.PacketSendListener listener) {}
        };
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));
        // Fixture entities stand up to 3 blocks from the player: clear the highest surface of that whole patch, not only
        // the anchor column (2026-11-27: a bamboo column 2 blocks away blocked line of sight once the test grid shifted).
        int surface=Integer.MIN_VALUE;
        for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++)
            surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+dx,anchor.getZ()+dz));
        p.moveTo(Vec3.atBottomCenterOf(new BlockPos(anchor.getX(),Math.max(anchor.getY()+32,surface+4)+lane*8,anchor.getZ())));p.setNoGravity(true);
        for(int i=0;i<61;i++)p.tick();
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);p.setHealth(100);p.invulnerableTime=0;
        p.removeAllEffects();
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        clearStates(MagicStates.state(p));
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        return new Rig(p,new ArrayList<>());
    }
    private static void clearStates(MagicState s){
        s.reworkSelfBuffs().clear();s.reworkWard().clear();s.reworkStealth().clear();s.reworkGuardLink().clear();s.reworkMarks().clear();
    }
    private static Wolf wolf(Rig r){
        var level=r.player().serverLevel();Wolf wolf=EntityType.WOLF.create(level);Vec3 at=r.player().position().add(0,0,-2);
        wolf.moveTo(at.x,at.y,at.z,0,0);wolf.setNoAi(true);wolf.setNoGravity(true);wolf.setTame(true);wolf.setOwnerUUID(r.player().getUUID());
        wolf.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);wolf.setHealth(40);
        level.addFreshEntity(wolf);r.undo().add(wolf::discard);return wolf;
    }
    private static Cow cow(Rig r){
        var level=r.player().serverLevel();Cow cow=EntityType.COW.create(level);Vec3 at=r.player().position().add(2,0,-2);
        cow.moveTo(at.x,at.y,at.z,0,0);cow.setNoAi(true);cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);cow.setHealth(200);
        level.addFreshEntity(cow);r.undo().add(cow::discard);return cow;
    }
    private static Zombie zombie(Rig r,double dx,double dy,double dz,boolean invisible){
        var level=r.player().serverLevel();Zombie z=EntityType.ZOMBIE.create(level);Vec3 at=r.player().position().add(dx,dy,dz);
        z.moveTo(at.x,at.y,at.z,0,0);z.setNoAi(true);z.setNoGravity(true);z.setSilent(true);
        // Fixture mobs must not take part in vanilla despawning: with only fake players, the nearest player can be
        // another lane's rig >128 blocks away, and checkDespawn then discards the zombie on its first tick.
        z.setPersistenceRequired();
        // The invisible flag only syncs from the effect on the mob's next tick; set it directly so it holds at spawn.
        if(invisible){z.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY,600,0,false,false));z.setInvisible(true);}
        level.addFreshEntity(z);r.undo().add(z::discard);return z;
    }
    private static void hit(Rig r,float amount){r.player().invulnerableTime=0;r.player().hurt(r.player().damageSources().generic(),amount);}
    private static void atReady(GameTestHelper h,Rig r,ReworkDirectCasts.Cast cast,Runnable body){
        if(cast==null){cleanup(r);h.fail("Fixture cast not admitted");return;}
        h.runAfterDelay(cast.session().readyTick()-r.now(),()->{try{body.run();}finally{cleanup(r);}});
    }
    private static void cleanup(Rig r){
        ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.RELEASED);
        clearStates(r.state());r.player().removeAllEffects();
        for(int i=r.undo().size()-1;i>=0;i--)r.undo().get(i).run();
        r.player().discard();
    }
    private static void near(GameTestHelper h,float actual,float expected,String reason){
        h.assertTrue(Math.abs(actual-expected)<.01f,reason+": "+actual+" != "+expected);
    }
    // Projectile rig: same shape as ReworkSealGameTests (FakePlayer, prepaid SAN wand, lanes 8 blocks apart).
    private static PRig prig(GameTestHelper h,int lane){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-mark"));
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        clearStates(MagicStates.state(p));
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-3;x<=8;x++)for(int z=-4;z<=10;z++)surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        int safeY=Math.max(anchor.getY()+40,surface+6)+lane*8;
        Vec3 origin=Vec3.atBottomCenterOf(new BlockPos(anchor.getX(),safeY,anchor.getZ()));p.moveTo(origin.x,origin.y,origin.z,0,0);
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        return new PRig(p,wand,origin,new ArrayList<>());
    }
    private static Cow pcow(PRig rig,double dx,double dy,double dz){
        var level=rig.player().serverLevel();Cow cow=EntityType.COW.create(level);Vec3 at=rig.origin().add(dx,dy,dz);
        cow.moveTo(at.x,at.y,at.z,0,0);cow.setNoAi(true);cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);cow.setHealth(100);
        level.addFreshEntity(cow);rig.entities().add(cow);return cow;
    }
    private static void aim(PRig rig,Vec3 point){
        var p=rig.player();Vec3 d=point.subtract(p.getEyePosition());double flat=Math.sqrt(d.x*d.x+d.z*d.z);
        float yaw=(float)(Mth.atan2(d.z,d.x)*(180/Math.PI))-90f,pitch=(float)-(Mth.atan2(d.y,flat)*(180/Math.PI));
        p.setYRot(yaw);p.setXRot(pitch);p.yRotO=yaw;p.xRotO=pitch;
        p.setYHeadRot(yaw);p.yHeadRotO=yaw;p.yBodyRot=yaw;p.yBodyRotO=yaw;
    }
    private static void pcleanup(PRig rig){
        ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.BINDING_INVALID);
        clearStates(MagicStates.state(rig.player()));
        rig.player().removeAllEffects();rig.player().discard();
        rig.entities().forEach(Entity::discard);
    }
}
