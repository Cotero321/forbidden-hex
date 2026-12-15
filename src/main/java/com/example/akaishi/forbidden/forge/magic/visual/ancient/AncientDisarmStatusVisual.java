package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II13 除你武器 · 缴械态（第01轮重做）。由 {@link AncientStatusVisuals} 的 DISARM 分支委托。
 * <ul>
 *   <li>断刃 X（disarm_break 模式 0）：主手处（同原 control：胸口 + 视线横向 ±.4 + 前 .24，左手主手取负）
 *       面向相机，1.5t 撑开到半宽 .3，2t 起淡、6t 完。</li>
 *   <li>爆环（模式 1）：同点 5t 内半宽 .2 → .55 外扩并淡出；细节 &gt; .5 才画。</li>
 *   <li>缴械印（模式 2）：主手处整段 60t 保持，3t 弹出到半宽 .2，alpha .7 缓慢呼吸；结束淡出沿用调用方 alpha。</li>
 * </ul>
 * 目标是本地玩家且第一人称时：X 与爆环压到 35%，缴械印不画（会贴在镜头前）。
 * 着色器不可用时返回 false，调用方回到原 control 写法。序墨为亮墨，全部加色。
 * 原 control 的 ARC-ST 16 号头标与环带不再叠加（同昏昏倒地先例，整件替换）。
 */
final class AncientDisarmStatusVisual {
    private static final float X_LIFE = 6, BURST_LIFE = 5;

    private AncientDisarmStatusVisual() { }

    static boolean render(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event,
                          LivingEntity target, Vec3 chest, Vec3 look, double now, float age, float alpha,
                          float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.DISARM_BREAK)) return false;
        if (alpha <= .005f) return true;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 hand = hand(target, chest, look);

        var minecraft = Minecraft.getInstance();
        boolean self = target != null && target == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        float weight = self ? .35f : 1f;
        float spin = (float) (event.instance() * .29);

        // 1) 断刃 X。
        if (age < X_LIFE) {
            float half = .3f * (.55f + .45f * smooth(age / 1.5f));
            float a = .95f * alpha * weight * (1 - smooth((age - 2) / (X_LIFE - 2)));
            facing(buffer(buffers, ForbiddenVisualMaterials.DISARM_X), view, camera, hand, half, spin * .2f, a, ink);
        }

        // 2) 爆环。
        if (age < BURST_LIFE && detail > .5f) {
            float grow = smooth(age / (BURST_LIFE - 1));
            float a = .85f * alpha * weight * (1 - smooth(age / BURST_LIFE)) * smooth(age / .5f);
            facing(buffer(buffers, ForbiddenVisualMaterials.DISARM_BURST), view, camera, hand, .2f + .35f * grow,
                    spin, a, ink);
        }

        // 3) 缴械印：整段保持。
        if (!self) {
            float pop = smooth((age - 1) / 3);
            float breathe = .85f + .15f * (float) Math.sin(now * Math.PI * 2 / 30);
            float a = .7f * alpha * pop * breathe;
            facing(buffer(buffers, ForbiddenVisualMaterials.DISARM_SEAL), view, camera, hand.add(0, .02, 0),
                    .2f * (.7f + .3f * pop), 0, a, ink);
        }
        return true;
    }

    /** 主手位置，同原 control 的写法；视线几乎竖直时退回实体朝向。 */
    private static Vec3 hand(LivingEntity target, Vec3 chest, Vec3 look) {
        Vec3 flat = look.cross(UP);
        if (flat.lengthSqr() < 1e-6) {
            float yaw = target == null ? 0 : (float) Math.toRadians(target.getYRot());
            flat = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        }
        double sign = target != null && target.getMainArm() == HumanoidArm.LEFT ? -.4 : .4;
        return chest.add(flat.normalize().scale(sign)).add(look.scale(.24));
    }
}
