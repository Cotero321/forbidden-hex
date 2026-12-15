package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II06 冰霜陷阱（第01轮重做）：渊墨霜阵与六根冰刺。
 *
 * <p>服务端三种事件，各自一个实例：
 * <ul>
 *   <li>FIELD（BEGIN 后每 20t 一次 UPDATE，同实例；STOP 即移除）：霜地 + 6 根 .25 高冰刺，
 *       每 40t 一道暗脉冲；细节 > .5 时刺尖冰光闪烁。</li>
 *   <li>FIELD_PULSE（触发，10t）：冰刺 3t 内窜到 .9，加色触发环外扩，冰雾向外上方散开。</li>
 *   <li>FINISH（未触发到期，8t）：冰刺 8t 内缩回，霜地随之淡出。</li>
 * </ul>
 * 渊墨为暗墨：霜地、冰刺、暗脉冲走 SHADER_ALPHA，触发环与冰光加色。离相机 .5–2 格淡入。
 * 回退：着色器不可用时整件交给原 {@link AncientFieldActionVisuals} 实例；粒子始终由回退实例发。
 */
final class AncientFrostTrapVisual implements AncientFxDirector.Effect {
    private static final double LIFT = .06;
    private static final float GROUND_UV = .9f, RING_UV = .85f, TAU = (float) (Math.PI * 2);
    private static final int GLINT = 0xCFEFFF;

    private final AncientFieldActionVisuals fallback = new AncientFieldActionVisuals();
    private AncientSpellFx event;
    private Cue cue;
    private int ink = 0x1B2740;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        fallback.onEvent(level, next);
        if (next.phase() == AncientSpellFx.Phase.STOP || next.phase() == AncientSpellFx.Phase.END) return;
        Cue c = Cue.from(next.flags());
        if (c != Cue.FIELD && c != Cue.FIELD_PULSE && c != Cue.FINISH) return;
        event = next;
        cue = c;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    private int lifetime() {
        return switch (cue) {
            case FIELD -> 24;
            case FIELD_PULSE -> 10;
            default -> 8;
        };
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        fallback.tick(level);
        return level.getGameTime() - event.worldTick() < lifetime();
    }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (event == null) return;
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.FROST_RIME)) {
            fallback.render(level, frame, buffers);
            return;
        }
        float elapsed = (float) (level.getGameTime() - event.worldTick()) + frame.partialTick();
        if (elapsed < 0 || elapsed >= lifetime()) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        float radius = Math.max(.5f, event.p0());
        Vec3 center = event.a().add(0, LIFT, 0);
        switch (cue) {
            case FIELD -> armed(buffers, view, camera, center, radius, elapsed, detail);
            case FIELD_PULSE -> triggered(buffers, view, camera, center, radius, elapsed, detail);
            default -> expired(buffers, view, camera, center, radius, elapsed);
        }
    }

    private void armed(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 center, float radius,
                       float elapsed, float detail) {
        float age = elapsed + (event.flags() & 65535);
        float form = smooth(age / 6);
        // 正常每 20t 刷新；包迟到时最后 4t 淡出，不硬切。
        float fade = 1 - smooth((elapsed - 20) / 4);
        float breathe = .85f + .15f * (float) Math.cos(age * Math.PI / 20);
        ground(buffers, view, camera, center, radius, age, .8f * form * fade * breathe);
        spikes(buffers, view, camera, center, radius, .25f * form, .95f * form * fade);

        float phase = age % 40;
        if (age >= 6 && phase < 14) {
            float p = phase / 14;
            quad(buffer(buffers, ForbiddenVisualMaterials.FROST_DARK), view, camera, center.add(0, .012, 0), UP,
                    radius * (.6f + .45f * smooth(p)) / RING_UV, 0, .7f * (1 - smooth(p)) * smooth(p * 6) * fade, ink);
        }

        if (detail > .5f) {
            VertexConsumer glints = buffer(buffers, ForbiddenVisualMaterials.FROST_GLINT);
            for (int i = 0; i < 6; i++) {
                float twinkle = Math.max(0, (float) Math.sin(age * .35f + i * 1.9f));
                if (twinkle <= .05f) continue;
                Vec3 tip = spikeBase(center, radius, i).add(spikeAxis(i).scale(.25 * form * spikeScale(i)));
                facing(glints, view, camera, tip, .1f, age * .05f + i, .6f * twinkle * twinkle * fade * form, GLINT);
            }
        }
    }

    private void triggered(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 center, float radius,
                           float e, float detail) {
        float fade = 1 - smooth((e - 3) / 7);
        float rise = smooth(e / 3);
        float life = smooth(e / 10);
        ground(buffers, view, camera, center, radius, e, .8f * fade);
        spikes(buffers, view, camera, center, radius, .25f + .65f * rise, .95f * fade);

        quad(buffer(buffers, ForbiddenVisualMaterials.FROST_RING), view, camera, center.add(0, .02, 0), UP,
                radius * (.45f + e / 12) / RING_UV, event.instance() * .37f, .9f * (1 - life) * smooth(e / .6f), ink);

        VertexConsumer mist = buffer(buffers, ForbiddenVisualMaterials.FROST_GLINT);
        int count = detail > .5f ? 10 : 5;
        int seed = event.instance();
        for (int i = 0; i < count; i++) {
            double angle = TAU * i / count + .3 * jitter(seed, i);
            double reach = radius * (.3 + .7 * life) * (.85 + .25 * jitter(seed, i + 31));
            double y = .15 + .9 * life * (.6 + .4 * jitter(seed, i + 57));
            Vec3 at = center.add(Math.cos(angle) * reach, y, Math.sin(angle) * reach);
            facing(mist, view, camera, at, .14f + .1f * life, e * .06f + i, .55f * (1 - life) * smooth(e), GLINT);
        }
    }

    private void expired(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 center, float radius, float e) {
        float k = 1 - smooth(e / 8);
        ground(buffers, view, camera, center, radius, e, .8f * k);
        spikes(buffers, view, camera, center, radius, .25f * k, .9f * k);
    }

    private void ground(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 center, float radius, float age,
                        float alpha) {
        quad(buffer(buffers, ForbiddenVisualMaterials.FROST_GROUND), view, camera, center, UP, radius / GROUND_UV,
                event.instance() * .7f + age * .004f, alpha, ink);
    }

    /** 6 根冰刺，各由两片交叉竖片组成（渲染类型不剔背面）；V 自根 0 到尖 1。 */
    private void spikes(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 center, float radius,
                        float height, float alpha) {
        if (height < .02f || alpha <= .005f) return;
        VertexConsumer out = buffer(buffers, ForbiddenVisualMaterials.FROST_SPIKE);
        for (int i = 0; i < 6; i++) {
            double h = height * spikeScale(i);
            double halfWidth = .05 + .1 * h;
            Vec3 axis = spikeAxis(i);
            double angle = i * TAU / 6;
            Vec3 tangent = new Vec3(-Math.sin(angle), 0, Math.cos(angle));
            Vec3 across = axis.cross(tangent).normalize();
            Vec3 mid = spikeBase(center, radius, i).add(axis.scale(h / 2));
            Vec3 ey = axis.scale(h / 2);
            panel(out, view, camera, mid, tangent.scale(halfWidth), ey, alpha, ink);
            panel(out, view, camera, mid, across.scale(halfWidth), ey, alpha, ink);
        }
    }

    private static Vec3 spikeBase(Vec3 center, float radius, int i) {
        double angle = i * TAU / 6;
        return center.add(Math.cos(angle) * radius * .93, -.04, Math.sin(angle) * radius * .93);
    }

    /** 略向外倾的刺轴。 */
    private static Vec3 spikeAxis(int i) {
        double angle = i * TAU / 6;
        return new Vec3(Math.cos(angle) * .25, 1, Math.sin(angle) * .25).normalize();
    }

    private double spikeScale(int i) {
        return 1 + .18 * jitter(event.instance(), i);
    }
}
