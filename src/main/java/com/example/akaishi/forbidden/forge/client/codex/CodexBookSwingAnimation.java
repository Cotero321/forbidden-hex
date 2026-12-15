package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.visual.api.client.swing.WeaponSwingAnimation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;

/**
 * 秘典挂到 本体视觉库 的第一人称、玩家手臂与手持模型阶段。
 */
public final class CodexBookSwingAnimation implements WeaponSwingAnimation {
    @Override
    public boolean renderFirstPerson(FirstPerson hand) {
        return CodexHeldBookRenderer.firstPerson(hand);
    }

    @Override
    public void poseModel(ModelPose pose) {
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
    public boolean renderHeldItem(HeldItem item) {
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
