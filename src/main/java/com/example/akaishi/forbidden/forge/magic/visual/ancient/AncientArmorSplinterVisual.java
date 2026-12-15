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
 * I09 裂甲刺（第01轮重做）。壤墨 0x8C6239 偏暗：土刺、石片、甲片走 SHADER_ALPHA，只有裂缝热光加色。
 * <ul>
 *   <li>刺击（{@link AncientStrikeVisual} 委托，14t）：土刺条带 3t 内从出手点伸到命中点，全宽 .04 → .22，
 *       4t 起 2t 收回；3t 起 3 枚石片（半宽 .07）带重力从命中点散落，11t 淡完。</li>
 *   <li>破甲（{@link AncientStatusVisuals} 委托，120t）：胸前朝相机一侧的裂甲纹（模式 2 甲片 + 模式 3 裂缝热光），
 *       半宽 .32，3t 内裂开；热光 1.2s 一次脉动。24 格内才画；本地玩家第一人称不画；细节 ≤ .5 只画甲片。</li>
 * </ul>
 * 着色器不可用时两个入口都返回 false，调用方回到原 splinter / control 写法。
 */
final class AncientArmorSplinterVisual {
    private static final float STRIKE_LIFE = 14, PLATE = .32f;

    private AncientArmorSplinterVisual() { }

    /** outlet、impact 为世界坐标；outlet 可为 null（施法者不可见）。 */
    static boolean strike(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event, Vec3 outlet,
                          Vec3 impact, float age, float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.FRACTURE_RIFT)) return false;
        if (age < 0 || age >= STRIKE_LIFE) return true;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        if (outlet != null && age < 6 && outlet.distanceToSqr(impact) > 1e-6) {
            float reach = smooth(age / 3);
            float retract = smooth((age - 4) / 2);
            Vec3 tip = outlet.lerp(impact, reach);
            Vec3 base = outlet.lerp(tip, retract);
            int n = 8;
            Vec3[] points = new Vec3[n + 1];
            float[] alphas = new float[n + 1], widths = new float[n + 1];
            for (int i = 0; i <= n; i++) {
                float s = (float) i / n;
                points[i] = base.lerp(tip, s);
                alphas[i] = .92f * smooth(s / .15f) * (1 - retract * .5f);
                // 近出手点细、向刺尖加粗，最后 15% 收尖。
                widths[i] = (.04f + .18f * s) * (1 - smooth((s - .85f) / .15f) * .85f);
            }
            ribbon(buffer(buffers, ForbiddenVisualMaterials.FRACTURE_SPIKE), view, camera, points, alphas, widths, ink);
        }
        float flight = age - 3;
        if (flight >= 0) {
            VertexConsumer out = buffer(buffers, ForbiddenVisualMaterials.FRACTURE_SHARD);
            int count = detail <= .5f ? 2 : 3;
            for (int i = 0; i < count; i++) {
                double angle = event.instance() + i * Math.PI * 2 / 3;
                double spread = .065 * flight;
                Vec3 at = impact.add(Math.cos(angle) * spread, (.12 + .02 * i) * flight - .022 * flight * flight,
                        Math.sin(angle) * spread);
                float a = .9f * (1 - smooth((flight - 6) / 5));
                facing(out, view, camera, at, .07f, (float) (.4 * flight + i * 1.17), a, ink);
            }
        }
        return true;
    }

    static boolean plate(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event,
                         LivingEntity target, Vec3 chest, double now, float age, float alpha, float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.FRACTURE_RIFT)) return false;
        if (alpha <= .005f) return true;
        var minecraft = Minecraft.getInstance();
        if (target != null && target == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) return true;
        Vec3 camera = frame.camera().getPosition();
        if (chest.distanceToSqr(camera) > 24 * 24) return true;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 toward = new Vec3(camera.x - chest.x, 0, camera.z - chest.z);
        toward = toward.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : toward.normalize();
        float width = target == null ? .6f : target.getBbWidth();
        Vec3 at = chest.add(toward.scale(width / 2 + .06));
        float open = smooth(age / 3);
        float spin = (float) (event.instance() * .73);
        float half = PLATE * (.8f + .2f * open);
        facing(buffer(buffers, ForbiddenVisualMaterials.FRACTURE_PLATE), view, camera, at, half, spin,
                .72f * alpha * open, ink);
        if (detail > .5f) {
            float pulse = .7f + .3f * (float) Math.sin(now * Math.PI * 2 / 24);
            facing(buffer(buffers, ForbiddenVisualMaterials.FRACTURE_GLOW), view, camera, at, half, spin,
                    .85f * alpha * open * pulse, ink);
        }
        return true;
    }
}
