package com.example.akaishi.forbidden.action.core;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosAnimations;
import com.example.akaishi.forbidden.boss.chimera.ChimeraAnimations;
import com.example.akaishi.forbidden.familiar.entity.FamiliarAnimations;
import com.example.akaishi.forbidden.sanity.shadow.ShadowAnimations;
import com.example.akaishi.forbidden.weapon.ForgedWeaponActions;

/**
 * 模组内置动作规格统一注册入口（Common 双端初始化时执行）。
 *
 * <p>在 {@code AkaishiForbiddenMod#init()} 调用，确保客户端在收到首个 {@code EntityActionSyncS2C} 包之前、
 * 以及开发端调用 {@code /fh_vfx_preview action} 之前，所有核心玩家武器、BOSS 与实体的 {@link ActionSpec}
 * 均已在 {@link ActionRegistry} 就绪，避免类延迟加载导致的查表空指针或未知动作丢包。
 */
public final class ActionBuiltins {
    private static boolean registered;

    private ActionBuiltins() {
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        ForgedWeaponActions.registerActionSpecs();
        AgaitolosAnimations.registerActionSpecs();
        ChimeraAnimations.registerActionSpecs();
        FamiliarAnimations.registerActionSpecs();
        ShadowAnimations.registerActionSpecs();
        registered = true;
    }
}
