package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.trail.VisualTrail;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * I04 寒冰箭（第01轮重做）。复用 frost_rime（冰晶 SHADER_ALPHA / 冰环 / 冰光）与 self_burst 模式 2（拖尾细线），
 * 不新增着色器。事件见 {@link AncientFieldActionVisuals}：BOLT BEGIN/UPDATE 为飞行段（寿命 5t），命中目标的 HIT
 * 寿命 60t（覆盖减速期），flags 第 1 位为被反射。
 * <ul>
 *   <li>弹体：双尖冰晶沿速度方向，前 .30 后 .25、半宽 .06，主体 mix(渊,白,.25) 非加色；前尖一枚亮边冰光 alpha .6。</li>
 *   <li>拖尾：可见宽约 .05、6t 淡出的冰白细线；细节 &gt; .5 时每个采样点一颗下沉冰尘。</li>
 *   <li>命中：沿法线的冰环 8t 外扩；4 颗冰晶在法线 15°–55° 内飞出并受重力。</li>
 *   <li>减速 60t：脚下霜环 r .5 alpha .3 + 6 根外倾冰刺 h .12，3t 长出、最后 10t 淡出；被反射时不画。</li>
 * </ul>
 * 每层写完再取下一层缓冲。RESIST 与着色器不可用时返回 false，由调用方回到原写法。
 */
final class AncientIceArrowVisual {
    private static final float RING_UV = .85f;
    private static final int WHITE = 0xFFFFFF;

    private AncientIceArrowVisual() { }

    static boolean ready() {
        return ClientVisualShaders.available(ForbiddenVisualShaders.FROST_RIME)
                && ClientVisualShaders.available(ForbiddenVisualShaders.SELF_BURST);
    }

    /** Both launch and history are in world coordinates, sampled before the pose is translated. */
    static boolean bolt(ClientLevel level, MultiBufferSource buffers, Matrix4f view, Vec3 camera, AncientSpellFx event,
                        VisualTrail trail, Vec3 outlet, float elapsed, float partial, float detail) {
        if (!ready() || event.phase() == AncientSpellFx.Phase.RESIST) return false;
        int ink = MagicInkTable.get(event.spell().ink()).rgb();
        if (event.phase() == AncientSpellFx.Phase.HIT) {
            hit(level, buffers, view, camera, event, ink, elapsed, partial);
            return true;
        }
        if (event.phase() != AncientSpellFx.Phase.BEGIN && event.phase() != AncientSpellFx.Phase.UPDATE) return true;
        Vec3 origin = event.a();
        Vec3 end = event.b().subtract(origin);
        Vec3 head = AncientBoltClock.head(event, outlet, elapsed);
        Vec3 axis = end.lengthSqr() < 1e-8 ? new Vec3(0, 0, 1) : end.normalize();
        if (event.phase() == AncientSpellFx.Phase.UPDATE) trail(level, buffers, view, camera, trail, event, outlet, head, ink, partial, detail);
        shard(buffer(buffers, ForbiddenVisualMaterials.FROST_SPIKE), view, camera, head, axis, .30, .25, .06, .95f,
                blend(ink, WHITE, .25f));
        facing(buffer(buffers, ForbiddenVisualMaterials.FROST_GLINT), view, camera, head.add(axis.scale(.27)), .12f,
                elapsed * .4f, .6f, AkaishiMagicParticles.photonRgb(ink));
        return true;
    }

    private static void trail(ClientLevel level, MultiBufferSource buffers, Matrix4f view, Vec3 camera, VisualTrail trail,
                              AncientSpellFx event, Vec3 launch, Vec3 head, int ink, float partial, float detail) {
        long now = level.getGameTime();
        List<Vec3> points = new ArrayList<>();
        List<Float> fades = new ArrayList<>(), ages = new ArrayList<>();
        float root = AncientBoltClock.rootFade(event, launch, now - event.worldTick() + partial);
        if (root > 0) {
            points.add(launch);
            fades.add(root);
        }
        for (var sample : trail.samples()) {
            if (sample.tick() >= event.worldTick()) continue; // the head has not reached this segment's end
            float age = now - sample.tick() + partial;
            float fade = 1 - age / 6f;
            if (fade <= 0) continue;
            points.add(AncientBoltClock.history(event, sample, launch));
            fades.add(fade);
            ages.add(age);
        }
        if (points.isEmpty()) return;
        int samples = points.size();
        if (samples == 1 && points.get(0).distanceToSqr(head) < 1e-8) return;
        points.add(head);
        fades.add(1f);
        int n = points.size();
        float[] alphas = new float[n], widths = new float[n];
        for (int i = 0; i < n; i++) {
            float fade = fades.get(i);
            alphas[i] = .55f * fade;
            // self_burst 模式 2 的亮芯约占条带 .44，可见宽 ≈ .05。
            widths[i] = .12f * (.45f + .55f * fade);
        }
        ribbon(buffer(buffers, ForbiddenVisualMaterials.BURST_STREAK), view, camera, points.toArray(new Vec3[0]), alphas,
                widths, AkaishiMagicParticles.photonRgb(ink));
        if (detail <= .5f) return;
        VertexConsumer motes = buffer(buffers, ForbiddenVisualMaterials.FROST_GLINT);
        int firstMote = root > 0 ? 1 : 0;
        for (int i = firstMote; i < samples; i++) {
            float age = ages.get(i - firstMote), fade = fades.get(i);
            facing(motes, view, camera, points.get(i).add(0, -.025 * age, 0), .045f, age * .3f + i - firstMote, .45f * fade, WHITE);
        }
    }

    private static void hit(ClientLevel level, MultiBufferSource buffers, Matrix4f view, Vec3 camera, AncientSpellFx event,
                            int ink, float elapsed, float partial) {
        Vec3 at = event.a();
        Vec3 normal = event.b().subtract(at);
        normal = normal.lengthSqr() < 1e-8 ? UP : normal.normalize();
        int seed = event.instance();
        if (elapsed < 8) {
            quad(buffer(buffers, ForbiddenVisualMaterials.FROST_RING), view, camera, at.add(normal.scale(.02)), normal,
                    (.08f + .08f * elapsed) / RING_UV, seed * .37f, .8f * (1 - smooth(elapsed / 8)) * smooth(elapsed / .6f), ink);
            VertexConsumer chips = buffer(buffers, ForbiddenVisualMaterials.FROST_SPIKE);
            Vec3 s1 = side(normal), s2 = normal.cross(s1).normalize();
            for (int i = 0; i < 4; i++) {
                double angle = i * Math.PI / 2 + seed * .7 + .3 * jitter(seed, i);
                double tilt = Math.toRadians(35 + 20 * jitter(seed, i + 9));
                Vec3 dir = normal.scale(Math.cos(tilt)).add(s1.scale(Math.cos(angle) * Math.sin(tilt)))
                        .add(s2.scale(Math.sin(angle) * Math.sin(tilt)));
                double speed = .1 + .025 * jitter(seed, i + 17);
                Vec3 pos = at.add(dir.scale(speed * elapsed)).add(0, -.007 * elapsed * elapsed, 0);
                Vec3 velocity = dir.scale(speed).add(0, -.014 * elapsed, 0);
                shard(chips, view, camera, pos, velocity.normalize(), .07, .05, .045,
                        .9f * (1 - smooth((elapsed - 5) / 3)), blend(ink, WHITE, .3f));
            }
        }
        if ((event.flags() & 1) != 0 || event.targetId() < 0) return;
        if (!(level.getEntity(event.targetId()) instanceof LivingEntity target) || !target.isAlive()) return;
        float env = smooth(elapsed / 3) * (1 - smooth((elapsed - 50) / 10));
        if (env <= .005f) return;
        Vec3 feet = target.getPosition(partial).add(0, .06, 0);
        quad(buffer(buffers, ForbiddenVisualMaterials.FROST_RING), view, camera, feet, UP, .5f / RING_UV,
                seed * .37f + elapsed * .01f, .3f * env, ink);
        VertexConsumer spikes = buffer(buffers, ForbiddenVisualMaterials.FROST_SPIKE);
        for (int i = 0; i < 6; i++) {
            double angle = i * Math.PI / 3 + seed * .37;
            Vec3 base = feet.add(Math.cos(angle) * .48, -.04, Math.sin(angle) * .48);
            Vec3 axis = new Vec3(Math.cos(angle) * .3, 1, Math.sin(angle) * .3).normalize();
            double h = .12 * (1 + .2 * jitter(seed, i + 40)) * smooth(elapsed / 4);
            spike(spikes, view, camera, base, axis, h, .03, .85f * env, blend(ink, WHITE, .25f));
        }
    }

    /** 双尖冰晶：两片十字竖片，frost_rime 模式 1 的 V = 0 在中心、V = 1 在尖端。 */
    static void shard(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, Vec3 axis, double front, double back,
                      double halfWidth, float alpha, int rgb) {
        if (alpha <= .005f) return;
        Vec3 a = side(axis), b = axis.cross(a).normalize();
        for (Vec3 s : new Vec3[]{a, b}) {
            Vec3 ex = s.scale(halfWidth);
            panel(out, view, camera, center.add(axis.scale(front / 2)), ex, axis.scale(front / 2), alpha, rgb);
            panel(out, view, camera, center.subtract(axis.scale(back / 2)), ex, axis.scale(-back / 2), alpha, rgb);
        }
    }

    /** 单尖冰刺：根在 base，沿 axis 长 h，两片十字竖片。 */
    static void spike(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 base, Vec3 axis, double h, double halfWidth,
                      float alpha, int rgb) {
        if (h < .01 || alpha <= .005f) return;
        Vec3 a = side(axis), b = axis.cross(a).normalize();
        Vec3 mid = base.add(axis.scale(h / 2)), ey = axis.scale(h / 2);
        panel(out, view, camera, mid, a.scale(halfWidth), ey, alpha, rgb);
        panel(out, view, camera, mid, b.scale(halfWidth), ey, alpha, rgb);
    }

    static int blend(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
}
