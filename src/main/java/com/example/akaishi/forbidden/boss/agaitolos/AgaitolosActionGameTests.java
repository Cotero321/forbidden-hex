package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.function.BiConsumer;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class AgaitolosActionGameTests {
    private AgaitolosActionGameTests() { }

    // Only the target enters the world. The actual production director is stepped once per test tick;
    // no random vanilla target goal, duplicate scheduler, server clock manipulation or player is required.
    private record Rig(AgaitolosEntity boss, Pig victim, AgaitolosSkillDirector director) {
        void tick() { director.tick(boss); }
        void dispose() { victim.discard(); boss.discard(); }
    }

    private static Rig rig(GameTestHelper h) {
        for (int x = 3; x <= 11; x++) for (int z = 3; z <= 13; z++) {
            h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
            for (int y = 5; y <= 11; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        var boss = AkaishiForbiddenEntities.AGAITOLOS.get().create(h.getLevel());
        h.assertTrue(boss != null, "Queen not registered");
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(6, 5, 6)));
        boss.setPos(at);
        boss.initialRespawnDone = true;
        boss.setPhase(AgaitolosPhase.PHASE_1);
        AgaitolosPerchMachine.restore(boss, true);
        var victim = pig(h, at.add(0, 0, 2.65));
        boss.setTarget(victim);
        h.assertTrue(AgaitolosPerchMachine.ready(boss, true) && AgaitolosRoyalDuel.canReach(boss, victim), "Invalid ground/LOS fixture");
        return new Rig(boss, victim, new AgaitolosSkillDirector());
    }
    private static Pig pig(GameTestHelper h, Vec3 at) {
        Pig victim = EntityType.PIG.create(h.getLevel());
        h.assertTrue(victim != null, "Missing target");
        victim.setPos(at); victim.setNoAi(true); victim.setNoGravity(true);
        victim.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        victim.setHealth(100);
        h.assertTrue(h.getLevel().addFreshEntity(victim), "Target not added");
        return victim;
    }

    // 注意：check 回调是在原版 GameTestInfo 遍历回调表（Object2LongOpenHashMap）的过程中执行的。
    // 在这里只能追加一两个 runAfterDelay；一次追加很多会触发扩容重哈希，迭代器的 remove 随之失效，
    // 当前回调可能残留到下一 tick 被重放。需要逐 tick 检查的测试请在测试函数里一次注册完（见 sweepHit...）。
    private static void onSweep(GameTestHelper h, BiConsumer<Rig, Float> check) {
        Rig r = rig(h);
        r.tick(); // initial phase bookkeeping; selecting a first attack has a two-tick delay
        h.runAfterDelay(2, () -> {
            r.tick();
            assertOpening(h, r);
            check.accept(r, r.victim.getHealth());
        });
    }
    private static void assertOpening(GameTestHelper h, Rig r) {
        h.assertTrue("q_sweep".equals(r.boss.getVisualAction()) && r.boss.getVisualActionAge(0) == 0, "Opening sweep did not start at age zero " + why(r));
    }
    private static void finish(GameTestHelper h, Rig r) { r.dispose(); h.succeed(); }
    // 诊断用：开场挥砍没按时出现时，把可能挡住出招的前置条件一并写进失败信息
    private static String why(Rig r) {
        var b = r.boss;
        return "[clip=" + b.getVisualAction() + " age=" + b.getVisualActionAge(0) + " start=" + b.getVisualActionStart()
                + " now=" + b.level().getGameTime() + " perchState=" + b.getPerchState()
                + " readyGround=" + AgaitolosPerchMachine.ready(b, true) + " y=" + b.getY()
                + " support=" + AgaitolosMoveControl.support(b) + " reach=" + AgaitolosRoyalDuel.canReach(b, r.victim)
                + " los=" + b.hasLineOfSight(r.victim) + " signs=" + AgaitolosRoyalSigns.active(b)
                + " busy=" + b.royalDuel().busy() + " target=" + (b.getTarget() == r.victim) + " phase=" + b.getPhase()
                + " boss=" + b.position() + " victim=" + r.victim.position() + "]";
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 55)
    public static void sweepHitFollowsVisualClockAndOnlyHitsOnce(GameTestHelper h) {
        Rig r = rig(h);
        r.tick(); // initial phase bookkeeping; selecting a first attack has a two-tick delay
        float[] before = {Float.NaN};
        h.runAfterDelay(2, () -> { r.tick(); assertOpening(h, r); before[0] = r.victim.getHealth(); });
        // 41 个回调全部在测试函数里注册（此时回调表还没开始遍历），不在回调里批量追加，原因见 onSweep 的注释
        for (int tick = 1; tick <= 40; tick++) {
            int age = tick;
            h.runAfterDelay(2 + age, () -> {
                r.tick();
                h.assertTrue(r.boss.getVisualActionAge(0) == age, "Visual clock drift at " + age);
                float expected = before[0] - (age >= 18 ? 7 : 0);
                h.assertTrue(r.victim.getHealth() == expected, "Wrong damage/timing at " + age);
                h.assertTrue(r.boss.royalDuel().busy() == (age < 40), "Wrong recovery at " + age);
                if (age == 40) finish(h, r);
            });
        }
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 55)
    public static void dodgeDuringWindupKeepsRecoveryAndNoHit(GameTestHelper h) {
        onSweep(h, (r, before) -> {
            r.victim.setPos(r.boss.position().add(0, 0, 3.01));
            h.runAfterDelay(18, () -> { r.tick(); h.assertTrue(r.victim.getHealth() == before && r.boss.royalDuel().busy(), "Missed sweep hit or skipped recovery"); });
            h.runAfterDelay(40, () -> { r.tick(); h.assertTrue(!r.boss.isPerformingAction(), "Whiff did not release action"); finish(h, r); });
        });
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 35)
    public static void wallAfterTellStopsBlade(GameTestHelper h) {
        onSweep(h, (r, before) -> {
            var mid = BlockPos.containing(r.boss.position().lerp(r.victim.position(), .5));
            for (int y=0; y<4; y++) h.getLevel().setBlockAndUpdate(mid.above(y), Blocks.STONE.defaultBlockState());
            h.runAfterDelay(18, () -> { r.tick(); h.assertTrue(r.victim.getHealth() == before, "Blade passed through wall placed after tell"); finish(h,r); });
        });
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 35)
    public static void replacementAtImpactCannotInheritSwing(GameTestHelper h) {
        onSweep(h, (r, before) -> {
            Pig replacement = pig(h, r.boss.position().add(.7, 0, 2));
            float other = replacement.getHealth();
            h.runAfterDelay(18, () -> {
                r.boss.setTarget(replacement); r.tick();
                h.assertTrue(!r.boss.isPerformingAction() && r.victim.getHealth() == before && replacement.getHealth() == other, "Swapped target inherited an old hit");
                replacement.discard(); finish(h,r);
            });
        });
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 35)
    public static void reloadDoesNotReplayOldSwing(GameTestHelper h) {
        onSweep(h, (r, before) -> {
            var tag = new CompoundTag(); r.boss.addAdditionalSaveData(tag); r.boss.readAdditionalSaveData(tag);
            h.assertTrue(!r.boss.isPerformingAction() && !AgaitolosRoyalSigns.active(r.boss), "Reload retained an attack or hazard");
            h.runAfterDelay(18, () -> { r.tick(); h.assertTrue(r.victim.getHealth() == before, "Reload delivered the abandoned impact"); finish(h,r); });
        });
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 35)
    public static void damageCrossingThresholdCancelsBeforeAnotherTick(GameTestHelper h) {
        onSweep(h, (r, before) -> {
            r.boss.setHealth(r.boss.getMaxHealth() * .70f + .1f);
            r.boss.hurt(r.boss.damageSources().generic(), 12);
            h.assertTrue(r.boss.getPhase() == AgaitolosPhase.PHASE_2 && !r.boss.royalDuel().busy(), "Hurt returned with old phase/swing");
            h.runAfterDelay(18, () -> { r.tick(); h.assertTrue(r.victim.getHealth() == before && "q_phase2".equals(r.boss.getVisualAction()), "Old swing interrupted phase or hit during transition"); finish(h,r); });
        });
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 60)
    public static void noTargetCannotSpendOpening(GameTestHelper h) {
        Rig r = rig(h); r.boss.setTarget(null); r.tick();
        for (int i=1; i<=45; i++) h.runAfterDelay(i, r::tick);
        h.runAfterDelay(46, () -> {
            h.assertTrue(!r.boss.isPerformingAction(), "No-target idle consumed an action");
            r.boss.setTarget(r.victim); r.tick();
            h.assertTrue("q_sweep".equals(r.boss.getVisualAction()), "Idle spent the first attack/cooldown"); finish(h,r);
        });
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 145)
    public static void stationaryTargetSeesGroundAndHoverTeaching(GameTestHelper h) {
        Rig r = rig(h);
        boolean[] saw = {false, false};
        for (int i=1; i<=135; i++) { int frame=i; h.runAfterDelay(i, () -> {
            r.boss.getMoveControl().tick(); r.boss.move(MoverType.SELF, r.boss.getDeltaMovement());
            AgaitolosPerchMachine.tickPerchState(r.boss); r.tick();
            if ("q_sweep".equals(r.boss.getVisualAction())) saw[0]=true;
            if ("q_hook".equals(r.boss.getVisualAction()) && r.boss.getVisualActionAge(0) == 0) {
                double distance = Math.sqrt(AgaitolosRoyalDuel.horizontalSquared(r.boss.position(), r.victim.position()));
                h.assertTrue(saw[0] && AgaitolosPerchMachine.ready(r.boss,false) && distance <= AgaitolosRoyalDuelShape.HOOK_OUTER,
                        "Hover hook not taught at a threatening distance: " + distance);
                saw[1]=true;
            }
            if (frame==135) { h.assertTrue(saw[0] && saw[1], "Opening stalled before showing both weapons"); finish(h,r); }
        }); }
    }
}