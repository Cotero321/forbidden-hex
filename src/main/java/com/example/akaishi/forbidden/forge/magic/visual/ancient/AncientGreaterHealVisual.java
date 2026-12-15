package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

/**
 * IV06 大治愈术的读条视觉：读条蓄光 → 完成时升光与外推波前 / 打断时散去。
 * <p>
 * 只读服务端既有读条事件（{@code AncientStrikeFx.STRIKE} 签名的 BEGIN / UPDATE / END / STOP，
 * 同一实例号；p0 为进度、p1 为每 tick 进度），不改治疗、扣费、冷却或网络。
 * 被治疗者的 ARC-H 由 {@link AncientVitalVisual} 按每个实际回血的 HIT 绘制。
 */
final class AncientGreaterHealVisual implements AncientFxDirector.Effect {
    static final float HEAL_RADIUS = 4f, CORE_RADIUS = 1.2f;
    private static final int RELEASE_TICKS = 16, FADE_TICKS = 10, SILENCE_TICKS = 24;

    private enum Stage { WINDUP, RELEASE, FADE }

    private Stage stage = Stage.WINDUP;
    private AncientSpellFx last;
    private Vec3 anchor;
    private int ink;
    private long endTick;
    private float endProgress;
    private long lastTick = Long.MIN_VALUE;
    private boolean burst;

    @Override public void onEvent(ClientLevel level, AncientSpellFx event) {
        if (anchor == null) {
            anchor = event.a();
            ink = MagicInkTable.get(event.spell().ink()).rgb();
        }
        boolean terminal = event.phase() == AncientSpellFx.Phase.END || event.phase() == AncientSpellFx.Phase.STOP;
        if (stage != Stage.WINDUP) return;
        if (terminal) {
            boolean completed = event.phase() == AncientSpellFx.Phase.END;
            endProgress = completed ? 1 : last == null ? 0 : progress(event.worldTick());
            endTick = event.worldTick();
            stage = completed ? Stage.RELEASE : Stage.FADE;
            return;
        }
        last = event;
    }

    @Override public boolean fadeOnStop() { return true; }

    @Override public boolean tick(ClientLevel level) {
        long now = level.getGameTime();
        boolean fresh = lastTick != now;
        lastTick = now;
        return switch (stage) {
            case WINDUP -> {
                if (last == null || now - last.worldTick() > SILENCE_TICKS) yield false;
                if (fresh) rise(level, progress(now), now);
                yield true;
            }
            case RELEASE -> {
                if (fresh && !burst && now >= endTick) { burst = true; release(level); }
                yield now - endTick < RELEASE_TICKS;
            }
            case FADE -> now - endTick < FADE_TICKS;
        };
    }

    private float progress(float time) {
        if (last == null) return 0;
        return Mth.clamp(last.p0() + (time - last.worldTick()) * last.p1(), 0f, 1f);
    }

    private static float ringRadius(float progress) {
        return HEAL_RADIUS - (HEAL_RADIUS - CORE_RADIUS) * FxEnvelope.smooth(progress);
    }

    /** 读条期间沿收拢环上升并略向内收的光点；最低档省略（纯装饰）。 */
    private void rise(ClientLevel level, float progress, long now) {
        float detail = ClientVisualBudget.detailScale(level, anchor);
        int count = detail > .72f ? 2 : detail > .5f ? 1 : 0;
        double radius = ringRadius(progress) * .9;
        for (int index = 0; index < count; index++) {
            double angle = last.instance() * .618 + now * 2.39996 + index * Math.PI;
            Vec3 point = anchor.add(AncientFieldBrush.radial(angle, radius, .10));
            AkaishiMagicParticles.photon(level, ink, point.x, point.y, point.z,
                    -Math.cos(angle) * .025, .075 + .03 * progress, -Math.sin(angle) * .025, .12f, 1);
        }
    }

    /** 完成瞬间阵心向上的一束光点。 */
    private void release(ClientLevel level) {
        float detail = ClientVisualBudget.detailScale(level, anchor);
        if (detail <= .5f) return;
        int count = detail > .72f ? 10 : 5;
        for (int index = 0; index < count; index++) {
            double angle = index * 2.39996;
            double spread = .15 + .1 * (index % 3);
            AkaishiMagicParticles.photon(level, AncientFieldBrush.CORE, anchor.x + Math.cos(angle) * spread, anchor.y + .2,
                    anchor.z + Math.sin(angle) * spread, Math.cos(angle) * .02, .22 + .02 * (index % 4), Math.sin(angle) * .02, .14f, 1);
        }
    }

    @Override public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (anchor == null) return;
        float time = level.getGameTime() + frame.partialTick();
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, anchor);
        if (detail <= 0) return;
        var brush = new AncientFieldBrush(frame.poseStack(), buffers, ink, detail, frame.camera().rotation());
        Vec3 center = anchor.subtract(camera).add(0, .04, 0);
        switch (stage) {
            case WINDUP -> windup(brush, center, progress(time), 1f, 0f, brush.ink, brush.rim, true);
            case RELEASE -> release(brush, center, time - endTick);
            case FADE -> {
                float fraction = Mth.clamp((time - endTick) / FADE_TICKS, 0f, 1f);
                windup(brush, center, endProgress, .8f * (1 - FxEnvelope.smooth(fraction)), .25f * FxEnvelope.smooth(fraction),
                        brush.shade, brush.shade, false);
            }
        }
    }

    /**
     * 读条法阵。{@code spread} 让打断时的法阵略微外散；{@code charge} 控制阵心光柱（仅读条中）。
     */
    private static void windup(AncientFieldBrush brush, Vec3 center, float progress, float alpha, float spread,
                               int ringRgb, int markRgb, boolean charge) {
        if (alpha <= 0) return;
        float radius = ringRadius(progress) * (1 + spread);
        float boundary = Math.min(1, progress * 4);
        brush.ring(center, HEAL_RADIUS, .04f, .3f * alpha * boundary, markRgb);
        brush.ring(center, radius, .08f, .78f * alpha, ringRgb);
        for (int layer = 0; layer < 3; layer++) {
            float written = FxEnvelope.smooth(progress * 3 - layer);
            if (written <= 0) break;
            float size = radius * (.78f - .20f * layer);
            Vec3 plane = center.add(0, .015 * (layer + 1), 0);
            float spin = (layer % 2 == 0 ? 1 : -1) * progress * 48 + layer * 60;
            brush.arc(plane, AncientFieldBrush.UP, size, .052f, spin, 360 * written, .82f * alpha, markRgb);
            if (brush.detail <= .5f) continue;
            int marks = 4 + layer * 2;
            for (int index = 0; index < marks * written; index++) {
                double angle = Math.toRadians(spin + index * 360d / marks);
                brush.groundMark(plane.add(AncientFieldBrush.radial(angle, size * .87, 0)), .075f, layer * 3 + index,
                        written * .66f * alpha);
            }
        }
        groundDisc(brush, center.add(0, .06, 0), .35f + .25f * progress, .5f * progress * alpha, ringRgb);
        if (charge && progress > .35f) {
            float grown = FxEnvelope.smooth((progress - .35f) / .65f);
            // 半径需宽于玩家身体（约 0.3），高度超过头顶，第三人称从背后也能看到身体两侧和头顶的蓄光；
            // 躯干高度内压低透明度，避免读条末段施法者整个发白（用户 2026-11-25 选定折中）。
            chargeColumn(brush, center, .2f + .16f * grown, 2.6f * grown, .3f * grown * alpha, AncientFieldBrush.CORE);
        }
    }

    private static void release(AncientFieldBrush brush, Vec3 center, float age) {
        if (age < 0) return;
        float total = RELEASE_TICKS;
        float fade = 1 - FxEnvelope.smooth(Mth.clamp(age / 6f, 0f, 1f));
        windup(brush, center, 1, fade, 0, brush.ink, brush.rim, false);
        groundDisc(brush, center.add(0, .07, 0), .9f, .8f * FxEnvelope.pop(age, 1, 6), AncientFieldBrush.CORE);
        float rise = FxEnvelope.smooth(Mth.clamp(age / 4f, 0f, 1f));
        // 释放光柱：细、半透明、约 9 tick 内收完，避免整根盖住施法者；波前与落环才是主角。
        float thin = 1 - .7f * FxEnvelope.smooth(Mth.clamp(age / 9f, 0f, 1f));
        column(brush, center, .3f * thin, 2.0f + 1.6f * rise, .32f * FxEnvelope.pop(age, 1.5f, 7.5f), AncientFieldBrush.CORE);
        float travel = FxEnvelope.smooth(Mth.clamp(age / 8f, 0f, 1f));
        float front = CORE_RADIUS + (HEAL_RADIUS - CORE_RADIUS) * travel;
        float frontAlpha = .78f * (1 - FxEnvelope.smooth(Mth.clamp((age - 6) / (total - 6), 0f, 1f)));
        brush.ring(center.add(0, .03, 0), front, .14f, frontAlpha, brush.rim);
        brush.ring(center.add(0, .025, 0), front - .14f, .05f, frontAlpha * .6f, brush.ink);
    }

    private static void groundDisc(AncientFieldBrush brush, Vec3 center, float radius, float alpha, int rgb) {
        if (alpha <= 0 || radius <= 0) return;
        Matrix4f ground = new Matrix4f(brush.pose.last().pose()).translate((float) center.x, (float) center.y, (float) center.z)
                .rotateX((float) (-Math.PI / 2));
        EnergyGeometry.disc(brush.buffers.getBuffer(EnergyGeometry.energyType()), ground, radius, brush.segments, alpha, 0,
                red(rgb), green(rgb), blue(rgb));
    }

    /** 竖直光柱；镜头位于柱内时省略，避免第一人称整屏染色。 */
    private static void column(AncientFieldBrush brush, Vec3 center, float radius, float height, float alpha, int rgb) {
        if (alpha <= 0 || height <= 0 || radius <= 0) return;
        if (Math.sqrt(center.x * center.x + center.z * center.z) < radius + .4) return;
        brush.pose.pushPose();
        brush.pose.translate(center.x, center.y, center.z);
        EnergyGeometry.cylinder(brush.buffers.getBuffer(EnergyGeometry.energyType()), brush.pose, radius, 0, height,
                brush.segments, alpha, alpha * .4f, red(rgb), green(rgb), blue(rgb));
        brush.pose.popPose();
    }

    /**
     * 读条光柱的高度分段（距脚底，格）：脚边接地、躯干与头部压暗、头顶以上过渡到亮段。
     * 03a 以 1.55 起过渡时头部（约 1.5–1.8）被染白，03b 将过渡整体移到玩家身高 1.8 之上。
     */
    private static final float FOOT_TOP = .3f, BODY_TOP = 1.85f, HEAD_TOP = 2.2f;
    private static final float FOOT_ALPHA = .5f, BODY_ALPHA = .22f, CROWN_ALPHA = .85f, TIP_ALPHA = .1f;
    /** 1.3/1.45 位于躯干平段（系数恒 0.22），原版插值不变；仅供光影下头部以上压暗的平滑起点。 */
    private static final float[] CHARGE_STOPS = {FOOT_TOP, 1.3f, 1.45f, BODY_TOP, 2.0f, 2.1f, HEAD_TOP};
    /** 03d：光影包实际启用时，头部（约 1.45 格）高度侧壁的透明度系数；原版/未知状态为 1。 */
    private static final float SHADER_UPPER = .35f, SHADER_FADE_FROM = 1.3f, SHADER_FADE_TO = 1.45f;
    /**
     * 03e：头顶以上（{@code SHADER_RECOVER_FROM} 起，{@link #HEAD_TOP} 处满）恢复为 1，保留 03c 的白色光冠。
     * 光影包下低透明度发光面呈压暗灰色（03c/03d 实拍），03d 把光冠一并压到约 0.3 成暗灰烟柱；
     * 此处只压头部、在头顶上方短距离恢复，使落入灰区的过渡带尽量薄。
     */
    private static final float SHADER_RECOVER_FROM = 2.0f;

    static float shaderScale(float y, boolean shaded) {
        if (!shaded) return 1f;
        float down = Mth.lerp(FxEnvelope.smooth(Mth.clamp((y - SHADER_FADE_FROM) / (SHADER_FADE_TO - SHADER_FADE_FROM), 0f, 1f)), 1f, SHADER_UPPER);
        return Mth.lerp(FxEnvelope.smooth(Mth.clamp((y - SHADER_RECOVER_FROM) / (HEAD_TOP - SHADER_RECOVER_FROM), 0f, 1f)), down, 1f);
    }
    /** 顶盖在柱高越过 {@link #HEAD_TOP} 后的淡入距离（格）；满高 2.6 时恢复第02轮顶盖亮度。 */
    private static final float CAP_FADE = .4f;

    /** 读条光柱在高度 {@code y} 的透明度系数；分段之间线性/平滑插值，没有亮度断层。 */
    static float chargeProfile(float y, float height) {
        if (y >= HEAD_TOP) {
            float above = Mth.clamp((y - HEAD_TOP) / Math.max(.01f, height - HEAD_TOP), 0f, 1f);
            return Mth.lerp(above, CROWN_ALPHA, TIP_ALPHA);
        }
        if (y > BODY_TOP) return Mth.lerp(FxEnvelope.smooth(Mth.clamp((y - BODY_TOP) / (HEAD_TOP - BODY_TOP), 0f, 1f)), BODY_ALPHA, CROWN_ALPHA);
        if (y < FOOT_TOP) return Mth.lerp(Mth.clamp(y / FOOT_TOP, 0f, 1f), FOOT_ALPHA, BODY_ALPHA);
        return BODY_ALPHA;
    }

    /**
     * 读条蓄光柱：外径与总高同原 {@link #column}，侧面按 {@link #chargeProfile} 沿高度分段着色，
     * 施法者躯干段保持可辨、头顶以上保留亮段向上淡出；顶盖随所在高度的系数缩放。镜头在柱内时省略。
     */
    private static void chargeColumn(AncientFieldBrush brush, Vec3 center, float radius, float height, float alpha, int rgb) {
        if (alpha <= 0 || height <= 0 || radius <= 0) return;
        if (Math.sqrt(center.x * center.x + center.z * center.z) < radius + .4) return;
        float r = red(rgb), g = green(rgb), b = blue(rgb);
        // 光影包下半透明发光侧壁呈去饱和灰膜（03c 实拍），只在 ACTIVE 时压暗头部以上；判定复用统一兼容入口。
        boolean shaded = !PostComposite.inScope() && ClientShaderCompatibility.state() == ShaderCompatibility.State.ACTIVE;
        float[] levels = new float[CHARGE_STOPS.length + 2];
        int count = 0;
        levels[count++] = 0;
        for (float stop : CHARGE_STOPS) if (stop < height) levels[count++] = stop;
        levels[count++] = height;
        brush.pose.pushPose();
        brush.pose.translate(center.x, center.y, center.z);
        VertexConsumer consumer = brush.buffers.getBuffer(EnergyGeometry.energyType());
        Matrix4f matrix = brush.pose.last().pose();
        int segments = brush.segments;
        for (int band = 0; band + 1 < count; band++) {
            float y0 = levels[band], y1 = levels[band + 1];
            float a0 = alpha * chargeProfile(y0, height) * shaderScale(y0, shaded);
            float a1 = alpha * chargeProfile(y1, height) * shaderScale(y1, shaded);
            float v0 = y0 / height, v1 = y1 / height;
            for (int i = 0; i < segments; i++) {
                double t0 = Math.PI * 2d / segments * i, t1 = Math.PI * 2d / segments * (i + 1);
                float x0 = (float) Math.cos(t0) * radius, z0 = (float) Math.sin(t0) * radius;
                float x1 = (float) Math.cos(t1) * radius, z1 = (float) Math.sin(t1) * radius;
                EnergyGeometry.vertex(consumer, matrix, x0, y0, z0, 0f, v0, r, g, b, a0);
                EnergyGeometry.vertex(consumer, matrix, x1, y0, z1, 1f, v0, r, g, b, a0);
                EnergyGeometry.vertex(consumer, matrix, x1, y1, z1, 1f, v1, r, g, b, a1);
                EnergyGeometry.vertex(consumer, matrix, x0, y1, z0, 0f, v1, r, g, b, a1);
            }
        }
        // 03c：柱顶未越过亮段峰值（头顶以上）前不画顶盖，越过后 0.4 格内淡入；03b 在头顶高度画盖，光影下成灰盘。
        float cap = FxEnvelope.smooth(Mth.clamp((height - HEAD_TOP) / CAP_FADE, 0f, 1f));
        if (cap <= 0) { brush.pose.popPose(); return; }
        brush.pose.pushPose();
        brush.pose.translate(0f, height, 0f);
        brush.pose.mulPose(Axis.XP.rotationDegrees(-90f));
        EnergyGeometry.disc(consumer, brush.pose.last().pose(), radius, segments, alpha * .4f * cap * shaderScale(height, shaded), 0f, r, g, b);
        brush.pose.popPose();
        brush.pose.popPose();
    }

    static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    static float blue(int rgb) { return (rgb & 255) / 255f; }
}
