package com.example.akaishi.forbidden.sanity.shadow;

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
 * 影怪的动画名常量、动作规格与统一通道控制器（已迁移至 {@link ActionGeoController}）。
 *
 * <p>clip 名与 {@code assets/forbidden_hex/animations/entity/shadow.animation.json} 逐字一致：
 * <ul>
 *   <li>{@link #IDLE}（2.0s = 40 tick 循环）；</li>
 *   <li>{@link #ATTACK}（0.5s = 10 tick 单次，优先级 500，可被更高优 {@link #VANISH} 抢占）；</li>
 *   <li>{@link #VANISH}（0.4s = 8 tick 单次，优先级 900，受击瞬移/消散强制接管）。</li>
 * </ul>
 * <p>原双控制器 + {@code DATA_ACTING} 手动互斥已统一收拢为单一 {@link ActionChannel#FULL_BODY}
 * 权威时钟控制器，杜绝两个控制器拉扯同一批骨骼。
 */
public final class ShadowAnimations {
    /** 常驻待机（loop 2s） */
    public static final String IDLE = "animation.shadow.idle";
    /** 扑击（0.5s 单次） */
    public static final String ATTACK = "animation.shadow.attack";
    /** 消散（0.4s 单次）：既用于受击后的瞬移，也用于四次命中后的消散与超时自毁 */
    public static final String VANISH = "animation.shadow.vanish";

    /** 主控制器名：统一承载待机与动作通道 */
    public static final String CONTROLLER_MAIN = "main";
    /** 保留旧常量名以便引用方查阅 */
    public static final String CONTROLLER_ACTION = "action";

    /** 待机过渡时长（tick） */
    public static final int TRANSITION_TICKS = 5;
    /** 动作过渡时长（tick）：动作本身只有 0.4~0.5s，过渡须更短 */
    public static final int ACTION_TRANSITION_TICKS = 2;

    /** 触发键名（与既有调用点兼容） */
    public static final String TRIGGER_ATTACK = "attack";
    public static final String TRIGGER_VANISH = "vanish";

    /** 常驻待机 clip 长度（tick）：2.0s */
    public static final int IDLE_TICKS = 40;
    /** 扑击 clip 长度（tick）：0.5s */
    public static final int ATTACK_TICKS = 10;
    /** 消散 clip 长度（tick）：0.4s */
    public static final int VANISH_TICKS = 8;

    public static final Map<String, Integer> CLIPS = Map.of(
            IDLE, IDLE_TICKS,
            ATTACK, ATTACK_TICKS,
            VANISH, VANISH_TICKS);

    public static final ActionSpec SPEC_ATTACK = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "shadow_attack"), ActionChannel.FULL_BODY, ATTACK_TICKS)
            .priority(500)
            .impacts(4)
            .activeWindow(3, 7)
            .interruptFlags(ActionInterruptPolicy.ON_HIGHER_PRIORITY)
            .animationClip(ATTACK)
            .cue(ActionCue.visualEffect(4, new ResourceLocation(AkaishiMod.MOD_ID, "word_sever_erosion"),
                    ActionCue.Anchor.FORWARD, 1.35f, 0.55f, 0.78f, 0x6B21A8, 0xDC425C, 14, 0.36f))
            .cue(ActionCue.gpuParticles(4, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.FORWARD,
                    1.35f, 0.55f, 56, 5.2f, 0.45f, 0x9F6BFF, 0x3B1D5A, 18))
            .cue(ActionCue.cameraImpulse(4, 0.14f, 10f))
            .build();

    public static final ActionSpec SPEC_VANISH = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "shadow_vanish"), ActionChannel.FULL_BODY, VANISH_TICKS)
            .priority(900)
            .interruptFlags(ActionInterruptPolicy.ON_SAME_OR_HIGHER_PRIORITY)
            .animationClip(VANISH)
            .cue(ActionCue.gpuParticles(2, ActionCue.ParticlePreset.VORTEX, ActionCue.Anchor.ORIGIN,
                    0f, 0.9f, 72, 3.6f, 0.65f, 0x3B1D5A, 0x9F6BFF, 18))
            .build();

    private ShadowAnimations() {
    }

    public static void registerActionSpecs() {
        String source = ShadowAnimations.class.getName();
        ActionRegistry.register(source, SPEC_ATTACK);
        ActionRegistry.register(source, SPEC_VANISH);
    }

    @Nullable
    public static ActionSpec specForTrigger(@Nullable String trigger) {
        if (TRIGGER_ATTACK.equals(trigger) || ATTACK.equals(trigger)) {
            return SPEC_ATTACK;
        }
        if (TRIGGER_VANISH.equals(trigger) || VANISH.equals(trigger)) {
            return SPEC_VANISH;
        }
        return null;
    }

    /** 注册统一动作通道控制器（由 {@link ShadowEntity#registerControllers} 转发） */
    public static void registerControllers(ShadowEntity entity, AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(createMainController(entity));
    }

    public static ActionGeoController<ShadowEntity> createMainController(ShadowEntity entity) {
        return ActionGeoController.builder(entity, CONTROLLER_MAIN, ActionChannel.FULL_BODY)
                .transitionTicks(ACTION_TRANSITION_TICKS)
                .clipLengths(CLIPS)
                .locomotionResolver((shadow, partialTick) ->
                        ActionGeoController.ClipSelection.looping(IDLE, IDLE_TICKS))
                .build();
    }
}
