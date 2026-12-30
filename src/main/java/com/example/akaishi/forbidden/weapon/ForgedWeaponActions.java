package com.example.akaishi.forbidden.weapon;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionCue;
import com.example.akaishi.forbidden.action.core.ActionInterruptPolicy;
import com.example.akaishi.forbidden.action.core.ActionRegistry;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** 动作 ID 标识双端共享的模板。实际武器身份、技法和命中声音由组装声明指定。 */
public final class ForgedWeaponActions {
    public static final int HEAVY_VARIANT = 1;
    public static final String SLASH_ANCHOR = "forged_sword";
    public static final String THRUST_ANCHOR = "forged_spear";
    public static final String SLAM_ANCHOR = "forged_warhammer";
    private static final int HIT_INTERRUPTS =
            ActionInterruptPolicy.DEFAULT_COMBAT | ActionInterruptPolicy.ON_SAME_OR_HIGHER_PRIORITY;

    /** 声音在命中时才解析，避免动作初始化提前触发声音注册。 */
    public record Binding(ActionSpec spec, Supplier<SoundEvent> impactSound, float volume, boolean heavyStrike) {}

    public enum HitFeedback { NONE, HEAVY_SHOCKWAVE }

    /** 普通挥动的表现参数。锚点距离只供绘制，不参与攻击距离判定。 */
    public enum Pose {
        SLASH(SLASH_ANCHOR, 1.95, 7f, 1.25f),
        THRUST(THRUST_ANCHOR, 2.75, 8f, 1.35f),
        SLAM(SLAM_ANCHOR, 2.15, 11f, 1.8f);

        private final String anchor;
        private final double reach;
        private final float minimumTicks;
        private final float durationScale;

        Pose(String anchor, double reach, float minimumTicks, float durationScale) {
            this.anchor = anchor;
            this.reach = reach;
            this.minimumTicks = minimumTicks;
            this.durationScale = durationScale;
        }

        public String anchor() { return anchor; }
        public double reach() { return reach; }
        public float swingTicks(float vanillaTicks) { return Math.max(minimumTicks, vanillaTicks * durationScale); }
    }

    /** 同一动作包只能指向一组姿态和反馈。命中标记只供采样，伤害由服务端主命中入口结算。 */
    public enum Template {
        SLASH(mainHand("forged_sword_slash", 10)
                .priority(400).impacts(5).activeWindow(4, 7).cancelWindow(7, 10)
                .cue(ActionCue.gpuParticles(5, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.WEAPON_TIP,
                        1.7f, 0.05f, 36, 4.2f, 0.25f, 0xE6F2FF, 0x86C5FF, 14))
                .cue(ActionCue.cameraImpulse(5, 0.12f, 6f))
                .build(),
                Pose.SLASH, HitFeedback.NONE),
        THRUST(mainHand("forged_spear_thrust", 11)
                .priority(400).impacts(5).activeWindow(4, 8).cancelWindow(8, 11)
                .cue(ActionCue.gpuParticles(5, ActionCue.ParticlePreset.FOUNTAIN, ActionCue.Anchor.WEAPON_TIP,
                        2.3f, 0.05f, 44, 6.2f, 0.18f, 0xFFF3D1, 0xE0A85C, 15))
                .cue(ActionCue.cameraImpulse(5, 0.15f, 7f))
                .build(),
                Pose.THRUST, HitFeedback.NONE),
        SLAM(mainHand("forged_warhammer_slam", 15)
                .priority(420).impacts(9).activeWindow(7, 11).cancelWindow(12, 15)
                .cue(ActionCue.visualEffect(9, new ResourceLocation(AkaishiMod.MOD_ID, "word_force_shockwave"),
                        ActionCue.Anchor.FEET, 1.9f, 0.04f, 0.72f, 0xFFE3B8, 0xE06F3A, 14, 0.42f))
                .cue(ActionCue.gpuParticles(9, ActionCue.ParticlePreset.BURST, ActionCue.Anchor.FEET,
                        1.9f, 0.12f, 96, 6.8f, 0.45f, 0xFFE3B8, 0xE06F3A, 22))
                .cue(ActionCue.hitstop(9, 2, 0.2f))
                .cue(ActionCue.cameraImpulse(9, 0.28f, 12f))
                .build(),
                Pose.SLAM, HitFeedback.HEAVY_SHOCKWAVE);

        private final ActionSpec spec;
        private final Pose pose;
        private final HitFeedback feedback;

        Template(ActionSpec spec, Pose pose, HitFeedback feedback) {
            this.spec = spec;
            this.pose = pose;
            this.feedback = feedback;
        }

        private static ActionSpec.Builder mainHand(String path, int durationTicks) {
            return ActionSpec.builder(new ResourceLocation(AkaishiMod.MOD_ID, path), ActionChannel.MAIN_HAND, durationTicks)
                    .interruptFlags(HIT_INTERRUPTS);
        }

        public ActionSpec spec() { return spec; }
        public Pose pose() { return pose; }
        public HitFeedback feedback() { return feedback; }
    }

    private static final Map<ResourceLocation, Template> BY_ACTION = Arrays.stream(Template.values())
            .collect(Collectors.toUnmodifiableMap(template -> template.spec().id(), template -> template));

    private ForgedWeaponActions() {}

    @Nullable
    public static Template template(@Nullable ActionSpec spec) {
        return spec == null ? null : BY_ACTION.get(spec.id());
    }

    public static HitFeedback feedback(ActionSpec spec, int variant) {
        Template template = template(spec);
        return template != null && variant == HEAVY_VARIANT ? template.feedback() : HitFeedback.NONE;
    }

    public static void registerActionSpecs() {
        for (Template template : Template.values()) {
            ActionRegistry.register(Template.class.getName() + "." + template.name(), template.spec());
        }
    }
}
