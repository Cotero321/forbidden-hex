package com.example.akaishi.forbidden.action.core;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosAnimations;
import com.example.akaishi.forbidden.boss.chimera.ChimeraAnimations;
import com.example.akaishi.forbidden.familiar.entity.FamiliarAnimations;
import com.example.akaishi.forbidden.sanity.shadow.ShadowAnimations;
import net.minecraft.resources.ResourceLocation;

/**
 * 模组内置动作规格统一注册入口（Common 双端初始化时执行）。
 *
 * <p>在 {@code AkaishiForbiddenMod#init()} 调用，确保客户端在收到首个 {@code EntityActionSyncS2C} 包之前、
 * 以及开发端调用 {@code /fh_vfx_preview action} 之前，所有核心玩家武器、BOSS 与实体的 {@link ActionSpec}
 * 均已在 {@link ActionRegistry} 就绪，避免类延迟加载导致的查表空指针或未知动作丢包。
 */
public final class ActionBuiltins {
    private static final int FORGED_HIT_INTERRUPTS =
            ActionInterruptPolicy.DEFAULT_COMBAT | ActionInterruptPolicy.ON_SAME_OR_HIGHER_PRIORITY;

    public static final ActionSpec FORGED_SWORD_SLASH = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "forged_sword_slash"), ActionChannel.MAIN_HAND, 10)
            .priority(400)
            .impacts(5)
            .activeWindow(4, 7)
            .cancelWindow(7, 10)
            .interruptFlags(FORGED_HIT_INTERRUPTS)
            .build();

    public static final ActionSpec FORGED_SPEAR_THRUST = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "forged_spear_thrust"), ActionChannel.MAIN_HAND, 11)
            .priority(400)
            .impacts(5)
            .activeWindow(4, 8)
            .cancelWindow(8, 11)
            .interruptFlags(FORGED_HIT_INTERRUPTS)
            .build();

    public static final ActionSpec FORGED_WARHAMMER_SLAM = ActionSpec.builder(
                    new ResourceLocation(AkaishiMod.MOD_ID, "forged_warhammer_slam"), ActionChannel.MAIN_HAND, 15)
            .priority(420)
            .impacts(9)
            .activeWindow(7, 11)
            .cancelWindow(12, 15)
            .interruptFlags(FORGED_HIT_INTERRUPTS)
            .build();

    private static boolean registered;

    private ActionBuiltins() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ActionRegistry.register(FORGED_SWORD_SLASH);
        ActionRegistry.register(FORGED_SPEAR_THRUST);
        ActionRegistry.register(FORGED_WARHAMMER_SLAM);
        AgaitolosAnimations.registerActionSpecs();
        ChimeraAnimations.registerActionSpecs();
        FamiliarAnimations.registerActionSpecs();
        ShadowAnimations.registerActionSpecs();
    }
}
