package com.example.akaishi.forbidden.boss.chimera;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionCue;
import com.example.akaishi.forbidden.action.core.ActionInterruptPolicy;
import com.example.akaishi.forbidden.action.core.ActionRegistry;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.action.entity.ActionGeoController;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.core.animation.AnimatableManager;

import java.util.Map;

/**
 * 奇美拉多通道 GeckoLib 动作控制器桥接（躯干 + 狼/龙/鸟三头独立通道）。
 *
 * <p>补齐原 {@code ChimeraEntity#registerControllers} 的空实现：
 * <ul>
 *   <li>躯干主通道（{@link ActionChannel#FULL_BODY}）承接死亡、主动动作、{@link ChimeraEntity.BodyAction}
 *       与地面/飞行 locomotion 循环；</li>
 *   <li>三颗头分别绑定 {@link ActionChannel#MAIN_HAND}（狼）、{@link ActionChannel#FACE}（龙）、
 *       {@link ActionChannel#OFF_HAND}（鸟），残头禁用时通过 {@code suppressWhen} 自动停播对应通道；</li>
 *   <li>所有读操作均严格只读，不干预 {@code BossHealthGuard} 与既有服务端判定。</li>
 * </ul>
 */
public final class ChimeraAnimations {
    public static final String CONTROLLER_BODY = "chimera_body";
    public static final String CONTROLLER_WOLF = "chimera_wolf";
    public static final String CONTROLLER_DRAGON = "chimera_dragon";
    public static final String CONTROLLER_BIRD = "chimera_bird";

    public static final String GROUND_IDLE = "chimera_ground_idle";
    public static final String GROUND_MOVE = "chimera_ground_move";
    public static final String FLY_IDLE = "chimera_fly_idle";
    public static final String FLY_MOVE = "chimera_fly_move";
    public static final String TAKEOFF = "chimera_takeoff";
    public static final String LANDING = "chimera_landing";
    public static final String TAIL = "chimera_tail";
    public static final String DIVE_ASCENT = "chimera_dive_ascent";
    public static final String DIVE = "chimera_dive";
    public static final String DEATH = "chimera_death";

    public static final String WOLF_BITE = "chimera_wolf_bite";
    public static final String WOLF_CLAW = "chimera_wolf_claw";
    public static final String WOLF_ORB = "chimera_wolf_orb";
    public static final String WOLF_EMPOWER = "chimera_wolf_empower";
    public static final String DRAGON_BITE = "chimera_dragon_bite";
    public static final String DRAGON_BEAM = "chimera_dragon_beam";
    public static final String DRAGON_BREATH = "chimera_dragon_breath";
    public static final String DRAGON_SHIELD = "chimera_dragon_shield";
    public static final String BIRD_PECK = "chimera_bird_peck";
    public static final String BIRD_SONIC = "chimera_bird_sonic";
    public static final String BIRD_ORB = "chimera_bird_orb";
    public static final String BIRD_CHANT = "chimera_bird_chant";

    public static final Map<String, Integer> BODY_CLIPS = Map.ofEntries(
            Map.entry(GROUND_IDLE, 40),
            Map.entry(GROUND_MOVE, 24),
            Map.entry(FLY_IDLE, 36),
            Map.entry(FLY_MOVE, 24),
            Map.entry(TAKEOFF, 24),
            Map.entry(LANDING, 24),
            Map.entry(TAIL, 26),
            Map.entry(DIVE_ASCENT, 24),
            Map.entry(DIVE, 20),
            Map.entry(DEATH, 20));

    public static final Map<String, Integer> HEAD_CLIPS = Map.ofEntries(
            Map.entry(WOLF_BITE, 20),
            Map.entry(WOLF_CLAW, 20),
            Map.entry(WOLF_ORB, 20),
            Map.entry(WOLF_EMPOWER, 24),
            Map.entry(DRAGON_BITE, 20),
            Map.entry(DRAGON_BEAM, 40),
            Map.entry(DRAGON_BREATH, 40),
            Map.entry(DRAGON_SHIELD, 24),
            Map.entry(BIRD_PECK, 20),
            Map.entry(BIRD_SONIC, 20),
            Map.entry(BIRD_ORB, 20),
            Map.entry(BIRD_CHANT, 24));

    public static final ActionSpec SPEC_TAIL = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "chimera_tail"), ActionChannel.FULL_BODY, 26)
            .priority(600)
            .impacts(18)
            .activeWindow(14, 21)
            .cancelWindow(22, 26)
            .interruptFlags(ActionInterruptPolicy.LOCKED)
            .animationClip(TAIL)
            .cue(ActionCue.visualEffect(18, new ResourceLocation(AkaishiMod.MOD_ID, "word_sweep_crescent"),
                    ActionCue.Anchor.FEET, 1.8f, 0.25f, 1.15f, 0xFFB86C, 0xFFF4D4, 18, 0.48f))
            .cue(ActionCue.gpuParticles(18, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.FEET,
                    1.8f, 0.35f, 140, 7.2f, 1.2f, 0xFFE3A6, 0xD94E1F, 26))
            .cue(ActionCue.hitstop(18, 2, 0.22f))
            .cue(ActionCue.cameraImpulse(18, 0.26f, 20f))
            .build();

    public static final ActionSpec SPEC_TAKEOFF = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "chimera_takeoff"), ActionChannel.FULL_BODY, 24)
            .priority(650)
            .impacts(14)
            .activeWindow(12, 18)
            .interruptFlags(ActionInterruptPolicy.LOCKED)
            .animationClip(TAKEOFF)
            .cue(ActionCue.visualEffect(14, new ResourceLocation(AkaishiMod.MOD_ID, "word_force_shockwave"),
                    ActionCue.Anchor.FEET, 0f, 0.06f, 1.1f, 0xFFE3A6, 0xFF8A42, 18, 0.46f))
            .cue(ActionCue.gpuParticles(14, ActionCue.ParticlePreset.FOUNTAIN, ActionCue.Anchor.FEET,
                    0f, 0.2f, 144, 6.8f, 1.35f, 0xFFF4D4, 0xFF8A42, 26))
            .cue(ActionCue.cameraImpulse(14, 0.22f, 20f))
            .build();

    public static final ActionSpec SPEC_LANDING = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "chimera_landing"), ActionChannel.FULL_BODY, 24)
            .priority(650)
            .impacts(18)
            .activeWindow(16, 22)
            .interruptFlags(ActionInterruptPolicy.LOCKED)
            .animationClip(LANDING)
            .cue(ActionCue.gpuParticles(18, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.FEET,
                    0f, 0.2f, 160, 7.6f, 1.4f, 0xFFB86C, 0xD94E1F, 28))
            .cue(ActionCue.cameraImpulse(18, 0.30f, 24f))
            .build();

    public static final ActionSpec SPEC_DIVE = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "chimera_dive"), ActionChannel.FULL_BODY, 36)
            .priority(700)
            .impacts(24)
            .activeWindow(18, 28)
            .interruptFlags(ActionInterruptPolicy.LOCKED)
            .animationClip(DIVE)
            .cue(ActionCue.visualEffect(24, new ResourceLocation(AkaishiMod.MOD_ID, "ancient_meteor_cataclysm"),
                    ActionCue.Anchor.FEET, 1.5f, 0.06f, 1.05f, 0xFF8A42, 0xFFF4D4, 22, 0.62f))
            .cue(ActionCue.gpuParticles(24, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.FEET,
                    1.5f, 0.25f, 220, 9.2f, 1.5f, 0xFFE3A6, 0xFF5A20, 32))
            .cue(ActionCue.hitstop(24, 3, 0.16f))
            .cue(ActionCue.cameraImpulse(24, 0.38f, 26f))
            .build();

    private ChimeraAnimations() {
    }

    public static void registerActionSpecs() {
        String source = ChimeraAnimations.class.getName();
        ActionRegistry.register(source, SPEC_TAIL);
        ActionRegistry.register(source, SPEC_TAKEOFF);
        ActionRegistry.register(source, SPEC_LANDING);
        ActionRegistry.register(source, SPEC_DIVE);
    }

    public static void registerControllers(ChimeraEntity chimera, AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(createBodyController(chimera));
        controllers.add(createHeadController(chimera, ChimeraHead.WOLF));
        controllers.add(createHeadController(chimera, ChimeraHead.DRAGON));
        controllers.add(createHeadController(chimera, ChimeraHead.BIRD));
    }

    public static ActionGeoController<ChimeraEntity> createBodyController(ChimeraEntity chimera) {
        return ActionGeoController.builder(chimera, CONTROLLER_BODY, ActionChannel.FULL_BODY)
                .transitionTicks(2)
                .clipLengths(BODY_CLIPS)
                .deathResolver((entity, partialTick) ->
                        ActionGeoController.ClipSelection.oneShotWithAge(
                                DEATH, BODY_CLIPS.get(DEATH), 0L,
                                pt -> Math.max(0, entity.deathTime - 1) + pt))
                .fallbackResolver((entity, partialTick) -> {
                    String clip = bodyActionClip(entity.getBodyAction());
                    if (clip == null) {
                        return null;
                    }
                    return ActionGeoController.ClipSelection.statePolled(
                            clip, BODY_CLIPS.getOrDefault(clip, 24), 1.0);
                })
                .locomotionResolver((entity, partialTick) -> {
                    boolean moving = entity.getDeltaMovement().horizontalDistanceSqr() > 0.0009;
                    String clip = entity.isFlyingMode()
                            ? (moving ? FLY_MOVE : FLY_IDLE)
                            : (moving ? GROUND_MOVE : GROUND_IDLE);
                    return ActionGeoController.ClipSelection.looping(clip, BODY_CLIPS.get(clip));
                })
                .build();
    }

    public static ActionGeoController<ChimeraEntity> createHeadController(ChimeraEntity chimera, ChimeraHead head) {
        String name = switch (head) {
            case WOLF -> CONTROLLER_WOLF;
            case DRAGON -> CONTROLLER_DRAGON;
            case BIRD -> CONTROLLER_BIRD;
        };
        ActionChannel channel = channelForHead(head);
        return ActionGeoController.builder(chimera, name, channel)
                .transitionTicks(2)
                .clipLengths(HEAD_CLIPS)
                .stopDuringCinematic(true)
                .stopWhenDead(true)
                .suppressWhen(entity -> entity.isHeadDisabled(head))
                .fallbackResolver((entity, partialTick) -> {
                    String clip = headActionClip(head, entity.getHeadAction(head));
                    if (clip == null) {
                        return null;
                    }
                    return ActionGeoController.ClipSelection.statePolled(
                            clip, HEAD_CLIPS.getOrDefault(clip, 20), 1.0);
                })
                .build();
    }

    public static ActionChannel channelForHead(ChimeraHead head) {
        return switch (head) {
            case WOLF -> ActionChannel.MAIN_HAND;
            case DRAGON -> ActionChannel.FACE;
            case BIRD -> ActionChannel.OFF_HAND;
        };
    }

    @Nullable
    public static String bodyActionClip(ChimeraEntity.BodyAction action) {
        if (action == null) {
            return null;
        }
        return switch (action) {
            case NONE -> null;
            case TAKEOFF -> TAKEOFF;
            case LANDING -> LANDING;
            case TAIL -> TAIL;
            case DIVE_ASCENT -> DIVE_ASCENT;
            case DIVE -> DIVE;
        };
    }

    @Nullable
    public static String headActionClip(ChimeraHead head, ChimeraSkillDirector.Action action) {
        if (head == null || action == null || action == ChimeraSkillDirector.Action.NONE) {
            return null;
        }
        return switch (action) {
            case WOLF_BITE -> head == ChimeraHead.WOLF ? WOLF_BITE : null;
            case WOLF_CLAW -> head == ChimeraHead.WOLF ? WOLF_CLAW : null;
            case WOLF_ORB -> head == ChimeraHead.WOLF ? WOLF_ORB : null;
            case WOLF_EMPOWER -> head == ChimeraHead.WOLF ? WOLF_EMPOWER : null;
            case DRAGON_BITE -> head == ChimeraHead.DRAGON ? DRAGON_BITE : null;
            case DRAGON_BEAM -> head == ChimeraHead.DRAGON ? DRAGON_BEAM : null;
            case DRAGON_BREATH -> head == ChimeraHead.DRAGON ? DRAGON_BREATH : null;
            case DRAGON_SHIELD -> head == ChimeraHead.DRAGON ? DRAGON_SHIELD : null;
            case BIRD_PECK -> head == ChimeraHead.BIRD ? BIRD_PECK : null;
            case BIRD_SONIC -> head == ChimeraHead.BIRD ? BIRD_SONIC : null;
            case BIRD_ORB -> head == ChimeraHead.BIRD ? BIRD_ORB : null;
            case BIRD_CHANT -> head == ChimeraHead.BIRD ? BIRD_CHANT : null;
            case NONE -> null;
        };
    }
}
