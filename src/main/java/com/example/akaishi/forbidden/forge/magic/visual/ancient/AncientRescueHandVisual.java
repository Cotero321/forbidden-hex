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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import java.util.ArrayDeque;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II16 援护之手（第01轮重做）：施法者手前 → 友方胸口的飓墨拉索，友方端掌印，友方位移留风痕。
 *
 * <p>服务端每 tick 发一次 RESCUE/UPDATE（a = 施法者眼，b = 友方眼，最多 20t），结束在同一 fxId 上发
 * FIELD 线索的 STOP。本类 {@link #fadeOnStop()} 为 true，收到 STOP 后 6t 淡出；两包之间超过 2t 也按结束处理。
 * <ul>
 *   <li>拉索（rescue_tether 模式 0）：2t 内自施法者端射到友方，下垂 .34 → .04 在 4t 内绷紧，轻微横摆；
 *       U 为沿线米数，施法者端 0，光珠向施法者流动。</li>
 *   <li>掌印（模式 1）：友方胸口朝施法者偏 .35 处，面向相机，半径 .25（同特效单），拉索到达后 2t 弹出。</li>
 *   <li>风痕（模式 2）：友方胸口近 8t 的位置历史；细节 &gt; .5 才画。</li>
 * </ul>
 * 友方是本地玩家且第一人称时不画掌印，拉索友方端压到 30%。施法端只取原持杖手的水晶顶端。友方端优先取实体插值位置，缺失时用包内坐标。
 * 回退：着色器不可用时交给原 {@link AncientFieldActionVisuals}（3t），STOP 后不再画。飓墨为亮墨，全部加色。
 */
final class AncientRescueHandVisual implements AncientFxDirector.Effect {
    private static final int FADE = 6, TRAIL_LIFE = 8, GAP = 2;
    private static final float PALM_UV = .82f, PALM_RADIUS = .25f;

    private record Sample(Vec3 position, long tick) { }

    private final AncientFieldActionVisuals fallback = new AncientFieldActionVisuals();
    private final ArrayDeque<Sample> trail = new ArrayDeque<>();
    private AncientSpellFx state;
    private long born, end;
    private boolean stopped;
    private Vec3 from;
    private int ink = 0x6FD3E8;

    @Override public boolean fadeOnStop() { return true; }

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (next.phase() == AncientSpellFx.Phase.STOP || next.phase() == AncientSpellFx.Phase.END) {
            if (state != null) end = Math.min(end, Math.min(next.worldTick(), level.getGameTime()));
            stopped = true;
            return;
        }
        if (stopped || Cue.from(next.flags()) != Cue.RESCUE) return;
        fallback.onEvent(level, next);
        if (state == null) born = next.worldTick();
        state = next;
        end = next.worldTick() + GAP;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
        trail.addLast(new Sample(chest(next.b()), next.worldTick()));
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (state == null) return false;
        boolean legacy = fallback.tick(level);
        long now = level.getGameTime();
        while (!trail.isEmpty() && now - trail.peekFirst().tick() > TRAIL_LIFE) trail.removeFirst();
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.RESCUE_TETHER)) return !stopped && legacy;
        return now < end + FADE;
    }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (state == null) return;
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.RESCUE_TETHER)) {
            if (!stopped) fallback.render(level, frame, buffers);
            return;
        }
        float partial = frame.partialTick();
        double now = level.getGameTime() + partial;
        float age = (float) (now - born);
        float fade = 1 - smooth((float) (now - end) / FADE);
        if (age < 0 || fade <= 0) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, state.nearest(camera));
        if (detail <= 0) return;

        Entity ally = level.getEntity(state.targetId());
        // Both material paths use the same original assembly. Keep only the last visible
        // crystal while fading. An absent hand can never become an eye-anchored tether.
        if (!stopped && now < end) from = fallback.rescueOutlet(level, frame);
        Vec3 to = ally != null && ally.isAlive() ? chest(ally.getEyePosition(partial)) : chest(state.b());
        var minecraft = Minecraft.getInstance();
        boolean allySelf = ally != null && ally == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());

        // 1) 拉索。
        float reach = smooth(age / 2);
        if (from != null) rope(buffer(buffers, ForbiddenVisualMaterials.RESCUE_ROPE), view, camera, from, to, age, now, reach,
                .85f * fade, allySelf ? .3f : 1f);

        // 2) 掌印：拉索到达后弹出。
        Vec3 path = (from != null ? from : state.a()).subtract(to);
        if (!allySelf && path.lengthSqr() > .04) {
            float pop = smooth((age - 1) / 2);
            Vec3 palm = to.add(path.normalize().scale(.35));
            facing(buffer(buffers, ForbiddenVisualMaterials.RESCUE_PALM), view, camera, palm,
                    PALM_RADIUS / PALM_UV * (.6f + .4f * pop), 0, .8f * fade * pop, ink);
        }

        // 3) 风痕拖尾：位置历史 + 当前插值点。
        if (detail > .5f && trail.size() >= 2) {
            Vec3[] points = new Vec3[trail.size() + 1];
            float[] alphas = new float[points.length], widths = new float[points.length];
            int i = 0;
            double travelled = 0;
            for (Sample sample : trail) {
                float life = Mth.clamp(1 - (float) (now - sample.tick()) / TRAIL_LIFE, 0, 1);
                if (i > 0) travelled += sample.position().distanceTo(points[i - 1]);
                points[i] = sample.position();
                alphas[i] = .55f * fade * life;
                widths[i++] = .22f * (.35f + .65f * life);
            }
            points[i] = to;
            alphas[i] = .55f * fade;
            widths[i] = .22f;
            if (travelled > .3) ribbon(buffer(buffers, ForbiddenVisualMaterials.RESCUE_TRAIL), view, camera, points,
                    alphas, widths, ink);
        }
    }

    /** 施法者端 → 友方端的拉索；U 自施法者端 0 起算（见 rescue_tether.fsh 模式 0）。 */
    private void rope(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 from, Vec3 to, float age, double now,
                      float reach, float alpha, float toWeight) {
        Vec3 path = to.subtract(from);
        double length = path.length();
        if (length < .2 || reach < .01f || alpha <= .005f) return;
        Vec3 sway = side(path.scale(1 / length));
        float sag = .3f * (1 - smooth(age / 4)) + .04f;
        int samples = Mth.clamp((int) Math.ceil(length * reach * 3) + 2, 3, 48);
        Vec3[] points = new Vec3[samples + 1];
        float[] alphas = new float[samples + 1], widths = new float[samples + 1];
        for (int i = 0; i <= samples; i++) {
            float f = (float) i / samples;
            double s = reach * f;
            double arch = Math.sin(Math.PI * s);
            double wave = Math.sin(now * .7 + s * 6) * .06 * arch;
            points[i] = from.add(path.scale(s)).add(0, -sag * arch, 0).add(sway.scale(wave));
            float endWeight = 1 + (toWeight - 1) * (float) s;
            alphas[i] = alpha * endWeight * (.6f + .4f * smooth(f / .15f));
            widths[i] = .09f * (.7f + .3f * (float) arch);
        }
        ribbon(out, view, camera, points, alphas, widths, ink);
    }

    private static Vec3 chest(Vec3 eye) { return eye.add(0, -.45, 0); }
}
