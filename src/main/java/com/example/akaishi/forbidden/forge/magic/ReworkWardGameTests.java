package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.magic.*;
import com.example.akaishi.forbidden.magic.rework.*;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.state.ForbiddenPlayerState;
import com.example.akaishi.forbidden.wand.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.*;

/** Real ServerPlayer hurt/actuallyHurt, production capability and paid creation.
 * Only authority and outbound packet transport are fixtures. No damage/tick override.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkWardGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final String WARD="forbidden_hex:word_ward";
    private static final ReworkDirectCasts.Authority FIXTURE=new ReworkDirectCasts.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return target==p;}
    };
    private record Rig(ServerPlayer player,ItemStack wand) {
        MagicState state(){return MagicStates.state(player);}
        ReworkPersonalWard ward(){return state().reworkWard();}
        long now(){return ReworkServerSessions.clock(player);}
    }
    private ReworkWardGameTests() {}

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void paid_self_ward_creates_once_and_survives_release_and_session_end(GameTestHelper h){
        Rig r=rig(h);var cast=start(r,"护",1,"san");
        atReady(h,r,cast,()->{
            var result=ReworkDirectCasts.execute(cast);var pool=r.ward().snapshot(r.now());
            h.assertTrue(result.status()==ReworkDirectCasts.Status.APPLIED && pool.active()
                    && pool.initial().equals(cast.budget(WARD).initial()) && pool.expiresTick()==r.now()+80,"Paid capacity/lifetime not created once");
            near(h,r.player().getAbsorptionAmount(),0,"Ward stole native absorption");
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.REPLAY,"Ward creation replayed");
            ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.RELEASED);
            r.player().setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            h.assertTrue(r.ward().snapshot(r.now()).equals(pool),"Release/swap cancelled or refilled paid ward");
            h.succeed();
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void personal_ward_depletes_before_hp_and_cannot_reabsorb(GameTestHelper h){
        Rig r=rig(h);var cast=start(r,"护",1,"san");
        atReady(h,r,cast,()->{
            ReworkDirectCasts.execute(cast);ExactValue initial=r.ward().snapshot(r.now()).initial();
            hit(r,4);near(h,r.player().getHealth(),100,"Full shield still lost HP");
            h.assertTrue(r.ward().snapshot(r.now()).remaining().equals(initial.subtract(ExactValue.of(4))),"First damage did not debit finite pool");
            float remainder=ReworkWorldAmounts.hp(r.ward().snapshot(r.now()).remaining());
            hit(r,20);near(h,r.player().getHealth(),100-(20-remainder),"Overflow damage lost/duplicated");
            float hp=r.player().getHealth();hit(r,2);near(h,r.player().getHealth(),hp-2,"Depleted ward reused capacity");h.succeed();
        });
    }
    @GameTest(template="brewing_empty")
    public static void ward_runs_after_armor_resistance_and_native_gold_hearts(GameTestHelper h){
        Rig r=rig(h);
        try{
            r.ward().install(1,ExactValue.of(100),80,r.now());
            r.player().getAttribute(Attributes.ARMOR).setBaseValue(20);
            r.player().addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,200,0));r.player().setAbsorptionAmount(2);
            float expected=CombatRules.getDamageAfterAbsorb(12,20,0)*.8f-2;
            var physical=new net.minecraft.world.damagesource.DamageSource(h.getLevel().registryAccess()
                    .registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK));
            h.assertTrue(!physical.is(net.minecraft.tags.DamageTypeTags.BYPASSES_ARMOR),"Armor fixture source bypasses armor");
            r.player().invulnerableTime=0;r.player().hurt(physical,12);
            near(h,r.player().getHealth(),100,"Mitigated damage bypassed ward");
            near(h,r.player().getAbsorptionAmount(),0,"Native gold hearts not consumed first");
            near(h,ReworkWorldAmounts.hp(ExactValue.of(100).subtract(r.ward().snapshot(r.now()).remaining())),expected,"Ward charged raw/pre-armor damage");
            r.player().setAbsorptionAmount(4);r.ward().clear();near(h,r.player().getAbsorptionAmount(),4,"Clearing ward removed gold hearts");h.succeed();
        }finally{cleanup(r);}
    }
    @GameTest(template="brewing_empty")
    public static void final_event_cancellation_does_not_spend_personal_ward(GameTestHelper h){
        Rig r=rig(h);r.ward().install(1,ExactValue.of(10),80,r.now());
        Consumer<LivingDamageEvent> listener=e->{if(e.getEntity()==r.player())e.setCanceled(true);};
        try{
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,false,listener);
            hit(r,8);near(h,r.player().getHealth(),100,"Cancelled damage lost HP");
            h.assertTrue(r.ward().snapshot(r.now()).remaining().equals(ExactValue.of(10)),"Cancelled damage spent ward");h.succeed();
        }finally{MinecraftForge.EVENT_BUS.unregister(listener);cleanup(r);}
    }
    @GameTest(template="brewing_empty")
    public static void last_damage_event_rewrite_is_absorbed_at_final_amount(GameTestHelper h){
        Rig r=rig(h);r.ward().install(1,ExactValue.of(10),80,r.now());
        Consumer<LivingDamageEvent> listener=e->{if(e.getEntity()==r.player())e.setAmount(7);};
        try{
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,false,listener);hit(r,2);
            h.assertTrue(r.ward().snapshot(r.now()).remaining().equals(ExactValue.of(3)),"Final event rewrite bypassed/mispriced ward");
            near(h,r.player().getHealth(),100,"Final rewritten damage lost HP");h.succeed();
        }finally{MinecraftForge.EVENT_BUS.unregister(listener);cleanup(r);}
    }
    @GameTest(template="brewing_empty")
    public static void nested_damage_uses_current_remaining_pool_without_rewind(GameTestHelper h){
        Rig r=rig(h);r.ward().install(1,ExactValue.of(5),80,r.now());boolean[] nested={false};
        Consumer<LivingDamageEvent> listener=e->{if(e.getEntity()==r.player()&&!nested[0]){nested[0]=true;hit(r,2);}};
        try{
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,false,listener);hit(r,8);
            near(h,r.player().getHealth(),95,"Nested damage rewound/spent pool twice");
            h.assertTrue(nested[0]&&r.ward().snapshot(r.now()).end()==ReworkPersonalWard.End.EXHAUSTED,"Nested fixture/finite exhaustion missing");h.succeed();
        }finally{MinecraftForge.EVENT_BUS.unregister(listener);cleanup(r);}
    }
    @GameTest(template="brewing_empty",timeoutTicks=220)
    public static void paid_sustain_ward_never_refills_and_expires_at_original_tick(GameTestHelper h){
        Rig r=rig(h);var cast=start(r,"护续",1,"san");
        if(cast==null){cleanup(r);h.fail("Sustain fixture not admitted");return;}
        h.runAfterDelay(cast.session().readyTick()-r.now(),()->{
            try{
                ReworkDirectCasts.execute(cast);var initial=r.ward().snapshot(r.now());long start=r.now();
                h.assertTrue(initial.expiresTick()==start+160,"Sustain lifetime not160");hit(r,3);
                ExactValue remainder=r.ward().snapshot(r.now()).remaining();
                h.runAfterDelay(159,()->{try{
                    ReworkServerSessions.advance(r.player());
                    h.assertTrue(!r.state().reworkSessions().busy()&&r.ward().snapshot(r.now()).remaining().equals(remainder),"State refilled/kept creation session busy");
                    h.runAfterDelay(1,()->{try{
                        float hp=r.player().getHealth();hit(r,2);near(h,r.player().getHealth(),hp-2,"Expired ward blocked HP");
                        h.assertTrue(r.ward().snapshot(r.now()).end()==ReworkPersonalWard.End.EXPIRED,"Wrong expiry reason");h.succeed();
                    }finally{cleanup(r);}});
                }catch(RuntimeException|AssertionError e){cleanup(r);throw e;}});
            }catch(RuntimeException|AssertionError e){cleanup(r);throw e;}
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void weaker_paid_ward_is_resisted_without_refresh_or_refund(GameTestHelper h){
        Rig r=rig(h);r.ward().install(0,ExactValue.of(100),80,r.now());var original=r.ward().snapshot(r.now());var cast=start(r,"护续",1,"san");
        atReady(h,r,cast,()->{
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.RESISTED,"Weak ward stacked");
            h.assertTrue(r.ward().snapshot(r.now()).equals(original),"Weak ward extended old lifetime");
            h.assertTrue(cast.budget(WARD).committed().equals(cast.budget(WARD).initial())
                    &&WandItem.extraExact(r.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"Resisted released budget refunded");h.succeed();
        });
    }
    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void life_payment_is_not_absorbed_by_own_ward(GameTestHelper h){
        Rig r=rig(h);r.ward().install(0,ExactValue.of(100),80,r.now());var cast=start(r,"护",1,"life");
        atReady(h,r,cast,()->{
            h.assertTrue(ReworkDirectCasts.execute(cast).status()==ReworkDirectCasts.Status.RESISTED,"Weak LIFE ward unexpectedly replaced shield");
            h.assertTrue(r.player().getHealth()<100 && r.ward().snapshot(r.now()).remaining().equals(ExactValue.of(100)),"LIFE cost was absorbed/refilled shield");h.succeed();
        });
    }
    @GameTest(template="brewing_empty")
    public static void personal_ward_clears_on_load_dimension_logout_and_death(GameTestHelper h){
        Rig r=rig(h);
        try{
            r.ward().install(1,ExactValue.of(10),80,r.now());CompoundTag save=r.state().save();r.state().load(save);
            h.assertTrue(!r.ward().snapshot(r.now()).active(),"Temporary ward serialized/resurrected");
            r.ward().install(2,ExactValue.of(10),80,r.now());
            ReworkSessionLifecycle.dimension(new PlayerEvent.PlayerChangedDimensionEvent(r.player(),net.minecraft.world.level.Level.OVERWORLD,net.minecraft.world.level.Level.NETHER));
            h.assertTrue(!r.ward().snapshot(r.now()).active(),"Dimension kept shield");
            r.ward().install(3,ExactValue.of(10),80,r.now());ReworkSessionLifecycle.logout(new PlayerEvent.PlayerLoggedOutEvent(r.player()));
            h.assertTrue(!r.ward().snapshot(r.now()).active(),"Logout kept shield");
            r.ward().install(4,ExactValue.of(10),80,r.now());ReworkSessionLifecycle.death(new LivingDeathEvent(r.player(),r.player().damageSources().generic()));
            h.assertTrue(!r.ward().snapshot(r.now()).active(),"Death kept shield");h.succeed();
        }finally{cleanup(r);}
    }
    @GameTest(template="brewing_empty")
    public static void personal_ward_clone_does_not_transfer_or_resurrect(GameTestHelper h){
        Rig r=rig(h);ServerPlayer replacement=new ServerPlayer(r.player().getServer(),h.getLevel(),new GameProfile(r.player().getUUID(),"ward-clone"));
        try{
            r.ward().install(1,ExactValue.of(10),80,r.now());
            ForbiddenPlayerState.clonePlayer(new PlayerEvent.Clone(replacement,r.player(),false));
            h.assertTrue(!MagicStates.state(replacement).reworkWard().snapshot(r.now()).active(),"Clone copied paid ward");
            r.player().reviveCaps();h.assertTrue(!r.ward().snapshot(r.now()).active(),"Detached original retained ward");h.succeed();
        }finally{cleanup(r);replacement.discard();}
    }
    @GameTest(template="brewing_empty")
    public static void ward_authority_denial_has_no_pool_charge_or_cd(GameTestHelper h){
        Rig r=rig(h);
        try{
            var cast=ReworkDirectCasts.begin(r.player(),InteractionHand.MAIN_HAND,1,request("护","san"),r.player(),new ReworkDirectCasts.Authority(){
                public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return false;}
                public boolean target(ServerPlayer p,String e,LivingEntity t){return true;}
            });
            h.assertTrue(cast==null&&!r.ward().snapshot(r.now()).active() &&WandItem.extraExact(r.wand(),MagicSource.SAN).equals(ExactValue.of(1000))
                    &&r.state().reworkCooldowns().snapshot().entries().isEmpty(),"Denied ward created/charged/locked");h.succeed();
        }finally{cleanup(r);}
    }
    private static Rig rig(GameTestHelper h){
        ServerPlayer p=new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-ward"));
        p.connection=new ServerGamePacketListenerImpl(p.getServer(),new Connection(PacketFlow.SERVERBOUND),p){
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet,net.minecraft.network.PacketSendListener listener) {}
        };
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX(),anchor.getZ());
        p.moveTo(Vec3.atBottomCenterOf(new BlockPos(anchor.getX(),Math.max(anchor.getY()+32,surface+4),anchor.getZ())));p.setNoGravity(true);
        for(int i=0;i<61;i++)p.tick(); // Native ServerPlayer spawn protection, not a damage override.
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);p.setHealth(100);p.invulnerableTime=0;
        h.assertTrue(p.hurt(p.damageSources().generic(),.25f)&&p.getHealth()<100,"Real player fixture cannot take native damage");
        p.setHealth(100);p.invulnerableTime=0;
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        return new Rig(p,wand);
    }
    private static ReworkPlanCompiler.Request request(String text,String source){return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),source,Map.of(),0,0,ExactValue.ONE,Set.of());}
    private static ReworkDirectCasts.Cast start(Rig r,String text,long intent,String source){return ReworkDirectCasts.begin(r.player(),InteractionHand.MAIN_HAND,intent,request(text,source),r.player(),FIXTURE);}
    private static void hit(Rig r,float amount){r.player().invulnerableTime=0;r.player().hurt(r.player().damageSources().generic(),amount);}
    private static void atReady(GameTestHelper h,Rig r,ReworkDirectCasts.Cast cast,Runnable body){
        if(cast==null){cleanup(r);h.fail("Ward fixture not admitted");return;}
        h.runAfterDelay(cast.session().readyTick()-r.now(),()->{try{body.run();}finally{cleanup(r);}});
    }
    private static void cleanup(Rig r){ReworkServerSessions.cancel(r.player(),ReworkCastSessions.Stop.RELEASED);r.ward().clear();r.player().discard();}
    private static void near(GameTestHelper h,float actual,float expected,String reason){h.assertTrue(Math.abs(actual-expected)<.003f,reason+": "+actual+" != "+expected);}
}
