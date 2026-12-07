package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.ecology.UpperHostileEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Items;

final class UpperHostileModel extends HierarchicalModel<UpperHostileEntity> implements ArmedModel {
    enum Form { WALKER, SKELETON, COLOSSUS, FIEND, THRALL }

    private final Form form;
    private final ModelPart root;
    private final ModelPart body;
    private final ModelPart head;
    private final ModelPart rightArm;
    private final ModelPart leftArm;
    private final ModelPart rightLeg;
    private final ModelPart leftLeg;
    private final ModelPart mantle;

    UpperHostileModel(Form form) {
        this.form = form;
        root = switch (form) {
            case WALKER -> UpperHostileLayers.walker();
            case SKELETON -> UpperHostileLayers.skeleton();
            case COLOSSUS -> UpperHostileLayers.colossus();
            case FIEND -> UpperHostileLayers.fiend();
            case THRALL -> UpperHostileLayers.thrall();
        };
        body = root.getChild("body");
        head = body.getChild("head");
        rightArm = body.getChild("right_arm");
        leftArm = body.getChild("left_arm");
        rightLeg = root.getChild("right_leg");
        leftLeg = root.getChild("left_leg");
        mantle = form == Form.WALKER ? body.getChild("mantle") : null;
    }

    @Override public ModelPart root() { return root; }

    void translateToBody(PoseStack stack) {
        root.translateAndRotate(stack);
        body.translateAndRotate(stack);
    }

    @Override
    public void translateToHand(HumanoidArm side, PoseStack stack) {
        translateToBody(stack);
        (side == HumanoidArm.RIGHT ? rightArm : leftArm).translateAndRotate(stack);
    }

    @Override
    public void setupAnim(UpperHostileEntity mob, float stride, float speed, float age, float yaw, float pitch) {
        body.resetPose();
        head.resetPose();
        rightArm.resetPose();
        leftArm.resetPose();
        float cycle = stride * (form == Form.COLOSSUS ? 0.47F : 0.67F);
        float step = Mth.cos(cycle) * speed;
        float hit = Mth.sin(Mth.sqrt(attackTime) * Mth.PI);
        float breath = Mth.sin(age * 0.09F);
        rightLeg.xRot = -step * 0.95F;
        leftLeg.xRot = step * 0.95F;
        rightArm.xRot += step * 0.62F;
        leftArm.xRot -= step * 0.62F;
        head.yRot = Mth.clamp(yaw, -65F, 65F) * Mth.DEG_TO_RAD;
        head.xRot = Mth.clamp(pitch, -45F, 45F) * Mth.DEG_TO_RAD;
        switch (form) {
            case WALKER -> {
                body.xRot = -0.07F;
                head.zRot = 0.08F;
                rightArm.xRot -= 0.68F + 0.72F * hit;
                leftArm.xRot -= 0.4F + 0.86F * hit;
                mantle.xRot = 0.09F + 0.16F * Math.abs(step) + 0.025F * breath;
            }
            case SKELETON -> {
                if (mob.isUsingItem() && mob.getUseItem().is(Items.BOW)) {
                    boolean right = mob.getMainArm() == HumanoidArm.RIGHT;
                    rightArm.xRot = leftArm.xRot = -Mth.HALF_PI + head.xRot;
                    rightArm.yRot = head.yRot - (right ? 0.13F : 0.86F);
                    leftArm.yRot = head.yRot + (right ? 0.86F : 0.13F);
                }
            }
            case COLOSSUS -> {
                body.zRot = 0.08F * step;
                body.yRot = 0.11F * step - 0.22F * hit;
                rightArm.xRot -= 1.65F * hit;
                leftArm.xRot -= 0.28F * hit;
                head.yRot *= 0.65F;
            }
            case FIEND -> {
                body.xRot = -0.14F - 0.08F * Math.abs(step);
                body.yRot = 0.1F * step;
                leftArm.xRot -= 0.14F + 0.35F * hit;
                rightArm.xRot -= 0.14F + 1.4F * hit;
                head.zRot = 0.045F * breath;
            }
            case THRALL -> {
                body.y += 0.38F * Math.abs(step);
                body.zRot = 0.11F * step;
                head.xRot += 0.065F * breath;
                rightArm.xRot -= 0.95F * hit;
            }
        }
    }
}
