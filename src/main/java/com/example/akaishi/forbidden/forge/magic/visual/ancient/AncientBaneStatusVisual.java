package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * I01 亡灵杀手 / I02 节肢杀手（第01轮重做）。由 {@link AncientStatusVisuals} 的 UNDEAD_BANE、ARTHROPOD_BANE 分支委托；
 * 临时附魔仍走原 buff()。
 * <ul>
 *   <li>维持（BEGIN，240t）：腰部（脚下 + .48 身高）水平腰环，bane_sigil 模式 0（骨印 4 尖）/ 1（节印 6 尖）；
 *       半径 = 半身宽 + .2（至少 .42），4t 内自 1.4 倍收拢，alpha .55 并 3s 一次缓呼吸。
 *       本地玩家第一人称时压到 35%（腰环在视线下方，仍可低头看到）。</li>
 *   <li>追加伤害（HIT，6t）：目标中心面向相机的命中印，模式 2 / 3（星 + ±45° 斩痕）；半宽 .5，1.5t 弹出、
 *       6t 淡完。金/绿光子由 {@link AncientStatusVisuals} 原有 sparks 发出（I02 本来就是下坠绿碎片），这里不重复。</li>
 * </ul>
 * 着色器不可用时返回 false，调用方回到原 buff()。耀、蔓都是亮墨，全部加色。
 */
final class AncientBaneStatusVisual {
    private static final float HIT_LIFE = 6;

    private AncientBaneStatusVisual() { }

    static boolean render(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event,
                          LivingEntity target, Vec3 feet, float height, double now, float age, float alpha,
                          float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.BANE_SIGIL)) return false;
        if (alpha <= .005f) return true;
        boolean bone = event.spell() == AncientSpell.UNDEAD_BANE;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());

        if (event.phase() == AncientSpellFx.Phase.HIT) {
            if (age >= HIT_LIFE) return true;
            float pop = smooth(age / 1.5f);
            float fade = 1 - smooth((age - 2) / (HIT_LIFE - 2));
            float spin = (float) (event.instance() * .37) + .15f * age;
            facing(buffer(buffers, bone ? ForbiddenVisualMaterials.BANE_BONE_HIT : ForbiddenVisualMaterials.BANE_NODE_HIT),
                    view, camera, event.b(), .5f * (.7f + .3f * pop), spin, .95f * pop * fade * alpha, ink);
            return true;
        }

        var minecraft = Minecraft.getInstance();
        boolean self = target != null && target == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        float width = target == null ? .6f : target.getBbWidth();
        float radius = Math.max(.42f, width / 2 + .2f) * (1.4f - .4f * smooth(age / 4));
        float breathe = .85f + .15f * (float) Math.sin(now * Math.PI * 2 / 60);
        float a = .55f * alpha * breathe * smooth(age / 2) * (self ? .35f : 1f);
        if (detail <= .5f) a *= .7f;
        Vec3 waist = feet.add(0, height * .48, 0);
        quad(buffer(buffers, bone ? ForbiddenVisualMaterials.BANE_BONE_RING : ForbiddenVisualMaterials.BANE_NODE_RING),
                view, camera, waist, UP, radius / .82f, (float) (event.instance() * .61), a, ink);
        return true;
    }
}
