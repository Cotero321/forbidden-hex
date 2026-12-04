package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ssakuracotero.umbralib.api.client.render.ClientVisualShaders;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * I06 浮光术（第01轮重做）。复用 purge_sweep 模式 2（暖白核 + 金色光晕 + 细芒），不新增着色器。
 * 锚点、±.06 / 40t 浮动、每 10t 上飘 photon 与服务端光源方块仍由 {@link AncientTerrainVisual} 负责，本类只画光团：
 * <ul>
 *   <li>光晕：半宽 .55，alpha .22（细节 &gt; .5 才画），缓慢正转。</li>
 *   <li>光核：半宽 .30（可见半径约 .18），alpha .9，颜色 mix(耀,白,.3)，缓慢反转。</li>
 *   <li>到期前 60t：亮度在 1 与 .6 之间以 1Hz 起伏；结束 10t 内缩为 0（与原配方同一包络）。</li>
 * </ul>
 * 着色器不可用时返回 false，回到原 {@code AncientTerrainRecipes.light}。
 */
final class AncientFloatingLightVisual {
    private AncientFloatingLightVisual() { }

    static boolean paint(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 center, float age, float remaining,
                         float untilFade, float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.PURGE_SWEEP)) return false;
        float scale = smooth(age / 5) * smooth(remaining / 10);
        if (scale <= 0) return true;
        float warning = untilFade < 60 ? .8f + .2f * (float) Math.cos(age * Math.PI / 10) : 1;
        VertexConsumer out = buffer(buffers, ForbiddenVisualMaterials.PURGE_MOTE);
        if (detail > .5f) facing(out, view, camera, center, .55f * scale, age * .012f, .22f * warning * scale, ink);
        facing(out, view, camera, center, .3f * scale, -age * .02f, .9f * warning * scale,
                AncientIceArrowVisual.blend(ink, 0xFFFFFF, .3f));
        return true;
    }
}
