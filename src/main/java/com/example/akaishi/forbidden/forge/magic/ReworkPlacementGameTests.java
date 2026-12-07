package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.boss.chimera.ChimeraEntity;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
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
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 置 batch 1: one-shot strike/heal/blast at a top-face anchor. Authority permits below are fixtures. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkPlacementGameTests {
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_string";
    private static final int ANCHOR_DZ=6;
    private static final ReworkPlacements.Authority FIXTURE=new ReworkPlacements.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private static final ReworkServerSessions.Checks CHECKS=new ReworkServerSessions.Checks(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,UUID target){return true;}
    };
    private static final ReworkDirectCasts.Authority DIRECT=new ReworkDirectCasts.Authority(){
        public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
        public boolean target(ServerPlayer p,String effect,LivingEntity target){return true;}
    };
    private record Rig(ServerPlayer player,ItemStack wand,Vec3 origin,BlockPos base,List<Entity> entities,List<BlockPos> blocks){}
    private ReworkPlacementGameTests(){}

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_volume_splits_strike_evenly_between_legal_targets(GameTestHelper h){
        Rig rig=rig(h,0);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow a=cow(rig,at.add(1,0,0)),b=cow(rig,at.add(-1,0,0));
        double before=balance(rig);
        var cast=start(h,rig,"置击域");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(r.status()==ReworkPlacements.Status.APPLIED&&r.targets()==2,"Volume did not hit both: "+r);
            float total=ReworkWorldAmounts.hp(r.spent());
            near(h,100-a.getHealth(),total/2,"Volume share A");near(h,100-b.getHealth(),total/2,"Volume share B");
            h.assertTrue(balance(rig)<before,"Successful place was not paid");
            h.assertTrue(ReworkPlacements.execute(cast).status()==ReworkPlacements.Status.REPLAY,"Second execute was not a replay");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_volume_cuts_to_four_nearest_targets(GameTestHelper h){
        Rig rig=rig(h,1);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        List<Cow> near=List.of(cow(rig,at),cow(rig,at.add(1.2,0,0)),cow(rig,at.add(-1.2,0,0)),cow(rig,at.add(0,0,1.2)));
        List<Cow> far=List.of(cow(rig,at.add(1.4,0,-1.4)),cow(rig,at.add(-1.4,0,-1.4)));
        var cast=start(h,rig,"置击域");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(r.targets()==4,"Capacity is not four: "+r);
            for(Cow c:near)h.assertTrue(c.getHealth()<100,"A nearest target was skipped");
            for(Cow c:far)h.assertTrue(c.getHealth()==100,"A target beyond capacity was hit");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_ring_spares_only_bodies_fully_inside_the_inner_radius(GameTestHelper h){
        Rig rig=rig(h,2);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow inside=cow(rig,at),band=cow(rig,at.add(1.0,0,0)),outer=cow(rig,at.add(0,0,-1.6)); // Stay in the anchor chunk: neighbour chunk entity sections are not accessible in the test level.
        var cast=start(h,rig,"置击环");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            String diag=" anchor="+cast.anchor()+" inside="+inside.position()+"/"+inside.getHealth()+" band="+band.position()+"/"+band.getHealth()
                    +" outer="+outer.position()+"/"+outer.getHealth()+" "+r;
            h.assertTrue(inside.getHealth()==100,"Ring hit a body fully inside the inner radius:"+diag);
            h.assertTrue(band.getHealth()<100&&outer.getHealth()<100,"Ring missed a body reaching the band:"+diag);
            float total=ReworkWorldAmounts.hp(r.spent());
            near(h,(100-band.getHealth())+(100-outer.getHealth()),total,"Ring split does not add up");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_blast_detonates_at_anchor_and_walls_block_it(GameTestHelper h){
        Rig rig=rig(h,3);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        stone(rig,0,0,ANCHOR_DZ+1);
        Cow hidden=cow(rig,at.add(0,0,2.1)),open=cow(rig,at.add(0,0,-2.1));
        var cast=start(h,rig,"置爆");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(hidden.getHealth()==100,"Blast went through a wall");
            h.assertTrue(open.getHealth()<100&&r.targets()==1,"Blast missed the open target: "+r);
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_heal_volume_heals_allies_only(GameTestHelper h){
        Rig rig=rig(h,4);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Wolf ally=wolf(rig,at.add(1,0,0));Cow enemy=cow(rig,at.add(-1,0,0));enemy.setHealth(50);
        var cast=start(h,rig,"置愈域");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(ally.getHealth()>10,"Ally was not healed: "+r);
            h.assertTrue(enemy.getHealth()==50,"Heal reached a non-ally");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void place_reach_extends_anchor_range_from_twelve_to_eighteen(GameTestHelper h){
        Rig rig=rig(h,5);aimAnchor(rig,15);
        try{
            refused(h,rig,"置击域","Anchor beyond 12 blocks");
            var cast=ReworkPlacements.begin(rig.player(),InteractionHand.MAIN_HAND,2,request("置击域远"),FIXTURE);
            h.assertTrue(cast!=null,"远 did not reach a 15-block anchor");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void place_refuses_side_faces_sky_and_missing_clearance_before_payment(GameTestHelper h){
        Rig rig=rig(h,6);
        try{
            stone(rig,0,0,5);
            aim(rig,Vec3.atBottomCenterOf(rig.base().offset(0,0,5)).add(0,.5,-.5).add(0,0,-.01));
            refused(h,rig,"置击域","Side face");
            rig.player().serverLevel().setBlock(rig.base().offset(0,0,5),Blocks.AIR.defaultBlockState(),3);
            rig.player().setXRot(-30);rig.player().xRotO=-30;
            refused(h,rig,"置击域","Sky");
            aimAnchor(rig,ANCHOR_DZ);stone(rig,0,1,ANCHOR_DZ);
            refused(h,rig,"置击域","Missing two-block clearance");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void place_anchor_blocked_before_ready_tick_cancels_without_payment(GameTestHelper h){
        Rig rig=rig(h,7);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow c=cow(rig,at.add(1,0,0));double before=balance(rig);
        var cast=start(h,rig,"置击域");
        stone(rig,0,0,ANCHOR_DZ);
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(r.status()==ReworkPlacements.Status.ANCHOR_LOST,"Blocked anchor still executed: "+r);
            h.assertTrue(balance(rig)==before&&c.getHealth()==100,"Blocked anchor charged or hit");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void place_refuses_plans_outside_batch_one_before_payment(GameTestHelper h){
        Rig rig=rig(h,8);aimAnchor(rig,ANCHOR_DZ);
        try{
            // 置击域延 is supported since batch 2 and 置击旋 since batch 3 (2026-11-27); 延+场 stays refused,
            // 坠 still refuses 蚀 and 升 refuses 爆 before payment.
            for(String text:List.of("置击旋延","置蚀坠","置击触"))refused(h,rig,text,"Unsupported place plan");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void other_executors_refuse_place_plans(GameTestHelper h){
        Rig rig=rig(h,9);Vec3 at=aimAnchor(rig,ANCHOR_DZ);Cow c=cow(rig,at.add(1,0,0));
        try{
            double before=balance(rig);
            h.assertTrue(ReworkDirectCasts.begin(rig.player(),InteractionHand.MAIN_HAND,1,request("置击域"),c,DIRECT)==null,"Direct executor admitted 置");
            h.assertTrue(ReworkProjectiles.begin(rig.player(),InteractionHand.MAIN_HAND,2,request("置击域"),CHECKS)==null,"Projectile executor admitted 置");
            h.assertTrue(ReworkChannels.begin(rig.player(),InteractionHand.MAIN_HAND,3,request("置击域"),CHECKS)==null,"Channel executor admitted 置");
            h.assertTrue(balance(rig)==before&&c.getHealth()==100,"A refusal charged or hit");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void point_place_strike_hits_only_the_column_target_with_the_whole_amount(GameTestHelper h){
        Rig rig=rig(h,10);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow on=cow(rig,at),beside=cow(rig,at.add(1.0,0,0));
        var cast=start(h,rig,"置击");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(r.status()==ReworkPlacements.Status.APPLIED&&r.targets()==1,"Point place did not hit one target: "+r);
            near(h,100-on.getHealth(),ReworkWorldAmounts.hp(r.spent()),"Point place did not land the whole amount");
            h.assertTrue(beside.getHealth()==100,"Point place hit a body outside the column");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void point_place_heal_heals_the_ally_in_the_column(GameTestHelper h){
        Rig rig=rig(h,11);Vec3 at=aimAnchor(rig,ANCHOR_DZ);Wolf ally=wolf(rig,at);
        var cast=start(h,rig,"置愈");
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(ally.getHealth()>10&&r.targets()==1,"Point heal missed the ally: "+r);
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty",timeoutTicks=20)
    public static void point_place_refuses_before_payment_when_the_column_has_no_legal_target(GameTestHelper h){
        Rig rig=rig(h,12);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        try{
            refused(h,rig,"置击","Empty column");
            cow(rig,at.add(1.0,0,0));refused(h,rig,"置击","Target only beside the column");
            wolf(rig,at);refused(h,rig,"置击","Only an ally in the column");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=60)
    public static void point_place_target_leaving_before_ready_is_still_charged(GameTestHelper h){
        Rig rig=rig(h,13);Vec3 at=aimAnchor(rig,ANCHOR_DZ);
        Cow c=cow(rig,at);double before=balance(rig);
        var cast=start(h,rig,"置击");
        Vec3 away=at.add(3,0,0);c.moveTo(away.x,away.y,away.z,0,0); // Same chunk as the anchor.
        atReady(h,rig,cast,()->{
            var r=ReworkPlacements.execute(cast);
            h.assertTrue(r.status()==ReworkPlacements.Status.EMPTY&&r.targets()==0,"Empty column was not an empty settlement: "+r);
            h.assertTrue(balance(rig)<before,"Empty point settlement was refunded");
            h.assertTrue(c.getHealth()==100,"A target outside the column was hit");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty", timeoutTicks=75)
    public static void region_trigger_requires_a_new_entry_and_uses_one_prepaid_payload(GameTestHelper h) {
        Rig rig = rig(h, 0);
        Vec3 at = aimAnchor(rig, ANCHOR_DZ);
        Cow occupant = cow(rig, at);
        Cow second = cow(rig, at.add(5, 0, 0));
        var cast = start(h, rig, "置爆触");
        triggerAtReady(h, rig, cast.session(), () -> {
            h.assertTrue(ReworkPlacements.execute(cast).status() == ReworkPlacements.Status.LAUNCHED,
                    "Prepaid region failed to launch");
            double paid = balance(rig);
            h.assertTrue(paid < 1000 && occupant.getHealth() == 100, "Creation hit an occupant or skipped payment");
            h.runAfterDelay(1, () -> {
                ReworkServerSessions.advance(rig.player());
                h.assertTrue(!cast.done() && occupant.getHealth() == 100, "Initial occupant triggered the region");
            });
            h.runAfterDelay(2, () -> {
                occupant.moveTo(at.x + 5, at.y, at.z - 2, 0, 0);
                ReworkServerSessions.advance(rig.player());
                h.assertTrue(!cast.done(), "Leaving triggered the region");
            });
            h.runAfterDelay(3, () -> {
                occupant.moveTo(at.x, at.y, at.z, 0, 0);
                second.moveTo(at.x + 1, at.y, at.z, 0, 0);
                ReworkServerSessions.advance(rig.player());
                h.assertTrue(cast.done() && cast.outcome().targets() == 2 && occupant.getHealth() < 100 && second.getHealth() < 100,
                        "The one fired payload did not select both survivors: " + cast.outcome());
                h.assertTrue(balance(rig) == paid, "Firing charged the spell twice");
            });
            h.runAfterDelay(4, () -> {
                try {
                    float health = occupant.getHealth();
                    ReworkServerSessions.advance(rig.player());
                    h.assertTrue(occupant.getHealth() == health && cast.carrier().closed() && balance(rig) == paid,
                            "Consumed trigger remained active");
                    h.succeed();
                } finally { cleanup(rig); }
            });
        });
    }

    @GameTest(template="brewing_empty", timeoutTicks=150)
    public static void region_trigger_expires_at_one_hundred_ticks_without_damage_or_refund(GameTestHelper h) {
        Rig rig = rig(h, 1);
        Vec3 at = aimAnchor(rig, ANCHOR_DZ);
        Cow entrant = cow(rig, at.add(5, 0, 0));
        var cast = start(h, rig, "置爆触");
        triggerAtReady(h, rig, cast.session(), () -> {
            h.assertTrue(ReworkPlacements.execute(cast).status() == ReworkPlacements.Status.LAUNCHED, "Region failed to launch");
            double paid = balance(rig);
            h.assertTrue(cast.carrier().deadline() - cast.carrier().start() == 100, "Wrong region lifetime");
            h.runAfterDelay(99, () -> {
                ReworkServerSessions.advance(rig.player());
                h.assertTrue(!cast.done(), "Region closed before its deadline");
            });
            h.runAfterDelay(100, () -> {
                try {
                    entrant.moveTo(at.x, at.y, at.z, 0, 0);
                    ReworkServerSessions.advance(rig.player());
                    h.assertTrue(cast.done() && cast.carrier().closed() && cast.outcome().spent().signum() == 0,
                            "Region was still armed on its deadline");
                    h.assertTrue(entrant.getHealth() == 100 && balance(rig) == paid, "Expiry detonated or refunded the region");
                    h.succeed();
                } finally { cleanup(rig); }
            });
        });
    }

    @GameTest(template="brewing_empty", timeoutTicks=75)
    public static void self_sever_clears_a_prepaid_region_without_firing_it(GameTestHelper h) {
        Rig rig = rig(h, 2);
        Vec3 at = aimAnchor(rig, ANCHOR_DZ);
        Cow entrant = cow(rig, at.add(5, 0, 0));
        var cast = start(h, rig, "置爆触");
        atReady(h, rig, cast, () -> {
            h.assertTrue(ReworkPlacements.execute(cast).status() == ReworkPlacements.Status.LAUNCHED, "Region failed to launch");
            double paid = balance(rig);
            h.assertTrue(ReworkSever.selfItems(rig.player()).equals(List.of(ReworkSever.Item.TRAP)), "我断 did not see the live trap");
            h.assertTrue(ReworkSever.selfApply(rig.player()) == 1 && ReworkSever.selfApply(rig.player()) == 0,
                    "我断 did not consume exactly one trap");
            entrant.moveTo(at.x, at.y, at.z, 0, 0);
            h.assertTrue(cast.done() && cast.carrier().closed() && entrant.getHealth() == 100 && balance(rig) == paid,
                    "Removing the region detonated or refunded it");
            h.succeed();
        });
    }

    @GameTest(template="brewing_empty", timeoutTicks=75)
    public static void attached_mark_waits_for_positive_native_damage_and_blasts_once(GameTestHelper h) {
        Rig rig = rig(h, 3);
        Vec3 at = aimAnchor(rig, ANCHOR_DZ);
        Cow marked = cow(rig, at);
        Cow bystander = cow(rig, at.add(1.25, 0, 0));
        var cast = ReworkAttachedFields.begin(rig.player(), InteractionHand.MAIN_HAND, 1, request("附标触爆"), marked, DIRECT);
        if (cast == null) {
            cleanup(rig);
            h.fail("附标触爆 refused");
            return;
        }
        var marks = MagicStates.state(rig.player()).reworkMarks();
        var source = rig.player().damageSources().playerAttack(rig.player());
        triggerAtReady(h, rig, cast.session(), () -> {
            h.assertTrue(ReworkAttachedFields.execute(cast).status() == ReworkPlacements.Status.LAUNCHED, "Mark failed to launch");
            h.assertTrue(marks.live(rig.player(), ReworkServerSessions.clock(rig.player())).size() == 1,
                    "No exact mark was installed");
            double paid = balance(rig);
            h.runAfterDelay(1, () -> {
                marked.setAbsorptionAmount(5);
                marked.hurt(source, 1f);
                h.assertTrue(marked.getHealth() == 100 && marks.marked(rig.player(), marked.getUUID(), ReworkServerSessions.clock(rig.player())),
                        "An absorbed hit consumed the mark");
                ReworkServerSessions.advance(rig.player());
            });
            h.runAfterDelay(2, () -> {
                marked.setAbsorptionAmount(0);
                marked.invulnerableTime = 0;
                marked.hurt(source, 1f);
                h.assertTrue(marked.getHealth() < 100 && !marks.marked(rig.player(), marked.getUUID(), ReworkServerSessions.clock(rig.player())),
                        "Effective hit did not consume the exact mark");
                ReworkServerSessions.advance(rig.player());
                h.assertTrue(bystander.getHealth() == 100, "Mark reentered the hit settlement");
            });
            h.runAfterDelay(3, () -> {
                try {
                    ReworkServerSessions.advance(rig.player());
                    h.assertTrue(cast.done() && cast.carrier().closed() && cast.outcome().spent().signum() > 0
                            && bystander.getHealth() < 100 && balance(rig) == paid, "Mark did not settle its prepaid blast once");
                    h.succeed();
                } finally { cleanup(rig); }
            });
        });
    }

    @GameTest(template="brewing_empty", timeoutTicks=75)
    public static void decoy_trigger_requires_an_armed_hostile_hit_and_keeps_no_decoy(GameTestHelper h) {
        Rig rig = rig(h, 4);
        Vec3 at = aimAnchor(rig, ANCHOR_DZ);
        Cow attacker = cow(rig, at.add(1.25, 0, 0));
        var cast = start(h, rig, "置影触爆");
        var decoys = MagicStates.state(rig.player()).reworkDecoys();
        var source = attacker.damageSources().mobAttack(attacker);
        triggerAtReady(h, rig, cast.session(), () -> {
            h.assertTrue(ReworkPlacements.execute(cast).status() == ReworkPlacements.Status.LAUNCHED, "Decoy failed to launch");
            double paid = balance(rig);
            var decoy = decoys.live(rig.player(), ReworkServerSessions.clock(rig.player()));
            h.assertTrue(decoy != null && !decoy.hurt(source, 2f) && !decoy.isRemoved(), "An unarmed decoy took a hit");
            h.runAfterDelay(1, () -> {
                h.assertTrue(!decoy.hurt(rig.player().damageSources().playerAttack(rig.player()), 2f) && !decoy.isRemoved(),
                        "Owner triggered its own decoy");
                h.assertTrue(decoy.hurt(source, 2f) && decoy.isRemoved()
                        && decoys.live(rig.player(), ReworkServerSessions.clock(rig.player())) == null
                        && !decoy.hurt(source, 2f), "A hostile hit did not consume exactly one decoy");
                h.assertTrue(attacker.getHealth() == 100, "Decoy reentered the hit settlement");
            });
            h.runAfterDelay(2, () -> {
                try {
                    ReworkServerSessions.advance(rig.player());
                    h.assertTrue(cast.done() && cast.carrier().closed() && cast.outcome().spent().signum() > 0
                            && attacker.getHealth() < 100 && balance(rig) == paid, "Decoy did not settle its prepaid blast once");
                    h.succeed();
                } finally { cleanup(rig); }
            });
        });
    }

    @GameTest(template="brewing_empty", timeoutTicks=75)
    public static void chimera_dragon_shield_only_triggers_a_mark_when_damage_reaches_health(GameTestHelper h) {
        Rig rig = rig(h, 14);
        Vec3 at = aimAnchor(rig, ANCHOR_DZ);
        var chimera = AkaishiForbiddenEntities.CHIMERA.get().create(h.getLevel());
        var shield = new CompoundTag();
        shield.putInt("ChimeraDragonShieldTicks", 80);
        shield.putFloat("ChimeraDragonShieldCapacity", 2);
        chimera.readAdditionalSaveData(shield);
        chimera.moveTo(at.x, at.y, at.z, 0, 0);
        chimera.setNoAi(true);
        chimera.setNoGravity(true);
        chimera.setHealth(chimera.getMaxHealth());
        rig.entities().add(chimera);
        h.assertTrue(h.getLevel().addFreshEntity(chimera), "Chimera was not added to the fixture");
        Cow bystander = cow(rig, at.add(2, 0, 0));
        var cast = ReworkAttachedFields.begin(rig.player(), InteractionHand.MAIN_HAND, 1, request("附标触爆"), chimera, DIRECT);
        if (cast == null) {
            cleanup(rig);
            h.fail("Chimera could not be marked");
            return;
        }
        var marks = MagicStates.state(rig.player()).reworkMarks();
        var source = rig.player().damageSources().playerAttack(rig.player());
        triggerAtReady(h, rig, cast.session(), () -> {
            h.assertTrue(ReworkAttachedFields.execute(cast).status() == ReworkPlacements.Status.LAUNCHED, "Mark failed to launch");
            float health = chimera.getHealth();
            h.runAfterDelay(1, () -> {
                h.assertTrue(chimera.hurt(source, 1f) && chimera.getHealth() == health
                                && marks.marked(rig.player(), chimera.getUUID(), ReworkServerSessions.clock(rig.player())),
                        "Dragon shield did not absorb the first hit or the hit consumed the mark");
            });
            h.runAfterDelay(1 + ChimeraEntity.DAMAGE_INTERVAL_TICKS, () -> {
                h.assertTrue(chimera.hurt(source, 40f) && chimera.getHealth() < health
                                && !marks.marked(rig.player(), chimera.getUUID(), ReworkServerSessions.clock(rig.player())),
                        "The hit that exhausted dragon shield did not consume the mark");
                h.assertTrue(bystander.getHealth() == 100, "Chimera triggered the blast inside its damage callback");
            });
            h.runAfterDelay(2 + ChimeraEntity.DAMAGE_INTERVAL_TICKS, () -> {
                try {
                    ReworkServerSessions.advance(rig.player());
                    h.assertTrue(cast.done() && cast.carrier().closed() && bystander.getHealth() < 100,
                            "Chimera mark did not detonate at the hit position");
                    h.succeed();
                } finally { cleanup(rig); }
            });
        });
    }

    @GameTest(template="brewing_empty", timeoutTicks=75)
    public static void decoy_blast_rechecks_the_attacker_even_outside_its_blast_area(GameTestHelper h) {
        Rig rig = rig(h, 15, "trap_team_caster");
        Vec3 at = aimAnchor(rig, ANCHOR_DZ);
        Cow attacker = cow(rig, at.add(-1.25, 0, 0));
        Cow bystander = cow(rig, at.add(1.25, 0, 0));
        var cast = start(h, rig, "置影触爆");
        var decoys = MagicStates.state(rig.player()).reworkDecoys();
        var source = attacker.damageSources().mobAttack(attacker);
        triggerAtReady(h, rig, cast.session(), () -> {
            h.assertTrue(ReworkPlacements.execute(cast).status() == ReworkPlacements.Status.LAUNCHED, "Decoy failed to launch");
            double paid = balance(rig);
            var decoy = decoys.live(rig.player(), ReworkServerSessions.clock(rig.player()));
            h.runAfterDelay(1, () -> {
                h.assertTrue(decoy != null && decoy.hurt(source, 2f) && decoy.isRemoved(),
                        "Hostile attack was not recorded");
                attacker.moveTo(at.x - 5, at.y, at.z, 0, 0);
                var scoreboard = h.getLevel().getScoreboard();
                var team = scoreboard.addPlayerTeam("trap_test_team");
                scoreboard.addPlayerToTeam(rig.player().getScoreboardName(), team);
                scoreboard.addPlayerToTeam(attacker.getScoreboardName(), team);
                h.runAfterDelay(1, () -> {
                    try {
                        h.assertTrue(rig.player().isAlliedTo(attacker), "Fixture failed to change the team");
                        ReworkServerSessions.advance(rig.player());
                        h.assertTrue(cast.done() && cast.carrier().closed() && cast.outcome().spent().signum() == 0
                                && bystander.getHealth() == 100 && balance(rig) == paid,
                                "A now-allied attacker outside the blast area still caused a blast or refund");
                        h.succeed();
                    } finally {
                        scoreboard.removePlayerTeam(team);
                        cleanup(rig);
                    }
                });
            });
        });
    }

    private static void triggerAtReady(GameTestHelper h, Rig rig, ReworkCastSessions.Session session, Runnable check) {
        h.runAfterDelay(session.readyTick() - ReworkServerSessions.clock(rig.player()), () -> {
            try {
                check.run();
            } catch (RuntimeException failure) {
                cleanup(rig);
                throw failure;
            }
        });
    }

    private static Rig rig(GameTestHelper h,int lane){
        return rig(h, lane, "rework-place");
    }

    private static Rig rig(GameTestHelper h, int lane, String playerName) {
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),playerName));
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);
        BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));int surface=Integer.MIN_VALUE;
        for(int x=-7;x<=7;x++)for(int z=-2;z<=18;z++)surface=Math.max(surface,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX()+x,anchor.getZ()+z));
        int safeY=Math.max(anchor.getY()+200,surface+6)+lane*6; // Clamp first, then offset: lanes never merge on high terrain.
        BlockPos base=new BlockPos(anchor.getX(),safeY,anchor.getZ());
        Vec3 origin=Vec3.atBottomCenterOf(base);p.moveTo(origin.x,origin.y,origin.z,0,0);
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,1000);
        var rig=new Rig(p,wand,origin,base,new ArrayList<>(),new ArrayList<>());
        for(int x=-6;x<=6;x++)for(int z=-1;z<=17;z++)stone(rig,x,-1,z); // Floor: anchors are its top faces.
        return rig;
    }
    /** Aims the eye at the top-face centre of floor block (0,-1,dz) and returns that anchor point. */
    private static Vec3 aimAnchor(Rig rig,int dz){
        Vec3 top=Vec3.atBottomCenterOf(rig.base().offset(0,0,dz));
        aim(rig,top.add(0,-.01,0));return top;
    }
    private static ReworkPlacements.Cast start(GameTestHelper h,Rig rig,String text){
        var cast=ReworkPlacements.begin(rig.player(),InteractionHand.MAIN_HAND,1,request(text),FIXTURE);
        if(cast==null){cleanup(rig);h.fail("Place fixture failed admission: "+text);}
        return cast;
    }
    private static void refused(GameTestHelper h,Rig rig,String text,String why){
        double before=balance(rig);
        var cast=ReworkPlacements.begin(rig.player(),InteractionHand.MAIN_HAND,1,request(text),FIXTURE);
        h.assertTrue(cast==null,why+": admitted "+text);
        h.assertTrue(balance(rig)==before,why+": charged "+text);
    }
    private static void atReady(GameTestHelper h,Rig rig,ReworkPlacements.Cast cast,Runnable check){
        long delay=Math.max(0,cast.session().readyTick()-ReworkServerSessions.clock(rig.player()));
        h.runAfterDelay(delay,()->{try{check.run();}finally{cleanup(rig);}});
    }
    private static ReworkPlanCompiler.Request request(String text){
        return ReworkPlanCompilerSelfCheck.request(text,ReworkWandProfile.of(TIP,HANDLE,CORE),"san",Map.of(),0,0,ExactValue.ONE,Set.of());
    }
    private static double balance(Rig rig){return WandItem.extra(rig.wand(),MagicSource.SAN);}
    private static void aim(Rig rig,Vec3 point){
        var p=rig.player();Vec3 d=point.subtract(p.getEyePosition());double flat=Math.sqrt(d.x*d.x+d.z*d.z);
        float yaw=(float)(Mth.atan2(d.z,d.x)*(180/Math.PI))-90f,pitch=(float)-(Mth.atan2(d.y,flat)*(180/Math.PI));
        p.setYRot(yaw);p.setXRot(pitch);p.yRotO=yaw;p.xRotO=pitch;
        p.setYHeadRot(yaw);p.yHeadRotO=yaw;p.yBodyRot=yaw;p.yBodyRotO=yaw;
    }
    private static Cow cow(Rig rig,Vec3 at){
        var level=rig.player().serverLevel();Cow cow=EntityType.COW.create(level);
        cow.moveTo(at.x,at.y,at.z,0,0);cow.setNoAi(true);cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);cow.setHealth(100);
        level.addFreshEntity(cow);rig.entities().add(cow);return cow;
    }
    private static Wolf wolf(Rig rig,Vec3 at){
        var level=rig.player().serverLevel();Wolf wolf=EntityType.WOLF.create(level);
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
        rig.player().removeAllEffects();rig.player().discard();
        // Boss health guards refuse discard(); UNLOADED_WITH_PLAYER is allowed and not saved back into the chunk (UNLOADED_TO_CHUNK would reload it).
        rig.entities().forEach(e->{if(e instanceof ChimeraEntity c)c.remove(Entity.RemovalReason.UNLOADED_WITH_PLAYER);else e.discard();});
        for(BlockPos pos:rig.blocks())rig.player().serverLevel().setBlock(pos,Blocks.AIR.defaultBlockState(),3);
    }
    private static void near(GameTestHelper h,float actual,float expected,String reason){
        h.assertTrue(Math.abs(actual-expected)<.003f,reason+": "+actual+" != "+expected);
    }
}
