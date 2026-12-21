package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.action.client.pose.PoseContext;
import com.example.akaishi.forbidden.action.client.pose.PoseLayer;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The ancient stance blade's client presentation, bound to the local visual library's swing stages. The local visual library only supplies the
 * timing; strokes, grips, trails, stance cues and execution all stay in {@link AncientCombatPose} and
 * {@link AncientBladeTrail}. The world pass of the trail is still drawn by {@link AncientFxDirector}, which batches it
 * with the other spell effects.
 */
public final class AncientBladeSwingAnimation implements PoseLayer {
    @Override
    public int priority() {
        return PRIORITY_WEAPON;
    }

    @Override
    public ActionChannel channel() {
        return ActionChannel.UPPER_BODY;
    }

    @Override
    public boolean isActive(LivingEntity entity, InteractionHand hand, ItemStack stack, float partialTick) {
        return AncientCombatPose.isActive(entity, partialTick);
    }

    @Override
    public void onSwingStart(PoseContext.SwingStart swing) {
        if (swing.entity() instanceof AbstractClientPlayer player)
            AncientCombatPose.onSwing(player, swing.hand(), swing.durationTicks());
    }

    @Override
    public boolean replacesVanillaSwing(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        return AncientCombatPose.overridesVanillaSwing(entity);
    }

    @Override
    public void poseModel(PoseContext.ModelPose pose) {
        if (!(pose.entity() instanceof AbstractClientPlayer player) || !(pose.model() instanceof PlayerModel<?> model))
            return;
        // 高优姿态层（终极闪光 800 / 瞬发施法 600）由 ActionPosePipeline 统一按优先级叠加，此处仅负责战姿剑自身姿态。
        AncientCombatPose.thirdPersonArms(player, model, pose.partialTick());
    }

    @Override
    public boolean renderHeldItem(PoseContext.HeldItem item) {
        return item.entity() instanceof AbstractClientPlayer player && AncientCombatPose.thirdPersonItem(player,
                item.stack(), item.arm(), item.pose(), item.buffers(), item.packedLight());
    }

    @Override
    public boolean renderFirstPerson(PoseContext.FirstPerson hand) {
        return AncientCombatPose.firstPerson(hand.hand(), hand.stack(), hand.partialTick(), hand.pose(), hand.buffers(),
                hand.packedLight());
    }

    @Override
    public void reset() {
        AncientCombatPose.clear();
    }
}
