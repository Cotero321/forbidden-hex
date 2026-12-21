package com.example.akaishi.forbidden.action.client.pose;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 抽离自本体实战代码的纯数学姿态原语（零外部依赖），供所有武器、法术与秘典姿态层复用。
 */
public final class PoseMath {
    private PoseMath() {
    }

    /** 右臂返回 +1，左臂返回 -1，用于左右手镜像。 */
    public static float side(HumanoidArm arm) {
        return arm == HumanoidArm.RIGHT ? 1f : -1f;
    }

    /** 区分 slim (0.5px) 与 classic (1px) 玩家模型的掌心局部坐标（方块单位）。 */
    public static Vec3 palm(AbstractClientPlayer player, HumanoidArm arm) {
        boolean slim = "slim".equals(player.getModelName());
        float x = (slim ? 0.5f : 1f) * -side(arm) / 16f;
        return new Vec3(x, 10f / 16f, -2f / 16f);
    }

    /** 计算使手臂局部掌心向量对齐世界方向 {@code direction} 的最短旋转四元数。 */
    public static Quaternionf aim(Vec3 localPalm, Vec3 direction) {
        Vec3 from = localPalm.normalize();
        Vec3 to = direction.normalize();
        Vector3f f = new Vector3f((float) from.x, (float) from.y, (float) from.z);
        Vector3f t = new Vector3f((float) to.x, (float) to.y, (float) to.z);
        return new Quaternionf().rotationTo(f, t);
    }

    /**
     * 在已对齐手臂方向的基础上绕前臂轴向扭转，使闭拳朝向 {@code bladeAxis}；
     * 内置 {@code dot < 0} 反向修正避免 180° 翻转跳变。
     */
    public static Quaternionf grip(Quaternionf base, Vec3 armDirection, Vec3 bladeAxis, float weight) {
        if (weight <= 0.0001f) {
            return base;
        }
        Vector3f axis = new Vector3f((float) armDirection.x, (float) armDirection.y, (float) armDirection.z).normalize();
        Vector3f currentForward = base.transform(new Vector3f(0, 0, -1));
        currentForward.fma(-currentForward.dot(axis), axis);
        Vector3f target = new Vector3f((float) bladeAxis.x, (float) bladeAxis.y, (float) bladeAxis.z);
        target.fma(-target.dot(axis), axis);
        if (currentForward.lengthSquared() < 1e-6f || target.lengthSquared() < 1e-6f) {
            return base;
        }
        float reach = target.length();
        float amount = Mth.clamp(weight, 0f, 1f) * Mth.clamp((reach - 0.15f) / 0.35f, 0f, 1f);
        if (amount <= 0.0001f) {
            return base;
        }
        currentForward.normalize();
        target.normalize();
        float dot = Mth.clamp(currentForward.dot(target), -1f, 1f);
        // 握柄是无向轴：取较近一端，避免前臂绕轴 180° 翻转跳变
        if (dot < 0f) {
            target.negate();
            dot = -dot;
        }
        Vector3f cross = new Vector3f(currentForward).cross(target);
        float angle = (float) Math.atan2(axis.dot(cross), dot);
        float smooth = Mth.clamp(dot / 0.25f, 0f, 1f);
        smooth = smooth * smooth * (3f - 2f * smooth);
        return new Quaternionf().fromAxisAngleRad(axis, angle * amount * smooth).mul(base);
    }

    /**
     * 手写 ZYX 欧拉角提取（对齐 Minecraft ModelPart 旋转顺序 Rz * Ry * Rx），
     * 规避 JOML 自带提取在 X 分母上的数值精度缺陷。
     */
    public static void putArmRotation(ModelPart part, Quaternionf q) {
        float x = q.x, y = q.y, z = q.z, w = q.w;
        float sinY = Mth.clamp(2f * (w * y - z * x), -1f, 1f);
        float ry = (float) Math.asin(sinY);
        float rx;
        float rz;
        if (Math.abs(sinY) < 0.9999f) {
            rx = (float) Math.atan2(2f * (w * x + y * z), 1f - 2f * (x * x + y * y));
            rz = (float) Math.atan2(2f * (w * z + x * y), 1f - 2f * (y * y + z * z));
        } else {
            rx = (float) Math.atan2(-2f * (y * z - w * x), 1f - 2f * (x * x + z * z));
            rz = 0f;
        }
        part.xRot = rx;
        part.yRot = ry;
        part.zRot = rz;
    }

    /** 角度平滑插值（单位：度）并写回 ModelPart（弧度）。 */
    public static void blendDegrees(ModelPart part, float pitchDeg, float yawDeg, float rollDeg, float weight) {
        float w = Mth.clamp(weight, 0f, 1f);
        part.xRot = Mth.rotLerp(w, part.xRot * Mth.RAD_TO_DEG, pitchDeg) * Mth.DEG_TO_RAD;
        part.yRot = Mth.rotLerp(w, part.yRot * Mth.RAD_TO_DEG, yawDeg) * Mth.DEG_TO_RAD;
        part.zRot = Mth.rotLerp(w, part.zRot * Mth.RAD_TO_DEG, rollDeg) * Mth.DEG_TO_RAD;
    }

    /** 第一人称单手独立安全渲染：临时归零姿态与缩放并在 finally 完整恢复。 */
    public static void renderSkinPart(ModelPart part, PoseStack pose, VertexConsumer out, int packedLight) {
        PartPose saved = part.storePose();
        boolean wasVisible = part.visible;
        float sx = part.xScale, sy = part.yScale, sz = part.zScale;
        part.loadPose(PartPose.ZERO);
        part.xScale = 1f;
        part.yScale = 1f;
        part.zScale = 1f;
        part.visible = true;
        try {
            part.render(pose, out, packedLight, OverlayTexture.NO_OVERLAY);
        } finally {
            part.loadPose(saved);
            part.xScale = sx;
            part.yScale = sy;
            part.zScale = sz;
            part.visible = wasVisible;
        }
    }
}
