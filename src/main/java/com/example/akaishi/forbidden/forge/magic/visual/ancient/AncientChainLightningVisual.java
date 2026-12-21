package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II05 连锁闪电（第01轮重做）：飓墨电弧，逐跳错开。
 *
 * <p>服务端每跳单独发一次 ACTION/PULSE：a = 上一跳点（第 0 跳为施法者眼位），b = 本跳目标中心，
 * flags 低 2 位 = 跳序（0..3）。伤害按原时序结算，本类只读这些、不改。
 * 时序：第 n 跳视觉晚 n tick 出现（同特效单）；每跳 10t：
 * <ul>
 *   <li>主电弧：分级位移的折面闪道，每 2t 以 instance^tick 重新随机；
 *       宽 .14 的条带内含白热细芯与墨色辉光（同一条带，着色器分层）。前 1.5t 自起点“打”到终点。</li>
 *   <li>分叉：自闪道折点向两侧生出分枝，回击时显现。</li>
 *   <li>落点：核闪 + 六道星芒 + 外环（模式 1），半宽 .45 起，5t。</li>
 *   <li>第 0 跳：法杖出口光晕（模式 2）4t，起点跟随法杖出口。</li>
 * </ul>
 * 全部加色（飓墨为亮墨，不适用暗墨特例）。所有层离相机 .5–2 格淡入。
 * 回退：着色器不可用时整件交给原 {@link AncientFieldActionVisuals} 实例。
 */
final class AncientChainLightningVisual implements AncientFxDirector.GraphEffect {
    private static final int LIFE = 10;
    private static final float FLASH_UV = .85f;

    private AncientSpellFx event;
    private int ink = 0x6FD3E8;
    private int hop;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (next.phase() != AncientSpellFx.Phase.PULSE || Cue.from(next.flags()) != Cue.ACTION) return;
        event = next;
        hop = next.flags() & 3;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        return level.getGameTime() - event.worldTick() < LIFE + hop;
    }

    @Override
    public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (event == null) return;
        float partial = frame.partialTick();
        float age = (float) (level.getGameTime() - event.worldTick()) + partial - hop;
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;

        Vec3 end = event.b();
        Vec3 start = hop == 0 ? FxFeedback.launchOutlet(level, event, frame) : event.a();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        if (start != null && start.distanceToSqr(end) >= 1e-4)
            arc(pass, view, camera, start, end, age, detail, level.getGameTime());

        // 落点闪：电弧打到后出现，5t。
        if (age >= 1.5f) {
            float t = age - 1.5f;
            float half = (.45f + .25f * smooth(t / 4)) / FLASH_UV;
            float spin = (float) (event.instance() * .61);
            float alpha = .95f * smooth(t / .4f) * (1 - smooth((t - 1) / 4));
            if (!pass.material(ForbiddenVisualMaterials.CHAIN_FLASH,
                    out -> facing(out, view, camera, end, half, spin, alpha, ink))) {
                float r = com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter.red(ink);
                float g = com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter.green(ink);
                float b = com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter.blue(ink);
                Vec3 rel = end.subtract(camera);
                Matrix4f mat = new Matrix4f(view).translate((float) rel.x, (float) rel.y, (float) rel.z)
                        .rotate(frame.camera().rotation()).rotateZ(spin);
                pass.facets(out -> {
                    EnergyGeometry.disc(out, mat, half * .5f, 16, alpha, 0f, r, g, b);
                    EnergyGeometry.starBand(out, mat, half * .22f, half * .76f, 6, 0f, 360f, alpha * .8f, r, g, b);
                });
            }
        }
    }

    private void arc(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 start, Vec3 end,
                     float age, float detail, long tick) {


        float strike = smooth(age / 1.5f);
        float fade = 1 - smooth((age - 3) / 6);
        // 每 2t 重新随机：用整数游戏刻，避免 long + float 在大刻数时丢精度。
        int seed = event.instance() ^ (int) (tick / 2);
        int segments = detail > .72f ? 16 : 8;
        double span = Math.min(.61, start.distanceTo(end) * .101);
        Vec3[] bolt = bolt(start, end, segments, seed, span);
        int shown = Math.max(1, (int) Math.ceil(segments * strike));
        Vec3[] visible = new Vec3[shown + 1];
        System.arraycopy(bolt, 0, visible, 0, shown + 1);
        if (strike < 1) visible[shown] = bolt[shown - 1].lerp(bolt[shown], segments * strike - (shown - 1));
        java.util.function.Consumer<com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass.Writer> drawBolt = out -> {
            stroke(out, view, camera, visible, .14f, .9f * fade, ink);

            if (detail > .5f && strike >= 1) {
                Vec3 axis = end.subtract(start).normalize();
                Vec3 x = side(axis), y = axis.cross(x);
                for (int k = 0; k < 4; k++) {
                    int from = Math.round(segments * (.21f + k * .185f));
                    Vec3 root = bolt[from];
                    double angle = k * 2.4 + .74 * jitter(seed, k + 90) + .96;
                    Vec3 away = x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
                    Vec3 last = root.add(away.scale(span * (1.16 + .4 * jitter(seed, k + 65))))
                            .add(axis.scale(span * (k == 3 ? .84 : 1.36)));
                    Vec3[] branch = bolt(root, last, 4, seed + 7 * k + 1, .31 * span);
                    stroke(out, view, camera, branch, .076f, .83f * fade, ink);
                    Vec3 fork = branch[2].add(away.scale(.71 * span)).subtract(axis.scale(.24 * span));
                    stroke(out, view, camera, bolt(branch[2], fork, 2, seed + k + 3, .16 * span),
                            .046f, .65f * fade, ink);
                }
            }
        };
        if (!pass.material(ForbiddenVisualMaterials.CHAIN_BOLT, drawBolt)) {
            pass.facets(drawBolt);
        }
        pass.facets(out -> AncientTempest.discharge(new AncientInlay(out, view, camera, detail), visible, 1,
                age, fade, false, strike >= 1));
        if (hop == 0 && age < 4)
            pass.material(ForbiddenVisualMaterials.CHAIN_HALO, out -> facing(out, view, camera, start, .28f, age * .4f,
                    .8f * smooth(age / .5f) * (1 - smooth((age - 1) / 3)), ink));
    }

    /** Midpoint displacement keeps the small steps on the same broad path. */
    private static Vec3[] bolt(Vec3 start, Vec3 end, int segments, int seed, double amp) {
        Vec3 axis = end.subtract(start).normalize(), side = side(axis), up = axis.cross(side);
        Vec3[] points = new Vec3[segments + 1];
        points[0] = start;
        points[segments] = end;
        for (int step = segments / 2; step > 0; step /= 2) {
            for (int i = step; i < segments; i += step * 2) {
                double angle = Math.PI * jitter(seed, i + 31);
                double r = amp * (.87 + .21 * jitter(seed, i));
                points[i] = points[i - step].lerp(points[i + step], .5 + .12 * jitter(seed, i + 20))
                        .add(side.scale(r * Math.cos(angle))).add(up.scale(r * Math.sin(angle)));
            }
            amp *= .64;
        }
        return points;
    }

    private static void stroke(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera,
                               Vec3[] points, float width, float alpha, int rgb) {
        if (alpha <= .005f) return;
        float[] alphas = new float[points.length], widths = new float[points.length];
        for (int i = 0; i < points.length; i++) {
            alphas[i] = alpha;
            widths[i] = width;
        }
        ribbon(out, view, camera, points, alphas, widths, rgb);
    }
}
