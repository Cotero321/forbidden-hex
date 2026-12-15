package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * I13 引火咒（第01轮重做）。复用 self_burst 模式 2（细线）与模式 3（火星光点），不新增着色器。
 * 服务端点燃实体与点燃方块发同一种 ACTION PULSE（a = 眼睛，b = 实体包围盒中心或方块命中点，p0 = .04，
 * targetId = -1），本类沿 a→b 往前探 .02 格：落在 LIT = true 的方块里即视为点燃方块。寿命 12t（ACTION 默认）。
 * <ul>
 *   <li>细线：1.5t 伸到，可见宽约 .04 的炽色细线 + 白芯，4t 淡出；沿线 6 颗余烬（低档 3）稍上飘、7t 熄灭。</li>
 *   <li>点燃实体：6 颗火星（低档 3）自目标周 .18 格错开上升 .55，与原版着火叠加。</li>
 *   <li>点燃方块：6 颗火星从命中点上方落到方块碰撞箱顶面，落定后余辉渐熄。</li>
 * </ul>
 * 着色器可用时原 FIELD 粒子不再放（{@link AncientFieldActionVisuals#tick}）；不可用时返回 false，回到原双层管。
 */
final class AncientKindleVisual {
    private static final int CORE = 0xFAF7E6, EMBER = 0xFFB347, WHITE = 0xFFFFFF;
    private static final float LIFE = 12;

    private AncientKindleVisual() { }

    static boolean ready() {
        return ClientVisualShaders.available(ForbiddenVisualShaders.SELF_BURST);
    }

    /** outlet 为世界坐标出手点。 */
    static boolean paint(ClientLevel level, MultiBufferSource buffers, Matrix4f view, Vec3 camera, AncientSpellFx event,
                         Vec3 outlet, float age, float detail) {
        if (!ready()) return false;
        if (age < 0 || age >= LIFE) return true;
        int ink = MagicInkTable.get(event.spell().ink()).rgb();
        int seed = event.instance();
        Vec3 from = outlet == null ? event.a() : outlet, to = event.b();
        if (age < 4) {
            float fade = 1 - smooth(age / 4);
            Vec3 tip = from.lerp(to, Math.min(1, .35 + age / 1.5));
            VertexConsumer streak = buffer(buffers, ForbiddenVisualMaterials.BURST_STREAK);
            line(streak, view, camera, from, tip, 10, .1f, .9f * fade, ink);
            line(streak, view, camera, from, tip, 10, .04f, fade, CORE);
        }
        VertexConsumer dots = buffer(buffers, ForbiddenVisualMaterials.BURST_CORE);
        int embers = detail > .5f ? 6 : 3;
        int ember = blend(ink, EMBER, .5f);
        for (int i = 0; i < embers; i++) {
            float u = (i + .5f + .35f * (float) jitter(seed, i)) / embers;
            float k = (age - .3f - 1.2f * u) / 7;
            if (k < 0 || k >= 1) continue;
            Vec3 p = from.lerp(to, u).add(.05 * jitter(seed, i + 11), .15 * k, .05 * jitter(seed, i + 23));
            float flicker = .75f + .25f * (float) Math.sin(age * 2.1 + i * 1.7);
            facing(dots, view, camera, p, .035f, age * .2f + i, .85f * (1 - smooth(k)) * flicker, ember);
        }
        Vec3 ray = to.subtract(event.a());
        ray = ray.lengthSqr() < 1e-8 ? Vec3.ZERO : ray.normalize();
        BlockPos pos = BlockPos.containing(to.add(ray.scale(.02)));
        BlockState state = level.getBlockState(pos);
        boolean lit = state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
        int sparks = detail > .5f ? 6 : 3;
        if (lit) {
            VoxelShape shape = state.getShape(level, pos);
            AABB box = shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds();
            for (int i = 0; i < sparks; i++) {
                float delay = .6f + i * .35f;
                if (age < delay) continue;
                float fall = Math.min(1, (age - delay) / 5);
                Vec3 start = to.add(.12 * jitter(seed, i + 41), .35 + .1 * jitter(seed, i + 43), .12 * jitter(seed, i + 47));
                Vec3 land = new Vec3(pos.getX() + Mth.lerp(.5 + .4 * jitter(seed, i + 31), box.minX, box.maxX),
                        pos.getY() + box.maxY + .03, pos.getZ() + Mth.lerp(.5 + .4 * jitter(seed, i + 37), box.minZ, box.maxZ));
                float settle = (age - delay - 5) / Math.max(1, LIFE - delay - 5);
                float alpha = .9f * smooth((age - delay) / .6f) * (1 - smooth(settle));
                facing(dots, view, camera, start.lerp(land, fall * fall), fall < 1 ? .045f : .035f, age * .2f + i, alpha,
                        i % 2 == 0 ? ember : blend(ink, WHITE, .25f));
            }
        } else {
            for (int i = 0; i < sparks; i++) {
                float delay = .5f + i * .25f;
                float k = (age - delay) / (LIFE - .5f - delay);
                if (k < 0 || k >= 1) continue;
                double angle = seed * .618 + i * 2.4;
                double r = .18 * Math.sqrt(.5 + .5 * jitter(seed, i + 51)) + .1 * k;
                double rise = .55 * (1 - (1 - k) * (1 - k));
                double sway = .04 * Math.sin(age * .9 + i * 1.7);
                Vec3 p = to.add(Math.cos(angle) * r + sway, rise - .1, Math.sin(angle) * r);
                float alpha = .9f * smooth(k * 8) * (1 - smooth((k - .55f) / .45f));
                facing(dots, view, camera, p, .05f * (1 - .4f * k), age * .2f + i, alpha,
                        i % 2 == 0 ? ember : blend(ink, WHITE, .25f));
            }
        }
        return true;
    }

    private static int blend(int a, int b, float t) {
        return AncientIceArrowVisual.blend(a, b, t);
    }
}
