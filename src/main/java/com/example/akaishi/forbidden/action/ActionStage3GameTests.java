package com.example.akaishi.forbidden.action;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionBuiltins;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionInstance;
import com.example.akaishi.forbidden.action.core.ActionInterruptPolicy;
import com.example.akaishi.forbidden.action.core.ActionRegistry;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.action.core.ActionTimelineProfile;
import com.example.akaishi.forbidden.action.entity.ActionGeoController;
import com.example.akaishi.forbidden.action.entity.EntityActionDriver;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosAnimations;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.boss.chimera.ChimeraAnimations;
import com.example.akaishi.forbidden.boss.chimera.ChimeraEntity;
import com.example.akaishi.forbidden.boss.chimera.ChimeraHead;
import com.example.akaishi.forbidden.boss.chimera.ChimeraSkillDirector;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.familiar.entity.FamiliarAnimations;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.sanity.shadow.ShadowAnimations;
import com.example.akaishi.forbidden.sanity.shadow.ShadowEntity;
import com.example.akaishi.forbidden.weapon.ForgedWeaponActions.Template;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * 动作框架阶段 3 专项 GameTest（纯服务端安全，不加载客户端渲染类）。
 *
 * <p>覆盖：
 * <ol>
 *   <li>{@link EntityActionDriver} 起手锁、唯一命中帧防重入、换目标拦截、硬直冷却与缓冲衔接；</li>
 *   <li>{@link ActionGeoController} 统一时钟封顶/循环公式与优先级解析；</li>
 *   <li>{@code Agaitolos} / {@code Chimera} / {@code Familiar} / {@code Shadow} 四类实体桥接与守卫零松动；</li>
 *   <li>{@link ActionBuiltins} 全局注册完整性与 {@link ActionTimelineProfile} 预览合同校验。</li>
 * </ol>
 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ActionStage3GameTests {
    private static final ActionSpec DRIVER_STRIKE = ActionRegistry.register(ActionStage3GameTests.class.getName(),
            ActionSpec.builder(new ResourceLocation(AkaishiMod.MOD_ID, "test_driver_strike"), ActionChannel.FULL_BODY, 10)
                    .priority(500)
                    .impacts(4)
                    .activeWindow(3, 6)
                    .cancelWindow(7, 10)
                    .interruptFlags(ActionInterruptPolicy.LOCKED)
                    .animationClip("q_sweep")
                    .build());

    private static final ActionSpec DRIVER_FOLLOWUP = ActionRegistry.register(ActionStage3GameTests.class.getName(),
            ActionSpec.builder(new ResourceLocation(AkaishiMod.MOD_ID, "test_driver_followup"), ActionChannel.FULL_BODY, 8)
                    .priority(500)
                    .impacts(3)
                    .activeWindow(2, 5)
                    .interruptFlags(ActionInterruptPolicy.LOCKED)
                    .animationClip("q_hook")
                    .build());

    private static final ActionSpec DRIVER_STAGGER = ActionRegistry.register(ActionStage3GameTests.class.getName(),
            ActionSpec.builder(new ResourceLocation(AkaishiMod.MOD_ID, "test_driver_stagger"), ActionChannel.FULL_BODY, 6)
                    .priority(900)
                    .interruptFlags(ActionInterruptPolicy.LOCKED)
                    .animationClip("q_stagger")
                    .build());

    private ActionStage3GameTests() {
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 40)
    public static void driverLocksTargetPreventsSwapAndEnforcesStaggerCooldown(GameTestHelper h) {
        var level = h.getLevel();
        Vec3 base = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 2, 3)));
        AgaitolosEntity boss = AkaishiForbiddenEntities.AGAITOLOS.get().create(level);
        Pig targetA = EntityType.PIG.create(level);
        Pig targetB = EntityType.PIG.create(level);
        h.assertTrue(boss != null && targetA != null && targetB != null, "Entities must instantiate");
        boss.setPos(base);
        boss.setNoAi(true);
        targetA.setPos(base.add(0, 0, 2));
        targetA.setNoAi(true);
        targetB.setPos(base.add(2, 0, 0));
        targetB.setNoAi(true);
        h.assertTrue(level.addFreshEntity(targetA) && level.addFreshEntity(targetB), "Targets must enter level");

        List<String> events = new ArrayList<>();
        EntityActionDriver<AgaitolosEntity> driver = EntityActionDriver.forHost(boss);
        EntityActionDriver.Handler<AgaitolosEntity> handler = new EntityActionDriver.Handler<>() {
            @Override
            public boolean verifyTarget(AgaitolosEntity entity, ActionInstance instance, LivingEntity target) {
                return target.isAlive() && target.level() == entity.level();
            }

            @Override
            public void onImpact(AgaitolosEntity entity, ActionInstance instance, int idx, int tick,
                                 LivingEntity target, EntityActionDriver.LockedPose pose) {
                events.add("impact:" + instance.spec().id().getPath() + ":" + tick);
            }

            @Override
            public void onComplete(AgaitolosEntity entity, ActionSpec completedSpec) {
                events.add("complete:" + completedSpec.id().getPath());
            }

            @Override
            public void onCancel(AgaitolosEntity entity, ActionSpec cancelledSpec, EntityActionDriver.CancelReason reason) {
                events.add("cancel:" + cancelledSpec.id().getPath() + ":" + reason.name());
            }
        };

        // 1) 锁定 targetA 起手，随后更换 Mob 目标为 targetB -> strictMobTargetLock 立即取消，绝不继承旧挥砍
        boss.setTarget(targetA);
        h.assertTrue(driver.start(DRIVER_STRIKE, targetA), "Driver must start strike");
        int revAfterStart = driver.revision();
        boss.setTarget(targetB);
        driver.tick(handler);
        h.assertTrue(!driver.isBusy() && driver.revision() > revAfterStart
                        && events.contains("cancel:test_driver_strike:TARGET_LOST"),
                "Target swap must cancel active strike with TARGET_LOST");

        // 2) 硬直打断 + 硬直冷却强制拦截普通 start，仅允许 startForced 强制转场
        events.clear();
        boss.setTarget(targetB);
        h.assertTrue(driver.start(DRIVER_STRIKE, targetB), "Second strike must start");
        h.assertTrue(driver.stagger(DRIVER_STAGGER, 5, handler), "Stagger must preempt strike");
        h.assertTrue(driver.isStaggered() && events.contains("cancel:test_driver_strike:STAGGERED"),
                "Stagger must mark staggered and report STAGGERED");
        h.assertTrue(!driver.start(DRIVER_STRIKE, targetB),
                "Normal start must be rejected during stagger/recovery cooldown");

        // 3) 缓冲衔接 + reset 清理验证
        driver.reset();
        h.assertTrue(!driver.isBusy() && driver.lockedPose() == EntityActionDriver.LockedPose.EMPTY,
                "reset() must clear all transient state");
        h.assertTrue(driver.start(DRIVER_STRIKE, targetB), "Fresh strike after reset must start");

        // 在测试函数顶层一次注册全部延迟，避免在回调中动态追加
        for (int dt = 1; dt <= 8; dt++) {
            int step = dt;
            h.runAfterDelay(step, () -> {
                if (step == 4) {
                    // 距 cancelWindow(7) 还有 3 tick，写入 5 tick 输入缓冲，验证暂不抢占并在 tick 7 自动衔接
                    h.assertTrue(!driver.requestOrBuffer(DRIVER_FOLLOWUP, targetB, 1.0, 0, 5),
                            "Followup must buffer while strike is before cancelWindow");
                }
                driver.tick(handler);
                if (step == 8) {
                    boolean firedOnce = events.stream().filter(e -> e.equals("impact:test_driver_strike:4")).count() == 1;
                    boolean completedFirst = events.contains("complete:test_driver_strike");
                    ActionSpec activeAtEnd = driver.activeSpec();
                    boolean chained = activeAtEnd == DRIVER_FOLLOWUP;
                    targetA.discard();
                    targetB.discard();
                    boss.discard();
                    h.assertTrue(firedOnce, "Impact must fire exactly once at tick 4; events=" + events);
                    h.assertTrue(completedFirst && chained,
                            "Buffered followup must chain cleanly at cancelWindow; events=" + events
                                    + " active=" + activeAtEnd);
                    h.succeed();
                }
            });
        }
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 40)
    public static void geoControllerPriorityAndBossBridgesHold(GameTestHelper h) {
        // 1) ActionGeoController 通用时钟公式：非循环封顶 length - 0.001，循环严格取模
        h.assertTrue(Math.abs(ActionGeoController.computeSampledTick(100.0, 40, false) - 39.999) < 1.0E-6,
                "One-shot clip must clamp at length - 0.001");
        h.assertTrue(Math.abs(ActionGeoController.computeSampledTick(45.5, 40, true) - 5.5) < 1.0E-6,
                "Looping clip must wrap modulo length");
        h.assertTrue(ActionGeoController.computeSampledTick(Double.NaN, 40, false) == 0.0,
                "Non-finite age must clamp safely to 0");

        var level = h.getLevel();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 2, 3)));

        // 2) Agaitolos 控制器桥接与 BossHealthGuard 零松动核查
        AgaitolosEntity queen = AkaishiForbiddenEntities.AGAITOLOS.get().create(level);
        h.assertTrue(queen != null, "Agaitolos must instantiate");
        queen.setNoAi(true);
        queen.setPos(at);
        h.assertTrue(level.addFreshEntity(queen), "Agaitolos must enter level");
        try {
            var queenControllers = queen.getAnimatableInstanceCache().getManagerForId(queen.getId()).getAnimationControllers();
            h.assertTrue(queenControllers.containsKey(AgaitolosAnimations.CONTROLLER_BODY)
                            && queenControllers.containsKey(AgaitolosAnimations.CONTROLLER_GAZE),
                    "Agaitolos must expose queen & queen_gaze ActionGeoControllers");

            var gaze = AgaitolosAnimations.createGazeController(queen);
            queen.startVisualAction("q_phase2", 30);
            h.assertTrue(gaze.resolveSelection(queen, 0f) == null,
                    "Gaze controller must suppress during q_phase transition");

            // 验证 BossHealthGuard 依然拦截非法归零与 kill()
            float healthBefore = queen.getHealth();
            queen.setHealth(0f);
            queen.kill();
            h.assertTrue(queen.isAlive() && queen.getHealth() == healthBefore,
                    "BossHealthGuard must remain intact after ActionHost integration");
        } finally {
            queen.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        }

        // 3) Chimera 四通道控制器桥接（躯干 + 三头残头抑制）
        ChimeraEntity chimera = AkaishiForbiddenEntities.CHIMERA.get().create(level);
        h.assertTrue(chimera != null, "Chimera must instantiate");
        chimera.setNoAi(true);
        chimera.setPos(at);
        var chimeraControllers = chimera.getAnimatableInstanceCache().getManagerForId(chimera.getId()).getAnimationControllers();
        h.assertTrue(chimeraControllers.containsKey(ChimeraAnimations.CONTROLLER_BODY)
                        && chimeraControllers.containsKey(ChimeraAnimations.CONTROLLER_WOLF)
                        && chimeraControllers.containsKey(ChimeraAnimations.CONTROLLER_DRAGON)
                        && chimeraControllers.containsKey(ChimeraAnimations.CONTROLLER_BIRD),
                "Chimera must register body + 3 head ActionGeoControllers");
        var wolfCtrl = ChimeraAnimations.createHeadController(chimera, ChimeraHead.WOLF);
        chimera.setHeadAction(ChimeraHead.WOLF, ChimeraSkillDirector.Action.WOLF_BITE);
        var wolfActive = wolfCtrl.resolveSelection(chimera, 0f);
        h.assertTrue(wolfActive != null && ChimeraAnimations.WOLF_BITE.equals(wolfActive.clip()),
                "Wolf head controller must resolve WOLF_BITE");
        chimera.setHeadDisabled(ChimeraHead.WOLF, true);
        h.assertTrue(wolfCtrl.resolveSelection(chimera, 0f) == null,
                "Disabled Chimera head must suppress its head controller");

        // 4) Familiar 可插拔模板动作槽与原生时长循环
        FamiliarEntity familiar = AkaishiForbiddenEntities.FAMILIAR.get().create(level);
        h.assertTrue(familiar != null, "Familiar must instantiate");
        var famCtrl = FamiliarAnimations.createMainController(familiar);
        var famIdle = famCtrl.resolveSelection(familiar, 0f);
        h.assertTrue(famIdle != null && FamiliarAnimations.IDLE.equals(famIdle.clip()) && famIdle.usesNativeLoopClock(),
                "Familiar must default to loopingAuto IDLE");
        h.assertTrue(familiar.actionController().tryStart(FamiliarAnimations.SPEC_ATTACK, level.getGameTime(), 1.0, 0),
                "Familiar ActionController must accept SPEC_ATTACK");
        var famFallback = famCtrl.resolveSelection(familiar, 0f);
        h.assertTrue(famFallback != null && FamiliarAnimations.IDLE.equals(famFallback.clip()),
                "Unbaked familiar template clip must safely fall back to IDLE");

        // 5) Shadow 统一单控制器通道仲裁（ATTACK 被 VANISH 抢占 + 连续 VANISH 重启）
        ShadowEntity shadow = AkaishiForbiddenEntities.SHADOW.get().create(level);
        h.assertTrue(shadow != null, "Shadow must instantiate");
        var shadowControllers = shadow.getAnimatableInstanceCache().getManagerForId(shadow.getId()).getAnimationControllers();
        h.assertTrue(shadowControllers.size() == 1 && shadowControllers.containsKey(ShadowAnimations.CONTROLLER_MAIN),
                "Shadow must consolidate into single authoritative ActionGeoController");
        var shadowCtrl = ShadowAnimations.createMainController(shadow);
        shadow.playAction(ShadowAnimations.TRIGGER_ATTACK, ShadowAnimations.ATTACK_TICKS);
        var shadowAttack = shadowCtrl.resolveSelection(shadow, 0f);
        h.assertTrue(shadowAttack != null && ShadowAnimations.ATTACK.equals(shadowAttack.clip()),
                "Shadow must resolve ATTACK clip during attack window");
        shadow.playAction(ShadowAnimations.TRIGGER_VANISH, ShadowAnimations.VANISH_TICKS);
        var shadowVanish = shadowCtrl.resolveSelection(shadow, 0f);
        h.assertTrue(shadowVanish != null && ShadowAnimations.VANISH.equals(shadowVanish.clip()),
                "Higher-priority VANISH must preempt ATTACK cleanly");
        h.assertTrue(shadow.actionController().tryStart(ShadowAnimations.SPEC_VANISH, level.getGameTime() + 3, 1.0, 0),
                "Consecutive VANISH (e.g., 4th hit during blink) must restart cleanly");

        h.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 40)
    public static void builtinActionsAndPreviewTimelineContractValid(GameTestHelper h) {
        ActionBuiltins.register();
        h.assertTrue(ActionRegistry.get(AgaitolosAnimations.SPEC_SWEEP.id()) == AgaitolosAnimations.SPEC_SWEEP,
                "Agaitolos q_sweep must be registered in ActionBuiltins");
        h.assertTrue(ActionRegistry.get(ChimeraAnimations.SPEC_TAIL.id()) == ChimeraAnimations.SPEC_TAIL,
                "Chimera tail must be registered in ActionBuiltins");
        h.assertTrue(ActionRegistry.get(FamiliarAnimations.SPEC_ATTACK.id()) == FamiliarAnimations.SPEC_ATTACK,
                "Familiar attack must be registered in ActionBuiltins");
        h.assertTrue(ActionRegistry.get(ShadowAnimations.SPEC_ATTACK.id()) == ShadowAnimations.SPEC_ATTACK,
                "Shadow attack must be registered in ActionBuiltins");
        ActionSpec slam = Template.SLAM.spec();
        h.assertTrue(ActionRegistry.get(slam.id()) == slam,
                "Forged warhammer slam must be registered in ActionBuiltins");

        for (ActionSpec spec : ActionRegistry.all()) {
            String sceneId = ActionTimelineProfile.previewSceneId(spec.id());
            h.assertTrue(sceneId.matches("[a-z0-9_.-]{1,64}"),
                    "Invalid FxPreviewScene id for " + spec.id() + ": " + sceneId);
            h.assertTrue(spec.durationTicks() >= 1 && spec.durationTicks() <= 1200,
                    "Action duration must fit /fh_vfx_preview seek range [1, 1200]: " + spec.id());
        }

        // 核对王庭横扫 q_sweep（40t, active [15,22), impact 18, cancel [34,40)）五阶段分类
        ActionSpec sweep = AgaitolosAnimations.SPEC_SWEEP;
        h.assertTrue(ActionTimelineProfile.classifyPhase(sweep, 5f) == ActionTimelineProfile.Phase.WINDUP, "t=5 must be WINDUP");
        h.assertTrue(ActionTimelineProfile.classifyPhase(sweep, 16f) == ActionTimelineProfile.Phase.ACTIVE, "t=16 must be ACTIVE");
        h.assertTrue(ActionTimelineProfile.classifyPhase(sweep, 18f) == ActionTimelineProfile.Phase.IMPACT, "t=18 must be IMPACT");
        h.assertTrue(ActionTimelineProfile.classifyPhase(sweep, 28f) == ActionTimelineProfile.Phase.RECOVERY, "t=28 must be RECOVERY");
        h.assertTrue(ActionTimelineProfile.classifyPhase(sweep, 36f) == ActionTimelineProfile.Phase.CANCEL, "t=36 must be CANCEL");
        h.assertTrue(Math.abs(ActionTimelineProfile.sampleAge(10f, 150, 2, 40) - 18f) < 1.0E-5f,
                "sampleAge((10 + 2) * 1.5) must equal 18");
        h.assertTrue(slam.cueCount() >= 3 && sweep.cueCount() >= 2
                        && AgaitolosAnimations.SPEC_CHOP.cueCount() >= 3
                        && ChimeraAnimations.SPEC_DIVE.cueCount() >= 3,
                "Built-in combat specs must carry unified ActionCue orchestration");
        h.assertTrue(!ActionTimelineProfile.cuesBetween(slam, 8f, 9f).isEmpty(),
                "Warhammer slam impact tick 9 must emit orchestrated cues");
        h.succeed();
    }
}
