package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II03 昏昏倒地 · 沉睡态（第01轮重做）。由 {@link AncientStatusVisuals} 的 STUPEFY 分支委托。
 * <ul>
 *   <li>头顶 3 颗五尖星（模式 1）：在 HEAD−.2 高度绕 r .35 公转，6°/t，星体外径 .08（同特效单），
 *       alpha .75，轻微 1Hz 明灭错相。</li>
 *   <li>眠环（模式 3）：同高度水平细环 r .35，alpha .45；16 格内且细节 &gt; .5 才画。</li>
 *   <li>开头 3t 星体自 0 弹出；结束淡出沿用调用方 alpha（6t）。</li>
 * </ul>
 * 着色器不可用时返回 false，调用方回到原 mark 写法。全部加色。
 */
final class AncientStupefyStatusVisual {
    /** 五尖星外径占方片半宽的比例（见 stupefy_star.fsh 模式 1）。 */
    private static final float STAR_UV = .62f;
    /** 眠环半径占方片半宽的比例（见 stupefy_star.fsh 模式 3）。 */
    private static final float RING_UV = .8f;
    private static final float ORBIT = .35f;

    private AncientStupefyStatusVisual() { }

    static boolean render(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event, Vec3 head,
                          double now, float age, float alpha, float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.STUPEFY_STAR)) return false;
        if (alpha <= .005f) return true;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 center = head.add(0, -.2, 0);
        float pop = smooth(age / 3);

        var stars = buffer(buffers, ForbiddenVisualMaterials.STAR_MARK);
        for (int index = 0; index < 3; index++) {
            double angle = Math.toRadians(now * 6 + index * 120);
            Vec3 at = center.add(Math.cos(angle) * ORBIT, .03 * Math.sin(now * .2 + index * 2.1), Math.sin(angle) * ORBIT);
            float blink = .85f + .15f * (float) Math.sin(now * Math.PI * 2 / 20 + index * 2.1);
            facing(stars, view, camera, at, .08f / STAR_UV * pop, (float) (now * .05 + index),
                    .75f * alpha * blink, ink);
        }

        if (detail > .5f && center.distanceToSqr(camera) <= 16 * 16)
            quad(buffer(buffers, ForbiddenVisualMaterials.STAR_RING), view, camera, center, UP, ORBIT / RING_UV * pop,
                    (float) (event.instance() * .3), .45f * alpha, ink);
        return true;
    }
}