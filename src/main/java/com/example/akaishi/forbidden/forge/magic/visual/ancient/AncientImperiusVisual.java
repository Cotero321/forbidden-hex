package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * IV11 魂魄出窍：抽魂 → 系线 → 操偶。由 {@link AncientStatusVisuals} 的 IMPERIUS 分支委托。
 * 规格：协作资料 visual/魂魄出窍_02/特效规格.md。
 * <ul>
 *   <li>visual 实例（p1=0，广播）：脚下星环、魂焰、头顶操偶十字架与 4 根提线。</li>
 *   <li>tether 实例（p1=1，仅施法者）：杖尖到十字架的双股螺旋魂丝。</li>
 * </ul>
 * p0 &gt; 0 时为服务端发包时刻的剩余控制 tick，用于到期预警；p0 = 0 时不预警。
 * 着色器不可用时材质自动回退原版自发光，几何另画“芯 + 晕”两层保证层次。
 */
final class AncientImperiusVisual {
    static final int INK = 0x7A6FE8;
    private static final int SOUL_WHITE = 0xE6E0FF;
    private static final int WHITE = 0xFFFFFF;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final String GLYPHS = "*+<>^#";
    private static final int STAR_CELLS = 24;
    private static final float WARNING = 20;
    private static final int BEAT = 8;
    // 第02轮复看：提线/横杆在 6–8 m 不足 1 像素。按距离设最小宽度（单位：米/米）。
    private static final float MIN_THREAD = .0060f, MIN_BAR = .0065f, MIN_STRING = .0042f;

    private AncientImperiusVisual() { }

    private interface Path { Vec3 at(double t); }
    private interface Shade { float at(double t); }

    private record Body(Vec3 feet, float height, float width, Vec3 forward, Vec3 right, float scale) {
        static Body of(LivingEntity target, float partial) {
            float yaw = Mth.rotLerp(partial, target.yBodyRotO, target.yBodyRot) * Mth.DEG_TO_RAD;
            Vec3 forward = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
            Vec3 right = new Vec3(-forward.z, 0, forward.x);
            return new Body(target.getPosition(partial), Mth.clamp(target.getBbHeight(), .45f, 3f), target.getBbWidth(),
                    forward, right, Mth.clamp(target.getBbWidth() / .6f, .8f, 1.6f));
        }

        Vec3 at(double up, double side, double ahead) {
            return feet.add(0, height * up, 0).add(right.scale(width * side)).add(forward.scale(width * ahead));
        }

        Vec3 cross(double now) {
            return feet.add(0, height + .55 * scale + .05 * Math.sin(now / 10), 0);
        }
    }

    private record Ctx(PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers, Vec3 camera, double now,
                       float age, float alpha, float stop, float detail, float remaining, boolean custom) {
        boolean warning() { return remaining <= WARNING; }
        float beat() { return (float) (((now % BEAT) + BEAT) % BEAT / BEAT); }
        VertexConsumer energy() { return buffers.getBuffer(EnergyGeometry.energyType()); }
        VertexConsumer material(ResourceLocation id) {
            return custom ? buffers.getBuffer(EnergyRenderTypes.material(id, EnergyGeometry.WHITE)) : energy();
        }
        Matrix4f view() { return frame.poseStack().last().pose(); }
    }

    static void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers,
                       AncientSpellFx event, LivingEntity target, double now, float age, float alpha, boolean stopping,
                       float detail) {
        if (target == null || !target.isAlive() || detail <= 0 || alpha <= 0) return;
        float partial = frame.partialTick();
        Vec3 camera = frame.camera().getPosition();
        Vec3 outlet = null;
        if (event.p1() != 0) {
            var owner = Minecraft.getInstance().player;
            if (owner == null || owner.getId() != event.casterId()) return;
            outlet = FxAnchor.outlet(level, owner, event.hand(), frame.poseStack(), frame.projection(), camera, partial);
        }
        float remaining = event.p0() > 0 ? event.p0() - (float) (now - event.worldTick()) : Float.MAX_VALUE;
        var ctx = new Ctx(frame, buffers, camera, now, age, alpha, stopping ? Mth.clamp(1 - alpha, 0, 1) : 0, detail,
                remaining, ClientVisualShaders.available(ForbiddenVisualShaders.SOUL_THREAD));
        Body body = Body.of(target, partial);
        if (outlet != null) {
            thread(ctx, outlet, body.cross(now));
            return;
        }
        ring(ctx, body);
        // 预算 ≤ .5：只留星环、十字架与魂丝（规格第 7 节）。
        if (detail > .5f) flame(ctx, body);
        puppet(ctx, body);
    }

    /** STOP 到达时调用一次：正常断线散出星色光点，受控者死亡则散暗色烟尘。 */
    static void onStop(ClientLevel level, AncientSpellFx event) {
        if (event.p1() != 0 || !(level.getEntity(event.targetId()) instanceof LivingEntity target)) return;
        Body body = Body.of(target, 1);
        Vec3 cross = body.cross(level.getGameTime());
        if (ClientVisualBudget.detailScale(level, cross) <= .5f) return;
        if (!target.isAlive() || target.isDeadOrDying()) {
            Vec3 head = body.at(1, 0, 0);
            for (int index = 0; index < 3; index++) {
                if (!AkaishiMagicParticles.allowLocal(level, head.x, head.y, head.z)) break;
                double angle = index * 2.1 + event.instance();
                level.addParticle(ParticleTypes.SMOKE, head.x + .1 * Math.cos(angle), head.y + .05 * index,
                        head.z + .1 * Math.sin(angle), .02 * Math.cos(angle), .04, .02 * Math.sin(angle));
            }
            return;
        }
        for (int index = 0; index < 6; index++) {
            double angle = Math.PI * index / 3 + event.instance();
            AkaishiMagicParticles.photon(level, INK, cross.x, cross.y, cross.z,
                    .07 * Math.cos(angle), .03, .07 * Math.sin(angle), .07f, 1);
        }
    }

    // ==================== 魂丝（仅施法者） ====================

    private static void thread(Ctx c, Vec3 start, Vec3 end) {
        double length = start.distanceTo(end);
        if (length < .1 || length > 48) return;
        float grow = smooth(c.age() / 4f);
        double reach = Math.min(grow, 1 - c.stop());
        if (reach <= .001) return;
        Vec3 axis = end.subtract(start).normalize();
        Vec3 n1 = axis.cross(Math.abs(axis.y) > .94 ? new Vec3(1, 0, 0) : UP).normalize();
        Vec3 n2 = axis.cross(n1);
        double droop = Math.min(.35, length * .06);
        int steps = Mth.clamp(Mth.ceil(length / .25), 8, 40);
        boolean twin = c.detail() > .72f;
        double radius = twin ? .025 : 0;
        float front = c.beat() / .6f;
        double spin = .35 * c.now() / 20;
        VertexConsumer out = c.material(ForbiddenVisualMaterials.IMPERIUS_THREAD);
        for (int strand = 0; strand < (twin ? 2 : 1); strand++) {
            double phase = strand * Math.PI;
            Path path = t -> {
                Vec3 base = start.lerp(end, t).subtract(0, droop * 4 * t * (1 - t), 0);
                double theta = 2 * Math.PI * (2.2 * length * t - spin) + phase;
                double taper = radius * Math.sqrt(Math.max(0, Math.sin(Math.PI * t)));
                return base.add(n1.scale(taper * Math.cos(theta))).add(n2.scale(taper * Math.sin(theta)));
            };
            strand(c, out, path, steps, 0, reach, .03f, MIN_THREAD, INK,
                    t -> c.alpha() * (.72f + .28f * (float) t),
                    t -> (grow < 1 ? gauss(t, reach, .05) : 0) + (front <= 1 ? .8f * gauss(t, front, .08) : 0));
        }
    }

    // ==================== 脚下星环 ====================

    private static void ring(Ctx c, Body body) {
        float appear = smooth((c.age() - 2) / 4f);
        if (appear <= 0) return;
        float base = Math.max(body.width() * .5f + .3f, .56f);
        float radius = base * Mth.lerp(smooth((c.age() - 6) / 6f), 1.3f, 1f) * (1 + .15f * c.stop());
        float alpha = appear * c.alpha();
        float spin = (float) (c.now() / 20 * 12);
        int lit = c.warning() ? Mth.clamp(Mth.ceil(c.remaining() / WARNING * 6), 0, 6) : 6;
        PoseStack pose = c.frame().poseStack();
        pose.pushPose();
        Vec3 at = body.feet().add(0, .045, 0).subtract(c.camera());
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.XP.rotationDegrees(90));
        Matrix4f matrix = pose.last().pose();
        VertexConsumer out = c.material(ForbiddenVisualMaterials.IMPERIUS_RING);
        for (int segment = 0; segment < lit; segment++) {
            boolean dashed = c.warning();
            float start = spin + segment * 60 + (dashed ? 5 : 0), span = dashed ? 50 : 60;
            if (c.custom()) {
                starBand(out, matrix, radius - .09f, radius + .04f, start, span, INK, alpha);
            } else {
                EnergyGeometry.ringBand(out, matrix, radius - .05f, radius, 12, start, span, alpha * .54f, alpha,
                        red(INK), green(INK), blue(INK));
                EnergyGeometry.ringBand(out, matrix, radius - .09f, radius + .04f, 12, start, span, alpha * .16f,
                        alpha * .04f, red(INK), green(INK), blue(INK));
            }
        }
        if (c.detail() > .72f) {
            VertexConsumer glyphs = c.energy();
            for (int index = 0; index < GLYPHS.length(); index++) {
                float on = smooth((c.age() - 6 - index) / 1.5f) * alpha * (index < lit ? 1 : .25f);
                if (on <= 0) continue;
                double angle = Math.toRadians(spin + index * 60 + 30);
                float distance = radius + .11f;
                Matrix4f local = new Matrix4f(matrix).translate((float) Math.cos(angle) * distance,
                        (float) Math.sin(angle) * distance, 0);
                EnergyGeometry.runeMark(glyphs, local, GLYPHS.codePointAt(index), .07f, .8f * on,
                        red(INK), green(INK), blue(INK));
            }
        }
        pose.popPose();
    }

    /** 星环材质专用：V 沿角度连续（每 360/STAR_CELLS 度一颗星），U 为径向 0..1。 */
    private static void starBand(VertexConsumer out, Matrix4f matrix, float inner, float outer, float start, float span,
                                 int rgb, float alpha) {
        int steps = Math.max(3, Math.round(48 * span / 360f));
        for (int index = 0; index < steps; index++) {
            float d0 = start + span * index / steps, d1 = start + span * (index + 1) / steps;
            double a0 = Math.toRadians(d0), a1 = Math.toRadians(d1);
            float v0 = d0 / 360f * STAR_CELLS, v1 = d1 / 360f * STAR_CELLS;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            EnergyGeometry.vertex(out, matrix, c0 * inner, s0 * inner, 0, 0, v0, red(rgb), green(rgb), blue(rgb), alpha);
            EnergyGeometry.vertex(out, matrix, c0 * outer, s0 * outer, 0, 1, v0, red(rgb), green(rgb), blue(rgb), alpha);
            EnergyGeometry.vertex(out, matrix, c1 * outer, s1 * outer, 0, 1, v1, red(rgb), green(rgb), blue(rgb), alpha);
            EnergyGeometry.vertex(out, matrix, c1 * inner, s1 * inner, 0, 0, v1, red(rgb), green(rgb), blue(rgb), alpha);
        }
    }

    // ==================== 魂焰 ====================

    private static void flame(Ctx c, Body body) {
        if (c.age() < 4) return;
        float rise = smooth((c.age() - 4) / 6f);
        float alpha = c.alpha() * smooth((c.age() - 4) / 2f);
        float size = (c.warning() ? .7f : 1f) * (1 - .6f * c.stop()) * Mth.clamp(body.scale(), .9f, 1.3f);
        if (alpha <= 0 || size <= 0) return;
        Vec3 chest = body.at(.57, 0, 0), crown = body.feet().add(0, body.height() + .12, 0);
        Vec3 base = chest.lerp(crown, rise);
        float flare = gauss(c.beat(), .95, .06);
        float width = .34f * size, height = .52f * size;
        Camera camera = c.frame().camera();
        Vec3 left = vec(camera.getLeftVector()), up = vec(camera.getUpVector());
        int tint = mix(INK, SOUL_WHITE, .25f + .3f * flare);
        if (c.custom()) {
            VertexConsumer out = c.material(ForbiddenVisualMaterials.IMPERIUS_FLAME);
            Vec3 bottom = base.subtract(up.scale(height * .2)), half = left.scale(width / 2), top = up.scale(height);
            Matrix4f view = c.view();
            emit(out, view, c.camera(), bottom.add(half), 0, 0, tint, alpha);
            emit(out, view, c.camera(), bottom.subtract(half), 1, 0, tint, alpha);
            emit(out, view, c.camera(), bottom.subtract(half).add(top), 1, 1, tint, alpha);
            emit(out, view, c.camera(), bottom.add(half).add(top), 0, 1, tint, alpha);
            return;
        }
        PoseStack pose = c.frame().poseStack();
        pose.pushPose();
        Vec3 at = base.add(up.scale(height * .25)).subtract(c.camera());
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(camera.rotation());
        pose.scale(1, 1.5f, 1);
        VertexConsumer out = c.energy();
        EnergyGeometry.disc(out, pose.last().pose(), width * .6f, 12, alpha * .8f, 0, red(INK), green(INK), blue(INK));
        EnergyGeometry.disc(out, pose.last().pose(), width * .3f, 10, alpha * .9f, 0,
                red(SOUL_WHITE), green(SOUL_WHITE), blue(SOUL_WHITE));
        pose.popPose();
    }

    // ==================== 操偶十字架与提线 ====================

    private static void puppet(Ctx c, Body body) {
        float open = smooth((c.age() - 6) / 6f);
        if (open <= 0) return;
        Vec3 center = body.cross(c.now());
        double sway = Math.toRadians(6 * Math.sin(c.now() / 10));
        Vec3 forward = body.forward();
        Vec3 right = body.right().scale(Math.cos(sway)).add(0, Math.sin(sway), 0);
        double scale = body.scale() * open * (1 - .35f * c.stop());
        Vec3 front = center.add(forward.scale(.38 * scale)), back = center.subtract(forward.scale(.38 * scale));
        Vec3 rightEnd = center.add(right.scale(.30 * scale)), leftEnd = center.subtract(right.scale(.30 * scale));
        float alpha = c.alpha() * open;
        float beat = c.beat();
        float tug = gauss(beat, .97, .05) * .03f;
        VertexConsumer out = c.material(ForbiddenVisualMaterials.IMPERIUS_THREAD);
        Shade barAlpha = t -> alpha;
        Shade barLight = t -> .45f + .45f * gauss(beat, .6, .08);
        strand(c, out, t -> back.lerp(front, t), 4, 0, 1, .06f, MIN_BAR, INK, barAlpha, barLight);
        strand(c, out, t -> leftEnd.lerp(rightEnd, t), 4, 0, 1, .06f, MIN_BAR, INK, barAlpha, barLight);

        float grow = smooth((c.age() - 8) / 4f) * (1 - c.stop());
        if (grow > .001f && c.detail() > .5f) {
            float flicker = c.warning() ? .55f + .45f * (float) Math.sin(c.now() * 2.4) : 1;
            float pulse = beat > .6f ? (beat - .6f) / .4f : -1;
            Shade stringAlpha = t -> alpha * flicker;
            Shade stringLight = t -> .2f + (pulse < 0 ? 0 : .8f * gauss(t, pulse, .12));
            Vec3 head = body.at(1, 0, .1).add(0, tug, 0);
            Vec3 rightHand = body.at(.55, .55, .1).add(0, tug, 0);
            string(c, out, front, head, grow, stringAlpha, stringLight);
            string(c, out, rightEnd, rightHand, grow, stringAlpha, stringLight);
            if (c.detail() > .72f) {
                string(c, out, back, body.at(.78, 0, -.35), grow, stringAlpha, stringLight);
                string(c, out, leftEnd, body.at(.55, -.55, .1).add(0, tug, 0), grow, stringAlpha, stringLight);
            }
        }

        Camera camera = c.frame().camera();
        Vec3 left = vec(camera.getLeftVector()), up = vec(camera.getUpVector());
        VertexConsumer tips = c.energy();
        float tipSize = (float) Math.max(.09 * scale, MIN_BAR * 1.6 * center.distanceTo(c.camera()));
        for (Vec3 end : new Vec3[]{front, back, leftEnd, rightEnd})
            diamond(tips, c, end, tipSize, mix(INK, SOUL_WHITE, .35f), alpha, left, up);
    }

    private static void string(Ctx c, VertexConsumer out, Vec3 from, Vec3 to, float grow, Shade alpha, Shade light) {
        strand(c, out, t -> from.lerp(to, t).subtract(0, .12 * t * (1 - t), 0), 6, 0, grow, .02f, MIN_STRING, INK, alpha, light);
    }

    // ==================== 几何工具 ====================

    /** 有着色器：一条宽带交给片元做芯与晕；无着色器：芯（0.4 宽，α 1）+ 晕（1 宽，α .35）两层。 */
    private static void strand(Ctx c, VertexConsumer out, Path path, int steps, double t0, double t1, float width,
                               float minAngle, int rgb, Shade alpha, Shade light) {
        if (c.custom()) {
            ribbon(out, c, path, steps, t0, t1, width * 2.6f, minAngle * 2.6f, rgb, alpha, light);
            return;
        }
        ribbon(out, c, path, steps, t0, t1, width * .4f, minAngle * .6f, rgb, alpha, t -> .3f + light.at(t));
        ribbon(out, c, path, steps, t0, t1, width, minAngle * 1.5f, rgb, t -> alpha.at(t) * .35f, light);
    }

    /** 面向相机的条带；U = 沿路径的米数，V = 横向 0..1。 */
    private static void ribbon(VertexConsumer out, Ctx c, Path path, int steps, double t0, double t1, float width,
                               float minAngle, int rgb, Shade alpha, Shade light) {
        if (t1 - t0 <= 1e-4) return;
        int count = Math.max(1, (int) Math.ceil(steps * (t1 - t0)));
        Vec3[] points = new Vec3[count + 1];
        for (int index = 0; index <= count; index++) points[index] = path.at(t0 + (t1 - t0) * index / count);
        Matrix4f view = c.view();
        Vec3 previous = null, previousSide = null;
        float previousU = 0, previousAlpha = 0;
        int previousRgb = rgb;
        double u = 0;
        for (int index = 0; index <= count; index++) {
            Vec3 point = points[index];
            Vec3 tangent = points[Math.min(index + 1, count)].subtract(points[Math.max(index - 1, 0)]);
            Vec3 side = tangent.cross(c.camera().subtract(point));
            if (side.lengthSqr() < 1e-10) side = tangent.cross(UP);
            if (side.lengthSqr() < 1e-10) side = new Vec3(1, 0, 0);
            side = side.normalize().scale(Math.max(width, minAngle * point.distanceTo(c.camera())) / 2);
            if (index > 0) u += point.distanceTo(points[index - 1]);
            double t = t0 + (t1 - t0) * index / count;
            float a = Mth.clamp(alpha.at(t), 0, 1);
            int tint = mix(rgb, WHITE, Mth.clamp(light.at(t), 0, 1));
            if (previous != null) {
                emit(out, view, c.camera(), previous.subtract(previousSide), previousU, 0, previousRgb, previousAlpha);
                emit(out, view, c.camera(), previous.add(previousSide), previousU, 1, previousRgb, previousAlpha);
                emit(out, view, c.camera(), point.add(side), (float) u, 1, tint, a);
                emit(out, view, c.camera(), point.subtract(side), (float) u, 0, tint, a);
            }
            previous = point;
            previousSide = side;
            previousU = (float) u;
            previousAlpha = a;
            previousRgb = tint;
        }
    }

    private static void diamond(VertexConsumer out, Ctx c, Vec3 center, float size, int rgb, float alpha, Vec3 left, Vec3 up) {
        Matrix4f view = c.view();
        emit(out, view, c.camera(), center.add(up.scale(size)), .5f, 0, rgb, alpha);
        emit(out, view, c.camera(), center.add(left.scale(size)), 0, .5f, rgb, alpha);
        emit(out, view, c.camera(), center.subtract(up.scale(size)), .5f, 1, rgb, alpha);
        emit(out, view, c.camera(), center.subtract(left.scale(size)), 1, .5f, rgb, alpha);
    }

    private static void emit(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 point, float u, float v, int rgb, float alpha) {
        EnergyGeometry.vertex(out, view, (float) (point.x - camera.x), (float) (point.y - camera.y), (float) (point.z - camera.z),
                u, v, red(rgb), green(rgb), blue(rgb), alpha);
    }

    private static Vec3 vec(Vector3f vector) { return new Vec3(vector.x(), vector.y(), vector.z()); }

    private static float smooth(float x) {
        float t = Mth.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static float gauss(double x, double center, double sigma) {
        double d = (x - center) / sigma;
        return (float) Math.exp(-d * d);
    }

    private static int mix(int from, int to, float amount) {
        float t = Mth.clamp(amount, 0, 1);
        int r = Math.round(Mth.lerp(t, from >> 16 & 255, to >> 16 & 255));
        int g = Math.round(Mth.lerp(t, from >> 8 & 255, to >> 8 & 255));
        int b = Math.round(Mth.lerp(t, from & 255, to & 255));
        return r << 16 | g << 8 | b;
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
