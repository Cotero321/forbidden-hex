package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientFlashActor;
import com.example.akaishi.forbidden.visual.api.client.swing.WeaponSwingAnimation;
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
public final class AncientBladeSwingAnimation implements WeaponSwingAnimation {
    @Override
    public void onSwingStart(SwingStart swing) {
        if (swing.entity() instanceof AbstractClientPlayer player)
            AncientCombatPose.onSwing(player, swing.hand(), swing.durationTicks());
    }

    @Override
    public boolean replacesVanillaSwing(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        return AncientCombatPose.overridesVanillaSwing(entity);
    }

    @Override
    public void poseModel(ModelPose pose) {
        if (!(pose.entity() instanceof AbstractClientPlayer player) || !(pose.model() instanceof PlayerModel<?> model))
            return;
        // Same order as before the move: the flash gesture first, then the blade pose on top of it.
        AncientFlashActor.poseArms(player, model, pose.partialTick());
        AncientCombatPose.thirdPersonArms(player, model, pose.partialTick());
    }

    @Override
    public boolean renderHeldItem(HeldItem item) {
        return item.entity() instanceof AbstractClientPlayer player && AncientCombatPose.thirdPersonItem(player,
                item.stack(), item.arm(), item.pose(), item.buffers(), item.packedLight());
    }

    @Override
    public boolean renderFirstPerson(FirstPerson hand) {
        return AncientCombatPose.firstPerson(hand.hand(), hand.stack(), hand.partialTick(), hand.pose(), hand.buffers(),
                hand.packedLight());
    }

    @Override
    public void reset() {
        AncientCombatPose.clear();
    }
}
