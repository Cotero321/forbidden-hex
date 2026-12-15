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
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II15 净域术（第01轮重做）：耀墨净化扫环。
 *
 * <p>服务端先执行净化，再发一次 ACTION/PULSE：a = b = 地面点，p0 = 半径。共 14t：
 * <ul>
 *   <li>扫环（模式 0）：8t 内自中心扫到 R，最后 3t 淡出。</li>
 *   <li>净面（模式 1）：随扫环铺开，扫完后 6t 内淡出。</li>
 *   <li>金尘（模式 2）：收到事件时查找半径内仍在客户端的龙息药云，每处抛 3 粒（细节 ≤ .5 时 2 粒），
 *       扫环到达该处才抛出；一处也查不到（药云已先移除，或净化的是龙息炸弹场）时沿 .6R 环面 6 处撒尘。</li>
 * </ul>
 * 耀墨为亮墨，全部加色。离相机 .5–2 格淡入。
 * 回退：着色器不可用时整件交给原 {@link AncientFieldActionVisuals} 实例。
 */
final class AncientPurgeFieldVisual implements AncientFxDirector.Effect {
    private static final int LIFE = 14, SWEEP = 8, MAX_SOURCES = 8;
    private static final float SWEEP_UV = .9f, FILL_UV = .94f, MOTE_UV = .9f, MOTE_LIFE = 6;
    private static final double LIFT = .05, TAU = Math.PI * 2;

    private final AncientFieldActionVisuals fallback = new AncientFieldActionVisuals();
    private final List<Vec3> sources = new ArrayList<>();
    private AncientSpellFx event;
    private int ink = 0xFFE07A;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        fallback.onEvent(level, next);
        if (next.phase() != AncientSpellFx.Phase.PULSE || Cue.from(next.flags()) != Cue.ACTION) return;
        event = next;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
        sources.clear();
        collect(level, next.a(), Math.max(.5, next.p0()));
    }

    private void collect(ClientLevel level, Vec3 center, double radius) {
        double reach = radius + 1;
        for (AreaEffectCloud cloud : level.getEntitiesOfClass(AreaEffectCloud.class, new AABB(center, center).inflate(reach),
                candidate -> candidate.getParticle() == ParticleTypes.DRAGON_BREATH
                        && candidate.distanceToSqr(center) <= reach * reach)) {
            if (sources.size() >= MAX_SOURCES) break;
            sources.add(cloud.position());
        }
        if (!sources.isEmpty()) return;
        int seed = event.instance();
        for (int i = 0; i < 6; i++) {
            double angle = i * TAU / 6 + .4 * jitter(seed, i);
            sources.add(center.add(Math.cos(angle) * radius * .6, 0, Math.sin(angle) * radius * .6));
        }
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
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.PURGE_SWEEP)) {
            fallback.render(level, frame, buffers);
            return;
        }
        float age = (float) (level.getGameTime() - event.worldTick()) + frame.partialTick();
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        float radius = Math.max(.5f, event.p0());
        Vec3 center = event.a().add(0, LIFT, 0);

        float reach = radius * Math.max(.04f, smooth(age / SWEEP));
        float ringAlpha = smooth(age / .6f) * (1 - smooth((age - (SWEEP - 1)) / 3));
        quad(buffer(buffers, ForbiddenVisualMaterials.PURGE_RING), view, camera, center.add(0, .02, 0), UP,
                reach / SWEEP_UV, event.instance() * .29f, .95f * ringAlpha, ink);
        float fillAlpha = smooth(age / 2) * (1 - smooth((age - SWEEP) / (LIFE - SWEEP)));
        quad(buffer(buffers, ForbiddenVisualMaterials.PURGE_FILL), view, camera, center, UP, reach / FILL_UV,
                event.instance() * .53f, .8f * fillAlpha, ink);
        motes(buffers, view, camera, event.a(), radius, age, detail);
    }

    /** 每处来源抛出的金尘：扫环到达后起飞，水平外抛 + 抛物上扬，6t 淡出。 */
    private void motes(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 center, float radius, float age,
                       float detail) {
        VertexConsumer out = buffer(buffers, ForbiddenVisualMaterials.PURGE_MOTE);
        int seed = event.instance();
        int perSource = detail > .5f ? 3 : 2;
        for (int k = 0; k < sources.size(); k++) {
            Vec3 source = sources.get(k);
            Vec3 offset = new Vec3(source.x - center.x, 0, source.z - center.z);
            double distance = offset.length();
            double base = distance < .2 ? jitter(seed, k + 70) * Math.PI : Math.atan2(offset.z, offset.x);
            // smooth 的近似反函数：扫环约在 SWEEP·d/R 时到达该处。
            float start = Math.min(SWEEP - 1, SWEEP * (float) Math.min(1, distance / radius));
            float t = age - start;
            if (t < 0 || t >= MOTE_LIFE) continue;
            float s = t / MOTE_LIFE;
            float alpha = .85f * smooth(t / .5f) * (1 - smooth((t - 2) / (MOTE_LIFE - 2)));
            for (int j = 0; j < perSource; j++) {
                int index = k * 3 + j;
                double angle = base + .7 * jitter(seed, index);
                double out1 = (.25 + 1.1 * s) * (.8 + .3 * jitter(seed, index + 17));
                double rise = .15 + (.9 + .3 * jitter(seed, index + 41)) * (s * (1.6 - s));
                Vec3 at = source.add(Math.cos(angle) * out1, rise, Math.sin(angle) * out1);
                facing(out, view, camera, at, (.12f - .05f * s) / MOTE_UV, (float) (index * .9 + t * .1), alpha, ink);
            }
        }
    }
}
