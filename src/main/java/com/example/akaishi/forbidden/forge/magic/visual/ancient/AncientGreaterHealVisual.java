package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

/**
 * IV06 大治愈术的读条视觉：读条蓄光 → 完成时升光与外推波前 / 打断时散去。
 * <p>
 * 只读服务端既有读条事件（{@code AncientStrikeFx.STRIKE} 签名的 BEGIN / UPDATE / END / STOP，
 * 同一实例号；p0 为进度、p1 为每 tick 进度），不改治疗、扣费、冷却或网络。
 * 被治疗者的 ARC-H 由 {@link AncientVitalVisual} 按每个实际回血的 HIT 绘制。
 */
final class AncientGreaterHealVisual implements AncientFxDirector.GraphEffect {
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

    /** 完成瞬间阵心向上的一束光点：UE5 曜阳裁决大片已加载时交由声明式层接管。 */
    private void release(ClientLevel level) {
        if (AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_SOLAR_JUDGEMENT)) return;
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

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (anchor == null) return;
        float time = level.getGameTime() + frame.partialTick();
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, anchor);
        if (detail <= 0) return;
        Vec3 center = anchor.subtract(camera).add(0, .04, 0);
        Matrix4f base = new Matrix4f(frame.poseStack().last().pose());
        pass.facets(out -> {
            switch (stage) {
                case WINDUP -> windup(out, base, center, progress(time), 1f, 0f, ink, photon(ink), true, detail);
                case RELEASE -> release(out, base, center, time - endTick, ink, photon(ink), detail);
                case FADE -> {
                    float fraction = Mth.clamp((time - endTick) / FADE_TICKS, 0f, 1f);
                    int shade = shade(ink);
                    windup(out, base, center, endProgress, .8f * (1 - FxEnvelope.smooth(fraction)),
                            .25f * FxEnvelope.smooth(fraction), shade, shade, false, detail);
                }
            }
        });
    }

    /**
     * 读条法阵。{@code spread} 让打断时的法阵略微外散；{@code charge} 控制阵心光柱（仅读条中）。
     */
    private static void windup(EnergyGeometry.Sink out, Matrix4f base, Vec3 center, float progress, float alpha,
                               float spread, int ringRgb, int markRgb, boolean charge, float detail) {
        if (alpha <= 0) return;
        float radius = ringRadius(progress) * (1 + spread);
        float boundary = Math.min(1, progress * 4);
        Matrix4f local = new Matrix4f(base).translate((float) center.x, (float) center.y, (float) center.z);
        AncientBloom.lotus(AncientInlay.local(out, local, detail), radius, progress, alpha, spread);
        ring(out, base, center, HEAL_RADIUS, .04f, .3f * alpha * boundary, markRgb, detail);
        ring(out, base, center, radius, .08f, .78f * alpha, ringRgb, detail);
        for (int layer = 0; layer < 3; layer++) {
            float written = FxEnvelope.smooth(progress * 3 - layer);
            if (written <= 0) break;
            float size = radius * (.78f - .20f * layer);
            Vec3 plane = center.add(0, .015 * (layer + 1), 0);
            float spin = (layer % 2 == 0 ? 1 : -1) * progress * 48 + layer * 60;
            arc(out, base, plane, AncientFieldBrush.UP, size, .052f, spin, 360 * written, .82f * alpha, markRgb, detail);
            if (detail <= .5f) continue;
            int marks = 4 + layer * 2;
            for (int index = 0; index < marks * written; index++) {
                double angle = Math.toRadians(spin + index * 360d / marks);
                ring(out, base, plane.add(AncientFieldBrush.radial(angle, size * .87, .002)), .075f, .012f,
                        written * .22f * alpha, markRgb, detail);
            }
        }
        groundDisc(out, base, center.add(0, .06, 0), .35f + .25f * progress, .5f * progress * alpha, ringRgb, detail);
        if (charge && progress > .35f) {
            float grown = FxEnvelope.smooth((progress - .35f) / .65f);
            // 半径需宽于玩家身体（约 0.3），高度超过头顶，第三人称从背后也能看到身体两侧和头顶的蓄光；
            // 躯干高度内压低透明度，避免读条末段施法者整个发白（用户 2026-11-25 选定折中）。
            chargeColumn(out, base, center, .2f + .16f * grown, 2.6f * grown,
                    .3f * grown * alpha, AncientFieldBrush.CORE, detail);
        }
    }

    private static void release(EnergyGeometry.Sink out, Matrix4f base, Vec3 center, float age,
                                int ink, int rim, float detail) {
        if (age < 0) return;
        float total = RELEASE_TICKS;
        float fade = 1 - FxEnvelope.smooth(Mth.clamp(age / 6f, 0f, 1f));
        windup(out, base, center, 1, fade, 0, ink, rim, false, detail);
        groundDisc(out, base, center.add(0, .07, 0), .9f, .8f * FxEnvelope.pop(age, 1, 6), AncientFieldBrush.CORE, detail);
        float rise = FxEnvelope.smooth(Mth.clamp(age / 4f, 0f, 1f));
        // 释放光柱：细、半透明、约 9 tick 内收完，避免整根盖住施法者；波前与落环才是主角。
        float thin = 1 - .7f * FxEnvelope.smooth(Mth.clamp(age / 9f, 0f, 1f));
        column(out, base, center, .3f * thin, 2.0f + 1.6f * rise,
                .32f * FxEnvelope.pop(age, 1.5f, 7.5f), AncientFieldBrush.CORE, detail);
        float travel = FxEnvelope.smooth(Mth.clamp(age / 8f, 0f, 1f));
        float front = CORE_RADIUS + (HEAL_RADIUS - CORE_RADIUS) * travel;
        float frontAlpha = .78f * (1 - FxEnvelope.smooth(Mth.clamp((age - 6) / (total - 6), 0f, 1f)));
        Matrix4f local = new Matrix4f(base).translate((float) center.x, (float) center.y, (float) center.z);
        AncientBloom.blossom(AncientInlay.local(out, local, detail), front, age, frontAlpha);
        ring(out, base, center.add(0, .03, 0), front, .14f, frontAlpha, rim, detail);
        ring(out, base, center.add(0, .025, 0), front - .14f, .05f, frontAlpha * .6f, ink, detail);
    }

    private static void groundDisc(EnergyGeometry.Sink out, Matrix4f base, Vec3 center, float radius,
                                   float alpha, int rgb, float detail) {
        if (alpha <= 0 || radius <= 0) return;
        Matrix4f ground = new Matrix4f(base).translate((float) center.x, (float) center.y, (float) center.z)
                .rotateX((float) (-Math.PI / 2));
        EnergyGeometry.disc(out, ground, radius, detail > .72f ? 32 : detail > .5f ? 20 : 12, alpha, 0,
                red(rgb), green(rgb), blue(rgb));
    }

    private static void column(EnergyGeometry.Sink out, Matrix4f base, Vec3 center, float radius,
                               float height, float alpha, int rgb, float detail) {
        if (alpha <= 0 || height <= 0 || radius <= 0) return;
        if (Math.sqrt(center.x * center.x + center.z * center.z) < radius + .4) return;
        verticalCylinder(out, base, center, radius, height, alpha, rgb,
                detail > .72f ? 32 : detail > .5f ? 20 : 12);
    }

    private static final float FOOT_TOP = .3f, BODY_TOP = 1.85f, HEAD_TOP = 2.2f;
    private static final float FOOT_ALPHA = .5f, BODY_ALPHA = .22f, CROWN_ALPHA = .85f, TIP_ALPHA = .1f;
    private static final float[] CHARGE_STOPS = {FOOT_TOP, 1.3f, 1.45f, BODY_TOP, 2.0f, 2.1f, HEAD_TOP};
    private static final float CAP_FADE = .4f;

    static float chargeProfile(float y, float height) {
        if (y >= HEAD_TOP) {
            float above = Mth.clamp((y - HEAD_TOP) / Math.max(.01f, height - HEAD_TOP), 0f, 1f);
            return Mth.lerp(above, CROWN_ALPHA, TIP_ALPHA);
        }
        if (y > BODY_TOP) return Mth.lerp(FxEnvelope.smooth(Mth.clamp((y - BODY_TOP) /
                (HEAD_TOP - BODY_TOP), 0f, 1f)), BODY_ALPHA, CROWN_ALPHA);
        if (y < FOOT_TOP) return Mth.lerp(Mth.clamp(y / FOOT_TOP, 0f, 1f), FOOT_ALPHA, BODY_ALPHA);
        return BODY_ALPHA;
    }

    private static void chargeColumn(EnergyGeometry.Sink out, Matrix4f base, Vec3 center, float radius,
                                     float height, float alpha, int rgb, float detail) {
        if (alpha <= 0 || height <= 0 || radius <= 0) return;
        if (Math.sqrt(center.x * center.x + center.z * center.z) < radius + .4) return;
        float r = red(rgb), g = green(rgb), b = blue(rgb);
        float[] levels = new float[CHARGE_STOPS.length + 2];
        int count = 0;
        levels[count++] = 0;
        for (float stop : CHARGE_STOPS) if (stop < height) levels[count++] = stop;
        levels[count++] = height;
        Matrix4f matrix = new Matrix4f(base).translate((float) center.x, (float) center.y, (float) center.z);
        int segments = detail > .72f ? 32 : detail > .5f ? 20 : 12;
        for (int band = 0; band + 1 < count; band++) {
            float y0 = levels[band], y1 = levels[band + 1];
            float a0 = alpha * chargeProfile(y0, height), a1 = alpha * chargeProfile(y1, height);
            float v0 = y0 / height, v1 = y1 / height;
            for (int i = 0; i < segments; i++) {
                double t0 = Math.PI * 2d / segments * i, t1 = Math.PI * 2d / segments * (i + 1);
                float x0 = (float) Math.cos(t0) * radius, z0 = (float) Math.sin(t0) * radius;
                float x1 = (float) Math.cos(t1) * radius, z1 = (float) Math.sin(t1) * radius;
                EnergyGeometry.vertex(out, matrix, x0, y0, z0, 0f, v0, r, g, b, a0);
                EnergyGeometry.vertex(out, matrix, x1, y0, z1, 1f, v0, r, g, b, a0);
                EnergyGeometry.vertex(out, matrix, x1, y1, z1, 1f, v1, r, g, b, a1);
                EnergyGeometry.vertex(out, matrix, x0, y1, z0, 0f, v1, r, g, b, a1);
            }
        }
        float cap = FxEnvelope.smooth(Mth.clamp((height - HEAD_TOP) / CAP_FADE, 0f, 1f));
        if (cap > 0) {
            Matrix4f top = new Matrix4f(matrix).translate(0, height, 0).rotateX((float) (-Math.PI / 2));
            EnergyGeometry.disc(out, top, radius, segments, alpha * .4f * cap, 0f, r, g, b);
        }
    }

    private static void verticalCylinder(EnergyGeometry.Sink out, Matrix4f base, Vec3 center, float radius,
                                         float height, float alpha, int rgb, int segments) {
        Matrix4f matrix = new Matrix4f(base).translate((float) center.x, (float) center.y, (float) center.z);
        float r = red(rgb), g = green(rgb), b = blue(rgb);
        for (int i = 0; i < segments; i++) {
            double a0 = i * Math.PI * 2 / segments, a1 = (i + 1) * Math.PI * 2 / segments;
            float x0 = (float) Math.cos(a0) * radius, z0 = (float) Math.sin(a0) * radius;
            float x1 = (float) Math.cos(a1) * radius, z1 = (float) Math.sin(a1) * radius;
            EnergyGeometry.vertex(out, matrix, x0, 0, z0, 0, 0, r, g, b, alpha);
            EnergyGeometry.vertex(out, matrix, x1, 0, z1, 1, 0, r, g, b, alpha);
            EnergyGeometry.vertex(out, matrix, x1, height, z1, 1, 1, r, g, b, alpha * .4f);
            EnergyGeometry.vertex(out, matrix, x0, height, z0, 0, 1, r, g, b, alpha * .4f);
        }
    }

    private static void ring(EnergyGeometry.Sink out, Matrix4f base, Vec3 center, float radius, float width,
                             float alpha, int rgb, float detail) {
        if (radius <= 0 || width <= 0 || alpha <= .005f) return;
        Matrix4f matrix = new Matrix4f(base).translate((float) center.x, (float) center.y, (float) center.z)
                .rotateX((float) (-Math.PI / 2));
        EnergyGeometry.ringBand(out, matrix, Math.max(0, radius - width), radius,
                detail > .72f ? 32 : detail > .5f ? 20 : 12, 0, 360, alpha * .54f, alpha,
                red(rgb), green(rgb), blue(rgb));
    }

    private static void arc(EnergyGeometry.Sink out, Matrix4f base, Vec3 center, Vec3 normal, float radius,
                            float width, float start, float span, float alpha, int rgb, float detail) {
        if (radius <= 0 || width <= 0 || alpha <= .005f || normal.lengthSqr() < 1e-8) return;
        Matrix4f matrix = new Matrix4f(base).translate((float) center.x, (float) center.y, (float) center.z)
                .rotate(new org.joml.Quaternionf().rotationTo(0, 0, 1,
                        (float) normal.x, (float) normal.y, (float) normal.z));
        EnergyGeometry.ringBand(out, matrix, Math.max(0, radius - width), radius,
                detail > .72f ? 32 : detail > .5f ? 20 : 12, start, span, alpha, alpha * .85f,
                red(rgb), green(rgb), blue(rgb));
    }

    private static int photon(int rgb) {
        return AkaishiMagicParticles.photonRgb(rgb);
    }

    private static int shade(int rgb) {
        return ((int) ((rgb >> 16 & 255) * .55f) << 16)
                | ((int) ((rgb >> 8 & 255) * .55f) << 8) | (int) ((rgb & 255) * .55f);
    }

    static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    static float blue(int rgb) { return (rgb & 255) / 255f; }
}
