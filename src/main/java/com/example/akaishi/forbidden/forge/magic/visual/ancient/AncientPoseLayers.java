package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.action.client.pose.ActionPosePipeline;
import com.example.akaishi.forbidden.action.client.pose.PoseContext;
import com.example.akaishi.forbidden.action.client.pose.PoseLayer;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientFlashActor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 古代魔法与处决的全局姿态层集合，统一注册至 {@link ActionPosePipeline}。
 *
 * <p>收拢原分散的 {@code AncientFlashPlayerPoseMixin} 与 {@code AncientExecutionHandMixin}：
 * <ul>
 *   <li>{@link #EXECUTION_HANDS}（优先级 1000，{@link ActionChannel#FACE}）：处决运镜期间隐藏第一人称双手，
 *       不压制 {@link AncientBladeSwingAnimation} 的第三人称处决动作姿态；</li>
 *   <li>{@link #ULTIMATE_FLASH}（优先级 800，{@link ActionChannel#UPPER_BODY}）：终极闪光蓄力与释放双臂姿态；</li>
 *   <li>{@link #CAST_GESTURE}（优先级 600，{@link ActionChannel#UPPER_BODY}）：瞬发古代法术 12 tick 施法手势，
 *       高优终极闪光激活时由管线优先级自然覆盖，不再发生手臂角度竞争。</li>
 * </ul>
 */
public final class AncientPoseLayers {
    private static final PoseLayer EXECUTION_HANDS = new PoseLayer() {
        @Override
        public int priority() {
            return PRIORITY_CINEMATIC;
        }

        @Override
        public ActionChannel channel() {
            // FACE 通道不会压制 UPPER_BODY，保证处决运镜下第三人称战姿剑处决动作继续正常摆姿
            return ActionChannel.FACE;
        }

        @Override
        public boolean appliesTo(LivingEntity entity) {
            return entity == Minecraft.getInstance().player && AncientExecutionCamera.activeFrame();
        }

        @Override
        public boolean hidesFirstPersonHands(LocalPlayer player, float partialTick) {
            return AncientExecutionCamera.activeFrame();
        }
    };

    private static final PoseLayer ULTIMATE_FLASH = new PoseLayer() {
        @Override
        public int priority() {
            return PRIORITY_FLASH;
        }

        @Override
        public ActionChannel channel() {
            return ActionChannel.UPPER_BODY;
        }

        @Override
        public boolean appliesTo(LivingEntity entity) {
            return entity instanceof AbstractClientPlayer player
                    && AncientFlashActor.isActive(player, Minecraft.getInstance().getFrameTime());
        }

        @Override
        public boolean isActive(LivingEntity entity, InteractionHand hand, ItemStack stack, float partialTick) {
            return entity instanceof AbstractClientPlayer player && AncientFlashActor.isActive(player, partialTick);
        }

        @Override
        public void poseModel(PoseContext.ModelPose pose) {
            if (pose.entity() instanceof AbstractClientPlayer player && pose.model() instanceof PlayerModel<?> model) {
                AncientFlashActor.poseArms(player, model, pose.partialTick());
            }
        }
    };

    private static final PoseLayer CAST_GESTURE = new PoseLayer() {
        @Override
        public int priority() {
            return PRIORITY_CAST_GESTURE;
        }

        @Override
        public ActionChannel channel() {
            // 瞬发单手施法手势走 MAIN_HAND，避免压制副手正在展开阅读的禁忌秘典立体书，同时仍受高优 UPPER_BODY（终极闪光）压制
            return ActionChannel.MAIN_HAND;
        }

        @Override
        public boolean appliesTo(LivingEntity entity) {
            return entity instanceof AbstractClientPlayer player
                    && AncientCastGesture.isActive(player, Minecraft.getInstance().getFrameTime());
        }

        @Override
        public boolean isActive(LivingEntity entity, InteractionHand hand, ItemStack stack, float partialTick) {
            return entity instanceof AbstractClientPlayer player && AncientCastGesture.isActive(player, partialTick);
        }

        @Override
        public void poseModel(PoseContext.ModelPose pose) {
            if (pose.entity() instanceof AbstractClientPlayer player && pose.model() instanceof PlayerModel<?> model) {
                AncientCastGesture.poseArms(player, model, pose.partialTick());
            }
        }
    };

    private static boolean registered;

    private AncientPoseLayers() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ActionPosePipeline.registerGlobal(EXECUTION_HANDS);
        ActionPosePipeline.registerGlobal(ULTIMATE_FLASH);
        ActionPosePipeline.registerGlobal(CAST_GESTURE);
    }
}
