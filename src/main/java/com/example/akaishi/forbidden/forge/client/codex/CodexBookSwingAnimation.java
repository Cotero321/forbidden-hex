package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.action.client.pose.PoseContext;
import com.example.akaishi.forbidden.action.client.pose.PoseLayer;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 秘典挂到 本体视觉库 的第一人称、玩家手臂与手持模型阶段。
 */
public final class CodexBookSwingAnimation implements PoseLayer {
    @Override
    public int priority() {
        return PRIORITY_CODEX;
    }

    @Override
    public ActionChannel channel() {
        return ActionChannel.OFF_HAND;
    }

    @Override
    public boolean isActive(LivingEntity entity, InteractionHand hand, ItemStack stack, float partialTick) {
        if (!(entity instanceof AbstractClientPlayer player)) {
            return false;
        }
        return CodexHeldBook.visibleBook(player) != null
                || (player == Minecraft.getInstance().player && CodexHeldBook.shown());
    }

    @Override
    public boolean renderFirstPerson(PoseContext.FirstPerson hand) {
        return CodexHeldBookRenderer.firstPerson(hand);
    }

    @Override
    public void poseModel(PoseContext.ModelPose pose) {
        if (pose.entity() instanceof AbstractClientPlayer player && pose.model() instanceof PlayerModel<?> model
                && (player != Minecraft.getInstance().player || !Minecraft.getInstance().options.getCameraType().isFirstPerson())
                && CodexHeldBookRenderer.modelReady()) {
            CodexHeldBook book = CodexHeldBook.visibleBook(player);
            if (book != null) {
                CodexBookArms.pose(player, model, book, pose.partialTick());
            }
        }
    }

    @Override
    public boolean renderHeldItem(PoseContext.HeldItem item) {
        if (!(item.entity() instanceof AbstractClientPlayer player) || !(item.model() instanceof PlayerModel<?> model)
                || !CodexHeldBookRenderer.modelReady()) {
            return false;
        }
        CodexHeldBook book = CodexHeldBook.visibleBook(player);
        if (book == null) {
            return false;
        }
        Minecraft client = Minecraft.getInstance();
        if (item.hand() == CodexHeldBook.bookHand(player)
                && (player != client.player || !client.options.getCameraType().isFirstPerson())) {
            CodexBookArms.render(player, model, book, item);
        }
        return true;
    }

    @Override
    public void reset() {
        CodexHeldBook.INSTANCE.hide();
    }
}
