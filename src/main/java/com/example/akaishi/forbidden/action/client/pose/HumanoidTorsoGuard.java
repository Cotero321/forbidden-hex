package com.example.akaishi.forbidden.action.client.pose;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;

/**
 * 共享 {@link HumanoidModel} / {@link PlayerModel} 躯干与四肢基准姿态保护器。
 *
 * <p>Minecraft 所有玩家共享同一个跨世界长生命周期 {@code PlayerModel} 实例。
 * 本类在每次 {@code setupAnim} 入口直接通过 {@code ModelPart#resetPose()} 从烘焙模型的不可变
 * {@code initialPose} 无状态还原躯干、头部、双臂与双腿基准（无需缓存可变快照，彻底避免玩家在挥砍中途
 * 断线/切服导致歪斜姿态被误存为永久基准），并在所有姿态层完成后统一同步衣袖/外套/裤腿覆盖层。
 */
public final class HumanoidTorsoGuard {
    private HumanoidTorsoGuard() {
    }

    public static void captureAndRestore(HumanoidModel<?> model) {
        if (model == null) {
            return;
        }
        model.head.resetPose();
        model.hat.resetPose();
        model.body.resetPose();
        model.rightArm.resetPose();
        model.leftArm.resetPose();
        model.rightLeg.resetPose();
        model.leftLeg.resetPose();
        if (model instanceof PlayerModel<?> playerModel) {
            syncOverlays(playerModel);
        }
    }

    public static void syncOverlays(PlayerModel<?> model) {
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftPants.copyFrom(model.leftLeg);
        model.rightPants.copyFrom(model.rightLeg);
    }

    public static void clear() {
        // 已改为直接读取 ModelPart 不可变 initialPose，无需维护会话缓存
    }
}
