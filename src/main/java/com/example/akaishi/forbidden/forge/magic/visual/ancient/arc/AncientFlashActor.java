package com.example.akaishi.forbidden.forge.magic.visual.ancient.arc;

import com.example.akaishi.forbidden.forge.magic.core.WandRenderer;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderPlayerEvent;
import org.joml.Quaternionf;

public final class AncientFlashActor {
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private AncientFlashActor() { }

    public static boolean isActive(Player player, float partialTick) {
        return player != null && AncientFlashVisual.worldCast(player, partialTick) != null;
    }

    public static boolean replacesHandWand(Player player, InteractionHand hand, ItemStack stack, float partialTick) {
        var cast = AncientFlashVisual.worldCast(player, partialTick);
        return cast != null && cast.hand() == hand && AncientFlashVisual.sameWand(stack, cast.wand());
    }

    public static void poseArms(Player player, PlayerModel<?> model, float partialTick) {
        var cast = AncientFlashVisual.worldCast(player, partialTick);
        if (cast == null) return;
        float opening = FxEnvelope.smooth((cast.chargeAge() - 3f) / 10f);
        float lift = FxEnvelope.smooth((cast.chargeAge() - 20f) / 10f);
        float thrust = cast.releaseAge() < 0 ? 0 : 1 - FxEnvelope.smooth(cast.releaseAge() / 3f);
        float pitch = Mth.lerp(opening, -58f, -22f) - 9f * lift - 20f * thrust;
        float yaw = Mth.lerp(opening, -22f, 12f) - 10f * thrust;
        float fan = Mth.lerp(opening, 19f, 65f) + 6f * lift - 8f * thrust;
        float blend = cast.pose().amount();
        gesture(model.rightArm, pitch, yaw, fan, blend);
        gesture(model.leftArm, pitch, -yaw, -fan, blend);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
    }

    private static void gesture(ModelPart arm, float pitch, float yaw, float roll, float blend) {
        arm.xRot = Mth.rotLerp(blend, arm.xRot * Mth.RAD_TO_DEG, pitch) * Mth.DEG_TO_RAD;
        arm.yRot = Mth.rotLerp(blend, arm.yRot * Mth.RAD_TO_DEG, yaw) * Mth.DEG_TO_RAD;
        arm.zRot = Mth.rotLerp(blend, arm.zRot * Mth.RAD_TO_DEG, roll) * Mth.DEG_TO_RAD;
    }

    public static void render(RenderPlayerEvent.Post event) {
        Player player = event.getEntity();
        var cast = AncientFlashVisual.worldCast(player, event.getPartialTick());
        if (cast == null) return;
        Vec3 line = cast.axis();
        Vec3 side = line.cross(UP).normalize();
        if (side.lengthSqr() < .5) side = Vec3.directionFromRotation(0, player.getYRot() + 90);
        HumanoidArm arm = cast.hand() == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        float sign = arm == HumanoidArm.RIGHT ? 1 : -1;
        Vec3 eye = UP.scale(player.getEyeHeight());
        Vec3 atHand = eye.add(0, -.58, 0).add(side.scale(.33 * sign)).add(line.scale(.25));
        float lift = FxEnvelope.smooth(cast.chargeAge() / 22f);
        float push = cast.releaseAge() < 0 ? 0 : 1 - FxEnvelope.smooth(cast.releaseAge() / 4f);
        Vec3 atFocus = eye.add(0, .30 + .10 * lift, 0).add(line.scale(.72 + .11 * push));
        Vec3 position = atHand.lerp(atFocus, cast.pose().amount());
        var poses = event.getPoseStack();
        poses.pushPose();
        try {
            if (player.isCrouching()) poses.translate(0, .125, 0);
            poses.translate(position.x, position.y, position.z);
            poses.mulPose(new Quaternionf().rotationTo(0, 0, 1, (float)line.x, (float)line.y, (float)line.z));
            poses.mulPose(Axis.ZP.rotationDegrees(cast.pose().rotationDegrees()));
            float scale = Mth.lerp(cast.pose().amount(), .62f, .91f);
            poses.scale(scale, scale, scale);
            WandRenderer.INSTANCE.renderFloating(player, cast.hand(), cast.wand(), poses,
                    event.getMultiBufferSource(), event.getPackedLight());
        } finally {
            poses.popPose();
        }
    }
}
