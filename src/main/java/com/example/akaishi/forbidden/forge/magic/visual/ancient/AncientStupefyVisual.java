package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II03 昏昏倒地 · 施放（第01轮重做）：星墨催眠细束。
 *
 * <p>服务端在状态成功施加后发一次 ACTION/PULSE：a = 施法者眼位，b = 目标中心，p0 = .05。8t：
 * <ul>
 *   <li>星尘细束（模式 0）：宽 .06，1t 内自法杖出口推到目标，4t 内淡出（同特效单“细线 4t”）。</li>
 *   <li>命中星爆（模式 2）：束到达后出现，半宽 .32 起渐扩，6t；细节 ≤ .5 时缩为 4t。</li>
 * </ul>
 * 头顶 3 颗星与眠环属状态视觉，见 {@link AncientStupefyStatusVisual}，不在本类。
 * 全部加色（星墨为亮墨，不适用暗墨特例）。所有层离相机 .5–2 格淡入。
 * 回退：着色器不可用时整件交给原 {@link AncientFieldActionVisuals} 实例。
 */
final class AncientStupefyVisual implements AncientFxDirector.Effect {
    private static final int LIFE = 8;
    private static final float BURST_UV = .85f;

    private final AncientFieldActionVisuals fallback = new AncientFieldActionVisuals();
    private AncientSpellFx event;
    private int ink = 0x7A6FE8;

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
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.STUPEFY_STAR)) {
            fallback.render(level, frame, buffers);
            return;
        }
        float partial = frame.partialTick();
        float age = (float) (level.getGameTime() - event.worldTick()) + partial;
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;

        Vec3 start = event.a(), end = event.b();
        if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
            Vec3 tip = FxAnchor.outlet(level, caster, event.hand(), frame.poseStack(), frame.projection(),
                    camera, partial);
            if (tip != null) start = tip;
        }
        double length = start.distanceTo(end);
        if (length < .05) return;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());

        if (age < 4) {
            float reach = smooth(age);
            float fade = 1 - smooth((age - 1) / 3);
            int segments = (int) Math.max(3, Math.min(12, Math.ceil(length / 1.5)));
            line(buffer(buffers, ForbiddenVisualMaterials.STAR_BEAM), view, camera, start, start.lerp(end, reach),
                    segments, .06f, .85f * fade, ink);
        }

        float burstLife = detail > .5f ? 6 : 4;
        float t = age - 1;
        if (t >= 0 && t < burstLife)
            facing(buffer(buffers, ForbiddenVisualMaterials.STAR_BURST), view, camera, end,
                    (.32f + .2f * smooth(t / burstLife)) / BURST_UV, (float) (event.instance() * .41 + t * .08),
                    .9f * smooth(t / .4f) * (1 - smooth((t - 1) / (burstLife - 1))), ink);
    }
}