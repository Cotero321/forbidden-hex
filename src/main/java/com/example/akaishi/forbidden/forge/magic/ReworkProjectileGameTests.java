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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 投 carrier regressions (2026-11-25, first projectile batch): real outlet, block-before-entity contact, prepaid
 * budget spent only at contact, one total across branches, and the confirmed 叉/返/重 rules. Fake players are not
 * ticked by the server, so each test drives the owner tick once per game tick. Every test runs in its own height
 * lane so neighbouring carriers cannot meet its targets; placed blocks are restored to air.
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkProjectileGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_rate_rough";
    private static final String STRIKE="forbidden_hex:word_strike",HEAL="forbidden_hex:word_heal",BLAST="forbidden_hex:word_blast";
    private static final ReworkServerSessions.Checks FIXTURE=new ReworkServerSessions.Checks(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,UUID target){return true;}
    };
    private record Rig(ServerPlayer player,ItemStack wand,Vec3 origin,BlockPos base,List<Entity> entities,List<BlockPos> blocks){}
    private ReworkProjectileGameTests(){}

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void projected_strike_spends_its_paid_share_on_the_first_target_only(GameTestHelper h){
        Rig rig=rig(h,0);Cow first=cow(rig,0,4),behind=cow(rig,0,7);aim(rig,center(first));
        var cast=start(h,rig,"投击");Vec3 motion=first.getDeltaMovement();
        run(h,rig,40,null,()->{
            var b=cast.budget(STRIKE);
            h.assertTrue(cast.done()&&cast.launchedCarriers()==1,"Projected strike did not launch exactly one carrier");
            h.assertTrue(b!=null&&b.conserved()&&b.committed().equals(b.initial()),"Projected strike did not spend exactly its paid share");
            near(h,100-first.getHealth(),ReworkWorldAmounts.hp(b.initial()),"Projected strike changed the paid amount");
            h.assertTrue(behind.getHealth()==100,"Strike continued through its first target");
            h.assertTrue(first.getDeltaMovement().equals(motion),"Strike granted free knockback");
            h.assertTrue(cast.session().state()==ReworkCastSessions.State.ENDED&&cast.session().stopReason()==ReworkCastSessions.Stop.COMPLETE,
                    "Launch did not complete the session");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void wall_stops_the_carrier_and_a_near_wall_launch_never_crosses_it(GameTestHelper h){
        Rig rig=rig(h,1);for(int x=-1;x<=1;x++)for(int y=0;y<=2;y++)stone(rig,x,y,1);
        Cow hidden=cow(rig,0,4);aim(rig,rig.origin().add(0,1.62,4));
        var cast=start(h,rig,"投击");
        run(h,rig,30,null,()->{
            var b=cast.budget(STRIKE);
            h.assertTrue(cast.done()&&cast.bounces()==0,"Wall did not end the carrier");
            h.assertTrue(hidden.getHealth()==100,"Carrier crossed a wall");
            h.assertTrue(b!=null&&b.committed().signum()==0,"Blocked carrier spent budget");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"Launch was not prepaid");
            h.assertTrue(rig.player().level().getBlockState(rig.base().offset(0,1,1)).is(Blocks.STONE),"Carrier changed blocks");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void scatter_carries_one_total_across_three_carriers(GameTestHelper h){
        Rig rig=rig(h,2);Cow target=cow(rig,0,5);aim(rig,center(target));
        var cast=start(h,rig,"投击散");
        run(h,rig,40,null,()->{
            var b=cast.budget(STRIKE);
            h.assertTrue(cast.done()&&cast.launchedCarriers()==3,"Scatter did not launch three carriers");
            h.assertTrue(b.conserved()&&b.committed().compareTo(b.initial())<0,"Scatter put more than one carrier's share on one target");
            near(h,100-target.getHealth(),ReworkWorldAmounts.hp(b.initial().divide(3)),"A scatter carrier did not carry one third");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void pierce_meets_three_distinct_targets_with_one_shared_total(GameTestHelper h){
        Rig rig=rig(h,3);Cow a=cow(rig,0,4),b2=cow(rig,0,5.5),c=cow(rig,0,7),d=cow(rig,0,8.5);aim(rig,center(a));
        var cast=start(h,rig,"投击贯");
        run(h,rig,40,null,()->{
            var b=cast.budget(STRIKE);float third=ReworkWorldAmounts.hp(b.initial().divide(3));
            near(h,100-a.getHealth(),third,"First pierced target");
            near(h,100-b2.getHealth(),third,"Second pierced target");
            near(h,100-c.getHealth(),third,"Third pierced target");
            h.assertTrue(d.getHealth()==100,"Pierce exceeded its purchased capacity");
            h.assertTrue(b.conserved()&&b.committed().compareTo(b.initial())<=0&&cast.carrier().uniqueTargets()==3,"Pierce total or capacity wrong");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void bounce_reflects_at_most_twice_without_resetting_its_path(GameTestHelper h){
        Rig rig=rig(h,4);
        for(int x=-2;x<=2;x++)for(int y=0;y<=5;y++){stone(rig,x,y,3);stone(rig,x,y,-3);}
        aim(rig,rig.origin().add(0,1.62,3));
        var cast=start(h,rig,"投击弹");
        run(h,rig,40,null,()->{
            h.assertTrue(cast.done()&&cast.bounces()==2,"Bounce count wrong: "+cast.bounces());
            h.assertTrue(cast.budget(STRIKE).committed().signum()==0,"Bouncing carrier spent budget without a target");
            h.assertTrue(rig.player().level().getBlockState(rig.base().offset(0,2,3)).is(Blocks.STONE),"Bounce changed blocks");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=90)
    public static void return_turns_on_first_contact_and_never_meets_it_twice(GameTestHelper h){
        Rig rig=rig(h,5);Cow target=cow(rig,0,4);aim(rig,center(target));
        var cast=start(h,rig,"投击返");
        run(h,rig,70,null,()->{
            var b=cast.budget(STRIKE);
            h.assertTrue(cast.done(),"Returning carrier never finished");
            h.assertTrue(b.conserved()&&b.committed().equals(b.initial()),"Return spent more or less than one paid share");
            near(h,100-target.getHealth(),ReworkWorldAmounts.hp(b.initial()),"Return met its first target twice");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void blast_splits_by_distance_stops_at_walls_and_keeps_blocks(GameTestHelper h){
        Rig rig=rig(h,6);Cow closest=cow(rig,0,4),next=cow(rig,0,5.5),hidden=cow(rig,2,4),far=cow(rig,0,9);
        stone(rig,1,0,4);stone(rig,1,1,4);aim(rig,center(closest));
        var cast=start(h,rig,"投爆");
        run(h,rig,40,null,()->{
            var b=cast.budget(BLAST);float first=100-closest.getHealth(),second=100-next.getHealth();
            h.assertTrue(cast.done()&&b.conserved(),"Blast carrier did not finish");
            h.assertTrue(first>second&&second>0,"Blast did not weight by distance: "+first+" / "+second);
            h.assertTrue(hidden.getHealth()==100,"Blast reached through a wall");
            h.assertTrue(far.getHealth()==100,"Blast exceeded its radius");
            h.assertTrue(Math.abs(first+second-ReworkWorldAmounts.hp(b.committed()))<.01f&&b.committed().compareTo(b.initial())<=0,
                    "Blast total exceeded its paid share");
            h.assertTrue(rig.player().level().getBlockState(rig.base().offset(1,0,4)).is(Blocks.STONE),"Blast broke a block");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void weight_converts_its_share_into_knockback_and_never_adds_damage(GameTestHelper h){
        Rig rig=rig(h,7);Cow target=cow(rig,0,4);aim(rig,center(target));double[] push={0};
        var cast=start(h,rig,"投击重");
        run(h,rig,40,()->push[0]=Math.max(push[0],target.getDeltaMovement().z),()->{
            var b=cast.budget(STRIKE);
            h.assertTrue(b.conserved()&&b.committed().equals(b.initial()),"Weighted strike did not spend its paid share");
            near(h,100-target.getHealth(),ReworkWorldAmounts.hp(b.initial().multiply(ExactValue.decimal(".85"))),"Weight did not convert 15% of the share");
            h.assertTrue(push[0]>0,"Weight produced no knockback along the flight");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void projected_heal_mends_an_ally(GameTestHelper h){
        Rig rig=rig(h,8);Wolf pet=wolf(rig,0,4);aim(rig,center(pet));float before=pet.getHealth();
        var cast=start(h,rig,"投愈");
        run(h,rig,40,null,()->{
            var b=cast.budget(HEAL);
            h.assertTrue(cast.done()&&b.conserved()&&b.committed().equals(b.initial()),"Projected heal did not spend its paid share");
            near(h,pet.getHealth()-before,ReworkWorldAmounts.hp(b.initial()),"Projected heal amount wrong");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void projected_heal_never_mends_an_enemy(GameTestHelper h){
        Rig rig=rig(h,11);Cow enemy=cow(rig,0,4);enemy.setHealth(50);aim(rig,center(enemy));
        var cast=start(h,rig,"投愈");
        run(h,rig,40,null,()->{
            h.assertTrue(cast.done()&&enemy.getHealth()==50,"Projected heal mended an enemy");
            h.assertTrue(cast.budget(HEAL).committed().signum()==0,"Refused heal still spent budget");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=40)
    public static void unsupported_plans_are_refused_before_payment(GameTestHelper h){
        Rig rig=rig(h,10);
        try{
            long intent=1;
            // 投蚀 (蚀 batch) and 投蚀叉/散/贯 (蚀补全, 2026-11-26) are supported; 投蚀重 (no impact share) stays out.
            // 投断 is supported since the 断 batch (2026-11-27), see ReworkSeverSealGameTests.
            // ASCII case index in messages: the Windows console garbles CJK in the test log.
            var plans=List.of("投蚀重","投击引","附击");
            for(int i=0;i<plans.size();i++)
                h.assertTrue(ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,intent++,request(plans.get(i)),FIXTURE)==null,"Unsupported plan admitted: U"+i+" (0=erode+weight 1=guide without target 2=attach-strike)");
            h.assertTrue(!MagicStates.state(rig.player()).reworkSessions().busy(),"Refused plan left a session");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),"Refused plan paid");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void guide_curves_to_the_owner_mark_off_the_crosshair(GameTestHelper h){
        Rig rig=rig(h,17);
        Cow target=cow(rig,2.2,12);
        aim(rig,rig.origin().add(0,center(target).y-rig.origin().y,12));
        var marks=MagicStates.state(rig.player()).reworkMarks();
        h.assertTrue(ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("投击引"),FIXTURE)==null,
                "Off-axis target did not require an authorized mark");
        h.assertTrue(marks.mark(rig.player(),target.getUUID(),null,0,200,ReworkServerSessions.clock(rig.player())),
                "Could not set up the owner's mark");
        var cast=start(h,rig,"投击引");
        run(h,rig,45,null,()->{
            var budget=cast.budget(STRIKE);
            h.assertTrue(cast.done()&&budget!=null&&budget.conserved()&&budget.committed().equals(budget.initial()),
                    "Guidance did not land its prepaid share on the mark");
            near(h,100-target.getHealth(),ReworkWorldAmounts.hp(budget.committed()),"Guidance changed the paid amount");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void guide_stops_steering_when_the_owner_mark_is_removed_in_flight(GameTestHelper h){
        Rig rig=rig(h,19);
        Cow target=cow(rig,2.2,12);
        aim(rig,rig.origin().add(0,center(target).y-rig.origin().y,12));
        var marks=MagicStates.state(rig.player()).reworkMarks();
        h.assertTrue(marks.mark(rig.player(),target.getUUID(),null,0,200,ReworkServerSessions.clock(rig.player())),
                "Could not set up the owner's mark");
        var cast=start(h,rig,"投击引");
        boolean[] cleared={false};
        run(h,rig,45,()->{
            if(!cleared[0]&&cast.carrier()!=null)cleared[0]=marks.unmark(target.getUUID());
        },()->{
            var budget=cast.budget(STRIKE);
            h.assertTrue(cleared[0]&&cast.done()&&budget!=null&&budget.conserved(),
                    "The carrier did not launch and settle after its lock was cleared");
            h.assertTrue(target.getHealth()==100&&budget.committed().signum()==0,"The carrier kept tracking an unauthorized target");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,
                    "Losing the target in flight refunded the launch");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=70)
    public static void guide_stops_before_payment_if_its_target_becomes_occluded(GameTestHelper h){
        Rig rig=rig(h,18);
        Cow target=cow(rig,0,8);
        aim(rig,center(target));
        var cast=start(h,rig,"投击引");
        for(int x=-1;x<=1;x++)for(int y=0;y<=2;y++)stone(rig,x,y,3);
        run(h,rig,35,null,()->{
            h.assertTrue(cast.done()&&cast.carrier()==null&&target.getHealth()==100,"Hidden target still opened a carrier");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(1000)),
                    "Losing the target before launch charged the wand");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void owner_invalidation_discards_a_launched_carrier_without_refund(GameTestHelper h){
        Rig rig=rig(h,9);Cow far=cow(rig,0,12);aim(rig,center(far));boolean[] cancelled={false};
        var cast=start(h,rig,"投击");
        run(h,rig,40,()->{
            if(!cancelled[0]&&cast.carrier()!=null){cancelled[0]=true;ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.BINDING_INVALID);}
        },()->{
            h.assertTrue(cancelled[0],"Carrier never launched");
            h.assertTrue(far.getHealth()==100,"Invalidated owner's carrier still hit");
            h.assertTrue(cast.carrier().closed()&&cast.budget(STRIKE).committed().signum()==0,"Invalidated carrier kept or spent budget");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(1000))<0,"Invalidation refunded a launched carrier");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void plain_projection_stops_short_of_a_target_beyond_its_range(GameTestHelper h){
        Rig rig=rig(h,12);Cow far=cow(rig,0,30);aim(rig,center(far));
        var cast=start(h,rig,"投击");
        h.assertTrue(ReworkWorldAmounts.hp(cast.plan().effects().get(0).spatial().range())<29,"Plain range unexpectedly reaches 30 blocks");
        run(h,rig,60,null,()->{
            h.assertTrue(cast.done()&&far.getHealth()==100,"Carrier flew beyond its frozen range");
            h.assertTrue(cast.budget(STRIKE).committed().signum()==0,"Out-of-range carrier spent budget");h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void reach_extends_range_by_half_and_meets_the_far_target(GameTestHelper h){
        Rig rig=rig(h,13);Cow far=cow(rig,0,30);aim(rig,center(far));
        var plain=ReworkPlanCompiler.compile(request("投击"));
        var cast=start(h,rig,"投击远");
        var range=cast.plan().effects().get(0).spatial().range();
        h.assertTrue(range.equals(plain.effects().get(0).spatial().range().multiply(ExactValue.decimal("1.5")).min(ExactValue.of(48))),"远 did not multiply range by 1.5");
        h.assertTrue(cast.plan().effects().get(0).spatial().radius().equals(plain.effects().get(0).spatial().radius()),"远 changed a radius");
        run(h,rig,60,null,()->{
            var b=cast.budget(STRIKE);
            h.assertTrue(b.committed().equals(b.initial()),"Reach carrier missed the far target");
            near(h,100-far.getHealth(),ReworkWorldAmounts.hp(b.initial()),"Reach changed the amount");h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=80)
    public static void haste_arrives_before_linger_without_changing_the_amount(GameTestHelper h){
        Rig fast=rig(h,14),slow=rig(h,15);h.assertTrue(slow.base().getY()-fast.base().getY()==8,"Rig lanes merged: "+fast.base()+" / "+slow.base());Cow a=cow(fast,0,12),b=cow(slow,0,12);aim(fast,center(a));aim(slow,center(b));
        var quick=start(h,fast,"投击疾");var lazy=start(h,slow,"投击滞");
        var base=ReworkPlanCompiler.compile(request("投击")).effects().get(0).spatial().speed();
        h.assertTrue(quick.plan().effects().get(0).spatial().speed().equals(base.multiply(ExactValue.decimal("1.4"))),"疾 speed factor wrong");
        h.assertTrue(lazy.plan().effects().get(0).spatial().speed().equals(base.multiply(ExactValue.decimal(".55"))),"滞 speed factor wrong");
        int[] hitFast={-1},hitSlow={-1},tick={0};
        for(int i=1;i<=60;i++)h.runAfterDelay(i,()->{
            tick[0]++;
            if(!fast.player().isRemoved())ReworkProjectiles.tick(fast.player());
            if(!slow.player().isRemoved())ReworkProjectiles.tick(slow.player());
            if(hitFast[0]<0&&a.getHealth()<100)hitFast[0]=tick[0];
            if(hitSlow[0]<0&&b.getHealth()<100)hitSlow[0]=tick[0];
        });
        h.runAfterDelay(61,()->{try{
            h.assertTrue(hitFast[0]>0&&hitSlow[0]>0,"A speed-modified carrier never arrived: "+hitFast[0]+"/"+hitSlow[0]);
            h.assertTrue(hitFast[0]<hitSlow[0],"疾 did not arrive before 滞: "+hitFast[0]+" vs "+hitSlow[0]);
            near(h,100-a.getHealth(),ReworkWorldAmounts.hp(quick.budget(STRIKE).initial()),"疾 changed the amount");
            near(h,100-b.getHealth(),ReworkWorldAmounts.hp(lazy.budget(STRIKE).initial()),"滞 changed the amount");h.succeed();
        }finally{cleanup(fast);cleanup(slow);}});
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void expand_and_focus_change_only_the_blast_radius(GameTestHelper h){
        var plain=ReworkPlanCompiler.compile(request("投爆")).effects().get(0);
        var wide=ReworkPlanCompiler.compile(request("投爆扩")).effects().get(0);
        var tight=ReworkPlanCompiler.compile(request("投爆凝")).effects().get(0);
        h.assertTrue(wide.spatial().radius().equals(plain.spatial().radius().multiply(ExactValue.decimal("1.5")).min(ExactValue.of(6))),"扩 radius factor wrong");
        h.assertTrue(tight.spatial().radius().equals(plain.spatial().radius().multiply(ExactValue.decimal(".65"))),"凝 radius factor wrong");
        h.assertTrue(wide.spatial().range().equals(plain.spatial().range())&&tight.spatial().range().equals(plain.spatial().range()),"Radius modifier changed range");
        // Same word count, neither is a damage word: the paid total must be identical (no extra share from 凝).
        h.assertTrue(tight.output().ledgerBudget().equals(wide.output().ledgerBudget()),"凝/扩 changed the damage total: "+tight.output().ledgerBudget()+" vs "+wide.output().ledgerBudget());
        h.succeed();
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void fork_is_three_carriers_and_never_nine_with_scatter(GameTestHelper h){
        var forked=ReworkPlanCompiler.compile(request("投击叉")).effects().get(0).spatial();
        var both=ReworkPlanCompiler.compile(request("投击散叉"));
        h.assertTrue(forked.branches()==3,"叉 is not three carriers");
        h.assertTrue(both.effects().get(0).spatial().branches()==3,"散+叉 multiplied carriers");
        Rig rig=rig(h,16);Cow target=cow(rig,0,5);aim(rig,center(target));
        var cast=start(h,rig,"投击叉");
        run(h,rig,40,null,()->{
            var b=cast.budget(STRIKE);
            h.assertTrue(cast.launchedCarriers()==3&&b.conserved()&&b.committed().compareTo(b.initial())<0,"Fork total or carrier count wrong");
            near(h,100-target.getHealth(),ReworkWorldAmounts.hp(b.initial().divide(3)),"A fork carrier did not carry one third");h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=90)
    public static void chain_heal_uses_one_weighted_budget_on_distinct_allies(GameTestHelper h){
        Rig rig=rig(h,20);
        Wolf first=wolf(rig,0,4), second=wolf(rig,2,6), third=wolf(rig,4,6), fourth=wolf(rig,6,6);
        aim(rig,center(first));
        var cast=start(h,rig,"投愈链");
        run(h,rig,55,null,()->{
            var budget=cast.budget(HEAL);
            h.assertTrue(budget!=null&&budget.conserved()&&budget.committed().equals(budget.initial()),
                    "Chain did not conserve its shared allowance");
            float base=ReworkWorldAmounts.hp(budget.initial().divide(ExactValue.decimal("2.19")));
            near(h,first.getHealth()-10,base,"First chain share");
            near(h,second.getHealth()-10,base*.7f,"Second chain share");
            near(h,third.getHealth()-10,base*.49f,"Third chain share");
            h.assertTrue(fourth.getHealth()==10&&cast.carrier().uniqueTargets()==3,"Chain exceeded its paid capacity");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=90)
    public static void echo_blast_recurs_at_its_first_contact_not_at_the_moved_target(GameTestHelper h){
        Rig rig=rig(h,21);
        Cow first=cow(rig,0,5), later=cow(rig,5,5);
        aim(rig,center(first));
        var cast=start(h,rig,"投爆回");
        Vec3 firstPos=first.position(), laterPos=later.position();
        long[] hit={-1,-1};
        run(h,rig,60,()->{
            long now=ReworkServerSessions.clock(rig.player());
            if(hit[0]<0&&first.getHealth()<100){
                hit[0]=now;
                first.setPos(laterPos);
                later.setPos(firstPos);
            }
            if(hit[1]<0&&later.getHealth()<100)hit[1]=now;
        },()->{
            var budget=cast.budget(BLAST);
            h.assertTrue(hit[0]>=0&&hit[1]-hit[0]==20,"Echo did not follow its initial impact after 20 ticks");
            near(h,100-first.getHealth(),100-later.getHealth(),"Echo did not split the same impact budget");
            h.assertTrue(budget!=null&&budget.conserved()&&budget.committed().compareTo(budget.initial())<=0,
                    "Echo exceeded its paid allowance");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=95)
    public static void burst_releases_three_real_carriers_for_one_payment_and_hits_ten_ticks_apart(GameTestHelper h){
        Rig rig=rig(h,22);
        Cow target=cow(rig,0,7);
        aim(rig,center(target));
        var cast=start(h,rig,"投击连");
        List<Long> release=new ArrayList<>(), hits=new ArrayList<>();
        float[] hp={100};
        run(h,rig,65,()->{
            long now=ReworkServerSessions.clock(rig.player());
            if(cast.launchedCarriers()>release.size())release.add(now);
            if(target.getHealth()<hp[0]){ hp[0]=target.getHealth(); hits.add(now); }
        },()->{
            var budget=cast.budget(STRIKE);
            h.assertTrue(release.size()==3&&release.get(1)-release.get(0)==10&&release.get(2)-release.get(1)==10,
                    "Burst did not release at offsets 0, 10 and 20: "+release);
            h.assertTrue(hits.size()==3&&hits.get(1)-hits.get(0)>=10&&hits.get(2)-hits.get(1)>=10,
                    "Burst did not land three legal hits with native invulnerability: "+hits);
            near(h,100-target.getHealth(),ReworkWorldAmounts.hp(budget.initial()),"Burst damage discarded or duplicated");
            h.assertTrue(budget.conserved()&&budget.committed().equals(budget.initial()),"Burst duplicated its budget");
            var paid=ExactValue.of(1000).subtract(WandItem.extraExact(rig.wand(),MagicSource.SAN));
            h.assertTrue(paid.equals(ExactValue.decimal(cast.plan().price().totalPriceU().toString())),
                    "Burst paid more than its single package: "+paid);
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=95)
    public static void burst_ramp_changes_each_hit_but_spends_the_budget_only_once(GameTestHelper h) {
        Rig rig=rig(h,23);
        Cow target=cow(rig,0,7);
        aim(rig,center(target));
        var cast=start(h,rig,"投击连渐");
        List<Float> hits=new ArrayList<>();
        float[] health={100};
        run(h,rig,65,()->{
            if (health[0]>target.getHealth()) hits.add(health[0]-target.getHealth());
            health[0]=target.getHealth();
        },()->{
            var budget=cast.budget(STRIKE);
            h.assertTrue(hits.size()==3 && hits.get(0)<hits.get(1) && hits.get(1)<hits.get(2),
                    "Burst ramp did not increase the three actual hits: "+hits);
            near(h,100-target.getHealth(),ReworkWorldAmounts.hp(budget.initial()),"Burst ramp changed the total");
            var paid=ExactValue.of(1000).subtract(WandItem.extraExact(rig.wand(),MagicSource.SAN));
            h.assertTrue(paid.equals(ExactValue.decimal(cast.plan().price().totalPriceU().toString())),"Burst ramp paid twice");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=95)
    public static void swapping_wands_stops_unsent_burst_shots_without_refund(GameTestHelper h) {
        Rig rig=rig(h,24);
        Cow target=cow(rig,0,7);
        aim(rig,center(target));
        var cast=start(h,rig,"投击连");
        run(h,rig,65,()->{
            if (cast.launchedCarriers()==1 && rig.player().getMainHandItem()==rig.wand())
                rig.player().setItemInHand(InteractionHand.MAIN_HAND,rig.wand().copy());
        },()->{
            h.assertTrue(cast.done() && cast.launchedCarriers()==1,"Swapped wand still fired delayed shots");
            near(h,100-target.getHealth(),ReworkWorldAmounts.hp(cast.budget(STRIKE).initial())/3,"Already launched shot was lost");
            var paid=ExactValue.of(1000).subtract(WandItem.extraExact(rig.wand(),MagicSource.SAN));
            h.assertTrue(paid.equals(ExactValue.decimal(cast.plan().price().totalPriceU().toString())),"Swap refunded the prepaid cast");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=90)
    public static void single_target_echo_never_changes_recipient_at_the_old_impact(GameTestHelper h) {
        Rig rig=rig(h,25);
        Cow first=cow(rig,0,5), later=cow(rig,5,5);
        aim(rig,center(first));
        var cast=start(h,rig,"你投爆回");
        Vec3 original=first.position(), outside=later.position();
        boolean[] moved={false};
        run(h,rig,60,()->{
            if (!moved[0] && first.getHealth()<100) {
                moved[0]=true;
                first.setPos(outside);
                later.setPos(original);
            }
        },()->{
            h.assertTrue(moved[0] && later.getHealth()==100 && cast.carrier().uniqueTargets()==1,
                    "Single-target echo changed recipient: moved="+moved[0]+", laterHP="+later.getHealth()+", targets="+cast.carrier().uniqueTargets()+", firstHP="+first.getHealth()+", firstPos="+first.position());
            h.succeed();
        });
    }

    // ---------- fixtures ----------

    private static Rig rig(GameTestHelper h,int lane){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-proj"));
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-3;x<=3;x++)for(int z=-4;z<=14;z++)surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        int safeY=Math.max(anchor.getY()+40,surface+6)+lane*8; // Clamp first, then offset: lanes never merge on high terrain.
        BlockPos base=new BlockPos(anchor.getX(),safeY,anchor.getZ());
        Vec3 origin=Vec3.atBottomCenterOf(base);p.moveTo(origin.x,origin.y,origin.z,0,0);
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        return new Rig(p,wand,origin,base,new ArrayList<>(),new ArrayList<>());
    }
    private static ReworkProjectiles.Cast start(GameTestHelper h,Rig rig,String text){
        var cast=ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,1,request(text),FIXTURE);
        if(cast==null){cleanup(rig);h.fail("Projectile fixture failed admission: "+text);}
        return cast;
    }
    private static ReworkPlanCompiler.Request request(String text){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    /** Drives the owner tick once per game tick, then runs {@code check} and always cleans up. */
    private static void run(GameTestHelper h,Rig rig,int ticks,Runnable perTick,Runnable check){
        for(int i=1;i<=ticks;i++)h.runAfterDelay(i,()->{
            if(rig.player().isRemoved())return;
            ReworkProjectiles.tick(rig.player());
            if(perTick!=null)perTick.run();
        });
        h.runAfterDelay(ticks+1,()->{try{check.run();}finally{cleanup(rig);}});
    }
    private static Vec3 center(Entity e){return e.getBoundingBox().getCenter();}
    private static void aim(Rig rig,Vec3 point){
        var p=rig.player();Vec3 d=point.subtract(p.getEyePosition());double flat=Math.sqrt(d.x*d.x+d.z*d.z);
        float yaw=(float)(Mth.atan2(d.z,d.x)*(180/Math.PI))-90f,pitch=(float)-(Mth.atan2(d.y,flat)*(180/Math.PI));
        p.setYRot(yaw);p.setXRot(pitch);p.yRotO=yaw;p.xRotO=pitch;
        p.setYHeadRot(yaw);p.yHeadRotO=yaw;p.yBodyRot=yaw;p.yBodyRotO=yaw;
    }
    private static Cow cow(Rig rig,double dx,double dz){
        var level=rig.player().serverLevel();Cow cow=EntityType.COW.create(level);Vec3 at=rig.origin().add(dx,0,dz);
        cow.moveTo(at.x,at.y,at.z,0,0);cow.setNoAi(true);cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);cow.setHealth(100);
        level.addFreshEntity(cow);rig.entities().add(cow);return cow;
    }
    private static Wolf wolf(Rig rig,double dx,double dz){
        var level=rig.player().serverLevel();Wolf wolf=EntityType.WOLF.create(level);Vec3 at=rig.origin().add(dx,0,dz);
        wolf.moveTo(at.x,at.y,at.z,0,0);wolf.setNoAi(true);wolf.setNoGravity(true);
        wolf.setTame(true);wolf.setOwnerUUID(rig.player().getUUID());
        wolf.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);wolf.setHealth(10);
        level.addFreshEntity(wolf);rig.entities().add(wolf);return wolf;
    }
    private static void stone(Rig rig,int dx,int dy,int dz){
        BlockPos pos=rig.base().offset(dx,dy,dz);rig.player().serverLevel().setBlock(pos,Blocks.STONE.defaultBlockState(),3);rig.blocks().add(pos);
    }
    private static void cleanup(Rig rig){
        ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.BINDING_INVALID);
        rig.player().removeAllEffects();rig.player().discard();rig.entities().forEach(Entity::discard);
        for(BlockPos pos:rig.blocks())rig.player().serverLevel().setBlock(pos,Blocks.AIR.defaultBlockState(),3);
    }
    private static void near(GameTestHelper h,float actual,float expected,String reason){
        h.assertTrue(Math.abs(actual-expected)<.003f,reason+": "+actual+" != "+expected);
    }
}
