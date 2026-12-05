package com.example.akaishi.forbidden.boss.agaitolos;

import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animatable.model.CoreGeoModel;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.DataTicket;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.core.state.BoneSnapshot;

import java.util.Map;
import java.util.UUID;

/** 一套骨架只由一个控制器写入；动画时钟取同步的服务端动作起点。 */
public final class AgaitolosAnimations {
    public static final String IDLE_FLIGHT = "boss_idle";
    public static final String IDLE_GROUND = IDLE_FLIGHT;
    public static final String LAND = IDLE_FLIGHT;
    public static final String TAKEOFF = IDLE_FLIGHT;
    public static final String ATTACK_SLASH = "boss_slash";
    public static final String CAST_SKULL = "boss_summon_throw";
    public static final String DIVE_SWEEP = "boss_dive_sweep";
    public static final String CHARGE = "boss_curse_reverse";
    public static final String GUARD = "boss_block";
    public static final String HURT = "boss_hurt";
    public static final String DEATH = "q_death";
    public static final int SCYTHE_RELEASE_TICK = 28;
    public static final int SCYTHE_DROP_TICK = 40;
    public static final String INTRO = IDLE_FLIGHT;
    public static final DataTicket<IntroPose> INTRO_POSE = new DataTicket<>("agaitolos_cinematic_intro", IntroPose.class);
    public record IntroPose(UUID session, String clip, double tick, int duration) {}
    public static final String TRIPLE_THROW = "boss_triple_throw";
    public static final String BOMBARD = "boss_saturation_barrage";
    public static final String GRAB_SWEEP = "boss_stomp_cleave";
    public static final String GRAB_SMASH = "boss_execution_cleave";
    public static final String CALAMITY_CAST = "boss_calamity";
    public static final Map<String, Integer> ROYAL_CLIPS = Map.ofEntries(
            Map.entry("q_ground_idle",40),Map.entry("q_hover_idle",40),Map.entry("q_ground_move",24),Map.entry("q_hover_move",24),
            Map.entry("q_land",12),Map.entry("q_lift",12),Map.entry("q_sweep",40),Map.entry("q_chop",50),Map.entry("q_thrust",34),
            Map.entry("q_hook",36),Map.entry("q_chain",40),Map.entry("q_orb",40),Map.entry("q_shift",32),Map.entry("q_phase2",30),
            Map.entry("q_phase3",32),Map.entry("q_stagger",24),Map.entry("q_notice",14),
            Map.entry(DEATH, AgaitolosEntity.DEATH_TICKS));
    private static final Map<String, Integer> LEGACY_LENGTHS = Map.ofEntries(
            Map.entry(IDLE_FLIGHT, 80), Map.entry("boss_move", 40), Map.entry(ATTACK_SLASH, 20),
            Map.entry(CAST_SKULL, 30), Map.entry(DIVE_SWEEP, 30), Map.entry(CHARGE, 240),
            Map.entry(GUARD, 24), Map.entry(HURT, 12), Map.entry("boss_curse_break", 26),
            Map.entry(TRIPLE_THROW, 40), Map.entry(BOMBARD, 40), Map.entry(GRAB_SWEEP, 22),
            Map.entry(GRAB_SMASH, 28), Map.entry(CALAMITY_CAST, 44),
            Map.entry("boss_blink_strike", 34), Map.entry("boss_rapid_kick", 26));

    private AgaitolosAnimations() { }

    public static void registerControllers(AgaitolosEntity boss, AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new ServerClockController(boss,false));
        controllers.add(new ServerClockController(boss,true));
    }

    public static Map<String, Integer> royalClips() { return ROYAL_CLIPS; }

    private static boolean loop(String clip) {
        return isLocomotion(clip);
    }

    public static boolean isLocomotion(String clip) {
        return clip.equals("q_ground_idle") || clip.equals("q_ground_move") || clip.equals("q_hover_idle") || clip.equals("q_hover_move");
    }

    private static final class ServerClockController extends AnimationController<AgaitolosEntity> {
        private final AgaitolosEntity boss;
        private final boolean face;
        private String clip = "";
        private long started = Long.MIN_VALUE;
        private float partialTick;
        private boolean resetClock;
        private IntroPose intro;

        private ServerClockController(AgaitolosEntity boss,boolean face) {
            super(boss, face ? "queen_gaze" : "queen", 0, state -> PlayState.CONTINUE);
            this.boss = boss;
            this.face = face;
        }

        @Override
        public void process(CoreGeoModel<AgaitolosEntity> model, AnimationState<AgaitolosEntity> state,
                            Map<String, CoreGeoBone> bones, Map<String, BoneSnapshot> snapshots,
                            double tick, boolean crashIfBoneMissing) {
            IntroPose next = state.getData(INTRO_POSE);
            if (next == null ? intro != null : intro == null || !next.session().equals(intro.session())
                    || !next.clip().equals(intro.clip())) {
                clip = "";
                resetClock = false;
                forceAnimationReset();
            }
            intro = next;
            super.process(model, state, bones, snapshots, tick, crashIfBoneMissing);
        }

        @Override
        protected PlayState handleAnimationState(AnimationState<AgaitolosEntity> state) {
            if (intro != null) {
                if (face) return PlayState.STOP;
                setAnimation(RawAnimation.begin().thenPlayAndHold(intro.clip()));
                return PlayState.CONTINUE;
            }
            partialTick = state.getPartialTick();
            long start = face ? boss.noticeStart() : boss.getVisualActionStart();
            if (face && (start < 0 || boss.isDeadOrDying() || boss.getVisualAction().startsWith("q_phase") || boss.level().getGameTime()-start >= 14)) return PlayState.STOP;
            String next = face ? "q_notice" : boss.getVisualAction();
            if (!ROYAL_CLIPS.containsKey(next)) next = "q_hover_idle";
            if (!next.equals(clip) || !loop(next) && started != start) {
                clip = next;
                started = start;
                resetClock = true;
                forceAnimationReset();
            }
            setAnimation(loop(clip) ? RawAnimation.begin().thenLoop(clip) : RawAnimation.begin().thenPlayAndHold(clip));
            return PlayState.CONTINUE;
        }

        @Override
        protected double adjustTick(double tick) {
            super.adjustTick(tick);
            // GeckoLib evaluates adjustTick before the state callback, including while it installs the clip.
            if (intro != null) {
                return getAnimationState() == State.TRANSITIONING ? 0
                        : Math.min(intro.tick(), intro.duration() - 0.001);
            }
            if (resetClock) {
                resetClock = false;
                return 0;
            }
            if (getAnimationState() == State.TRANSITIONING) return 0;
            double age = loop(clip) && !clip.equals(BOMBARD)
                    ? boss.level().getGameTime() + partialTick : face ? boss.level().getGameTime()-started+partialTick : boss.getVisualActionAge(partialTick);
            int length = ROYAL_CLIPS.getOrDefault(clip, 40);
            return loop(clip) ? age % length : Math.min(age, length - 0.001);
        }
    }

    public static void playAttack(AgaitolosEntity boss) { boss.startVisualAction(ATTACK_SLASH, 38); }
    public static void playCast(AgaitolosEntity boss) { boss.startVisualAction(CAST_SKULL, 30); }
    public static void playDiveSweep(AgaitolosEntity boss) { boss.startVisualActionAt(DIVE_SWEEP, 30, 0, true); }
    public static void playTripleThrow(AgaitolosEntity boss) { boss.startVisualAction(TRIPLE_THROW, 40); }
    public static void playGrabSweep(AgaitolosEntity boss) { boss.startVisualAction(GRAB_SWEEP, 22); }
    public static void playGrabSmash(AgaitolosEntity boss) { boss.startVisualAction(GRAB_SMASH, 28); }
    public static void playCalamityCast(AgaitolosEntity boss) { boss.startVisualAction(CALAMITY_CAST, 44); }
    public static void playHurt(AgaitolosEntity boss) {
        if (!boss.isPerformingAction() && !boss.isGuarding() && !boss.isCharging()
                && !boss.isDiving() && !boss.phaseThreeState().isBusy()
                && (boss.getVisualAction().equals(IDLE_FLIGHT) || boss.getVisualAction().equals("boss_move"))) {
            boss.startVisualAction(HURT, 12);
        }
    }
}
