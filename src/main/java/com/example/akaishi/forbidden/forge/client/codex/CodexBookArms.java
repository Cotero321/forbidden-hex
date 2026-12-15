package com.example.akaishi.forbidden.forge.client.codex;

import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.swing.WeaponSwingAnimation.HeldItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class CodexBookArms {
    private static final float MODEL_SCALE = 0.63f;
    private static final Quaternionf BOOK_ROTATION = new Quaternionf().rotationX(-28 * Mth.DEG_TO_RAD)
            .rotateZ(Mth.PI);
    // The left palm meets the underside of the spine, a little behind the bottom edge.
    private static final Vector3f LEFT_CONTACT = new Vector3f(0, -0.14f, 0.23f);

    private CodexBookArms() {}

    static void pose(AbstractClientPlayer player, PlayerModel<?> model, CodexHeldBook book, float partialTick) {
        boolean slim = "slim".equals(player.getModelName());
        aim(model.leftArm, new Vector3f(0.065f, 0.74f, -0.44f));
        Vector3f origin = bookOrigin(model.leftArm, slim);
        Vector3f right = new Vector3f(0.37f, 0.02f, 0.43f);
        if (book.turning(partialTick)) {
            float progress = book.turnProgress(partialTick);
            float eased = progress * progress * (3 - 2 * progress);
            float angle = (book.forward() ? eased : 1 - eased) * Mth.PI;
            right.lerp(new Vector3f(0.36f * Mth.cos(angle), 0.36f * Mth.sin(angle), 0.41f),
                    pageContact(book, partialTick));
        } else {
            float closed = 1 - book.openness(partialTick);
            right.lerp(new Vector3f(0.18f, 0.15f, 0.4f), closed);
        }
        aim(model.rightArm, BOOK_ROTATION.transform(right.mul(MODEL_SCALE)).add(origin));
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
    }

    static void render(AbstractClientPlayer player, PlayerModel<?> model, CodexHeldBook book,
            HeldItem item) {
        PoseStack pose = item.pose();
        Minecraft client = Minecraft.getInstance();
        CodexHeldVectorText.Frame vector = null;
        if (player == client.player && client.getCameraEntity() == player
                && (client.screen == null || client.screen instanceof ChatScreen)) {
            var camera = client.gameRenderer.getMainCamera().getPosition();
            var bookCenter = player.getEyePosition(client.getFrameTime()).add(0, -0.4, 0)
                    .add(player.getViewVector(client.getFrameTime()).scale(0.4));
            if (player.level().clip(new ClipContext(camera, bookCenter, ClipContext.Block.VISUAL,
                    ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS) {
                vector = CodexHeldVectorText.begin(client, false);
                if (vector != null) maskPlayer(vector, pose, model);
            }
        }
        Vector3f origin = bookOrigin(model.leftArm, "slim".equals(player.getModelName()));
        pose.pushPose();
        try {
            pose.translate(origin.x, origin.y, origin.z);
            pose.mulPose(BOOK_ROTATION);
            CodexHeldBookRenderer.drawModel(book, pose, item.buffers(), item.packedLight(), MODEL_SCALE);
            if (vector != null) {
                CodexHeldBookRenderer.drawText(client, item.buffers(), item.packedLight(), client.getFrameTime(),
                        player.getName().getString(), vector);
            }
        } finally {
            pose.popPose();
        }
    }

    private static void maskPlayer(CodexHeldVectorText.Frame vector, PoseStack pose, PlayerModel<?> model) {
        for (var part : new ModelPart[]{model.head, model.body, model.leftArm, model.rightArm, model.leftLeg, model.rightLeg}) {
            if (!part.visible) continue;
            part.visit(pose, (matrix, path, index, cube) -> vector.occludeWithArm(matrix.pose(),
                    cube.minX / 16, cube.maxX / 16, cube.minY / 16, cube.maxY / 16, cube.minZ / 16, cube.maxZ / 16));
        }
    }

    static float pageContact(CodexHeldBook book, float partialTick) {
        float progress = book.turnProgress(partialTick);
        float approach = book.forward() ? 0.20f : 0.27f;
        float release = book.forward() ? 0.78f : 0.81f;
        float t = Mth.clamp(Math.min(progress / approach, (1 - progress) / (1 - release)), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static Vector3f bookOrigin(ModelPart left, boolean slim) {
        Quaternionf arm = new Quaternionf().rotationZYX(left.zRot, left.yRot, left.xRot);
        Vector3f palm = arm.transform(new Vector3f((slim ? 0.5f : 1f) / 16f, 8.5f / 16f, -1.75f / 16f));
        return palm.add(left.x / 16f, left.y / 16f, left.z / 16f)
                .sub(BOOK_ROTATION.transform(new Vector3f(LEFT_CONTACT).mul(MODEL_SCALE)));
    }

    private static void aim(ModelPart arm, Vector3f grip) {
        Vector3f reach = grip.sub(arm.x / 16f, arm.y / 16f, arm.z / 16f);
        float length = reach.length();
        if (length < 0.001f) {
            return;
        }
        // Rz * Rx aims local +Y down the arm while keeping its broad face under the book.
        arm.xRot = (float) Math.asin(Mth.clamp(reach.z / length, -1, 1));
        arm.yRot = 0;
        arm.zRot = (float) Math.atan2(-reach.x, reach.y);
    }
}
