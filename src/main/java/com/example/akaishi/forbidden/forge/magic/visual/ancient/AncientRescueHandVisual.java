package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;

import java.util.ArrayDeque;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II16 援护之手。2t 送出风绸，4t 内绷紧，托掌在受援者身侧合拢。
 * UPDATE 间隔超过 2t 或收到 STOP 时沿原杖晶端淡出，受援者第一人称隐藏托掌。
 */
final class AncientRescueHandVisual implements AncientFxDirector.GraphEffect {
    private static final int FADE = 6, TRAIL_LIFE = 8, GAP = 2;
    private static final float PALM_UV = .82f, PALM_RADIUS = .345f;

    private record Sample(Vec3 position, long tick) { }

    private final ArrayDeque<Sample> trail = new ArrayDeque<>();
    private FxFeedback.Assembly wand;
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
        if (state == null) wand = FxFeedback.Assembly.capture(level, next);
        if (state == null) born = next.worldTick();
        state = next;
        end = next.worldTick() + GAP;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
        trail.addLast(new Sample(chest(next.b()), next.worldTick()));
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (state == null) return false;
        long now = level.getGameTime();
        while (!trail.isEmpty() && now - trail.peekFirst().tick() > TRAIL_LIFE) trail.removeFirst();
        return now < end + FADE;
    }

    @Override
    public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (state == null) return;
        float partial = frame.partialTick();
        double now = level.getGameTime() + partial;
        float age = (float) (now - born);
        float fade = 1 - smooth((float) (now - end) / FADE);
        if (age < 0 || fade <= 0) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, state.nearest(camera));
        if (detail <= 0) return;

        Entity ally = level.getEntity(state.targetId());
        // Keep the last visible wand crystal while fading. An absent hand can never become an eye-anchored tether.
        if (!stopped && now < end && wand != null) {
            Vec3 outlet = wand.sample(level, state, frame);
            if (outlet != null) from = outlet;
        }
        Vec3 to = ally != null && ally.isAlive() ? chest(ally.getEyePosition(partial)) : chest(state.b());
        var minecraft = Minecraft.getInstance();
        boolean allySelf = ally != null && ally == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());

        float reach = smooth(age / 2);
        float pop = smooth((age - 1.65f) / 1.75f);
        if (from != null) rope(pass, view, camera, from, to, age, reach, fade,
                allySelf ? .3f : 1f, detail);

        Vec3 path = (from != null ? from : state.a()).subtract(to);
        if (!allySelf && pop > .005f && path.lengthSqr() > .04) {
            Vec3 toward = path.normalize();
            Vec3 palm = to.add(toward.scale(.35));
            cradle(pass, view, camera, to, palm, toward, pop, fade, age);
            pass.material(ForbiddenVisualMaterials.RESCUE_PALM, out ->
                    facing(out, view, camera, palm, PALM_RADIUS / PALM_UV * (.6f + .4f * pop), 0,
                            .9f * fade * pop, ink));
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
            if (travelled > .3) pass.material(ForbiddenVisualMaterials.RESCUE_TRAIL,
                    out -> ribbon(out, view, camera, points, alphas, widths, ink));
        }
    }

    private void rope(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 from, Vec3 to, float age,
                      float reach, float alpha, float toWeight, float detail) {
        Vec3 path = to.subtract(from);
        double length = path.length();
        if (length < .2 || reach < .01f || alpha <= .005f) return;
        Vec3 axis = path.scale(1 / length), sway = side(axis), lift = sway.cross(axis);
        float sag = .3f * (1 - smooth(age / 4)) + .04f;
        int samples = Mth.clamp((int) Math.ceil(length * reach * (detail > .5f ? 5 : 3)) + 3, 5, 56);
        Vec3[] points = new Vec3[samples + 1];
        Vec3[] wings = new Vec3[samples + 1], ridges = new Vec3[samples + 1];
        float[] alphas = new float[samples + 1], widths = new float[samples + 1];
        for (int i = 0; i <= samples; i++) {
            float f = (float) i / samples;
            double s = reach * f;
            double arch = Math.sin(Math.PI * s);
            double wave = Math.sin(age * .45 + s * 6) * .087 * arch;
            Vec3 p = from.add(path.scale(s)).add(0, -sag * arch, 0).add(sway.scale(wave));
            double turn = .35 + .97 * Math.sin(s * 8.2 + age * .29);
            double crest = Math.pow(.5 + .5 * Math.cos(s * 12.56 + age * .68), 3);
            double w = (.038 + .064 * arch + .042 * crest) * (.6 + .4 * reach);
            Vec3 wing = lift.scale(Math.cos(turn) * w).add(sway.scale(Math.sin(turn) * w));
            Vec3 ridge = wing.cross(axis).scale(.6);
            float endWeight = 1 + (toWeight - 1) * (float) s;
            alphas[i] = alpha * endWeight * (.62f + .38f * smooth(f / .15f));
            widths[i] = .116f + .063f * (float) crest;
            points[i] = p;
            wings[i] = wing;
            ridges[i] = ridge;
        }
        pass.facets(out -> {
            AncientFacets silk = new AncientFacets(out, view, camera);
            for (int i = 1; i <= samples; i++) {
                silk.fold(points[i - 1], wings[i - 1], ridges[i - 1], points[i], wings[i], ridges[i],
                        0x16668B, ink, 0xE0FFEF, alphas[i - 1] * .91f, alphas[i] * .91f);
            }
        });
        // Foil vanes point back towards the caster. Each crest runs from the palm to the wand.
        if (detail > .5f) {
            pass.glass(out -> {
                for (int i = 0; i < 3; i++) {
                    float u = 1 - (age * .065f + i / 3f) % 1;
                    float k = u * samples;
                    int a = Math.min(samples - 1, (int) k);
                    Vec3 pos = points[a].lerp(points[a + 1], k - a);
                    Vec3 normal = axis.cross(camera.subtract(pos)).normalize();
                    float env = smooth((1 - u) * 6) * smooth(u * 8) * alphas[a];
                    AncientPrism.GALE.plane(out, view, camera, pos, axis.scale(-.14), normal.scale(.225),
                            env, 0xFFEDAC);
                }
            });
        }
        for (int i = 0; i <= samples; i++) alphas[i] *= .53f;
        pass.material(ForbiddenVisualMaterials.RESCUE_ROPE,
                out -> ribbon(out, view, camera, points, alphas, widths, ink));
    }

    /** The paired, open cupped hems meet under the palm and sweep up either side of the chest. */
    private void cradle(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 to, Vec3 palm, Vec3 toward,
                        float pop, float fade, float age) {
        Vec3 right = side(toward);
        pass.facets(out -> {
            AncientFacets cloth = new AncientFacets(out, view, camera);
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 last = palm, lastWing = UP.scale(.062), lastFold = toward.scale(.04);
                for (int i = 1; i <= 12; i++) {
                    double f = i * pop / 12, a = f * 2.13;
                    double lift = -.23 * Math.sin(f * Math.PI) + .21 * f * f;
                    Vec3 p = to.add(toward.scale(.35 * Math.cos(a))).add(right.scale(sign * .54 * Math.sin(a)))
                            .add(0, lift, 0);
                    double w = (.088 + .043 * Math.sin(3.14 * f)) * (1 - f * f);
                    Vec3 fold = toward.scale(.64 * Math.cos(a) * w).add(right.scale(sign * .59 * Math.sin(a) * w));
                    Vec3 wing = UP.scale(w);
                    cloth.fold(last, lastWing, lastFold, p, wing, fold, 0x256287, ink, 0xFFF2BE,
                            pop * fade, pop * fade);
                    last = p;
                    lastWing = wing;
                    lastFold = fold;
                }
            }
        });
        pass.glass(out -> {
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 p = to.add(right.scale(sign * .47 * pop)).add(0, .035 * Math.cos(.42 * age), 0);
                AncientPrism.GALE.plane(out, view, camera, p, UP.scale(.3 * pop), toward.scale(.22 * pop),
                        pop * fade * .92f, 0xD5FFF8);
            }
        });
    }

    private static Vec3 chest(Vec3 eye) { return eye.add(0, -.45, 0); }
}
