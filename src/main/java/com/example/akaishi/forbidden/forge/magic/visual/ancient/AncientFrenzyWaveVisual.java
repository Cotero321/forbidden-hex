package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualClock;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Random;

/**
 * IV14 恶意收购（第01轮重做）：炼金药剂波，视觉语言取自烈娜塔 R「恶意收购」的炼金波纹。
 *
 * <p>服务端只发一次 ACTION/PULSE：a = 施法者眼位，b = 裁剪后的终点，宽 4。杖端只校正起步的画面，不推算命中。
 * 时序：0–4t 杖端压缩药剂球 → 每 tick 前进 1 格的三层前倾浪头 → 到终点 6t 内前倒拍地 → 终点残液 16t 淡出。
 *
 * <p>材质：浪体与残液走 SHADER_ALPHA（非加色，暗墨可读）；浪尖亮线与灰源光晕走加色。
 * 半透明三层按相机所在一侧从远到近绘制；离相机 2 格内淡出，第一人称不糊视线。
 *
 * <p>回退：仅强制原版或材质故障时使用 {@link AncientActionRecipes#wave}，两条路径共用离杖点。
 * 预算：细节 ≤ .5 只画前两层浪、不画残液与光晕、不放气泡；&lt; .72 网格与气泡减半。
 */
final class AncientFrenzyWaveVisual implements AncientFxDirector.Effect {
    /** C_light：浪尖交界线 */
    private static final int LIGHT = 0xF6D8F2;
    /** 灰源光晕 */
    private static final int HALO = 0xC9C2D2;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    static final float CHARGE = 4f;
    private static final float COLLAPSE = 6f;
    private static final float RESIDUE = 16f;
    /** 浪底相对服务端起点（眼位）的高度；浪高 1.6 */
    private static final float BOTTOM = -1.45f;
    private static final float HEIGHT = 1.6f;
    private static final float POOL = 1.5f;
    private static final float POOL_HALF = 1.8f;
    private static final float[] ROW_WIDTH = {4f, 3.6f, 3.2f};
    private static final float[] ROW_ALPHA = {.70f, .45f, .25f};
    private static final float[] ROW_HEIGHT = {1f, .86f, .72f};
    private static final float ROW_GAP = .3f;
    private static final float CURL = .35f;
    private static final float MIN_ANGLE = .0045f;

    private AncientSpellFx event;
    private FxFeedback.Assembly wand;
    private Vec3 launch;
    private long lastTick = Long.MIN_VALUE;
    private int ink = 0xC64BC6;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (event != null || next.phase() != AncientSpellFx.Phase.PULSE) return;
        event = next;
        wand = FxFeedback.Assembly.capture(level, event);
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    private double length() { return event.a().distanceTo(event.b()); }

    // Follow the original assembly only during compression. Both paths and the bubbles use
    // the last visible tip, even when the caster turns or equips another wand after release.
    private void validateWand(ClientLevel level) {
        if (wand != null && (!(level.getEntity(event.casterId()) instanceof LivingEntity owner)
                || !owner.isAlive() || !wand.matches(owner.getItemInHand(event.hand()), event))) {
            wand = null;
            launch = null;
        }
    }

    static float opening(double travel, double length) {
        return smooth((float) (travel / Math.max(.001, Math.min(3, length))));
    }

    static Vec3 front(Vec3 origin, Vec3 axis, double travel, Vec3 tip, double length) {
        Vec3 center = origin.add(axis.scale(travel));
        if (tip == null || travel >= length) return center;
        Vec3 offset = tip.subtract(origin);
        // Smoothstep's maximum slope is 1.5. Extend only the center blend after a sprint,
        // so the front cannot double back while the width still opens over three blocks.
        double needed = 1.5 * offset.dot(axis);
        double join = Math.min(length, Math.max(3, needed));
        if (travel >= join) return center;
        float blend = smooth((float) (travel / join));
        if (needed > length) return tip.lerp(origin.add(axis.scale(length)), blend);
        return center.add(offset.scale(1 - blend));
    }

    /** 浪头抵达终点的 tick（与第01轮前的气泡时序一致）。 */
    private int arrival() { return (int) CHARGE + (int) Math.ceil(length()); }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        long now = level.getGameTime();
        int elapsed = (int) (now - event.worldTick());
        if (elapsed >= arrival() + (int) RESIDUE) return false;
        if (elapsed < CHARGE) validateWand(level);
        if (elapsed < CHARGE || elapsed > arrival() || now == lastTick) return true;
        lastTick = now;
        Vec3 path = event.b().subtract(event.a());
        double length = path.length();
        if (length < 1e-3) return true;
        Vec3 axis = path.scale(1 / length);
        double travel = Math.min(elapsed - CHARGE, length);
        float open = opening(travel, length);
        if (launch == null && open < 1) return true;
        Vec3 at = front(event.a(), axis, travel, launch, length);
        float detail = ClientVisualBudget.detailScale(level, at);
        if (detail <= .5f) return true;
        // 浪头每 tick 2 颗气泡，抵达终点溅 8 颗；位置按实例与 tick 确定。
        int bubbles = elapsed == arrival() ? 8 : 2;
        if (detail <= .72f) bubbles /= 2;
        Random random = new Random(now ^ event.instance());
        Vec3 side = AncientFieldBrush.side(axis);
        for (int index = 0; index < bubbles; index++) {
            Vec3 point = at.add(side.scale((random.nextDouble() * 4 - 2) * open))
                    .add(0, (-.35 + .5 * random.nextDouble()) * open, 0);
            if (!AkaishiMagicParticles.allowLocal(level, point.x, point.y, point.z)) break;
            var mote = Minecraft.getInstance().particleEngine.createParticle(
                    AkaishiMagicParticles.options(event.spell().source(), event.spell().ink(), SpellCarrierForm.ORB, ink),
                    point.x, point.y, point.z, 0, .045, 0);
            if (mote != null) mote.setLifetime(12);
        }
        return true;
    }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (event == null) return;
        float partial = frame.partialTick();
        float age = (float) (level.getGameTime() - event.worldTick()) + partial;
        if (age < 0) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        boolean custom = ClientVisualShaders.available(ForbiddenVisualShaders.FRENZY_WAVE);
        double length = length();
        if (age >= (custom ? CHARGE + length + RESIDUE : 10 + Math.ceil(length))) return;
        PoseStack pose = frame.poseStack();
        Vec3 origin = event.a();
        if (age < CHARGE) {
            validateWand(level);
            if (wand == null) return;
            Vec3 tip = wand.sample(level, event, frame);
            if (tip == null) return;
            launch = tip;
        }
        if (launch == null && age - CHARGE < Math.min(3, length)) return;
        Vec3 outlet = launch == null ? origin : launch;
        Matrix4f view = new Matrix4f(pose.last().pose());
        pose.pushPose();
        try {
            pose.translate(origin.x - camera.x, origin.y - camera.y, origin.z - camera.z);
            var brush = new AncientFieldBrush(pose, buffers, ink, detail, frame.camera().rotation());
            if (!custom) {
                AncientActionRecipes.wave(brush, age, outlet.subtract(origin), event.b().subtract(origin));
                return;
            }
            float reveal = charge(brush, age, outlet.subtract(origin));
            if (reveal > 0) wave(buffers, view, camera, age, detail, length, reveal);
        } finally {
            pose.popPose();
        }
    }

    // ==================== 起手药剂球 ====================

    /** Both material paths dissolve the vial into the actual stationary crest before it starts moving. */
    static float charge(AncientFieldBrush brush, float age, Vec3 outlet) {
        if (age >= CHARGE) return 1;
        if (outlet == null) return 0;
        float distance = brush.pose.last().pose()
                .transformPosition((float) outlet.x, (float) outlet.y, (float) outlet.z, new Vector3f()).length();
        float scale = .46f + .54f * smooth((distance - 1.1f) / 1.6f);
        float grow = smooth(age / 2.6f);
        float reveal = smooth((age - 2.4f) / (CHARGE - 2.4f));
        float radius = (.115f + .135f * grow) * scale;
        float height = radius * (1 - .72f * reveal);
        float opacity = (.40f + .20f * scale) * (1 - reveal);
        if (opacity > .005f) {
            brush.orb(outlet, radius * (1 + .32f * reveal), height, age * .1f, opacity, brush.ink);
            for (int i = 0; i < 3; i++) {
                double angle = i * (Math.PI * 2 / 3) + age * .42;
                Vec3 glint = outlet.add(AncientFieldBrush.radial(angle, .8 * radius, .52 * height));
                brush.crystal(glint, radius * .18f, height * .26f, 0, i == 0 ? LIGHT : brush.rim, opacity);
            }
        }
        return reveal;
    }

    // ==================== 浪头 ====================

    private void wave(MultiBufferSource buffers, Matrix4f view, Vec3 camera, float age, float detail,
                      double length, float reveal) {
        if (length < .05) return;
        Vec3 a = event.a();
        Vec3 axis = event.b().subtract(a).scale(1 / length);
        Vec3 side = AncientFieldBrush.side(axis);
        Vec3 fwd = UP.cross(side).normalize();
        float run = Math.max(0, age - CHARGE);
        double travel = Math.min(length, run);
        float open = opening(travel, length);
        float collapse = Mth.clamp((float) (run - length) / COLLAPSE, 0, 1);
        float settle = Mth.clamp((float) (run - length) / RESIDUE, 0, 1);
        double seconds = ClientVisualClock.worldSeconds();
        Vec3 center = front(a, axis, travel, launch, length);

        // 1) 贴地残液（非加色）：紧随浪后 1.5 格；抵达后终点残液 16t 淡出。
        if (detail > .5f) {
            double back = ROW_GAP * 2 * (1 - collapse);
            double to = travel - back + .6 * collapse;
            double from = Math.max(0, travel - ROW_GAP * 2 - POOL);
            pool(buffers.getBuffer(material(ForbiddenVisualMaterials.FRENZY_POOL)), view, camera, a, axis, side,
                    from, to, .2f * (1 - settle), open);
        }
        if (collapse >= 1) return;

        // 2) 三层浪体（非加色），按相机一侧从远到近。
        float fade = reveal * (1 - smooth((collapse - .5f) * 2));
        VertexConsumer body = buffers.getBuffer(material(ForbiddenVisualMaterials.FRENZY_BODY));
        int rows = detail <= .5f ? 2 : 3;
        boolean cameraAhead = camera.subtract(center).dot(fwd) > 0;
        Vec3[] crest = null;
        for (int k = 0; k < rows; k++) {
            int row = cameraAhead ? rows - 1 - k : k;
            Vec3[] top = row(body, view, camera, center, side, fwd, row, open, collapse, seconds, detail, fade);
            if (row == 0) crest = top;
        }
        if (crest == null) return;

        // 3) 灰源光晕（加色，宽度随时间 ±8%）与浪尖亮线（加色）。
        if (detail > .5f) {
            Vec3[] halo = new Vec3[crest.length];
            for (int i = 0; i < crest.length; i++) halo[i] = crest[i].add(0, -.06, 0);
            float width = .55f * open * (1 + .08f * (float) Math.sin(seconds * 3));
            ribbon(buffers.getBuffer(material(ForbiddenVisualMaterials.FRENZY_HALO)), view, camera, halo, width, HALO,
                    .3f * fade);
        }
        ribbon(buffers.getBuffer(material(ForbiddenVisualMaterials.FRENZY_CREST)), view, camera, crest, .08f, LIGHT,
                .85f * fade);
    }

    /**
     * 一层前倾弧形浪：横向 across 段、竖向 rise 段的网格。
     * 浪头线 = 拱形高度 + sin(横向米数·1.6 + worldSeconds·4)·.12；顶部前卷 .35（崩落时加大并压低）。
     *
     * @return 浪尖一排点，供亮线与光晕使用
     */
    private Vec3[] row(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, Vec3 side, Vec3 fwd, int row,
                       float open, float collapse, double seconds, float detail, float fade) {
        int across = detail < .72f ? 10 : 16, rise = detail < .72f ? 3 : 5;
        float half = ROW_WIDTH[row] * .5f * (.135f + .865f * open);
        float alpha = ROW_ALPHA[row] * fade;
        Vec3 base = center.add(fwd.scale(-ROW_GAP * row * open));
        Vec3[][] grid = new Vec3[across + 1][rise + 1];
        for (int i = 0; i <= across; i++) {
            double x = (double) i / across * 2 - 1, meters = x * half;
            double crest = HEIGHT * ROW_HEIGHT[row] * open * (1 - .28 * x * x) * (1 - .8 * collapse)
                    + .12 * Math.sin(meters * 1.6 + seconds * 4) * (1 - collapse) * open;
            crest = Math.max(.08, crest + .16 * (1 - open));
            for (int j = 0; j <= rise; j++) {
                double v = (double) j / rise;
                double curl = (CURL + .9 * collapse) * Math.pow(v, 2.2) * (1 - .4 * x * x) + .12 * v;
                grid[i][j] = base.add(side.scale(meters))
                        .add(UP.scale(BOTTOM * open - .08 * (1 - open) + crest * v)).add(fwd.scale(curl * open));
            }
        }
        for (int i = 0; i < across; i++) {
            float e0 = edge(i, across), e1 = edge(i + 1, across);
            float u0 = (float) (((double) i / across * 2 - 1) * half);
            float u1 = (float) (((double) (i + 1) / across * 2 - 1) * half);
            for (int j = 0; j < rise; j++) {
                float v0 = (float) j / rise, v1 = (float) (j + 1) / rise;
                emit(out, view, camera, grid[i][j], u0, v0, ink, alpha * e0 * near(grid[i][j], camera));
                emit(out, view, camera, grid[i + 1][j], u1, v0, ink, alpha * e1 * near(grid[i + 1][j], camera));
                emit(out, view, camera, grid[i + 1][j + 1], u1, v1, ink, alpha * e1 * near(grid[i + 1][j + 1], camera));
                emit(out, view, camera, grid[i][j + 1], u0, v1, ink, alpha * e0 * near(grid[i][j + 1], camera));
            }
        }
        Vec3[] top = new Vec3[across + 1];
        for (int i = 0; i <= across; i++) top[i] = grid[i][rise];
        return top;
    }

    /** 贴地残液带：前沿（靠浪一侧）alpha 最高，向后淡到 0；两侧边缘淡出。宽 3.6。 */
    private void pool(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 a, Vec3 axis, Vec3 side,
                      double from, double to, float alpha, float open) {
        if (to - from < .05 || alpha <= .005f) return;
        float half = POOL_HALF * (.3f + .7f * open);
        float[] xs = {-1f, -.7f, .7f, 1f};
        float[] ws = {0f, 1f, 1f, 0f};
        int steps = 4;
        for (int k = 0; k < steps; k++) {
            double s0 = from + (to - from) * k / steps, s1 = from + (to - from) * (k + 1) / steps;
            Vec3 p0 = a.add(axis.scale(s0)).add(UP.scale(BOTTOM + .03));
            Vec3 p1 = a.add(axis.scale(s1)).add(UP.scale(BOTTOM + .03));
            float a0 = alpha * (float) ((s0 - from) / (to - from)), a1 = alpha * (float) ((s1 - from) / (to - from));
            float v0 = (float) (to - s0), v1 = (float) (to - s1);
            for (int c = 0; c < 3; c++) {
                float x0 = xs[c] * half, x1 = xs[c + 1] * half;
                emit(out, view, camera, p0.add(side.scale(x0)), x0, v0, ink, a0 * ws[c]);
                emit(out, view, camera, p0.add(side.scale(x1)), x1, v0, ink, a0 * ws[c + 1]);
                emit(out, view, camera, p1.add(side.scale(x1)), x1, v1, ink, a1 * ws[c + 1]);
                emit(out, view, camera, p1.add(side.scale(x0)), x0, v1, ink, a1 * ws[c]);
            }
        }
    }

    // ==================== 条带与工具 ====================

    /** 面向相机的条带；U = 沿线米数，V = 横向 0..1；远处不细于约 1 像素。 */
    private static void ribbon(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3[] points, float width, int rgb,
                               float alpha) {
        int n = points.length - 1;
        if (n < 1 || width <= .001f || alpha <= .005f) return;
        Vec3 previous = null, previousSide = null;
        float previousU = 0, previousAlpha = 0;
        double u = 0;
        for (int i = 0; i <= n; i++) {
            Vec3 point = points[i];
            Vec3 tangent = points[Math.min(i + 1, n)].subtract(points[Math.max(i - 1, 0)]);
            Vec3 s = tangent.cross(camera.subtract(point));
            if (s.lengthSqr() < 1e-10) s = tangent.cross(UP);
            if (s.lengthSqr() < 1e-10) s = new Vec3(1, 0, 0);
            s = s.normalize().scale(Math.max(width, MIN_ANGLE * point.distanceTo(camera)) / 2);
            if (i > 0) u += point.distanceTo(points[i - 1]);
            float a = alpha * edge(i, n) * near(point, camera);
            if (previous != null) {
                emit(out, view, camera, previous.subtract(previousSide), previousU, 0, rgb, previousAlpha);
                emit(out, view, camera, previous.add(previousSide), previousU, 1, rgb, previousAlpha);
                emit(out, view, camera, point.add(s), (float) u, 1, rgb, a);
                emit(out, view, camera, point.subtract(s), (float) u, 0, rgb, a);
            }
            previous = point;
            previousSide = s;
            previousU = (float) u;
            previousAlpha = a;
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

    /** 横向两端 22% 内淡出。 */
    private static float edge(int index, int count) {
        float x = (float) index / count * 2 - 1;
        return smooth((1 - Math.abs(x)) / .22f);
    }

    /** 离相机 .5–2 格淡入，避免浪体贴脸。 */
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
