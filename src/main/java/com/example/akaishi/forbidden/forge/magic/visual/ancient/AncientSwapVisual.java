package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II09 换位咒（第01轮重做）：两端序印 + 竖直裂隙，中间两条反向弓形交换带。
 *
 * <p>服务端在两者都已传送后发一次 ACTION/PULSE：a = 施法者原脚下（敌方新位置），b = 敌方原脚下（施法者新位置）。
 * 被拒绝的换位不发包。时序（12t）：
 * <ul>
 *   <li>两端序印地环（模式 0）：.4 → 1.0 外扩，两端反向转，2t 起淡出、10t 完。</li>
 *   <li>两端裂隙（模式 1）：1.5t 张开到半宽 .45、高 2.1，7t 合拢。</li>
 *   <li>交换带（模式 2）：a→b 与 b→a 各一条，在 .9 高度各向一侧鼓出 .6（同特效单）；头 3t 追到对端，尾随后收拢。</li>
 * </ul>
 * 施法者第一人称时 b 端（自己脚下）各层压到 30%；所有层离相机 .5–2 格淡入。
 * 回退：着色器不可用时整件交给原 {@link AncientFieldActionVisuals} 实例（6t）。
 * 预算：细节 ≤ .5 时不画序印地环。序墨为亮墨，全部加色。
 */
final class AncientSwapVisual implements AncientFxDirector.Effect {
    private static final int LIFE = 12;
    private static final float SIGIL_UV = .82f, BOW = .6f;

    private final AncientFieldActionVisuals fallback = new AncientFieldActionVisuals();
    private AncientSpellFx event;
    private int ink = 0xB9C6D8;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        fallback.onEvent(level, next);
        if (next.phase() != AncientSpellFx.Phase.PULSE || Cue.from(next.flags()) != Cue.ACTION) return;
        event = next;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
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
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.SWAP_RIFT)) {
            fallback.render(level, frame, buffers);
            return;
        }
        float age = (float) (level.getGameTime() - event.worldTick()) + frame.partialTick();
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        boolean firstPerson = false;
        if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
            var minecraft = Minecraft.getInstance();
            firstPerson = caster == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        }
        float self = firstPerson ? .3f : 1f;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 here = event.a(), there = event.b();
        float spin = (float) (event.instance() * .37);

        // 1) 两端序印地环。
        if (detail > .5f) {
            VertexConsumer sigil = buffer(buffers, ForbiddenVisualMaterials.SWAP_SIGIL);
            float radius = .4f + .6f * smooth(age / 4);
            float alpha = .85f * smooth(age / .8f) * (1 - smooth((age - 2) / 8));
            quad(sigil, view, camera, here.add(0, .05, 0), UP, radius / SIGIL_UV, spin + age * .12f, alpha, ink);
            quad(sigil, view, camera, there.add(0, .06, 0), UP, radius / SIGIL_UV, -spin - age * .12f, alpha * self, ink);
        }

        // 2) 两端裂隙。
        float open = smooth(age / 1.5f) * (1 - smooth((age - 1.5f) / 7));
        VertexConsumer rift = buffer(buffers, ForbiddenVisualMaterials.SWAP_SLIT);
        slit(rift, view, camera, here, .45f * open, 2.1f, .9f * open);
        slit(rift, view, camera, there, .45f * open, 2.1f, .9f * open * self);

        // 3) 两条反向弓形交换带。
        VertexConsumer band = buffer(buffers, ForbiddenVisualMaterials.SWAP_BAND);
        bow(band, view, camera, here, there, age, 1, self);
        bow(band, view, camera, there, here, age, self, 1);
    }

    /**
     * from→to 的弓形带，在 .9 高度向 from→to 的同一侧（side）鼓出 BOW；两条反向调用即在世界中各向一侧。
     * fromWeight / toWeight 为两端的 alpha 系数，用于第一人称时压低施法者脚下（b 端）的一段。
     */
    private void bow(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 from, Vec3 to, float age, float fromWeight,
                     float toWeight) {
        Vec3 path = to.subtract(from);
        double length = path.length();
        if (length < .1) return;
        Vec3 bulge = side(path.scale(1 / length)).scale(BOW);
        float head = smooth(age / 3);
        float tail = smooth((age - 1.5f) / 5);
        float fade = 1 - smooth((age - 7) / 4);
        if (head - tail < .01f || fade <= 0) return;
        int samples = Mth.clamp((int) Math.ceil(length * 3 * (head - tail)) + 2, 3, 40);
        Vec3[] points = new Vec3[samples + 1];
        float[] alphas = new float[samples + 1], widths = new float[samples + 1];
        Vec3 base = from.add(0, .9, 0);
        for (int i = 0; i <= samples; i++) {
            float f = (float) i / samples;
            double s = tail + (head - tail) * f;
            points[i] = base.add(path.scale(s)).add(bulge.scale(Math.sin(Math.PI * s)));
            // 两端 alpha 系数沿带线性过渡：第一人称时施法者脚下（b 端）一侧压低。
            float endWeight = (float) (fromWeight + (toWeight - fromWeight) * s);
            alphas[i] = .8f * fade * smooth(f / .4f) * endWeight;
            widths[i] = .1f * (.55f + .45f * (float) Math.sin(Math.PI * s));
        }
        ribbon(out, view, camera, points, alphas, widths, ink);
    }

    /** 竖直裂隙：绕 Y 轴朝向相机的方片；U 横向 0..1，V 自下 0 到上 1。 */
    private void slit(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 feet, float halfWidth, float height,
                      float alpha) {
        if (halfWidth <= .005f || alpha <= .005f) return;
        Vec3 toCamera = new Vec3(camera.x - feet.x, 0, camera.z - feet.z);
        Vec3 across = toCamera.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : UP.cross(toCamera).normalize();
        Vec3 center = feet.add(0, height / 2 - .05, 0);
        panel(out, view, camera, center, across.scale(halfWidth), UP.scale(height / 2), alpha, ink);
    }
}
