package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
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
 * 头顶星与眠环由统一状态视觉绘制。
 * 全部加色（星墨为亮墨，不适用暗墨特例）。所有层离相机 .5–2 格淡入。
 * 回退：着色器不可用时整件交给原 {@link AncientFieldActionVisuals} 实例。
 */
final class AncientStupefyVisual implements AncientFxDirector.GraphEffect {
    private static final int LIFE = 8;
    private static final float BURST_UV = .85f;

    private AncientSpellFx event;
    private int ink = 0x7A6FE8;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (next.phase() != AncientSpellFx.Phase.PULSE || Cue.from(next.flags()) != Cue.ACTION) return;
        event = next;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        return level.getGameTime() - event.worldTick() < LIFE;
    }

    @Override
    public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (event == null) return;
        float partial = frame.partialTick();
        float age = (float) (level.getGameTime() - event.worldTick()) + partial;
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;

        Vec3 end = event.b();
        Vec3 start = age < 4 ? FxFeedback.launchOutlet(level, event, frame) : null;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());

        if (start != null && start.distanceToSqr(end) >= .0025) {
            double length = start.distanceTo(end);
            float reach = smooth(age);
            float fade = 1 - smooth((age - 1) / 3);
            int segments = (int) Math.max(3, Math.min(12, Math.ceil(length / 1.5)));
            Vec3 tip = start.lerp(end, reach);
            float alpha = .85f * fade;
            if (!pass.material(ForbiddenVisualMaterials.STAR_BEAM,
                    out -> line(out, view, camera, start, tip, segments, .06f, alpha, ink))) {
                pass.facets(out -> line(out, view, camera, start, tip, segments, .04f, alpha, ink));
            }
        }

        float burstLife = detail > .5f ? 6 : 4;
        float t = age - 1;
        if (t >= 0 && t < burstLife) {
            float half = (.32f + .2f * smooth(t / burstLife)) / BURST_UV;
            float spin = (float) (event.instance() * .41 + t * .08);
            float alpha = .9f * smooth(t / .4f) * (1 - smooth((t - 1) / (burstLife - 1)));
            if (!pass.material(ForbiddenVisualMaterials.STAR_BURST,
                    out -> facing(out, view, camera, end, half, spin, alpha, ink))) {
                float r = com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter.red(ink);
                float g = com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter.green(ink);
                float b = com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter.blue(ink);
                Vec3 rel = end.subtract(camera);
                Matrix4f mat = new Matrix4f(view).translate((float) rel.x, (float) rel.y, (float) rel.z)
                        .rotate(frame.camera().rotation()).rotateZ(spin);
                pass.facets(out -> {
                    com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.disc(
                            out, mat, half * .55f, 16, alpha, 0f, r, g, b);
                    com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.starBand(
                            out, mat, half * .22f, half * .78f, 5, 0f, 360f, alpha * .85f, r, g, b);
                });
            }
        }
    }
}
