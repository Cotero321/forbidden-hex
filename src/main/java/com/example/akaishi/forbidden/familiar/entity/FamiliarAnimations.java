package com.example.akaishi.forbidden.familiar.entity;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionCue;
import com.example.akaishi.forbidden.action.core.ActionInterruptPolicy;
import com.example.akaishi.forbidden.action.core.ActionRegistry;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.action.entity.ActionGeoController;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animation.AnimatableManager;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 使魔可插拔动作槽控制器：在保留 {@link #IDLE} 全模板原生时长循环的基础上，
 * 支持按模板注册动作 clip 并在 {@link ActionChannel#FULL_BODY} 上走统一服务端权威时钟播放。
 *
 * <p>当某个模板尚未烘焙对应动作 clip 时，动态校验器 {@link #supportsClip(FamiliarEntity, String)}
 * 会安全回退至 {@link #IDLE}，避免触发 GeckoLib 缺动画崩溃。
 */
public final class FamiliarAnimations {
    public static final String CONTROLLER_MAIN = "main";
    public static final String IDLE = "animation.familiar.idle";
    public static final String ATTACK = "animation.familiar.attack";
    public static final String CAST = "animation.familiar.cast";

    public static final ActionSpec SPEC_ATTACK = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "familiar_attack"), ActionChannel.FULL_BODY, 14)
            .priority(450)
            .impacts(6)
            .activeWindow(5, 9)
            .cancelWindow(11, 14)
            .interruptFlags(ActionInterruptPolicy.ON_HIGHER_PRIORITY)
            .animationClip(ATTACK)
            .cue(ActionCue.visualEffect(6, new ResourceLocation(AkaishiMod.MOD_ID, "spell_source_impact"),
                    ActionCue.Anchor.FORWARD, 1.1f, 0.35f, 0.58f, 0xC4B5FD, 0xFFE9B5, 12, 0.25f))
            .cue(ActionCue.gpuParticles(6, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.FORWARD,
                    1.1f, 0.35f, 40, 4.4f, 0.35f, 0xC4B5FD, 0xFFE9B5, 16))
            .cue(ActionCue.cameraImpulse(6, 0.08f, 8f))
            .build();

    public static final ActionSpec SPEC_CAST = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "familiar_cast"), ActionChannel.FULL_BODY, 18)
            .priority(500)
            .impacts(10)
            .activeWindow(8, 12)
            .cancelWindow(14, 18)
            .interruptFlags(ActionInterruptPolicy.ON_HIGHER_PRIORITY)
            .animationClip(CAST)
            .cue(ActionCue.visualEffect(10, new ResourceLocation(AkaishiMod.MOD_ID, "word_cast_bloom"),
                    ActionCue.Anchor.FORWARD, 1.25f, 0.45f, 0.72f, 0xA5F3FC, 0xC4B5FD, 14, 0.30f))
            .cue(ActionCue.gpuParticles(10, ActionCue.ParticlePreset.VORTEX, ActionCue.Anchor.FORWARD,
                    1.25f, 0.45f, 56, 3.6f, 0.55f, 0xA5F3FC, 0xC084FC, 20))
            .cue(ActionCue.cameraImpulse(10, 0.10f, 10f))
            .build();

    private static final Map<String, Set<String>> TEMPLATE_CLIPS = new ConcurrentHashMap<>();

    private FamiliarAnimations() {
    }

    public static void registerActionSpecs() {
        String source = FamiliarAnimations.class.getName();
        ActionRegistry.register(source, SPEC_ATTACK);
        ActionRegistry.register(source, SPEC_CAST);
    }

    /** 为指定使魔模板注册已烘焙的额外动作 clip（如 wolf/dragon 的 attack/cast）。 */
    public static void registerTemplateClip(String templateId, String clipName) {
        if (templateId == null || templateId.isBlank() || clipName == null || clipName.isBlank()) {
            return;
        }
        TEMPLATE_CLIPS.computeIfAbsent(templateId, ignored -> ConcurrentHashMap.newKeySet()).add(clipName);
    }

    public static boolean supportsClip(FamiliarEntity entity, String clipName) {
        if (entity == null || clipName == null || clipName.isBlank()) {
            return false;
        }
        if (IDLE.equals(clipName)) {
            return true;
        }
        String templateId = entity.templateId();
        Set<String> clips = templateId == null ? null : TEMPLATE_CLIPS.get(templateId);
        return clips != null && clips.contains(clipName);
    }

    public static void registerControllers(FamiliarEntity entity, AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(createMainController(entity));
    }

    public static ActionGeoController<FamiliarEntity> createMainController(FamiliarEntity entity) {
        return ActionGeoController.builder(entity, CONTROLLER_MAIN, ActionChannel.FULL_BODY)
                .transitionTicks(5)
                .clipValidator(FamiliarAnimations::supportsClip)
                .locomotionResolver((familiar, partialTick) ->
                        ActionGeoController.ClipSelection.loopingAuto(IDLE))
                .build();
    }
}
