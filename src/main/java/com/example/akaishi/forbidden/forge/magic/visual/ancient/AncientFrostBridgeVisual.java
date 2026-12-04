package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * I14 霜桥术（第01轮重做）。复用 self_burst 模式 2（冰边细线）与 frost_rime 模式 1/3（冰刺 / 冰光），不新增着色器。
 * 方块读取、碎裂冰屑（每块约 2 颗）与寿命仍由 {@link AncientTerrainVisual} 负责，本类只画顶面：
 * <ul>
 *   <li>轮廓：每块顶面四边，颜色 mix(渊,白,.45)，按块序错开 2t 显出；到期前 40t 按原型 .5±.2 闪烁。</li>
 *   <li>冰刺：四角各 1 根略向外倾的小冰刺 h .1，比轮廓晚 1t、3t 长出，主体 mix(渊,白,.25) 非加色。</li>
 *   <li>冰光：细节 &gt; .5 时刺尖错相闪烁。</li>
 * </ul>
 * 顶面位置与原配方一致：anchor + (方块 − 起点方块) + (0, .51, 0)，四角 ±.48。着色器不可用时返回 false。
 */
final class AncientFrostBridgeVisual {
    private static final int WHITE = 0xFFFFFF;

    private AncientFrostBridgeVisual() { }

    static boolean paint(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 anchor, List<BlockPos> cells,
                         int visible, float age, float remaining, float detail, int ink) {
        if (!AncientIceArrowVisual.ready()) return false;
        BlockPos origin = BlockPos.containing(anchor);
        int edge = AncientIceArrowVisual.blend(ink, WHITE, .45f), body = AncientIceArrowVisual.blend(ink, WHITE, .25f);
        float outline = remaining <= 40 ? .5f + .2f * (float) Math.cos(remaining * Math.PI / 5) : .5f;
        int n = cells.size();
        Vec3[] tops = new Vec3[n];
        float[] alphas = new float[n];
        boolean any = false;
        for (int i = 0; i < n; i++) {
            if ((visible & (1 << i)) == 0) continue;
            float alpha = outline * smooth((age - Math.min(i, 6)) / 2);
            if (alpha <= .01f) continue;
            BlockPos cell = cells.get(i);
            tops[i] = anchor.add(cell.getX() - origin.getX(), cell.getY() - origin.getY() + .51, cell.getZ() - origin.getZ());
            alphas[i] = alpha;
            any = true;
        }
        if (!any) return true;

        VertexConsumer lines = buffer(buffers, ForbiddenVisualMaterials.BURST_STREAK);
        for (int i = 0; i < n; i++) {
            if (tops[i] == null) continue;
            Vec3[] c = corners(tops[i]);
            for (int e = 0; e < 4; e++)
                line(lines, view, camera, c[e], c[(e + 1) % 4], 2, .08f, Math.min(1, alphas[i] * 1.3f), edge);
        }

        VertexConsumer spikes = buffer(buffers, ForbiddenVisualMaterials.FROST_SPIKE);
        for (int i = 0; i < n; i++) {
            if (tops[i] == null) continue;
            float grow = smooth((age - Math.min(i, 6) - 1) / 3);
            Vec3[] c = corners(tops[i]);
            for (int e = 0; e < 4; e++) {
                Vec3 out = c[e].subtract(tops[i]);
                Vec3 axis = new Vec3(out.x * .35, 1, out.z * .35).normalize();
                AncientIceArrowVisual.spike(spikes, view, camera, c[e].lerp(tops[i], .1), axis, .1 * grow, .028,
                        Math.min(1, alphas[i] * 1.7f), body);
            }
        }

        if (detail <= .5f) return true;
        VertexConsumer glints = buffer(buffers, ForbiddenVisualMaterials.FROST_GLINT);
        for (int i = 0; i < n; i++) {
            if (tops[i] == null) continue;
            Vec3[] c = corners(tops[i]);
            for (int e = 0; e < 4; e++) {
                float twinkle = Math.max(0, (float) Math.sin(age * .3f + i * 1.3f + e * 2.1f));
                if (twinkle <= .1f) continue;
                Vec3 tip = c[e].lerp(tops[i], .1).add(0, .1, 0);
                facing(glints, view, camera, tip, .07f, age * .05f + e, .5f * alphas[i] * twinkle * twinkle, edge);
            }
        }
        return true;
    }

    private static Vec3[] corners(Vec3 top) {
        return new Vec3[]{top.add(-.48, 0, -.48), top.add(.48, 0, -.48), top.add(.48, 0, .48), top.add(-.48, 0, .48)};
    }
}
