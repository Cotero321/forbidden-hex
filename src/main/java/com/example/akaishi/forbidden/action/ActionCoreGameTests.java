package com.example.akaishi.forbidden.action;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionController;
import com.example.akaishi.forbidden.action.core.ActionInstance;
import com.example.akaishi.forbidden.action.core.ActionInterruptPolicy;
import com.example.akaishi.forbidden.action.core.ActionRegistry;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import com.example.akaishi.forbidden.action.net.EntityActionSyncS2C;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ActionCoreGameTests {
    private static final ActionSpec SWING_SPEC = ActionRegistry.register(ActionCoreGameTests.class.getName(),
            ActionSpec.builder(new ResourceLocation(AkaishiMod.MOD_ID, "test_swing"), ActionChannel.MAIN_HAND, 20)
                    .priority(400)
                    .impacts(8)
                    .activeWindow(7, 12)
                    .cancelWindow(14, 20)
                    .interruptFlags(ActionInterruptPolicy.DEFAULT_COMBAT)
                    .build());

    private static final ActionSpec COMBO_SPEC = ActionRegistry.register(ActionCoreGameTests.class.getName(),
            ActionSpec.builder(new ResourceLocation(AkaishiMod.MOD_ID, "test_combo"), ActionChannel.MAIN_HAND, 16)
                    .priority(400)
                    .impacts(6)
                    .activeWindow(5, 9)
                    .cancelWindow(12, 16)
                    .interruptFlags(ActionInterruptPolicy.DEFAULT_COMBAT)
                    .build());

    private static final ActionSpec EXEC_SPEC = ActionRegistry.register(ActionCoreGameTests.class.getName(),
            ActionSpec.builder(new ResourceLocation(AkaishiMod.MOD_ID, "test_exec"), ActionChannel.FULL_BODY, 14)
                    .priority(1000)
                    .impacts(4, 10)
                    .interruptFlags(ActionInterruptPolicy.LOCKED)
                    .build());

    private static final ActionSpec OVERRIDE_UPPER_SPEC = ActionRegistry.register(ActionCoreGameTests.class.getName(),
            ActionSpec.builder(new ResourceLocation(AkaishiMod.MOD_ID, "test_override_upper"), ActionChannel.UPPER_BODY, 12)
                    .priority(1200)
                    .impacts(5)
                    .interruptFlags(ActionInterruptPolicy.LOCKED)
                    .build());

    private ActionCoreGameTests() {
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 40)
    public static void impactFiresExactlyOnceWithRateScaling(GameTestHelper h) {
        ActionController controller = new ActionController();
        List<Integer> fired = new ArrayList<>();
        long start = 100L;
        h.assertTrue(controller.tryStart(SWING_SPEC, start, 2.0, 1), "Swing should start");
        // rate=2.0 -> 动作 8 tick 对应 4 个世界 tick，总时长 20 对应 10 个世界 tick
        for (int dt = 0; dt <= 10; dt++) {
            controller.tick(start + dt, (inst, idx, tick) -> fired.add(tick));
            if (dt < 4) {
                h.assertTrue(fired.isEmpty(), "Impact fired too early at dt=" + dt);
            } else {
                h.assertTrue(fired.size() == 1 && fired.get(0) == 8, "Impact must fire exactly once at dt=" + dt);
            }
        }
        h.assertTrue(!controller.isBusy(ActionChannel.MAIN_HAND), "Action should expire at dt=10");
        h.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 40)
    public static void inputBufferChainsAtCancelWindow(GameTestHelper h) {
        ActionController controller = new ActionController();
        long start = 200L;
        h.assertTrue(controller.tryStart(SWING_SPEC, start, 1.0, 0), "Initial swing should start");
        // 在 tick 11（距离 cancelWindow=14 还有 3 tick）提前输入连段
        boolean startedNow = controller.requestOrBuffer(COMBO_SPEC, start + 11, 1.0, 1, 4);
        h.assertTrue(!startedNow, "Combo should buffer rather than preempt before cancelWindow");
        controller.tick(start + 13, null);
        h.assertTrue(controller.active(ActionChannel.MAIN_HAND).spec() == SWING_SPEC, "Still in swing at tick 13");
        controller.tick(start + 14, null);
        ActionInstance next = controller.active(ActionChannel.MAIN_HAND);
        h.assertTrue(next != null && next.spec() == COMBO_SPEC && next.variant() == 1,
                "Buffered combo must start at cancelWindow tick 14");
        h.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 40)
    public static void fullBodyPreemptsLowerChannelsAndSyncCodecRoundTrips(GameTestHelper h) {
        ActionController controller = new ActionController();
        List<ActionChannel> synced = new ArrayList<>();
        controller.setSyncListener((ch, inst) -> synced.add(ch));
        long start = 300L;
        h.assertTrue(controller.tryStart(SWING_SPEC, start, 1.0, 0), "Main hand swing should start");
        h.assertTrue(controller.tryStart(EXEC_SPEC, start + 2, 1.0, 2), "Full-body execution must preempt");
        h.assertTrue(!controller.isBusy(ActionChannel.MAIN_HAND), "MAIN_HAND must be suppressed by FULL_BODY");
        h.assertTrue(!controller.tryStart(SWING_SPEC, start + 3, 1.0, 0), "Lower channel cannot start during FULL_BODY");

        ActionInstance exec = controller.active(ActionChannel.FULL_BODY);
        EntityActionSyncS2C encoded = EntityActionSyncS2C.fromState(42, ActionChannel.FULL_BODY, exec);
        EntityActionSyncS2C decoded = EntityActionSyncS2C.decode(encoded.encode());
        h.assertTrue(decoded.entityId() == 42 && decoded.channel() == ActionChannel.FULL_BODY
                && EXEC_SPEC.id().equals(decoded.actionId()) && decoded.startGameTime() == start + 2
                && decoded.variant() == 2, "Sync packet round-trip mismatch");

        controller.interruptBy(ActionInterruptPolicy.ON_ITEM_SWAP);
        h.assertTrue(controller.isBusy(ActionChannel.FULL_BODY), "LOCKED full-body must ignore item swap");
        controller.clearAll();
        h.assertTrue(!controller.isAnyBusy() && !synced.isEmpty(), "clearAll must clear and notify");
        h.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 40)
    public static void higherPriorityLowerChannelPreemptsFullBodyCleanly(GameTestHelper h) {
        ActionController controller = new ActionController();
        long start = 400L;
        h.assertTrue(controller.tryStart(EXEC_SPEC, start, 1.0, 0), "Full-body action should start");
        h.assertTrue(controller.tryStart(OVERRIDE_UPPER_SPEC, start + 3, 1.0, 1),
                "Higher-priority UPPER_BODY must preempt FULL_BODY when ON_HIGHER_PRIORITY is set");
        h.assertTrue(!controller.isBusy(ActionChannel.FULL_BODY),
                "Preempted FULL_BODY must be cancelled to prevent dual-active pose conflict");
        ActionInstance upper = controller.active(ActionChannel.UPPER_BODY);
        h.assertTrue(upper != null && upper.spec() == OVERRIDE_UPPER_SPEC, "UPPER_BODY must be active");

        // 反向保护：更高优先级的 UPPER_BODY (1200) 激活期间，较低优先级的 FULL_BODY (1000) 不得非法强杀它
        h.assertTrue(!controller.tryStart(EXEC_SPEC, start + 4, 1.0, 0),
                "Lower-priority FULL_BODY must NOT clobber higher-priority LOCKED UPPER_BODY");
        h.assertTrue(controller.active(ActionChannel.UPPER_BODY) == upper,
                "Higher-priority UPPER_BODY must remain untouched");

        // 跨通道同 tick 到期衔接：MAIN_HAND 在 tick+20 到期时，缓冲的 UPPER_BODY 必须在同一次 tick 内无缝启动
        ActionController cross = new ActionController();
        h.assertTrue(cross.tryStart(SWING_SPEC, start, 1.0, 0), "Initial MAIN_HAND swing must start");
        ActionSpec upperFollowup = ActionSpec.builder(
                        new ResourceLocation(AkaishiMod.MOD_ID, "test_cross_upper_followup"), ActionChannel.UPPER_BODY, 10)
                .priority(350)
                .interruptFlags(ActionInterruptPolicy.DEFAULT_COMBAT)
                .build();
        h.assertTrue(!cross.requestOrBuffer(upperFollowup, start + 18, 1.0, 0, 4),
                "Lower-priority UPPER_BODY must buffer while higher-priority MAIN_HAND is active");
        cross.tick(start + 20, null);
        h.assertTrue(!cross.isBusy(ActionChannel.MAIN_HAND) && cross.isBusy(ActionChannel.UPPER_BODY),
                "Buffered UPPER_BODY must chain on the exact tick MAIN_HAND expires");
        h.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 40)
    public static void syncElapsedTicksAndMirrorPruningWork(GameTestHelper h) {
        ActionController server = new ActionController();
        long start = 500L;
        h.assertTrue(server.tryStart(SWING_SPEC, start, 1.0, 3), "Swing should start");
        EntityActionSyncS2C packet = EntityActionSyncS2C.fromState(99, ActionChannel.MAIN_HAND,
                server.active(ActionChannel.MAIN_HAND), start + 6);
        EntityActionSyncS2C decoded = EntityActionSyncS2C.decode(packet.encode());
        h.assertTrue(decoded.elapsedTicks() == 6L && decoded.startGameTime() == start && decoded.variant() == 3,
                "Elapsed ticks must round-trip in sync packet");

        List<ActionChannel> activeSnapshot = new ArrayList<>();
        server.forEachActive(start + 6, (ch, inst) -> activeSnapshot.add(ch));
        h.assertTrue(activeSnapshot.size() == 1 && activeSnapshot.get(0) == ActionChannel.MAIN_HAND,
                "forEachActive must expose live channels for late-tracking sync");

        ActionController mirror = new ActionController();
        mirror.applyRemoteSync(ActionChannel.MAIN_HAND, SWING_SPEC, start, 1.0, 3);
        mirror.pruneExpired(start + 19);
        h.assertTrue(mirror.isBusy(ActionChannel.MAIN_HAND), "Mirror must stay busy before expiry");
        mirror.pruneExpired(start + 20);
        h.assertTrue(!mirror.isAnyBusy(), "Mirror must be pruned once expired");
        ActionNetwork.evictClientEntity(99);
        h.succeed();
    }
}
