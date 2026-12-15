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
final class AncientSonicBoomVisual implements AncientFxDirector.Effect {
    private static final int LIFE = 12;
    private static final float RING_UV = .85f;
    private static final float WALL_UV = .9f;
    private static final float PUFF_UV = .8f;

    private final AncientFieldActionVisuals fallback = new AncientFieldActionVisuals();
    private AncientSpellFx event;
    private Cue cue;
    private int ink = 0x6FD3E8;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        fallback.onEvent(level, next);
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
        fallback.tick(level);
        return level.getGameTime() - event.worldTick() < LIFE;
    }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (event == null) return;
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.SONIC_BOOM)) {
            fallback.render(level, frame, buffers);
            return;
        }
        float partial = frame.partialTick();
        float age = (float) (level.getGameTime() - event.worldTick()) + partial;
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        if (cue == Cue.WALL_HIT) wall(buffers, view, camera, age, detail);
        else beam(level, frame, buffers, view, camera, partial, age, detail);
    }

    private void beam(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource buffers, Matrix4f view,
                      Vec3 camera, float partial, float age, float detail) {
        Vec3 start = event.a(), end = event.b();
        if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
            Vec3 tip = FxAnchor.outlet(level, caster, event.hand(), frame.poseStack(), frame.projection(),
                    camera, partial);
            if (tip != null) start = tip;
        }
        double length = start.distanceTo(end);
        if (length < .05) return;
        Vec3 axis = end.subtract(start).scale(1 / length);

        float strike = smooth(age / 1.5f);
        float fade = 1 - smooth((age - 4) / 8);
        int segments = (int) Math.max(4, Math.min(16, Math.ceil(length)));
        line(buffer(buffers, ForbiddenVisualMaterials.BOOM_BEAM), view, camera, start, start.add(axis.scale(length * strike)),
                segments, .6f, .75f * fade, ink);

        var rings = buffer(buffers, ForbiddenVisualMaterials.BOOM_RING);
        double speed = Math.max(3, length / 5);
        int count = detail > .5f ? 3 : 1;
        for (int index = 0; index < count; index++) {
            double distance = age * speed - index * 1.5;
            if (distance < 0 || distance > length) continue;
            float tail = 1 - smooth((float) (distance - length + 1.5) / 1.5f);
            float radius = .45f + .03f * age + .1f * index;
            quad(rings, view, camera, start.add(axis.scale(distance)), axis, radius / RING_UV,
                    (float) (event.instance() * .37 + index * 1.3), .85f * (1 - index * .2f) * fade * tail, ink);
        }

        if (detail > .5f && age < 4)
            facing(buffer(buffers, ForbiddenVisualMaterials.BOOM_PUFF), view, camera, start,
                    (.22f + .12f * smooth(age / 2)) / PUFF_UV, age * .3f,
                    .8f * smooth(age / .4f) * (1 - smooth((age - 1) / 3)), ink);
    }

    private void wall(MultiBufferSource buffers, Matrix4f view, Vec3 camera, float age, float detail) {
        Vec3 normal = event.b().subtract(event.a());
        if (normal.lengthSqr() < 1e-6) return;
        normal = normal.normalize();
        Vec3 center = event.a().add(normal.scale(.03));
        float size = Math.max(.3f, event.p0());
        quad(buffer(buffers, ForbiddenVisualMaterials.BOOM_WALL), view, camera, center, normal,
                size * (.9f + .5f * smooth(age / 4)) / WALL_UV, (float) (event.instance() * .53),
                .85f * smooth(age / .5f) * (1 - smooth((age - 3) / 8)), ink);
        if (detail > .5f && age < 4)
            facing(buffer(buffers, ForbiddenVisualMaterials.BOOM_PUFF), view, camera, event.a().add(normal.scale(.15)),
                    (.3f + .15f * smooth(age / 2)) / PUFF_UV, age * .25f,
                    .6f * smooth(age / .4f) * (1 - smooth((age - 1) / 3)), ink);
    }
}
