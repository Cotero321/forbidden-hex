package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * I12 回声探路（第01轮重做）。由 {@link AncientStatusVisuals} 的 ECHO_SCOUT 分支委托，复用 sonic_boom 模式 1
 * （BOOM_RING：0.85 主环 + 两道内侧余波 + 气浪碎纹，加色），不新增着色器。
 * 服务端：施放发 BEGIN（所有人可见），之后每 24t 只给施法者发 PULSE；两者 p0 = 实际半径（≤ 24），寿命 12t。
 * <ul>
 *   <li>声呐环：施法时脚下位置，半径 .08 → R，12t 先快后慢扩散，4t 起淡出。</li>
 *   <li>余波环：细节 &gt; .5 时晚 2.5t、到 .82R，反向缓转，亮度 50%。</li>
 *   <li>施放环（仅 BEGIN）：半径 1.15，4t 自 60% 张开，6t 起淡出。</li>
 * </ul>
 * 其他相位与着色器不可用时返回 false，调用方回到原地环。
 */
final class AncientEchoScoutVisual {
    private static final float RING_UV = .85f, SWEEP = 12, LIFE = 13;

    private AncientEchoScoutVisual() { }

    static boolean render(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event, float age,
                          float alpha, float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.SONIC_BOOM)) return false;
        boolean begin = event.phase() == AncientSpellFx.Phase.BEGIN;
        if (!begin && event.phase() != AncientSpellFx.Phase.PULSE) return false;
        if (alpha <= .005f || age < 0 || age >= LIFE) return true;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 center = event.a().add(0, .045, 0);
        float radius = Math.max(.5f, event.p0());
        float spin = event.instance() * .37f;
        float fade = (1 - smooth((age - 4) / 9)) * smooth(age / 1.2f) * alpha;
        VertexConsumer out = buffer(buffers, ForbiddenVisualMaterials.BOOM_RING);
        quad(out, view, camera, center, UP, (.08f + radius * easeOut(age / SWEEP)) / RING_UV, spin, .7f * fade, ink);
        if (detail > .5f && age >= 2.5f)
            quad(out, view, camera, center.add(0, .005, 0), UP, (.08f + radius * .82f * easeOut((age - 2.5f) / SWEEP)) / RING_UV,
                    -spin, .35f * fade, ink);
        if (begin && age < 12) {
            float open = smooth(age / 4);
            quad(out, view, camera, center.add(0, .01, 0), UP, 1.15f * (.6f + .4f * open) / RING_UV, spin + .5f,
                    .6f * open * (1 - smooth((age - 6) / 6)) * alpha, ink);
        }
        return true;
    }

    private static float easeOut(float x) {
        float k = Math.max(0, Math.min(1, x));
        return 1 - (1 - k) * (1 - k);
    }
}
