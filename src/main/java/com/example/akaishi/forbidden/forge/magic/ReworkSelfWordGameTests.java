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
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 自身四词 regressions (2026-11-26, user decisions Q1=A Q2=A Q3=A): 强 finite extra-output pool on the caster's own
 * rework damage only; 反 25% stance mitigation, single melee counter, fixed 20 tick window; 净 vanilla priority table
 * reserving only used points; 折 horizontal safe move along yaw, stopping before walls. Authority is a test fixture.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkSelfWordGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final ReworkDirectCasts.Authority FIXTURE=new ReworkDirectCasts.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return target==p;}
    };
    private record Rig(ServerPlayer player,List<Runnable> undo){
        MagicState state(){return MagicStates.state(player);}
        ReworkSelfBuffs buffs(){return state().reworkSelfBuffs();}
        long now(){return ReworkServerSessions.clock(player);}
    }
    private ReworkSelfWordGameTests(){}

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void self_words_compile_to_their_contract_shapes(GameTestHelper h){
        var empower=plan("强").effects().get(0);var recoil=plan("反").effects().get(0);
        var cleanse=plan("净").effects().get(0);var shift=plan("折").effects().get(0);
        h.assertTrue(empower.schedule().topology()==ReworkSchedule.Topology.STATE_ONCE && empower.output().finalDurationTicks()==80,"强 shape");
        h.assertTrue(recoil.schedule().topology()==ReworkSchedule.Topology.STATE_ONCE && recoil.output().finalDurationTicks()==20
                && recoil.output().components().size()==2,"反 shape");
        h.assertTrue(cleanse.schedule().topology()==ReworkSchedule.Topology.ONCE && shift.schedule().topology()==ReworkSchedule.Topology.ONCE,"净/折 one-shot");
        h.assertTrue(shift.output().usableBudget().compareTo(ExactValue.of(8))<=0,"折 over 8 blocks");
        h.succeed();
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void empower_amplifies_only_own_rework_damage_from_finite_pool(GameTestHelper h){
        Rig r=rig(h);var cast=start(r,"强",1);
        atReady(h,r,cast,()->{
            var result=ReworkDirectCasts.execute(cast);ExactValue pool=cast.budget(id("强")).initial();
            var s=r.buffs().empower();
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED && s.active(r.now()) && s.remaining().equals(pool)
                    && s.expires()==r.now()+80,"强 not installed once with paid pool/80 ticks");
            Cow cow=cow(r);String ink=ReworkDamageTypes.INK_TYPES.keySet().iterator().next();
            var spell=ReworkDamageTypes.source(r.player().serverLevel(),r.player(),ink);
            float gain1=Math.min(1f,ReworkWorldAmounts.hp(pool));
            float before=cow.getHealth();cow.invulnerableTime=0;cow.hurt(spell,5);
            near(h,before-cow.getHealth(),5+gain1,"First rework hit not +min(20%,pool)");
            before=cow.getHealth();cow.invulnerableTime=0;cow.hurt(r.player().damageSources().playerAttack(r.player()),5);
            near(h,before-cow.getHealth(),5,"Native melee amplified");
            float left=ReworkWorldAmounts.hp(r.buffs().empower().remaining());
            near(h,left,ReworkWorldAmounts.hp(pool)-gain1,"Pool not debited by actual gain");
            before=cow.getHealth();cow.invulnerableTime=0;cow.hurt(spell,40);
            near(h,before-cow.getHealth(),40+Math.min(8f,left),"Second hit exceeded remaining pool");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void recoil_mitigates_quarter_and_counters_first_melee_once(GameTestHelper h){
        Rig r=rig(h);var server=h.getLevel().getServer();Difficulty previous=server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL,true);r.undo().add(()->server.setDifficulty(previous,true));
        var cast=start(r,"反",1);
        atReady(h,r,cast,()->{
            var result=ReworkDirectCasts.execute(cast);var s=r.buffs().recoil();
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED && s.active(r.now()) && s.expires()==r.now()+20
                    && s.counterReady() && s.counter().signum()>0,"反 stance not installed");
            float pool=ReworkWorldAmounts.hp(s.remaining());
            hit(r,4);near(h,100-r.player().getHealth(),4-Math.min(1f,pool),"Generic hit not reduced 25%");
            Zombie z=EntityType.ZOMBIE.create(h.getLevel());var at=r.player().position().add(1.5,0,0);
            z.moveTo(at.x,at.y,at.z,0,0);z.setNoAi(true);z.setNoGravity(true);h.getLevel().addFreshEntity(z);r.undo().add(z::discard);
            float zBefore=z.getHealth();
            r.player().invulnerableTime=0;r.player().hurt(r.player().damageSources().mobAttack(z),2);
            h.assertTrue(z.getHealth()<zBefore,"First melee not countered");
            h.assertTrue(!r.buffs().recoil().counterReady(),"Counter not consumed");
            float zAfter=z.getHealth();z.invulnerableTime=0;
            r.player().invulnerableTime=0;r.player().hurt(r.player().damageSources().mobAttack(z),2);
            near(h,z.getHealth(),zAfter,"Second melee countered again");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=90)
    public static void recoil_stance_ends_after_twenty_ticks(GameTestHelper h){
        Rig r=rig(h);var cast=start(r,"反",1);
        if(cast==null){cleanup(r);h.fail("反 not admitted");return;}
        h.runAfterDelay(cast.session().readyTick()-r.now(),()->{
            try{h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.APPLIED,"反 not applied");}
            catch(RuntimeException e){cleanup(r);throw e;}
            h.runAfterDelay(21,()->{
                try{hit(r,4);near(h,100-r.player().getHealth(),4,"Expired stance still mitigated");h.succeed();}
                finally{cleanup(r);}
            });
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void cleanse_removes_priority_table_and_reserves_used_points(GameTestHelper h){
        Rig r=rig(h);var p=r.player();
        p.addEffect(new MobEffectInstance(MobEffects.WITHER,400,0));p.addEffect(new MobEffectInstance(MobEffects.POISON,400,0));
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,400,1));p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,400,0));
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,400,0));
        var cast=start(r,"净",1);
        atReady(h,r,cast,()->{
            Map<MobEffect,Integer> before=new LinkedHashMap<>();
            for(var e:ReworkCleanse.PRIORITY){var i=p.getEffect(e);if(i!=null)before.put(e,i.getAmplifier());}
            var result=ReworkDirectCasts.execute(cast);
            ExactValue pool=cast.budget(id("净")).initial();
            // Independent oracle (not ReworkCleanse.plan): priority order, whole removals only, unaffordable skipped.
            ExactValue left=pool,cost=ExactValue.ZERO;Set<MobEffect> expected=new HashSet<>();
            for(var en:before.entrySet()){
                ExactValue c=ReworkCleanse.cost(en.getKey(),en.getValue());
                if(c.compareTo(left)<=0){left=left.subtract(c);cost=cost.add(c);expected.add(en.getKey());}
            }
            h.assertTrue(!expected.isEmpty(),"Fixture pool cannot remove anything");
            if(pool.compareTo(ExactValue.of(2))>=0)h.assertTrue(expected.contains(MobEffects.WITHER),"Wither not removed first");
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED && result.spent().equals(cost),"Spent is not the used points");
            for(var e:ReworkCleanse.PRIORITY)h.assertTrue(p.hasEffect(e)!=expected.contains(e),"Wrong removal set at "+e.getDescriptionId());
            h.assertTrue(p.hasEffect(MobEffects.MOVEMENT_SPEED),"Out-of-table effect removed");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void cleanse_with_nothing_removable_resists_and_spends_nothing(GameTestHelper h){
        Rig r=rig(h);r.player().addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,400,0));
        var cast=start(r,"净",1);
        atReady(h,r,cast,()->{
            var result=ReworkDirectCasts.execute(cast);
            h.assertTrue(result.status()==ReworkDirectCasts.Status.RESISTED && result.spent().signum()==0,"Empty cleanse reported success or spent");
            h.assertTrue(r.player().hasEffect(MobEffects.MOVEMENT_SPEED),"Out-of-table effect removed");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void shift_moves_horizontally_whatever_pitch(GameTestHelper h){
        Rig r=rig(h);var p=r.player();p.setYRot(0);p.setXRot(-60);corridor(h,r);
        var cast=start(r,"折",1);
        atReady(h,r,cast,()->{
            p.setYRot(0);p.setXRot(-60);Vec3 start=p.position();String diag=blockers(p);
            var result=ReworkDirectCasts.execute(cast);Vec3 to=p.position();
            ExactValue pool=cast.budget(id("折")).initial();
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED,"折 not applied");
            double expected=Math.min(32,Math.floor(ReworkWorldAmounts.hp(pool)*4+1e-6))/4;
            near(h,(float)(to.z-start.z),(float)expected,"Not the full horizontal distance along yaw (pool="+ReworkWorldAmounts.hp(pool)+" spent="+ReworkWorldAmounts.hp(result.spent())+" "+diag+")");
            near(h,(float)(to.x-start.x),0,"Sideways drift");near(h,(float)(to.y-start.y),0,"Pitch moved vertically");
            near(h,ReworkWorldAmounts.hp(result.spent()),(float)expected,"Spent is not the travelled distance");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void shift_stops_before_a_wall(GameTestHelper h){
        Rig r=rig(h);var p=r.player();p.setYRot(0);wall(h,r,2);
        var cast=start(r,"折",1);
        atReady(h,r,cast,()->{
            p.setYRot(0);Vec3 start=p.position();
            var result=ReworkDirectCasts.execute(cast);
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED,"折 near wall not applied");
            near(h,(float)(p.position().z-start.z),1,"Did not stop at the last legal quarter step before the wall");
            near(h,ReworkWorldAmounts.hp(result.spent()),1,"Spent is not the travelled distance");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void shift_against_a_wall_resists_and_spends_nothing(GameTestHelper h){
        Rig r=rig(h);var p=r.player();p.setYRot(0);wall(h,r,1);
        var cast=start(r,"折",1);
        atReady(h,r,cast,()->{
            p.setYRot(0);Vec3 start=p.position();
            var result=ReworkDirectCasts.execute(cast);
            h.assertTrue(result.status()==ReworkDirectCasts.Status.RESISTED && result.spent().signum()==0,"Blocked 折 moved or spent");
            h.assertTrue(p.position().distanceToSqr(start)<1e-6,"Blocked 折 moved");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void non_self_deliveries_stay_refused_before_payment(GameTestHelper h){
        Rig r=rig(h);
        try{
            for(String text:List.of("附强","附折","投净","附反")){
                ReworkDirectCasts.Cast cast;
                try{cast=start(r,text,1);}catch(RuntimeException compileRefusal){continue;}
                h.assertTrue(cast==null,text+" admitted");
            }
            h.succeed();
        }finally{cleanup(r);}
    }

    /** Session keeps its plan private; the effect id comes from compiling the same text. */
    private static String id(String text){return plan(text).effects().get(0).word().id();}
    private static ReworkCompiledPlan plan(String text){return ReworkPlanCompiler.compile(request(text));}
    private static ReworkPlanCompiler.Request request(String text){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static ReworkDirectCasts.Cast start(Rig r,String text,long intent){
        return ReworkDirectCasts.begin(r.player(),InteractionHand.MAIN_HAND,intent,request(text),r.player(),FIXTURE);
    }
    private static Rig rig(GameTestHelper h){
        ServerPlayer p=new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-self"));
        p.connection=new ServerGamePacketListenerImpl(p.getServer(),new Connection(PacketFlow.SERVERBOUND),p){
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet,net.minecraft.network.PacketSendListener listener) {}
        };
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX(),anchor.getZ());
        p.moveTo(Vec3.atBottomCenterOf(new BlockPos(anchor.getX(),Math.max(anchor.getY()+32,surface+4),anchor.getZ())));p.setNoGravity(true);
        for(int i=0;i<61;i++)p.tick();
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);p.setHealth(100);p.invulnerableTime=0;
        p.removeAllEffects();
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        MagicStates.state(p).reworkSelfBuffs().clear();
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        return new Rig(p,new ArrayList<>());
    }
    private static Cow cow(Rig r){
        var level=r.player().serverLevel();Cow cow=EntityType.COW.create(level);Vec3 at=r.player().position().add(0,0,-2);
        cow.moveTo(at.x,at.y,at.z,0,0);cow.setNoAi(true);cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);cow.setHealth(200);
        level.addFreshEntity(cow);r.undo().add(cow::discard);return cow;
    }
    /** Air corridor 3 wide x 3 tall x 10 long in +z (natural terrain such as trees otherwise stops 折 early). Undone in reverse. */
    private static void corridor(GameTestHelper h,Rig r){
        BlockPos feet=r.player().blockPosition();var level=h.getLevel();
        for(int dz=0;dz<=10;dz++)for(int dy=0;dy<3;dy++)for(int dx=-1;dx<=1;dx++){
            BlockPos pos=feet.offset(dx,dy,dz);var old=level.getBlockState(pos);if(old.isAir())continue;
            level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());r.undo().add(()->level.setBlockAndUpdate(pos,old));
        }
    }
    /** Stone at feet and head level, {@code ahead} whole blocks in +z from the player's block, inside a cleared corridor. */
    private static void wall(GameTestHelper h,Rig r,int ahead){
        corridor(h,r);
        BlockPos feet=r.player().blockPosition();var level=h.getLevel();
        for(int dy=0;dy<2;dy++)for(int dx=-1;dx<=1;dx++){
            BlockPos pos=feet.offset(dx,dy,ahead);var old=level.getBlockState(pos);
            level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());r.undo().add(()->level.setBlockAndUpdate(pos,old));
        }
    }
    /** Diagnostic only: first quarter step in +z that the player's box cannot occupy, and why. */
    private static String blockers(ServerPlayer p){
        var level=p.serverLevel();net.minecraft.world.phys.AABB box=p.getBoundingBox();StringBuilder sb=new StringBuilder("pos="+p.position());
        for(int i=1;i<=32;i++){
            var m=box.move(0,0,i/4.0);
            if(!level.hasChunkAt(BlockPos.containing(m.getCenter()))){sb.append(" step").append(i).append(":unloaded");return sb.toString();}
            boolean lava=BlockPos.betweenClosedStream(m.deflate(1e-7)).anyMatch(b->level.getFluidState(b).is(net.minecraft.tags.FluidTags.LAVA));
            if(level.noCollision(p,m)&&!lava)continue;
            sb.append(" step").append(i).append(lava?":lava":":blocked");
            BlockPos.betweenClosedStream(m.deflate(1e-7)).forEach(b->{var s=level.getBlockState(b);if(!s.isAir())sb.append(" ").append(b.toShortString()).append("=").append(s.getBlock().getDescriptionId());});
            for(var e:level.getEntities(p,m))sb.append(" ent=").append(e.getType().getDescriptionId()).append(e.canBeCollidedWith()?"(solid)":"");
            sb.append(" border=").append(level.getWorldBorder().isWithinBounds(m));
            return sb.toString();
        }
        return sb.append(" clear32").toString();
    }
    private static void hit(Rig r,float amount){r.player().invulnerableTime=0;r.player().hurt(r.player().damageSources().generic(),amount);}
    private static void atReady(GameTestHelper h,Rig r,ReworkDirectCasts.Cast cast,Runnable body){
        if(cast==null){cleanup(r);h.fail("Self fixture not admitted");return;}
        h.runAfterDelay(cast.session().readyTick()-r.now(),()->{try{body.run();}finally{cleanup(r);}});
    }
    private static void cleanup(Rig r){
        ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.RELEASED);
        r.buffs().clear();r.state().reworkWard().clear();r.player().removeAllEffects();
        for(int i=r.undo().size()-1;i>=0;i--)r.undo().get(i).run();
        r.player().discard();
    }
    private static void near(GameTestHelper h,float actual,float expected,String reason){
        h.assertTrue(Math.abs(actual-expected)<.01f,reason+": "+actual+" != "+expected);
    }
}
