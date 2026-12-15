package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * I16 追迹印（第01轮重做）。由 {@link AncientStatusVisuals} 的 TRACKING_MARK 分支委托，复用 self_burst 模式 2
 * （BURST_STREAK 细线，加色），不新增着色器。服务端每 5t 给施法者与 96 格内队友发 UPDATE（payload 10t），
 * 目标 REVEAL 描边由原 reveal() 负责。材质管线 LEQUAL 深度测试、只写颜色：标记不穿墙。
 * <ul>
 *   <li>头顶方框款：面向相机的四角括号（半宽 .22，臂长 42%），首次出现 4t 内自 1.6 倍锁定收拢，之后 ±5% 缓呼吸；
 *       中心一枚小菱形，颜色 mix(序,白,.35)。</li>
 *   <li>脚下虚线环：半径 .5·bbW + .3，12 段（细节 ≤ .5 时 6 段）缓转，alpha .4。</li>
 * </ul>
 * HIT 相位（服务端目前不发）与着色器不可用时返回 false，调用方回到原写法。
 */
final class AncientTrackingMarkVisual {
    private AncientTrackingMarkVisual() { }

    static boolean render(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event, LivingEntity target,
                          Vec3 feet, Vec3 head, double now, float age, float alpha, float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.SELF_BURST)) return false;
        if (event.phase() == AncientSpellFx.Phase.HIT) return false;
        if (alpha <= .005f || target == null || !target.isAlive()) return true;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 n = camera.subtract(head);
        if (n.lengthSqr() < 1e-6) return true;
        n = n.normalize();
        Vec3 right = side(n), up = right.cross(n).normalize();
        float lock = smooth(age / 4);
        float half = .22f * (1.6f - .6f * lock) * (1 + .05f * (float) Math.sin(now * .25));
        float a = .8f * alpha * smooth(age / 1.5f);
        VertexConsumer out = buffer(buffers, ForbiddenVisualMaterials.BURST_STREAK);
        float arm = half * .42f;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                Vec3 corner = head.add(right.scale(sx * half)).add(up.scale(sy * half));
                line(out, view, camera, corner, corner.subtract(right.scale(sx * arm)), 2, .07f, a, ink);
                line(out, view, camera, corner, corner.subtract(up.scale(sy * arm)), 2, .07f, a, ink);
            }
        }
        int pale = AncientIceArrowVisual.blend(ink, 0xFFFFFF, .35f);
        double d = .06;
        Vec3[] gem = {head.add(up.scale(d)), head.add(right.scale(d)), head.subtract(up.scale(d)), head.subtract(right.scale(d))};
        for (int i = 0; i < 4; i++) line(out, view, camera, gem[i], gem[(i + 1) % 4], 1, .05f, .9f * a * lock, pale);

        int dashes = detail > .5f ? 12 : 6;
        double radius = target.getBbWidth() * .5 + .3;
        double turn = now * .02 + event.instance() * .37;
        Vec3 ring = feet.add(0, .04, 0);
        float ringAlpha = .4f * alpha * lock;
        for (int i = 0; i < dashes; i++) {
            double from = turn + i * Math.PI * 2 / dashes, to = from + Math.PI * 2 / dashes * .55;
            line(out, view, camera, ring.add(Math.cos(from) * radius, 0, Math.sin(from) * radius),
                    ring.add(Math.cos(to) * radius, 0, Math.sin(to) * radius), 2, .06f, ringAlpha, ink);
        }
        return true;
    }
}
