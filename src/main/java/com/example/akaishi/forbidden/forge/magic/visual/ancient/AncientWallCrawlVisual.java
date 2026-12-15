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
 * I15 蛛行术（第01轮重做，仅施放环）。特效单：贴墙接触点 mote 依赖玩法修复，修复前只画施放环。
 * 服务端只在施放时发一次 BEGIN（a = 施法者脚下，p0 = 1.15，寿命 12t），贴墙期间不发事件，本类不画接触点。
 * 复用 verdant_weave 模式 2 / 3（VERDANT_RING 带细藤与芽点的环、VERDANT_MOTE 光点，加色），不新增着色器。
 * <ul>
 *   <li>施放环：半径 1.15，5t 自 45% 张开，缓转，6t 起淡出。</li>
 *   <li>细节 &gt; .5：环上 6 颗淡绿光点沿环升起 .6，示意“往上爬”。</li>
 * </ul>
 * 其他相位与着色器不可用时返回 false，调用方回到原地环。
 */
final class AncientWallCrawlVisual {
    private static final float RING_UV = .78f, LIFE = 12;

    private AncientWallCrawlVisual() { }

    static boolean render(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event, float age,
                          float alpha, float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.VERDANT_WEAVE)) return false;
        if (event.phase() != AncientSpellFx.Phase.BEGIN) return false;
        if (alpha <= .005f || age < 0 || age >= LIFE) return true;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 center = event.a().add(0, .05, 0);
        float open = smooth(age / 5);
        float radius = Math.max(.5f, event.p0()) * (.45f + .55f * open);
        float fade = (1 - smooth((age - 6) / 6)) * alpha;
        float spin = event.instance() * .53f + .04f * age;
        quad(buffer(buffers, ForbiddenVisualMaterials.VERDANT_RING), view, camera, center, UP, radius / RING_UV, spin,
                .8f * fade * smooth(age / 1.2f), ink);
        if (detail <= .5f) return true;
        VertexConsumer motes = buffer(buffers, ForbiddenVisualMaterials.VERDANT_MOTE);
        int pale = AncientIceArrowVisual.blend(ink, 0xFFFFFF, .45f);
        for (int i = 0; i < 6; i++) {
            double angle = spin + i * Math.PI / 3;
            Vec3 p = center.add(Math.cos(angle) * radius, .08 + .6 * smooth((age - 1) / 10), Math.sin(angle) * radius);
            facing(motes, view, camera, p, .07f, age * .15f + i, .75f * fade * smooth((age - 1) / 2), pale);
        }
        return true;
    }
}
