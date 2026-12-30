package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionCue;
import com.example.akaishi.forbidden.action.core.ActionInterruptPolicy;
import com.example.akaishi.forbidden.action.core.ActionRegistry;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.action.entity.ActionGeoController;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.object.DataTicket;

import java.util.Map;
import java.util.UUID;

/**
 * 一套骨架只由统一通道控制器写入；动画时钟取同步的服务端动作起点。
 *
 * <p>阶段 3 已将底层控制器收拢至通用 {@link ActionGeoController}，同时保持：
 * <ul>
 *   <li>控制器名 {@code "queen"}（主骨架）与 {@code "queen_gaze"}（面部凝视）不变；</li>
 *   <li>过场 {@link #INTRO_POSE}、现行 {@code q_*} 王庭决斗与死亡时钟零回归；</li>
 *   <li>同步注册全部王庭招式 {@link ActionSpec} 供通用框架与 {@code /fh_vfx_preview action} 直接消费。</li>
 * </ul>
 */
public final class AgaitolosAnimations {
    public static final String CONTROLLER_BODY = "queen";
    public static final String CONTROLLER_GAZE = "queen_gaze";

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
            Map.entry("q_ground_idle", 40), Map.entry("q_hover_idle", 40), Map.entry("q_ground_move", 24), Map.entry("q_hover_move", 24),
            Map.entry("q_land", 12), Map.entry("q_lift", 12), Map.entry("q_sweep", 40), Map.entry("q_chop", 50), Map.entry("q_thrust", 34),
            Map.entry("q_hook", 36), Map.entry("q_chain", 40), Map.entry("q_orb", 40), Map.entry("q_shift", 32), Map.entry("q_phase2", 30),
            Map.entry("q_phase3", 32), Map.entry("q_stagger", 24), Map.entry("q_notice", 14),
            Map.entry(DEATH, AgaitolosEntity.DEATH_TICKS));

    private static final Map<String, Integer> GAZE_CLIPS = Map.of("q_notice", 14);

    public static final ActionSpec SPEC_SWEEP = royalSpecBuilder("q_sweep", 40, 18, 15, 22, 34, 40, 600)
            .cue(ActionCue.gpuParticles(18, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.FORWARD,
                    2.6f, 0.2f, 128, 7.2f, 0.85f, 0x9BE8FF, 0x8F4CFF, 26))
            .cue(ActionCue.cameraImpulse(18, 0.22f, 18f))
            .build();
    public static final ActionSpec SPEC_CHOP = royalSpecBuilder("q_chop", 50, 22, 18, 26, 42, 50, 620)
            .cue(ActionCue.visualEffect(22, new ResourceLocation(AkaishiMod.MOD_ID, "word_force_shockwave"),
                    ActionCue.Anchor.FEET, 3.0f, 0.05f, 1.15f, 0x9BE8FF, 0xDC425C, 20, 0.55f))
            .cue(ActionCue.gpuParticles(22, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.FEET,
                    3.0f, 0.2f, 192, 8.5f, 0.9f, 0xB8F3FF, 0xDC425C, 30))
            .cue(ActionCue.hitstop(22, 3, 0.18f))
            .cue(ActionCue.cameraImpulse(22, 0.34f, 22f))
            .build();
    public static final ActionSpec SPEC_THRUST = royalSpecBuilder("q_thrust", 34, 14, 11, 18, 28, 34, 600)
            .cue(ActionCue.visualEffect(14, new ResourceLocation(AkaishiMod.MOD_ID, "word_sweep_crescent"),
                    ActionCue.Anchor.FORWARD, 2.8f, 0.35f, 0.92f, 0x9BE8FF, 0xDC425C, 16, 0.42f))
            .cue(ActionCue.gpuParticles(14, ActionCue.ParticlePreset.FOUNTAIN, ActionCue.Anchor.FORWARD,
                    2.8f, 0.35f, 128, 8.2f, 0.45f, 0xB8F3FF, 0xDC425C, 24))
            .cue(ActionCue.cameraImpulse(14, 0.20f, 16f))
            .build();
    public static final ActionSpec SPEC_HOOK = royalSpecBuilder("q_hook", 36, 16, 13, 20, 30, 36, 610)
            .cue(ActionCue.visualEffect(16, new ResourceLocation(AkaishiMod.MOD_ID, "word_bind_snare"),
                    ActionCue.Anchor.FORWARD, 3.2f, 0.15f, 0.95f, 0x9BE8FF, 0x8F4CFF, 18, 0.45f))
            .cue(ActionCue.gpuParticles(16, ActionCue.ParticlePreset.VORTEX, ActionCue.Anchor.FORWARD,
                    3.2f, 0.4f, 120, 5.2f, 1.05f, 0xA5F3FC, 0x8F4CFF, 26))
            .cue(ActionCue.cameraImpulse(16, 0.22f, 18f))
            .build();
    public static final ActionSpec SPEC_CHAIN = royalSpecBuilder("q_chain", 40, 20, 16, 24, 34, 40, 640)
            .cue(ActionCue.visualEffect(20, new ResourceLocation(AkaishiMod.MOD_ID, "spell_chain_arc_burst"),
                    ActionCue.Anchor.FORWARD, 2.8f, 0.5f, 1.15f, 0x9BE8FF, 0xDC425C, 20, 0.50f))
            .cue(ActionCue.gpuParticles(20, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.FORWARD,
                    2.8f, 0.5f, 160, 7.6f, 0.85f, 0xB8F3FF, 0xE04860, 28))
            .cue(ActionCue.hitstop(20, 2, 0.22f))
            .cue(ActionCue.cameraImpulse(20, 0.26f, 20f))
            .build();
    public static final ActionSpec SPEC_ORB = royalSpecBuilder("q_orb", 40, 18, 15, 22, 34, 40, 620)
            .cue(ActionCue.gpuParticles(10, ActionCue.ParticlePreset.VORTEX, ActionCue.Anchor.FORWARD,
                    1.8f, 0.6f, 140, 3.8f, 1.25f, 0x9BE8FF, 0x7C3AED, 32))
            .build();
    public static final ActionSpec SPEC_SHIFT = royalSpecBuilder("q_shift", 32, 16, 12, 18, 28, 32, 650)
            .cue(ActionCue.visualEffect(16, new ResourceLocation(AkaishiMod.MOD_ID, "word_vortex_tempest"),
                    ActionCue.Anchor.FEET, 0f, 0.05f, 0.85f, 0x9BE8FF, 0x7C3AED, 18, 0.45f))
            .cue(ActionCue.gpuParticles(16, ActionCue.ParticlePreset.VORTEX, ActionCue.Anchor.ORIGIN,
                    0f, 0.6f, 144, 6.0f, 1.15f, 0x9BE8FF, 0x8F4CFF, 26))
            .cue(ActionCue.cameraImpulse(16, 0.16f, 16f))
            .build();
    public static final ActionSpec SPEC_PHASE2 = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "q_phase2"), ActionChannel.FULL_BODY, 30)
            .priority(950)
            .interruptFlags(ActionInterruptPolicy.NONE)
            .animationClip("q_phase2")
            .cue(ActionCue.visualEffect(14, new ResourceLocation(AkaishiMod.MOD_ID, "ancient_abyssal_verdict"),
                    ActionCue.Anchor.FEET, 0f, 0.06f, 1.25f, 0x9B5DE5, 0xDC425C, 26, 0.65f))
            .cue(ActionCue.gpuParticles(14, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.ORIGIN,
                    0f, 1.0f, 240, 9.0f, 1.5f, 0xC084FC, 0xDC425C, 34))
            .cue(ActionCue.hitstop(14, 3, 0.18f))
            .cue(ActionCue.cameraImpulse(14, 0.36f, 28f))
            .build();
    public static final ActionSpec SPEC_PHASE3 = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "q_phase3"), ActionChannel.FULL_BODY, 32)
            .priority(950)
            .interruptFlags(ActionInterruptPolicy.NONE)
            .animationClip("q_phase3")
            .cue(ActionCue.visualEffect(16, new ResourceLocation(AkaishiMod.MOD_ID, "ritual_backlash_fracture"),
                    ActionCue.Anchor.FEET, 0f, 0.06f, 1.35f, 0xE04860, 0xB8F3FF, 30, 0.72f))
            .cue(ActionCue.gpuParticles(16, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.ORIGIN,
                    0f, 1.1f, 280, 10.2f, 1.7f, 0xFF7A8A, 0x9BE8FF, 38))
            .cue(ActionCue.hitstop(16, 4, 0.15f))
            .cue(ActionCue.cameraImpulse(16, 0.42f, 32f))
            .build();
    public static final ActionSpec SPEC_STAGGER = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "q_stagger"), ActionChannel.FULL_BODY, 24)
            .priority(800)
            .interruptFlags(ActionInterruptPolicy.LOCKED)
            .animationClip("q_stagger")
            .cue(ActionCue.visualEffect(2, new ResourceLocation(AkaishiMod.MOD_ID, "word_barrier_ripple"),
                    ActionCue.Anchor.ORIGIN, 0.4f, 1.1f, 1.1f, 0x9BE8FF, 0xFFF4D4, 16, 0.45f))
            .cue(ActionCue.gpuParticles(2, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.ORIGIN,
                    0f, 1.1f, 110, 6.4f, 0.9f, 0xB8F3FF, 0xFFE3A6, 24))
            .cue(ActionCue.hitstop(2, 2, 0.25f))
            .cue(ActionCue.cameraImpulse(2, 0.24f, 18f))
            .build();
    public static final ActionSpec SPEC_NOTICE = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "q_notice"), ActionChannel.FACE, 14)
            .priority(300)
            .interruptFlags(ActionInterruptPolicy.ON_HIGHER_PRIORITY)
            .animationClip("q_notice")
            .cue(ActionCue.gpuParticles(4, ActionCue.ParticlePreset.VORTEX, ActionCue.Anchor.ORIGIN,
                    0.8f, 1.5f, 48, 2.4f, 0.5f, 0x9BE8FF, 0xDC425C, 16))
            .build();

    private static ActionSpec.Builder royalSpecBuilder(String clip, int duration, int impact,
                                                       int activeStart, int activeEnd, int cancelStart, int cancelEnd, int priority) {
        return ActionSpec.builder(new ResourceLocation(AkaishiMod.MOD_ID, clip), ActionChannel.FULL_BODY, duration)
                .priority(priority)
                .impacts(impact)
                .activeWindow(activeStart, activeEnd)
                .cancelWindow(cancelStart, cancelEnd)
                .interruptFlags(ActionInterruptPolicy.LOCKED)
                .animationClip(clip);
    }

    private AgaitolosAnimations() { }

    public static void registerActionSpecs() {
        String source = AgaitolosAnimations.class.getName();
        ActionRegistry.register(source, SPEC_SWEEP);
        ActionRegistry.register(source, SPEC_CHOP);
        ActionRegistry.register(source, SPEC_THRUST);
        ActionRegistry.register(source, SPEC_HOOK);
        ActionRegistry.register(source, SPEC_CHAIN);
        ActionRegistry.register(source, SPEC_ORB);
        ActionRegistry.register(source, SPEC_SHIFT);
        ActionRegistry.register(source, SPEC_PHASE2);
        ActionRegistry.register(source, SPEC_PHASE3);
        ActionRegistry.register(source, SPEC_STAGGER);
        ActionRegistry.register(source, SPEC_NOTICE);
    }

    public static void registerControllers(AgaitolosEntity boss, AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(createBodyController(boss));
        controllers.add(createGazeController(boss));
    }

    public static ActionGeoController<AgaitolosEntity> createBodyController(AgaitolosEntity boss) {
        return ActionGeoController.builder(boss, CONTROLLER_BODY, ActionChannel.FULL_BODY)
                .transitionTicks(0)
                .clipLengths(ROYAL_CLIPS)
                .stopDuringCinematic(false)
                .stopWhenDead(false)
                .cinematicExtractor(state -> {
                    IntroPose pose = state.getData(INTRO_POSE);
                    return pose == null ? null
                            : new ActionGeoController.CinematicPose(pose.session(), pose.clip(), pose.tick(), pose.duration());
                })
                .deathResolver((entity, partialTick) ->
                        ActionGeoController.ClipSelection.oneShotWithAge(
                                DEATH, ROYAL_CLIPS.get(DEATH), entity.getVisualActionStart(), entity::getVisualActionAge))
                .fallbackResolver((entity, partialTick) -> {
                    String next = entity.getVisualAction();
                    if (!ROYAL_CLIPS.containsKey(next)) {
                        return null;
                    }
                    if (isLocomotion(next)) {
                        return ActionGeoController.ClipSelection.looping(next, ROYAL_CLIPS.get(next));
                    }
                    return ActionGeoController.ClipSelection.oneShotWithAge(
                            next, ROYAL_CLIPS.get(next), entity.getVisualActionStart(), entity::getVisualActionAge);
                })
                .locomotionResolver((entity, partialTick) ->
                        ActionGeoController.ClipSelection.looping("q_hover_idle", ROYAL_CLIPS.get("q_hover_idle")))
                .build();
    }

    public static ActionGeoController<AgaitolosEntity> createGazeController(AgaitolosEntity boss) {
        return ActionGeoController.builder(boss, CONTROLLER_GAZE, ActionChannel.FACE)
                .transitionTicks(0)
                .clipLengths(GAZE_CLIPS)
                .stopDuringCinematic(true)
                .stopWhenDead(true)
                .cinematicExtractor(state -> {
                    IntroPose pose = state.getData(INTRO_POSE);
                    return pose == null ? null
                            : new ActionGeoController.CinematicPose(pose.session(), pose.clip(), pose.tick(), pose.duration());
                })
                .suppressWhen(entity -> entity.getVisualAction().startsWith("q_phase"))
                .fallbackResolver((entity, partialTick) -> {
                    long start = entity.noticeStart();
                    if (start < 0 || entity.level().getGameTime() - start >= 14) {
                        return null;
                    }
                    return ActionGeoController.ClipSelection.oneShot("q_notice", 14, start, 1.0);
                })
                .build();
    }

    public static Map<String, Integer> royalClips() { return ROYAL_CLIPS; }

    public static boolean isLocomotion(String clip) {
        return clip.equals("q_ground_idle") || clip.equals("q_ground_move") || clip.equals("q_hover_idle") || clip.equals("q_hover_move");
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
