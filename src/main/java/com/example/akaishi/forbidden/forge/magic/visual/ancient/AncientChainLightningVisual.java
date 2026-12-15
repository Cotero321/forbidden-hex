package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II05 连锁闪电（第01轮重做）：飓墨电弧，逐跳错开。
 *
 * <p>服务端每跳单独发一次 ACTION/PULSE：a = 上一跳点（第 0 跳为施法者眼位），b = 本跳目标中心，
 * flags 低 2 位 = 跳序（0..3）。伤害按原时序结算，本类只读这些、不改。
 * 时序：第 n 跳视觉晚 n tick 出现（同特效单）；每跳 10t：
 * <ul>
 *   <li>主电弧：8 段折线（细节 ≤ .72 为 6 段），垂直偏移 ±.25，每 2t 以 instance^tick 重新随机；
 *       宽 .14 的条带内含白热细芯与墨色辉光（同一条带，着色器分层）。前 1.5t 自起点“打”到终点。</li>
 *   <li>分叉：2 条短支（细节 ≤ .5 无），自主弧 30%–70% 处岔出，长 .3–.55，随主弧一同重随机。</li>
 *   <li>落点：核闪 + 六道星芒 + 外环（模式 1），半宽 .45 起，5t。</li>
 *   <li>第 0 跳：法杖出口光晕（模式 2）4t，起点跟随法杖出口。</li>
 * </ul>
 * 全部加色（飓墨为亮墨，不适用暗墨特例）。所有层离相机 .5–2 格淡入。
 * 回退：着色器不可用时整件交给原 {@link AncientFieldActionVisuals} 实例。
 */
final class AncientChainLightningVisual implements AncientFxDirector.Effect {
    private static final int LIFE = 10;
    private static final float FLASH_UV = .85f;

    private final AncientFieldActionVisuals fallback = new AncientFieldActionVisuals();
    private AncientSpellFx event;
    private int ink = 0x6FD3E8;
    private int hop;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        fallback.onEvent(level, next);
        if (next.phase() != AncientSpellFx.Phase.PULSE || Cue.from(next.flags()) != Cue.ACTION) return;
        event = next;
        hop = next.flags() & 3;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        fallback.tick(level);
        return level.getGameTime() - event.worldTick() < LIFE + hop;
    }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (event == null) return;
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.CHAIN_ARC)) {
            fallback.render(level, frame, buffers);
            return;
        }
        float partial = frame.partialTick();
        float age = (float) (level.getGameTime() - event.worldTick()) + partial - hop;
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;

        Vec3 start = event.a(), end = event.b();
        if (hop == 0 && level.getEntity(event.casterId()) instanceof LivingEntity caster) {
            Vec3 tip = FxAnchor.outlet(level, caster, event.hand(), frame.poseStack(), frame.projection(),
                    camera, partial);
            if (tip != null) start = tip;
        }
        if (start.distanceToSqr(end) < 1e-4) return;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        var out = buffer(buffers, ForbiddenVisualMaterials.CHAIN_BOLT);

        float strike = smooth(age / 1.5f);
        float fade = 1 - smooth((age - 3) / 6);
        // 每 2t 重新随机：用整数游戏刻，避免 long + float 在大刻数时丢精度。
        int seed = event.instance() ^ (int) (level.getGameTime() / 2);
        int segments = detail > .72f ? 8 : 6;
        Vec3[] bolt = bolt(start, end, segments, seed, .25);
        int shown = Math.max(1, (int) Math.ceil(segments * strike));
        Vec3[] visible = new Vec3[shown + 1];
        System.arraycopy(bolt, 0, visible, 0, shown + 1);
        if (strike < 1) visible[shown] = bolt[shown - 1].lerp(bolt[shown], segments * strike - (shown - 1));
        stroke(out, view, camera, visible, .14f, .9f * fade, ink);

        if (detail > .5f) {
            Vec3 axis = end.subtract(start).normalize();
            for (int k = 0; k < 2 && strike >= 1; k++) {
                int from = Math.max(1, Math.min(segments - 1, (int) Math.round(segments * (.3 + .4 * (jitter(seed, 40 + k) * .5 + .5)))));
                Vec3 root = bolt[from];
                Vec3 out2 = axis.scale(.4).add(side(axis).scale(jitter(seed, 50 + k)))
                        .add(UP.scale(jitter(seed, 60 + k) * .6)).normalize()
                        .scale(.3 + .25 * (jitter(seed, 70 + k) * .5 + .5));
                stroke(out, view, camera, bolt(root, root.add(out2), 3, seed + 7 * k + 1, .08), .07f, .7f * fade, ink);
            }
        }

        // 落点闪：电弧打到后出现，5t。
        if (age >= 1) {
            float t = age - 1;
            facing(buffer(buffers, ForbiddenVisualMaterials.CHAIN_FLASH), view, camera, end,
                    (.45f + .25f * smooth(t / 4)) / FLASH_UV, (float) (event.instance() * .61),
                    .95f * smooth(t / .4f) * (1 - smooth((t - 1) / 4)), ink);
        }
        if (hop == 0 && age < 4)
            facing(buffer(buffers, ForbiddenVisualMaterials.CHAIN_HALO), view, camera, start, .28f, age * .4f,
                    .8f * smooth(age / .5f) * (1 - smooth((age - 1) / 3)), ink);
    }

    /** 折线：端点固定，中间点垂直于轴随机偏移 ±amp，两端偏移收小。 */
    private static Vec3[] bolt(Vec3 start, Vec3 end, int segments, int seed, double amp) {
        Vec3 axis = end.subtract(start).normalize(), side = side(axis), up = axis.cross(side);
        Vec3[] points = new Vec3[segments + 1];
        for (int i = 0; i <= segments; i++) {
            double f = (double) i / segments;
            Vec3 p = start.lerp(end, f);
            if (i > 0 && i < segments) {
                double taper = Math.sin(Math.PI * f) * .6 + .4;
                p = p.add(side.scale(amp * taper * jitter(seed, i))).add(up.scale(amp * .8 * taper * jitter(seed, i + 20)));
            }
            points[i] = p;
        }
        return points;
    }

    private static void stroke(com.mojang.blaze3d.vertex.VertexConsumer out, Matrix4f view, Vec3 camera, Vec3[] points,
                               float width, float alpha, int rgb) {
        if (alpha <= .005f) return;
        float[] alphas = new float[points.length], widths = new float[points.length];
        for (int i = 0; i < points.length; i++) {
            alphas[i] = alpha;
            widths[i] = width;
        }
        ribbon(out, view, camera, points, alphas, widths, rgb);
    }
}