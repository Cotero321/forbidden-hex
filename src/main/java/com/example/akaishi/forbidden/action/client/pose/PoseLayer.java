package com.example.akaishi.forbidden.action.client.pose;

import com.example.akaishi.forbidden.action.core.ActionChannel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 统一玩家/人形实体姿态层接口。
 *
 * <p>既可通过 {@link ActionPosePipeline#registerItem} 绑定到物品，也可通过
 * {@link ActionPosePipeline#registerGlobal} 注册为无物品限制的全局姿态层（如过场、处决、终极闪光、瞬发施法）。
 * 数值越大的 {@link #priority()} 越优先执行；若高优先级层的 {@link #channel()} 压制低优先级层通道，则低层被跳过。
 */
public interface PoseLayer {
    int PRIORITY_CINEMATIC = 1000;
    int PRIORITY_FLASH = 800;
    int PRIORITY_CAST_GESTURE = 600;
    int PRIORITY_WEAPON = 400;
    int PRIORITY_CODEX = 200;
    int PRIORITY_WAND_CAST = 150;

    default int priority() {
        return PRIORITY_WEAPON;
    }

    default ActionChannel channel() {
        return ActionChannel.MAIN_HAND;
    }

    /** 全局层可用此方法声明本帧是否对 {@code entity} 激活；物品绑定层默认由持有物品决定。 */
    default boolean appliesTo(LivingEntity entity) {
        return true;
    }

    /**
     * 返回本层在本帧是否正处于**活跃接管态**（占用其 {@link #channel()} 并压制被覆盖的低优先级层）。
     *
     * <p>物品绑定层若当前仅静态持握、未挥击且未展开特殊姿态，应返回 {@code false}，
     * 以免闲置主手武器误压制副手秘典或其它低优先级通道。
     */
    default boolean isActive(LivingEntity entity, InteractionHand hand, ItemStack stack, float partialTick) {
        return appliesTo(entity);
    }

    default void onSwingStart(PoseContext.SwingStart swing) {
    }

    default boolean replacesVanillaSwing(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        return false;
    }

    /** 返回 {@code true} 时在 {@code ItemInHandRenderer#renderHandsWithItems} 直接隐藏双方第一人称手。 */
    default boolean hidesFirstPersonHands(LocalPlayer player, float partialTick) {
        return false;
    }

    default void poseModel(PoseContext.ModelPose pose) {
    }

    /** 返回 {@code true} 表示本臂手持物品已由本层绘制或刻意隐藏，跳过原版。 */
    default boolean renderHeldItem(PoseContext.HeldItem item) {
        return false;
    }

    /** 返回 {@code true} 表示第一人称该手已由本层绘制或刻意隐藏，取消原版 RenderHandEvent。 */
    default boolean renderFirstPerson(PoseContext.FirstPerson hand) {
        return false;
    }

    /** 登出或切换世界时释放每实体缓存。 */
    default void reset() {
    }
}
