package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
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
 * II14 风障（第01轮重做）：飓墨风幕。
 *
 * <p>服务端事件：
 * <ul>
 *   <li>UPDATE（同实例，每 4t）：a = 屏心 + 法线，b = 屏心。3×3 风幕按服务端判定用的平面基
 *       （axis = n × (|n.y| ≥ .98 ? X : Y)，up = axis × n）铺开，4t 平滑跟随；4t 成形，
 *       风纹沿横向流动，细节 &gt; .5 时幕前 4 道风丝，否则 2 道。</li>
 *   <li>HIT（独立实例）：a = 接触点，b = 接触点 + 法线。阵风涟漪 8t 外扩，细节 &gt; .5 时 6 道风丝沿幕面放射。</li>
 *   <li>STOP：幕面 2t 内散去，9 块碎片 6t 内向外飘散、下坠、淡出（同旧视觉的 6t 退场）。</li>
 * </ul>
 * 飓墨为亮墨，全部加色。离相机 .5–2 格淡入。
 * 回退：着色器不可用时整件交给原 {@link AncientScreenVisual} 实例（镜盾仍由该类独立负责）。
 */
final class AncientWindScreenVisual implements AncientFxDirector.GraphEffect {
    private static final double HALF = 1.5;
    private static final float RIPPLE_UV = .82f, SHARD_UV = .4f, TAU = (float) (Math.PI * 2);
    private static final int GUST = 0xDDF8FF;
    private static final Vec3 X = new Vec3(1, 0, 0);

    private AncientSpellFx state;
    private long born, end;
    private Vec3 previous, previousNormal;
    private int ink = 0x6FD3E8;

    @Override public boolean fadeOnStop() { return true; }

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx packet) {
        if (packet.phase() == AncientSpellFx.Phase.STOP || packet.phase() == AncientSpellFx.Phase.END) {
            if (state != null) end = Math.min(end, packet.worldTick());
            return;
        }
        previous = state == null ? packet.b() : state.b();
        previousNormal = state == null ? packet.a().subtract(packet.b()) : state.a().subtract(state.b());
        if (state == null) born = packet.worldTick();
        state = packet;
        end = packet.worldTick() + (packet.phase() == AncientSpellFx.Phase.HIT ? 8 : 7);
        ink = MagicInkTable.get(packet.spell().ink()).rgb();
    }

    @Override
    public boolean tick(ClientLevel level) {
        return state != null && level.getGameTime() < end + 6;
    }

    @Override
    public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (state == null) return;
        float partial = frame.partialTick();
        long now = level.getGameTime();
        float age = now - born + partial;
        float elapsed = now - state.worldTick() + partial;
        float exit = Math.max(0, (now - end + partial) / 6f);
        if (age < 0 || exit >= 1) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, state.nearest(camera));
        if (detail <= 0) return;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());

        if (state.phase() == AncientSpellFx.Phase.HIT) {
            gust(pass, view, camera, age, detail);
            return;
        }
        float interp = smooth(elapsed / 4f);
        Vec3 center = previous.lerp(state.b(), interp);
        Vec3 normal = previousNormal.lerp(state.a().subtract(state.b()), interp);
        if (normal.lengthSqr() < 1e-4) normal = state.a().subtract(state.b());
        if (normal.lengthSqr() < 1e-4) return;
        normal = normal.normalize();
        Vec3 axis = axis(normal);
        Vec3 up = axis.cross(normal);
        float form = smooth(age / 4);
        float paneAlpha = form * (1 - smooth(exit * 3));
        if (paneAlpha > .005f) pane(pass, view, camera, center, normal, axis, up, age, form, paneAlpha, detail);
        if (exit > 0) shatter(pass, view, camera, center, normal, axis, up, exit);
    }
    /** 与服务端方形判定一致的平面横轴。 */
    private static Vec3 axis(Vec3 normal) {
        Vec3 a = normal.cross(Math.abs(normal.y) >= .98 ? X : UP);
        return a.lengthSqr() < 1e-8 ? X : a.normalize();
    }

    private void pane(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 center, Vec3 normal, Vec3 axis,
                      Vec3 up, float age, float form, float alpha, float detail) {
        pass.material(ForbiddenVisualMaterials.GALE_PANE, pane ->
                panel(pane, view, camera, center, axis.scale(HALF * form), up.scale(HALF * form), .9f * alpha, ink));
        int threads = detail > .5f ? 4 : 2;
        int seed = state.instance();
        pass.material(ForbiddenVisualMaterials.GALE_THREAD, out -> {
            for (int k = 0; k < threads; k++) {
                double height = ((k + .5) / threads * 2 - 1) * HALF * .8 + .12 * jitter(seed, k);
                double phase = k * 1.7 + age * .25;
                int n = 10;
                Vec3[] points = new Vec3[n + 1];
                float[] alphas = new float[n + 1], widths = new float[n + 1];
                for (int i = 0; i <= n; i++) {
                    double s = (double) i / n;
                    double x = (s * 2 - 1) * HALF * form;
                    double wave = .1 * Math.sin(s * 5 + phase);
                    points[i] = center.add(axis.scale(x)).add(up.scale(height + wave))
                            .add(normal.scale(.06 + .05 * Math.sin(s * 3 + phase)));
                    alphas[i] = .7f * alpha * (float) Math.sin(Math.PI * s);
                    widths[i] = .07f;
                }
                ribbon(out, view, camera, points, alphas, widths, ink);
            }
        });
        pass.facets(out -> AncientZephyr.screenFacets(AncientInlay.at(out, view, camera, center, detail),
                normal, axis, up, HALF * form, age, alpha, ink));
        if (detail > .5f) pass.glass(out -> AncientZephyr.screenFoil(out, view, camera, center, normal, axis,
                up, HALF * form, alpha));
    }

    private void gust(AncientPass pass, Matrix4f view, Vec3 camera, float age, float detail) {
        Vec3 contact = state.a();
        Vec3 normal = state.b().subtract(contact);
        if (normal.lengthSqr() < 1e-4) return;
        Vec3 contactNormal = normal.normalize();
        float life = smooth(age / 8);
        float alpha = (1 - life) * smooth(age / .6f);
        if (alpha <= .005f) return;
        pass.material(ForbiddenVisualMaterials.GALE_RIPPLE, ripple ->
                quad(ripple, view, camera, contact.add(contactNormal.scale(.02)), contactNormal,
                        (.25f + .65f * life) / RIPPLE_UV, state.instance() * .53f, .9f * alpha, ink));
        if (detail <= .5f) return;
        Vec3 axis = axis(contactNormal), up = axis.cross(contactNormal);
        int seed = state.instance();
        pass.material(ForbiddenVisualMaterials.GALE_THREAD, out -> {
            for (int k = 0; k < 6; k++) {
                double angle = k * TAU / 6 + .35 * jitter(seed, k);
                Vec3 dir = axis.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
                double inner = .15 + .5 * life, outer = inner + .45 + .25 * jitter(seed, k + 11);
                line(out, view, camera, contact.add(dir.scale(inner)).add(contactNormal.scale(.04)),
                        contact.add(dir.scale(outer)).add(contactNormal.scale(.04 + .1 * life)), 4, .05f,
                        .75f * alpha, GUST);
            }
        });
    }

    /** 9 块碎片：沿幕面外散、沿法线前飘、下坠、缩小淡出，共 6t。 */
    private void shatter(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 center, Vec3 normal, Vec3 axis,
                         Vec3 up, float exit) {
        int seed = state.instance();
        float alpha = .9f * (1 - smooth(exit)) * smooth(exit * 8);
        if (alpha <= .005f) return;
        float half = (.5f - .2f * exit) / SHARD_UV;
        pass.material(ForbiddenVisualMaterials.GALE_SHARD, out -> {
            for (int row = -1; row <= 1; row++) for (int column = -1; column <= 1; column++) {
                int i = (row + 1) * 3 + column + 1;
                double spread = 1 + exit * (.25 + .1 * jitter(seed, i));
                Vec3 at = center.add(axis.scale(column * spread)).add(up.scale(row * spread - exit * exit * .45))
                        .add(normal.scale(exit * (.3 + .25 * jitter(seed, i + 9))));
                quad(out, view, camera, at, normal, half,
                        (float) (jitter(seed, i + 21) * Math.PI + exit * 2 * jitter(seed, i + 33)), alpha, ink);
            }
        });
    }
}
