package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.effect.ModDamageTypes;
import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects;
import com.example.akaishi.forbidden.effect.DoomEffect;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.magic.*;
import com.example.akaishi.forbidden.magic.rework.*;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.wand.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.gametest.*;

/** Native world HP, protection and callback regressions; authority permits below are fixtures. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkDirectGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final String STRIKE="forbidden_hex:word_strike",HEAL="forbidden_hex:word_heal";
    private static final ReworkDirectCasts.Authority FIXTURE=new ReworkDirectCasts.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private record Rig(ServerPlayer player,ItemStack wand,Vec3 origin){}
    private ReworkDirectGameTests(){}

    @GameTest(template="brewing_empty")
    public static void rework_damage_tags_preserve_native_defenses_and_legacy_family(GameTestHelper h){
        h.assertTrue(ReworkDamageTypes.INK_TYPES.size()==11,"New ink identities incomplete");
        for(var entry:ReworkDamageTypes.INK_TYPES.entrySet()){
            var source=ReworkDamageTypes.source(h.getLevel(),null,entry.getKey());boolean star=entry.getKey().equals("xing");
            h.assertTrue(source.is(entry.getValue())&&source.is(ReworkDamageTypes.FAMILY)&&!source.is(MagicDamageTypes.SPELL_FAMILY),"New/old family cross-contamination");
            h.assertTrue(!source.is(DamageTypeTags.BYPASSES_ARMOR)&&!source.is(DamageTypeTags.BYPASSES_RESISTANCE)
                    &&!source.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)&&!source.is(DamageTypeTags.BYPASSES_COOLDOWN),"New damage bypassed native defense");
            h.assertTrue(source.is(MagicDamageTypes.MAGIC_RESISTIBLE)!=star&&source.is(ModDamageTypes.PSYCHIC_TYPES)==star,"New ink defense family wrong");
            var old=MagicDamageTypes.source(h.getLevel(),null,entry.getKey(),0);
            h.assertTrue(old.is(MagicDamageTypes.SPELL_FAMILY)&&old.is(DamageTypeTags.BYPASSES_ARMOR),"Legacy damage contract changed");
        }h.succeed();
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void attached_strike_spends_one_exact_node_without_san_bonus_or_knockback(GameTestHelper h){
        Rig rig=rig(h);Cow target=cow(h,rig.origin().add(3,0,0));
        var cast=start(rig,"附击",target);
        atReady(h,rig,cast,List.of(target),()->{
            float before=target.getHealth();Vec3 motion=target.getDeltaMovement();
            var result=ReworkDirectCasts.execute(cast);var budget=cast.budget(STRIKE);
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED&&budget.conserved()&&budget.committed().equals(budget.initial()),"Native strike did not spend one paid node");
            near(h,before-target.getHealth(),ReworkWorldAmounts.hp(budget.initial()),"Legacy SAN bonus/repricing leaked into native HP");
            h.assertTrue(target.getDeltaMovement().equals(motion),"Strike granted free knockback");
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.REPLAY,"Repeat world dispatch accepted");
            near(h,before-target.getHealth(),result.observedHealthChange(),"Replay changed native HP");h.succeed();
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void attached_strike_keeps_armor_magic_resistance_and_resistance_potion(GameTestHelper h){
        Rig rig=rig(h);Cow target=cow(h,rig.origin().add(3,0,0));
        target.getAttribute(Attributes.ARMOR).setBaseValue(20);target.getAttribute(MagicAttributes.MAGIC_RESISTANCE.get()).setBaseValue(.25);
        target.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,200,0));var cast=start(rig,"附击",target);
        atReady(h,rig,cast,List.of(target),()->{
            float before=target.getHealth();var result=ReworkDirectCasts.execute(cast);
            float raw=ReworkWorldAmounts.hp(cast.budget(STRIKE).initial());
            float expected=CombatRules.getDamageAfterAbsorb(raw*.75f,20,0)*.8f;
            near(h,before-target.getHealth(),expected,"Native defenses or magic resistance missing/doubled");
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED&&expected<raw,"Armored fixture did not reduce damage");h.succeed();
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void self_heal_keeps_doom_reduction_and_cannot_replay(GameTestHelper h){
        Rig rig=rig(h);rig.player().setHealth(5);rig.player().addEffect(new MobEffectInstance(AkaishiForbiddenEffects.DOOM.get(),200));
        var cast=start(rig,"愈",rig.player());
        atReady(h,rig,cast,List.of(),()->{
            float before=rig.player().getHealth();var result=ReworkDirectCasts.execute(cast);
            near(h,rig.player().getHealth()-before,ReworkWorldAmounts.hp(cast.budget(HEAL).initial())*DoomEffect.HEAL_MULTIPLIER,"Doom heal event bypassed");
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED&&cast.budget(HEAL).committed().equals(cast.budget(HEAL).initial()),"Heal did not commit paid quantity");
            float after=rig.player().getHealth();ReworkDirectCasts.execute(cast);near(h,rig.player().getHealth(),after,"Heal replayed");h.succeed();
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void full_health_is_not_fake_success_or_unspent_refund(GameTestHelper h){
        Rig rig=rig(h);var cast=start(rig,"愈",rig.player());
        atReady(h,rig,cast,List.of(),()->{
            var result=ReworkDirectCasts.execute(cast);
            h.assertTrue(result.status()==ReworkDirectCasts.Status.RESISTED&&result.observedHealthChange()==0,"Full health reported effective healing");
            h.assertTrue(cast.budget(HEAL).committed().equals(cast.budget(HEAL).initial())&&WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"Released heal budget refunded/reused");h.succeed();
        });
    }
    @GameTest(template="brewing_empty")
    public static void direct_admission_rejects_enemy_heal_owned_strike_and_offline_owner(GameTestHelper h){
        Rig rig=rig(h);Cow enemy=cow(h,rig.origin().add(3,0,0));Wolf own=wolf(h,rig,rig.player().getUUID());Wolf offline=wolf(h,rig,UUID.randomUUID());
        try{
            h.assertTrue(start(rig,"附愈",enemy)==null&&start(rig,"附击",own)==null&&start(rig,"附击",offline)==null,"Illegal relationship received direct cast");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"Rejected relation was charged");h.succeed();
        }finally{cleanup(rig,List.of(enemy,own,offline));}
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void attached_heal_accepts_own_tamed_animal(GameTestHelper h){
        Rig rig=rig(h);Wolf target=wolf(h,rig,rig.player().getUUID());target.setHealth(2);var cast=start(rig,"附愈",target);
        atReady(h,rig,cast,List.of(target),()->{
            float before=target.getHealth();h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.APPLIED,"Own pet not healable");
            near(h,target.getHealth()-before,ReworkWorldAmounts.hp(cast.budget(HEAL).initial()),"Pet heal amount wrong");h.succeed();
        });
    }
    @GameTest(template="brewing_empty")
    public static void direct_target_recognizes_project_familiar_owner(GameTestHelper h){
        Rig rig=rig(h);FamiliarEntity target=AkaishiForbiddenEntities.FAMILIAR.get().create(h.getLevel());
        try{
            target.bindOwner(rig.player().getUUID());target.moveTo(rig.origin().add(3,0,0));target.setNoAi(true);target.setNoGravity(true);h.getLevel().addFreshEntity(target);
            h.assertTrue(start(rig,"附击",target)==null,"Own familiar counted as enemy");
            h.assertTrue(start(rig,"附愈",target)!=null,"Own project familiar not admitted as friendly");h.succeed();
        }finally{cleanup(rig,target==null?List.of():List.of(target));}
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void moved_target_before_payment_is_not_charged_or_hit(GameTestHelper h){
        Rig rig=rig(h);Cow target=cow(h,rig.origin().add(3,0,0));var cast=start(rig,"附击",target);
        atReady(h,rig,cast,List.of(target),()->{
            target.moveTo(rig.origin().add(100,0,0));float before=target.getHealth();
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.NOT_PUBLISHED,"Out-of-range target hit");
            near(h,target.getHealth(),before,"Out-of-range HP changed");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"Invalid target charged before payment");h.succeed();
        });
    }
    @GameTest(template="brewing_empty")
    public static void attached_delivery_does_not_cross_solid_wall(GameTestHelper h){
        Rig rig=rig(h);Cow target=cow(h,rig.origin().add(3,0,0));BlockPos wall=BlockPos.containing(rig.origin().add(1,1,0));var old=h.getLevel().getBlockState(wall);
        try{
            h.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
            h.assertTrue(!rig.player().hasLineOfSight(target),"Wall fixture did not block real LOS");
            h.assertTrue(start(rig,"附击",target)==null,"Attached cast crossed wall");h.succeed();
        }finally{h.getLevel().setBlockAndUpdate(wall,old);cleanup(rig,List.of(target));}
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void native_damage_callback_cannot_reenter_and_cancel_drains_after_hit(GameTestHelper h){
        Rig rig=rig(h);Cow target=cow(h,rig.origin().add(3,0,0));var cast=start(rig,"附击",target);int[] calls={0};
        Consumer<LivingHurtEvent> listener=event->{
            if(event.getEntity()!=target||!event.getSource().is(ReworkDamageTypes.FAMILY))return;
            calls[0]++;h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.REPLAY,"Native callback reentered world dispatch");
            h.assertTrue(ReworkServerSessions.purchase(rig.player(),cast.session())==null,"Native callback reentered package purchase");
            ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.RELEASED);
        };
        atReady(h,rig,cast,List.of(target),()->{try{
            MinecraftForge.EVENT_BUS.addListener(listener);
            var result=ReworkDirectCasts.execute(cast);
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED&&calls[0]==1&&!MagicStates.state(rig.player()).reworkSessions().busy(),"Native callback cancel lost hit/left coordinator busy");
            h.assertTrue(cast.budget(STRIKE).committed().equals(cast.budget(STRIKE).initial()),"Callback cancel refunded committed hit");h.succeed();
        }finally{MinecraftForge.EVENT_BUS.unregister(listener);}});
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void canceled_native_heal_consumes_node_and_does_not_retry(GameTestHelper h){
        Rig rig=rig(h);rig.player().setHealth(5);var cast=start(rig,"愈",rig.player());int[] calls={0};
        Consumer<LivingHealEvent> listener=event->{if(event.getEntity()==rig.player()){calls[0]++;event.setCanceled(true);}};
        atReady(h,rig,cast,List.of(),()->{try{
            MinecraftForge.EVENT_BUS.addListener(listener);
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.RESISTED&&calls[0]==1,"Canceled native heal reported success");
            near(h,rig.player().getHealth(),5,"Canceled native heal changed HP");
            h.assertTrue(cast.budget(HEAL).committed().equals(cast.budget(HEAL).initial()),"Canceled released payload returned budget");
            ReworkDirectCasts.execute(cast);h.assertTrue(calls[0]==1,"Canceled native effect replayed");h.succeed();
        }finally{MinecraftForge.EVENT_BUS.unregister(listener);}});
    }
    @GameTest(template="brewing_empty")
    public static void normal_native_melee_keeps_knockback(GameTestHelper h){
        Rig rig=rig(h);Cow target=cow(h,rig.origin().add(3,0,0));
        try{
            h.assertTrue(target.hurt(h.getLevel().damageSources().playerAttack(rig.player()),2)&&target.getDeltaMovement().lengthSqr()>0,"New spell mixin swallowed unrelated melee knockback");h.succeed();
        }finally{cleanup(rig,List.of(target));}
    }
    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void post_payment_authority_target_move_refunds_without_world_hit(GameTestHelper h){
        Rig rig=rig(h);Cow target=cow(h,rig.origin().add(3,0,0));int[] checks={0};
        var cast=ReworkDirectCasts.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("附击"),target,new ReworkDirectCasts.Authority(){
            public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){
                if(++checks[0]==3)target.moveTo(rig.origin().add(100,0,0));return true;
            }
            public boolean target(ServerPlayer p,String effect,LivingEntity candidate){return true;}
        });
        atReady(h,rig,cast,List.of(target),()->{
            float before=target.getHealth();h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.NOT_PUBLISHED&&checks[0]==3,"Stale paid target published native hit");
            near(h,target.getHealth(),before,"Post-payment target move caused illegal HP change");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000))
                    &&MagicStates.state(rig.player()).reworkCooldowns().snapshot().entries().isEmpty(),"Unsubmitted target-invalid payment not rolled back");h.succeed();
        });
    }
    @GameTest(template="brewing_empty")
    public static void team_ally_cannot_be_hit_but_can_be_healed(GameTestHelper h){
        Rig rig=rig(h);Cow target=cow(h,rig.origin().add(3,0,0));var board=h.getLevel().getScoreboard();
        var team=board.addPlayerTeam("rw"+UUID.randomUUID().toString().substring(0,12));
        try{
            board.addPlayerToTeam(rig.player().getScoreboardName(),team);board.addPlayerToTeam(target.getScoreboardName(),team);
            h.assertTrue(start(rig,"附击",target)==null&&start(rig,"附愈",target)!=null,"Team relation ignored by direct polarity");h.succeed();
        }finally{board.removePlayerTeam(team);cleanup(rig,List.of(target));}
    }
    @GameTest(template="brewing_empty")
    public static void production_authority_denial_rejects_before_any_payment(GameTestHelper h){
        Rig rig=rig(h);Cow target=cow(h,rig.origin().add(3,0,0));
        try{
            var cast=ReworkDirectCasts.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("附击"),target,new ReworkDirectCasts.Authority(){
                public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return false;}
                public boolean target(ServerPlayer p,String effect,LivingEntity candidate){return true;}
            });
            h.assertTrue(cast==null&&WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000))
                    &&MagicStates.state(rig.player()).reworkCooldowns().snapshot().entries().isEmpty(),"Denied unlock/claim authority charged/acquired CD");h.succeed();
        }finally{cleanup(rig,List.of(target));}
    }
    private static Rig rig(GameTestHelper h){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-direct"));
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=0;x<=4;x++)for(int z=-1;z<=1;z++)surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        int safeY=Math.max(anchor.getY()+32,surface+4);
        if(safeY!=anchor.getY()+32)System.out.println("REWORK_DIRECT_FIXTURE oldY="+(anchor.getY()+32)+" surface="+surface+" safeY="+safeY);
        Vec3 origin=Vec3.atBottomCenterOf(new BlockPos(anchor.getX(),safeY,anchor.getZ()));p.moveTo(origin);
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        return new Rig(p,wand,origin);
    }
    private static Cow cow(GameTestHelper h,Vec3 pos){Cow cow=EntityType.COW.create(h.getLevel());cow.moveTo(pos);cow.setNoAi(true);cow.setNoGravity(true);cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);cow.setHealth(100);h.getLevel().addFreshEntity(cow);return cow;}
    private static Wolf wolf(GameTestHelper h,Rig rig,UUID owner){Wolf wolf=EntityType.WOLF.create(h.getLevel());wolf.moveTo(rig.origin().add(3,0,0));wolf.setNoAi(true);wolf.setNoGravity(true);wolf.setTame(true);wolf.setOwnerUUID(owner);h.getLevel().addFreshEntity(wolf);return wolf;}
    private static ReworkDirectCasts.Cast start(Rig rig,String text,LivingEntity target){
        var cast=ReworkDirectCasts.begin(rig.player(),InteractionHand.MAIN_HAND,1,request(text),target,FIXTURE);
        if(cast==null)System.out.println("REWORK_DIRECT_ADMISSION text="+text+" known="+(rig.player().serverLevel().getEntity(target.getUUID())==target)
                +" sameLevel="+(target.level()==rig.player().level())+" alive="+rig.player().isAlive()+"/"+target.isAlive()
                +" spectator="+rig.player().isSpectator()+"/"+target.isSpectator()+" allied="+com.example.akaishi.forbidden.magic.exec.resolve.MagicResolvers.allied(rig.player(),target)
                +" hidden="+com.example.akaishi.forbidden.magic.exec.resolve.MagicResolvers.hidden(target)+" invulnerable="+target.isInvulnerableTo(ReworkDamageTypes.source(rig.player().serverLevel(),rig.player(),"xu"))
                +" distance="+rig.player().getEyePosition().distanceTo(target.getEyePosition())+" los="+rig.player().hasLineOfSight(target));
        return cast;
    }
    private static ReworkPlanCompiler.Request request(String text){return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());}
    private static void atReady(GameTestHelper h,Rig rig,ReworkDirectCasts.Cast cast,List<? extends Entity> targets,Runnable action){
        if(cast==null)cleanup(rig,targets);
        h.assertTrue(cast!=null,"Direct fixture failed admission");
        h.runAfterDelay(cast.session().readyTick()-ReworkServerSessions.clock(rig.player()),()->{try{action.run();}finally{cleanup(rig,targets);}});
    }
    private static void cleanup(Rig rig,List<? extends Entity> targets){ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.RELEASED);rig.player().removeAllEffects();rig.player().discard();targets.forEach(Entity::discard);}
    private static void near(GameTestHelper h,float actual,float expected,String reason){h.assertTrue(Math.abs(actual-expected)<.003f,reason+": "+actual+" != "+expected);}
}
