package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II01 音爆（第01轮重做）：飓墨声压束。
 *
 * <p>服务端发两种事件，各为独立实例，本类各接一件：
 * <ul>
 *   <li>ACTION：a = 束起点，b = 束终点（命中墙或 16 格），p0 = 1。12t：
 *     <ul>
 *       <li>声压束：中空压力管条带（模式 0），宽 .6，1.5t 内自起点推到终点，4t 后渐隐。</li>
 *       <li>冲击环：3 道垂直于束的环（模式 1），间隔 1.5 格，约 5t 走完全程，半径 .45 起渐扩；细节 ≤ .5 只留 1 道。</li>
 *       <li>出口气爆（模式 3）：4t，起点跟随法杖出口；细节 ≤ .5 无。</li>
 *     </ul></li>
 *   <li>WALL_HIT：a = 墙面命中点，b = a + 面法线，p0 = .6。12t：贴墙声纹片（模式 2）自 .9×p0 扩到 1.4×p0，
 *       外加 4t 气爆（模式 3）。</li>
 * </ul>
 * 全部加色（飓墨为亮墨，不适用暗墨特例）。所有层离相机 .5–2 格淡入。
 * 回退：着色器不可用时整件交给原 {@link AncientFieldActionVisuals} 实例。
 */
final class AncientSonicBoomVisual implements AncientFxDirector.GraphEffect {
    private static final int LIFE = 12;
    private static final float RING_UV = .85f;
    private static final float WALL_UV = .9f;
    private static final float PUFF_UV = .8f;

    private AncientSpellFx event;
    private Cue cue;
    private int ink = 0x6FD3E8;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (next.phase() != AncientSpellFx.Phase.PULSE) return;
        Cue kind = Cue.from(next.flags());
        if (kind != Cue.ACTION && kind != Cue.WALL_HIT) return;
        event = next;
        cue = kind;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        return level.getGameTime() - event.worldTick() < LIFE;
    }

    @Override
    public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (event == null) return;
        float partial = frame.partialTick();
        float age = (float) (level.getGameTime() - event.worldTick()) + partial;
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        if (cue == Cue.WALL_HIT) wall(pass, view, camera, age, detail);
        else beam(level, frame, pass, view, camera, age, detail);
    }

    private void beam(ClientLevel level, VisualPipelineFrame frame, AncientPass pass, Matrix4f view,
                      Vec3 camera, float age, float detail) {
        Vec3 start = FxFeedback.launchOutlet(level, event, frame), end = event.b();
        if (start == null) return;
        double length = start.distanceTo(end);
        if (length < .05) return;
        Vec3 axis = end.subtract(start).scale(1 / length);

        float strike = smooth(age / 1.5f);
        float fade = 1 - smooth((age - 4) / 8);
        int segments = (int) Math.max(4, Math.min(16, Math.ceil(length)));
        Vec3 beamTip = start.add(axis.scale(length * strike));
        if (!pass.material(ForbiddenVisualMaterials.BOOM_BEAM, out ->
                line(out, view, camera, start, beamTip, segments, .6f, .75f * fade, ink))) {
            pass.facets(out -> line(out, view, camera, start, beamTip, segments, .28f, .65f * fade, ink));
        }

        double speed = Math.max(3, length / 5);
        int count = detail > .5f ? 3 : 1;
        if (!pass.material(ForbiddenVisualMaterials.BOOM_RING, rings -> {
            for (int index = 0; index < count; index++) {
                double distance = age * speed - index * 1.5;
                if (distance < 0 || distance > length) continue;
                float tail = 1 - smooth((float) (distance - length + 1.5) / 1.5f);
                float radius = .45f + .03f * age + .1f * index;
                quad(rings, view, camera, start.add(axis.scale(distance)), axis, radius / RING_UV,
                        (float) (event.instance() * .37 + index * 1.3),
                        .85f * (1 - index * .2f) * fade * tail, ink);
            }
        })) {
            float r = com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter.red(ink);
            float g = com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter.green(ink);
            float b = com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter.blue(ink);
            var rot = new org.joml.Quaternionf().rotationTo(0, 0, 1, (float) axis.x, (float) axis.y, (float) axis.z);
            pass.facets(rings -> {
                for (int index = 0; index < count; index++) {
                    double distance = age * speed - index * 1.5;
                    if (distance < 0 || distance > length) continue;
                    float tail = 1 - smooth((float) (distance - length + 1.5) / 1.5f);
                    float radius = .45f + .03f * age + .1f * index;
                    Vec3 rel = start.add(axis.scale(distance)).subtract(camera);
                    Matrix4f mat = new Matrix4f(view).translate((float) rel.x, (float) rel.y, (float) rel.z).rotate(rot);
                    float a = .75f * (1 - index * .2f) * fade * tail;
                    com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.ringBand(
                            rings, mat, radius * .72f, radius, 20, 0f, 360f, a * .2f, a, r, g, b);
                }
            });
        }

        double front = age * speed;
        if (front < length) pass.facets(out -> AncientZephyr.sonic(AncientInlay.at(out, view, camera,
                start.add(axis.scale(front)), detail), axis, front, length, age, ink));

        if (detail > .5f && age < 4) {
            pass.material(ForbiddenVisualMaterials.BOOM_PUFF, puff ->
                    facing(puff, view, camera, start,
                    (.22f + .12f * smooth(age / 2)) / PUFF_UV, age * .3f,
                            .8f * smooth(age / .4f) * (1 - smooth((age - 1) / 3)), ink));
        }
    }

    private void wall(AncientPass pass, Matrix4f view, Vec3 camera, float age, float detail) {
        Vec3 normal = event.b().subtract(event.a());
        if (normal.lengthSqr() < 1e-6) return;
        normal = normal.normalize();
        Vec3 faceNormal = normal;
        Vec3 center = event.a().add(normal.scale(.03));
        float size = Math.max(.3f, event.p0());
        pass.material(ForbiddenVisualMaterials.BOOM_WALL, out -> quad(out, view, camera, center, faceNormal,
                size * (.9f + .5f * smooth(age / 4)) / WALL_UV, (float) (event.instance() * .53),
                .85f * smooth(age / .5f) * (1 - smooth((age - 3) / 8)), ink));
        if (age < 9) pass.facets(out ->
                AncientZephyr.wallEcho(AncientInlay.at(out, view, camera, center, detail),
                        faceNormal, size, age, ink));
        if (detail > .5f && age < 4) {
            pass.material(ForbiddenVisualMaterials.BOOM_PUFF, puff ->
                    facing(puff, view, camera, event.a().add(faceNormal.scale(.15)),
                            (.3f + .15f * smooth(age / 2)) / PUFF_UV, age * .25f,
                            .6f * smooth(age / .4f) * (1 - smooth((age - 1) / 3)), ink));
        }
    }
}
