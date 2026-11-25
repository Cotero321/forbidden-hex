package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.eliotlash.mclib.math.IValue;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosAnimations;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRoyalDuel;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.core.keyframe.Keyframe;
import software.bernie.geckolib.core.keyframe.KeyframeStack;

import java.util.List;

/** 显式客户端烟测：检查 GeckoLib 实际烘焙结果，而非仅验证原始 JSON。 */
public final class AgaitolosAnimationCheck {
    private AgaitolosAnimationCheck() { }

    public static void verify() {
        AgaitolosModel model = new AgaitolosModel();
        for (var required : AgaitolosAnimations.royalClips().entrySet()) {
            String clip = required.getKey();
            Animation animation = model.getAnimation(null, clip);
            require(animation != null, "Missing baked Queen animation: " + clip);
            require(Math.abs(animation.length() - required.getValue()) < 0.001,
                    "Baked Queen animation length changed: " + clip);
            for (BoneAnimation bone : animation.boneAnimations()) {
                String label = clip + "/" + bone.boneName();
                checkStack(bone.rotationKeyFrames(), label + "/rotation");
                checkStack(bone.positionKeyFrames(), label + "/position");
                checkStack(bone.scaleKeyFrames(), label + "/scale");
            }
        }
        for (String clip : List.of("q_sweep", "q_chop", "q_thrust", "q_hook")) {
            int impact = AgaitolosRoyalDuel.strikeTick(clip);
            require(AgaitolosRenderer.bladeWindow(clip, impact), "Strike misses its blade window: " + clip);
            BoneAnimation arm = java.util.Arrays.stream(model.getAnimation(null, clip).boneAnimations())
                    .filter(bone -> bone.boneName().equals("RightArm")).findFirst().orElseThrow();
            var rotation = arm.rotationKeyFrames();
            double contrast = 0;
            for (List<Keyframe<IValue>> axis : List.of(rotation.xKeyframes(), rotation.yKeyframes(), rotation.zKeyframes())) {
                if (!axis.isEmpty()) contrast = Math.max(contrast, Math.abs(sample(axis, impact) - sample(axis, impact - 4)));
            }
            require(contrast > Math.toRadians(12), "Windup and impact too similar in the baked weapon arm: " + clip);
        }
    }

    private static void checkStack(KeyframeStack<Keyframe<IValue>> stack, String label) {
        for (List<Keyframe<IValue>> axis : List.of(stack.xKeyframes(), stack.yKeyframes(), stack.zKeyframes())) {
            for (Keyframe<IValue> frame : axis) {
                require(Double.isFinite(frame.length()) && frame.length() >= 0,
                        "Negative or invalid baked keyframe duration: " + label + " = " + frame.length());
            }
        }
    }

    private static double sample(List<Keyframe<IValue>> frames, double tick) {
        double elapsed = 0;
        for (Keyframe<IValue> frame : frames) {
            elapsed += frame.length();
            if (elapsed > tick) {
                double progress = (tick - elapsed + frame.length()) / frame.length();
                return frame.startValue().get() + (frame.endValue().get() - frame.startValue().get()) * progress;
            }
        }
        return frames.get(frames.size() - 1).endValue().get();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
