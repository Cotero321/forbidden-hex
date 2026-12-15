package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II10 缄咒术 · 缄默态（第01轮重做）。由 {@link AncientStatusVisuals} 的 SILENCE 分支委托。
 * <ul>
 *   <li>额前锁环（silence_lock 模式 0）：HEAD−.38 高度的水平环，4t 内自 r .7 收紧到 .45（同原 control），
 *       同时转 45° 让锁扣“扣上”；之后缓转，alpha .65。16 格内且细节 &gt; .5 才画。</li>
 *   <li>缄印（模式 1）：口前 .12 处面向相机的封口印，半宽 .16，3t 弹出；alpha .8，2Hz 轻微明灭。
 *       目标是本地玩家且第一人称时不画（会糊在自己脸上）。</li>
 *   <li>结束淡出沿用调用方 alpha（4t）。</li>
 * </ul>
 * 着色器不可用时返回 false，调用方回到原 control 写法。序墨为亮墨，全部加色。
 */
final class AncientSilenceStatusVisual {
    /** 锁环主环半径占方片半宽的比例（见 silence_lock.fsh 模式 0）。 */
    private static final float RING_UV = .8f;
    private static final float RADIUS = .45f, START_RADIUS = .7f;

    private AncientSilenceStatusVisual() { }

    static boolean render(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event,
                          LivingEntity target, Vec3 feet, Vec3 head, Vec3 look, double now, float age, float alpha,
                          float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.SILENCE_LOCK)) return false;
        if (alpha <= .005f) return true;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        float close = smooth(age / 4);
        float spin = (float) (event.instance() * .41) + (float) Math.toRadians(45 * close) + (float) (now * .01);

        Vec3 brow = head.add(0, -.38, 0);
        if (detail > .5f && brow.distanceToSqr(camera) <= 16 * 16) {
            float radius = START_RADIUS + (RADIUS - START_RADIUS) * close;
            float a = .65f * alpha * (.4f + .6f * smooth(age / 1.5f));
            quad(buffer(buffers, ForbiddenVisualMaterials.SILENCE_RING), view, camera, brow, UP, radius / RING_UV,
                    spin, a, ink);
        }

        var minecraft = Minecraft.getInstance();
        boolean self = target != null && target == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        if (!self) {
            float width = target == null ? .6f : target.getBbWidth();
            Vec3 forward = new Vec3(look.x, 0, look.z);
            forward = forward.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : forward.normalize();
            Vec3 mouth = head.add(0, -.55, 0).add(forward.scale(width / 2 + .12));
            float pop = smooth(age / 3);
            float blink = .9f + .1f * (float) Math.sin(now * Math.PI * 2 / 10);
            facing(buffer(buffers, ForbiddenVisualMaterials.SILENCE_SEAL), view, camera, mouth, .16f * pop, 0,
                    .8f * alpha * blink, ink);
        }
        return true;
    }
}
