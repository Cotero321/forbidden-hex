package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * I10 缚足咒（第01轮重做）。服务端：命中且减速生效后发 STRIKE（a = b = 目标胸口）；状态视觉 BEGIN 维持 60t；
 * 到期发 PULSE（{@link AncientStrikeVisual} 8t）。蔓墨藤条与叶片走 SHADER_ALPHA（verdant_weave 模式 0/1），
 * 读作实体藤蔓而不是光带。
 * <ul>
 *   <li>藤线（{@link AncientStrikeVisual} 委托，4t）：出手点 → 胸口，2t 伸到，带轻微蛇行，尖端一片叶；2t 起淡出。</li>
 *   <li>藤缠（{@link AncientStatusVisuals} 委托）：命中 2t 后 6t 内两股藤由脚下向上螺旋长出：半径 .5·bbW + .12，
 *       高 .7·bbH，1.25 圈，根部全宽 .06 向梢收细；维持期 1°/t 自转；细节 &gt; .5 每股 3 片叶。
 *       32 格外不画；本地玩家第一人称压到 50%。</li>
 *   <li>松开（PULSE 委托，8t）：藤圈外扩 .35、高度压到 40%、反向退旋并下垂，叶片外飘下落，整体淡出。</li>
 * </ul>
 * 着色器不可用时三个入口都返回 false，调用方回到原 ribbon / control / loosen。
 */
final class AncientBindVineVisual {
    private static final float STRIKE_LIFE = 4, LOOSEN_LIFE = 8, TURN = 450, GROW_DELAY = 2, GROW = 6;

    private AncientBindVineVisual() { }

    private static boolean available() {
        return ClientVisualShaders.available(ForbiddenVisualShaders.VERDANT_WEAVE);
    }

    /** outlet、impact 为世界坐标；outlet 可为 null（施法者不可见）。 */
    static boolean strike(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event, Vec3 outlet,
                          Vec3 impact, float age, int ink) {
        if (!available()) return false;
        if (outlet == null || age < 0 || age >= STRIKE_LIFE || outlet.distanceToSqr(impact) < 1e-6) return true;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 span = impact.subtract(outlet);
        double length = span.length();
        Vec3 dir = span.scale(1 / length);
        Vec3 across = side(dir);
        Vec3 lift = dir.cross(across).normalize();
        float reach = smooth(age / 2);
        float fade = 1 - smooth((age - 2) / 2);
        int n = 12;
        Vec3[] points = new Vec3[n + 1];
        float[] alphas = new float[n + 1], widths = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            float s = (float) i / n * reach;
            double phase = s * length * 5 + event.instance();
            double sway = .05 * Math.sin(Math.PI * s);
            points[i] = outlet.lerp(impact, s).add(across.scale(sway * Math.sin(phase)))
                    .add(lift.scale(sway * .6 * Math.cos(phase)));
            alphas[i] = .9f * fade * smooth((float) i / n / .15f);
            widths[i] = .035f;
        }
        ribbon(buffer(buffers, ForbiddenVisualMaterials.VERDANT_VINE), view, camera, points, alphas, widths, bark(ink));
        facing(buffer(buffers, ForbiddenVisualMaterials.VERDANT_LEAF), view, camera, points[n], .07f,
                (float) (event.instance() * .9 + age * .6), .9f * fade, leafTone(ink));
        return true;
    }

    static boolean hold(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event, LivingEntity target,
                        Vec3 feet, double now, float age, float alpha, float detail, int ink) {
        if (!available()) return false;
        float grow = smooth((age - GROW_DELAY) / GROW);
        if (alpha <= .005f || grow <= 0) return true;
        Vec3 camera = frame.camera().getPosition();
        if (feet.distanceToSqr(camera) > 32 * 32) return true;
        float near = self(target) ? .5f : 1f;
        float width = target == null ? .6f : target.getBbWidth();
        float height = target == null ? 1.8f : target.getBbHeight();
        double radius = width * .5 + .12, rise = .7 * height;
        double spin = event.instance() * 37 + now;
        int n = detail <= .5f ? 10 : 18;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        VertexConsumer vine = buffer(buffers, ForbiddenVisualMaterials.VERDANT_VINE);
        Vec3[][] strands = new Vec3[2][];
        for (int strand = 0; strand < 2; strand++) {
            double start = spin + strand * 180;
            Vec3[] points = new Vec3[n + 1];
            float[] alphas = new float[n + 1], widths = new float[n + 1];
            for (int i = 0; i <= n; i++) {
                float s = (float) i / n;
                double t = s * grow;
                double angle = Math.toRadians(start + TURN * t);
                double r = radius * (1 + .04 * Math.sin(now * .2 + strand * 3 + s * 4));
                points[i] = feet.add(Math.cos(angle) * r, .02 + rise * t, Math.sin(angle) * r);
                alphas[i] = .85f * alpha * near;
                widths[i] = .06f * (1 - .55f * s);
            }
            ribbon(vine, view, camera, points, alphas, widths, bark(ink));
            strands[strand] = points;
        }
        if (detail > .5f) {
            VertexConsumer leaf = buffer(buffers, ForbiddenVisualMaterials.VERDANT_LEAF);
            for (int strand = 0; strand < 2; strand++) {
                for (int k = 1; k <= 3; k++) {
                    Vec3 at = strands[strand][k * n / 4];
                    float open = smooth(grow * 4 - k);
                    facing(leaf, view, camera, at.add(outward(at, feet, .05)), .075f * (.4f + .6f * open),
                            (float) (strand * 2.1 + k * 1.3 + now * .02), .9f * alpha * near * open, leafTone(ink));
                }
            }
        }
        return true;
    }

    static boolean loosen(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event,
                          LivingEntity target, float partial, float age, float detail, int ink) {
        if (!available()) return false;
        if (age < 0 || age >= LOOSEN_LIFE) return true;
        Vec3 camera = frame.camera().getPosition();
        Vec3 feet = target.getPosition(partial);
        if (feet.distanceToSqr(camera) > 32 * 32) return true;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        float near = self(target) ? .5f : 1f;
        float s = smooth(age / LOOSEN_LIFE);
        float fade = 1 - s;
        double radius = target.getBbWidth() * .5 + .12 + .35 * s;
        double rise = .7 * target.getBbHeight() * (1 - .6 * s);
        double start = event.instance() * 37 + event.worldTick() - age * 6;
        int n = detail <= .5f ? 10 : 18;
        VertexConsumer vine = buffer(buffers, ForbiddenVisualMaterials.VERDANT_VINE);
        Vec3[][] strands = new Vec3[2][];
        for (int strand = 0; strand < 2; strand++) {
            Vec3[] points = new Vec3[n + 1];
            float[] alphas = new float[n + 1], widths = new float[n + 1];
            for (int i = 0; i <= n; i++) {
                float u = (float) i / n;
                double angle = Math.toRadians(start + strand * 180 + TURN * (1 - .55 * s) * u);
                points[i] = feet.add(Math.cos(angle) * radius, .02 + rise * u - .15 * s * s * u, Math.sin(angle) * radius);
                alphas[i] = .85f * fade * near * (1 - .5f * s * u);
                widths[i] = .06f * (1 - .55f * u);
            }
            ribbon(vine, view, camera, points, alphas, widths, bark(ink));
            strands[strand] = points;
        }
        if (detail > .5f) {
            VertexConsumer leaf = buffer(buffers, ForbiddenVisualMaterials.VERDANT_LEAF);
            for (int strand = 0; strand < 2; strand++) {
                for (int k = 1; k <= 2; k++) {
                    Vec3 at = strands[strand][k * n / 3];
                    Vec3 drift = outward(at, feet, .05 + .4 * s).add(0, -.5 * s * s, 0);
                    facing(leaf, view, camera, at.add(drift), .075f, age * .5f + k + strand * 2.1f, .9f * fade * near,
                            leafTone(ink));
                }
            }
        }
        return true;
    }

    private static boolean self(LivingEntity target) {
        var minecraft = Minecraft.getInstance();
        return target != null && target == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
    }

    private static Vec3 outward(Vec3 at, Vec3 feet, double distance) {
        Vec3 out = new Vec3(at.x - feet.x, 0, at.z - feet.z);
        return out.lengthSqr() < 1e-6 ? Vec3.ZERO : out.normalize().scale(distance);
    }

    /** 藤身：蔓墨压向暗褐，读作木质。 */
    private static int bark(int ink) { return mix(ink, 0x3B3320, .35f); }

    /** 叶片：蔓墨略提亮。 */
    private static int leafTone(int ink) { return mix(ink, 0xFFFFFF, .15f); }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
}
