package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.trail.VisualTrail;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * IV13 奥术风暴（第01轮重做）。
 *
 * <p>两类实例：场（Cue.FIELD，服务端每 3t 发位置，跟随目标 ≤ .15 格/t，持续 120t，结束发 STOP）
 * 与伤害脉冲（Cue.FIELD_PULSE，每 20t 另开实例）。本类只读服务端位置与半径，不推算伤害。
 *
 * <p>层次：地面涡旋盘（R 主环 + 3 条一圈旋臂 + 湍纹）→ 涡柱 → 每 6t 一次 3t 的折线闪光 → 地痕（宽 .4，20t）。
 * 脉冲实例画一圈外扩冲击环并放少量粒子。
 *
 * <p>回退：着色器不可用时调用原 {@link AncientGroundRecipes#paint} 与原地痕管体，画面同第01轮前（结束即消失）。
 * 预算：细节 ≤ .5 无涡柱、闪光无分支；&lt; .72 涡柱分段减少、闪光无分支；粒子同第01轮前。
 */
final class AncientArcaneStormVisual implements AncientFxDirector.Effect {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final float GROUND = .06f;
    /** 场每 3t 刷新一次；超过这么久没有刷新视为断线 */
    private static final int FIELD_TICKS = 24;
    private static final int PULSE_TICKS = 10;
    private static final float CLOSE_TICKS = 6f;
    private static final int TRAIL_TICKS = 20;
    private static final float TRAIL_WIDTH = .4f;
    private static final float MIN_ANGLE = .0045f;
    /** 主环在涡旋盘方片中的半径比例（着色器模式 0） */
    private static final float DISC_RING = .92f;
    /** 冲击环在方片中的半径比例（着色器模式 2） */
    private static final float PULSE_RING = .9f;

    private final VisualTrail trail = new VisualTrail();
    private AncientSpellFx event;
    private Cue cue;
    private Vec3 previous;
    private long stop = Long.MAX_VALUE;
    private long lastTick = Long.MIN_VALUE;
    private int ink = 0x6FD3E8;

    @Override
    public boolean fadeOnStop() { return true; }

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (next.phase() == AncientSpellFx.Phase.STOP || next.phase() == AncientSpellFx.Phase.END) {
            stop = Math.min(stop, next.worldTick());
            return;
        }
        Cue nextCue = Cue.from(next.flags());
        if (nextCue != Cue.FIELD && nextCue != Cue.FIELD_PULSE) return;
        previous = event == null ? next.a() : event.a();
        event = next;
        cue = nextCue;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
        if (cue == Cue.FIELD) trail.add(next.a(), next.worldTick(), TRAIL_TICKS);
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        long now = level.getGameTime();
        int elapsed = (int) (now - event.worldTick());
        if (cue == Cue.FIELD_PULSE) {
            if (elapsed >= PULSE_TICKS) return false;
            if (elapsed == 0 && now != lastTick) {
                lastTick = now;
                burst(level, now);
            }
            return true;
        }
        if (stop != Long.MAX_VALUE) return now < stop + (long) CLOSE_TICKS;
        if (elapsed >= FIELD_TICKS) return false;
        trail.prune(now, TRAIL_TICKS);
        return true;
    }

    /** 脉冲粒子：与第01轮前相同（4 颗，细节 ≤ .72 减半，≤ .5 无）。 */
    private void burst(ClientLevel level, long now) {
        Vec3 at = event.a();
        float detail = ClientVisualBudget.detailScale(level, at);
        if (detail <= .5f) return;
        int count = detail <= .72f ? 2 : 4;
        double spread = event.p0() * .7;
        Random random = new Random(now ^ event.instance());
        for (int index = 0; index < count; index++) {
            Vec3 offset = AncientFieldBrush.radial(random.nextDouble() * 2 * Math.PI,
                    spread * Math.sqrt(random.nextDouble()), 0);
            Vec3 point = at.add(offset).add(0, .12, 0);
            AkaishiMagicParticles.trail(level, event.spell().source(), event.spell().ink(), SpellCarrierForm.FIELD,
                    ink, point.x, point.y, point.z, 1, .08);
        }
    }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (event == null || cue == null) return;
        float partial = frame.partialTick();
        double now = level.getGameTime() + partial;
        float elapsed = (float) (now - event.worldTick());
        if (elapsed < 0) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        boolean custom = ClientVisualShaders.available(ForbiddenVisualShaders.ARCANE_STORM);
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        if (cue == Cue.FIELD_PULSE) {
            if (elapsed >= PULSE_TICKS) return;
            if (custom) pulse(buffers, view, camera, elapsed);
            else fallback(level, frame, buffers, event.a(), elapsed, detail, camera, partial);
            return;
        }
        float close = stop == Long.MAX_VALUE ? 0 : Mth.clamp((float) (now - stop) / CLOSE_TICKS, 0, 1);
        if (close >= 1 || stop == Long.MAX_VALUE && elapsed >= FIELD_TICKS) return;
        Vec3 origin = previous.lerp(event.a(), Mth.clamp(elapsed / 3, 0, 1));
        if (!custom) {
            if (stop == Long.MAX_VALUE) fallback(level, frame, buffers, origin, elapsed, detail, camera, partial);
            return;
        }
        float age = (event.flags() & 65535) + elapsed;
        float open = smooth(age / 8f) * (1 - smooth(close));
        if (open <= .005f) return;
        field(buffers, view, camera, origin, age, open, detail, level.getGameTime(), partial);
    }

    // ==================== 原版回退 ====================

    private void fallback(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource buffers, Vec3 origin,
                          float elapsed, float detail, Vec3 camera, float partial) {
        PoseStack pose = frame.poseStack();
        pose.pushPose();
        try {
            pose.translate(origin.x - camera.x, origin.y - camera.y, origin.z - camera.z);
            var brush = new AncientFieldBrush(pose, buffers, ink, detail, frame.camera().rotation());
            float age = (event.flags() & 65535) + elapsed;
            AncientGroundRecipes.paint(brush, event, cue, age, elapsed, event.b().subtract(origin), camera.distanceTo(origin));
            if (cue == Cue.FIELD) {
                Vec3 last = null;
                for (var sample : trail.samples()) {
                    float fade = 1 - (level.getGameTime() - sample.tick() + partial) / TRAIL_TICKS;
                    Vec3 next = sample.position().subtract(origin);
                    if (last != null && fade > 0) brush.tube(last, next, .012f, .2f * fade, brush.rim, .52f * fade);
                    last = next;
                }
            }
        } finally {
            pose.popPose();
        }
    }

    // ==================== 场 ====================

    private void field(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 origin, float age, float open,
                       float detail, long tick, float partial) {
        float radius = event.p0();
        Vec3 center = origin.add(0, GROUND, 0);
        float spin = (float) (event.instance() * .37);
        groundQuad(buffers.getBuffer(material(ForbiddenVisualMaterials.STORM_FIELD)), view, camera, center,
                radius / DISC_RING * (.7f + .3f * open), spin, .85f * open, ink);
        trailRibbon(buffers.getBuffer(material(ForbiddenVisualMaterials.STORM_TRAIL)), view, camera, origin, tick,
                partial, .55f * open);
        if (detail > .5f) column(buffers.getBuffer(material(ForbiddenVisualMaterials.STORM_COLUMN)), view, camera,
                center, age, .5f * open, detail, ink);
        bolts(buffers.getBuffer(material(ForbiddenVisualMaterials.STORM_BOLT)), view, camera, center, radius, age,
                open, detail);
    }

    /** 贴地方片，UV 0..1，按实例转一个固定角度，让多个风暴的旋臂不同相。 */
    private static void groundQuad(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, float half, float spin,
                                   float alpha, int rgb) {
        if (half <= .01f || alpha <= .005f) return;
        Vec3 ex = new Vec3(Math.cos(spin), 0, Math.sin(spin)).scale(half);
        Vec3 ez = new Vec3(-Math.sin(spin), 0, Math.cos(spin)).scale(half);
        emit(out, view, camera, center.subtract(ex).subtract(ez), 0, 0, rgb, alpha);
        emit(out, view, camera, center.add(ex).subtract(ez), 1, 0, rgb, alpha);
        emit(out, view, camera, center.add(ex).add(ez), 1, 1, rgb, alpha);
        emit(out, view, camera, center.subtract(ex).add(ez), 0, 1, rgb, alpha);
    }

    /** 涡柱：底 r .9、顶 r 1.5、高 2.4 的漏斗光带，顶端轻摆；U 绕圈 0..4，V 高度；近相机淡出。 */
    private static void column(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, float age, float alpha,
                               float detail, int rgb) {
        if (alpha <= .005f) return;
        int segments = detail < .72f ? 16 : 24;
        float height = 2.4f;
        Vec3 sway = new Vec3(.15 * Math.sin(age * .1), 0, .15 * Math.cos(age * .13));
        for (int index = 0; index < segments; index++) {
            double a0 = 2 * Math.PI * index / segments, a1 = 2 * Math.PI * (index + 1) / segments;
            Vec3 b0 = center.add(Math.cos(a0) * .9, 0, Math.sin(a0) * .9);
            Vec3 b1 = center.add(Math.cos(a1) * .9, 0, Math.sin(a1) * .9);
            Vec3 t0 = center.add(sway).add(Math.cos(a0) * 1.5, height, Math.sin(a0) * 1.5);
            Vec3 t1 = center.add(sway).add(Math.cos(a1) * 1.5, height, Math.sin(a1) * 1.5);
            float u0 = 4f * index / segments, u1 = 4f * (index + 1) / segments;
            emit(out, view, camera, b0, u0, 0, rgb, alpha * near(b0, camera));
            emit(out, view, camera, b1, u1, 0, rgb, alpha * near(b1, camera));
            emit(out, view, camera, t1, u1, 1, rgb, alpha * near(t1, camera));
            emit(out, view, camera, t0, u0, 1, rgb, alpha * near(t0, camera));
        }
    }

    /** 地痕：服务端历史位置 + 当前插值位置的贴地流纹带，宽 .4，每点按年龄 20t 淡出。 */
    private void trailRibbon(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 origin, long tick, float partial,
                             float alpha) {
        List<Vec3> points = new ArrayList<>();
        List<Float> fades = new ArrayList<>();
        for (var sample : trail.samples()) {
            if (sample.tick() >= event.worldTick()) continue;
            float fade = 1 - (tick - sample.tick() + partial) / TRAIL_TICKS;
            if (fade <= 0) continue;
            points.add(sample.position().add(0, .03, 0));
            fades.add(fade);
        }
        points.add(origin.add(0, .03, 0));
        fades.add(1f);
        int n = points.size() - 1;
        if (n < 1 || alpha <= .005f) return;
        Vec3 previousPoint = null, previousSide = null;
        float previousU = 0, previousAlpha = 0;
        double u = 0;
        for (int i = 0; i <= n; i++) {
            Vec3 point = points.get(i);
            Vec3 tangent = points.get(Math.min(i + 1, n)).subtract(points.get(Math.max(i - 1, 0)));
            Vec3 side = tangent.cross(UP);
            if (side.lengthSqr() < 1e-10) continue;
            side = side.normalize().scale(TRAIL_WIDTH / 2);
            if (previousPoint != null) u += point.distanceTo(previousPoint);
            float a = alpha * fades.get(i);
            if (previousPoint != null) {
                emit(out, view, camera, previousPoint.subtract(previousSide), previousU, 0, ink, previousAlpha);
                emit(out, view, camera, previousPoint.add(previousSide), previousU, 1, ink, previousAlpha);
                emit(out, view, camera, point.add(side), (float) u, 1, ink, a);
                emit(out, view, camera, point.subtract(side), (float) u, 0, ink, a);
            }
            previousPoint = point;
            previousSide = side;
            previousU = (float) u;
            previousAlpha = a;
        }
    }

    /**
     * 折线闪光：每 6t 一个时间窗，前 3t 可见；起点、方向、长度（1–2 格）与折点按实例和窗口序号确定，
     * 同一窗口内各帧一致。细节 ≥ .72 再加一条短分支。
     */
    private void bolts(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, float radius, float age,
                       float open, float detail) {
        int window = (int) Math.floor(age / 6);
        float phase = age - window * 6;
        if (phase >= 3) return;
        float alpha = .95f * open * (1 - phase / 3);
        Random random = new Random(event.instance() * 7919L + window * 104729L);
        Vec3 start = center.add(AncientFieldBrush.radial(random.nextDouble() * 2 * Math.PI,
                random.nextDouble() * radius * .75, .2 + random.nextDouble() * .6));
        double heading = random.nextDouble() * 2 * Math.PI;
        Vec3 dir = new Vec3(Math.cos(heading), .5 + random.nextDouble() * .5, Math.sin(heading)).normalize();
        double length = 1 + random.nextDouble();
        Vec3 side = dir.cross(UP);
        side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 bend = side.cross(dir).normalize();
        Vec3[] points = new Vec3[6];
        for (int k = 0; k < points.length; k++) {
            Vec3 p = start.add(dir.scale(length * k / (points.length - 1)));
            if (k > 0 && k < points.length - 1)
                p = p.add(side.scale((random.nextDouble() - .5) * .35)).add(bend.scale((random.nextDouble() - .5) * .2));
            points[k] = p;
        }
        ribbon(out, view, camera, points, .07f, ink, alpha);
        if (detail >= .72f) {
            int from = 2 + random.nextInt(2);
            Vec3 branchDir = dir.add(side.scale(random.nextBoolean() ? .8 : -.8)).normalize();
            Vec3 mid = points[from].add(branchDir.scale(.25)).add(bend.scale((random.nextDouble() - .5) * .12));
            ribbon(out, view, camera, new Vec3[]{points[from], mid, mid.add(branchDir.scale(.25))}, .04f, ink,
                    alpha * .8f);
        }
    }

    // ==================== 脉冲 ====================

    /** 伤害脉冲：冲击环由 .28R 外扩到 1.15R，10t 淡出（与第01轮前的扩张节奏相同）。 */
    private void pulse(MultiBufferSource buffers, Matrix4f view, Vec3 camera, float elapsed) {
        float fade = Math.max(0, 1 - elapsed / PULSE_TICKS);
        float radius = event.p0() * (.28f + .87f * (1 - fade));
        groundQuad(buffers.getBuffer(material(ForbiddenVisualMaterials.STORM_PULSE)), view, camera,
                event.a().add(0, GROUND + .02, 0), radius / PULSE_RING, (float) (event.instance() * .5), .82f * fade, ink);
    }

    // ==================== 条带与工具 ====================

    /** 面向相机的条带；U = 沿线米数，V = 横向 0..1；两端收细，远处不细于约 1 像素。 */
    private static void ribbon(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3[] points, float width, int rgb,
                               float alpha) {
        int n = points.length - 1;
        if (n < 1 || alpha <= .005f) return;
        Vec3 previous = null, previousSide = null;
        float previousU = 0, previousAlpha = 0;
        double u = 0;
        for (int i = 0; i <= n; i++) {
            Vec3 point = points[i];
            Vec3 tangent = points[Math.min(i + 1, n)].subtract(points[Math.max(i - 1, 0)]);
            Vec3 s = tangent.cross(camera.subtract(point));
            if (s.lengthSqr() < 1e-10) s = tangent.cross(UP);
            if (s.lengthSqr() < 1e-10) s = new Vec3(1, 0, 0);
            float taper = i == 0 || i == n ? .4f : 1f;
            s = s.normalize().scale(Math.max(width * taper, MIN_ANGLE * point.distanceTo(camera)) / 2);
            if (i > 0) u += point.distanceTo(points[i - 1]);
            if (previous != null) {
                emit(out, view, camera, previous.subtract(previousSide), previousU, 0, rgb, previousAlpha);
                emit(out, view, camera, previous.add(previousSide), previousU, 1, rgb, previousAlpha);
                emit(out, view, camera, point.add(s), (float) u, 1, rgb, alpha);
                emit(out, view, camera, point.subtract(s), (float) u, 0, rgb, alpha);
            }
            previous = point;
            previousSide = s;
            previousU = (float) u;
            previousAlpha = alpha;
        }
    }

    private static RenderType material(ResourceLocation id) {
        return EnergyRenderTypes.material(id, EnergyGeometry.WHITE);
    }

    private static void emit(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 point, float u, float v, int rgb,
                             float alpha) {
        EnergyGeometry.vertex(out, view, (float) (point.x - camera.x), (float) (point.y - camera.y),
                (float) (point.z - camera.z), u, v, red(rgb), green(rgb), blue(rgb), Mth.clamp(alpha, 0, 1));
    }

    /** 离相机 .5–2 格淡入，站在风暴里时涡柱不糊视线。 */
    private static float near(Vec3 point, Vec3 camera) {
        return smooth(((float) point.distanceTo(camera) - .5f) / 1.5f);
    }

    private static float smooth(float x) {
        float t = Mth.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
