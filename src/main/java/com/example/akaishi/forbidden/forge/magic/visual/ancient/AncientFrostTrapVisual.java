package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import java.util.Random;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * II06 冰霜陷阱（冰晶扇）：渊墨霜阵与六根冰刺。
 *
 * <p>服务端三种事件，各自一个实例：
 * <ul>
 *   <li>FIELD（BEGIN 后每 20t 一次 UPDATE，同实例；STOP 即移除）：霜地 + 6 根 .25 高冰刺，
 *       每 40t 一道暗脉冲；细节 > .5 时刺尖冰光闪烁。</li>
 *   <li>FIELD_PULSE（触发，10t）：冰刺 3t 内窜到 .9，加色触发环外扩，冰雾向外上方散开。</li>
 *   <li>FINISH（未触发到期，8t）：冰刺 8t 内缩回，霜地随之淡出。</li>
 * </ul>
 * 渊墨为暗墨，霜地与暗脉冲走 SHADER_ALPHA，冰刺用切面，触发环与冰光加色。离相机 .5–2 格淡入。
 */
final class AncientFrostTrapVisual implements AncientFxDirector.GraphEffect {
    private static final double LIFT = .06;
    private static final float GROUND_UV = .9f, RING_UV = .85f, TAU = (float) (Math.PI * 2);
    private static final int GLINT = 0xCFEFFF;

    private AncientSpellFx event;
    private Cue cue;
    private long lastPulse = Long.MIN_VALUE;
    private int ink = 0x1B2740;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (next.phase() == AncientSpellFx.Phase.STOP || next.phase() == AncientSpellFx.Phase.END) return;
        Cue c = Cue.from(next.flags());
        if (c != Cue.FIELD && c != Cue.FIELD_PULSE && c != Cue.FINISH) return;
        event = next;
        cue = c;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    private int lifetime() {
        return switch (cue) {
            case FIELD -> 24;
            case FIELD_PULSE -> 10;
            default -> 8;
        };
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        long now = level.getGameTime();
        if (cue == Cue.FIELD_PULSE && now == event.worldTick() && now != lastPulse) {
            lastPulse = now;
            if (AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_BIND_SNARE)) return now - event.worldTick() < lifetime();
            float detail = ClientVisualBudget.detailScale(level, event.a());
            int count = detail <= .5f ? 0 : detail <= .72f ? 5 : 10;
            Random random = new Random(now ^ event.instance());
            for (int i = 0; i < count; i++) {
                Vec3 point = event.a().add(AncientFieldBrush.radial(random.nextDouble() * 2 * Math.PI,
                        event.p0() * .7 * Math.sqrt(random.nextDouble()), .12));
                AkaishiMagicParticles.trail(level, event.spell().source(), event.spell().ink(), SpellCarrierForm.FIELD,
                        ink, point.x, point.y, point.z, 1, .08);
            }
        }
        return now - event.worldTick() < lifetime();
    }

    @Override
    public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (event == null) return;
        float elapsed = (float) (level.getGameTime() - event.worldTick()) + frame.partialTick();
        if (elapsed < 0 || elapsed >= lifetime()) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        float radius = Math.max(.5f, event.p0());
        Vec3 center = event.a().add(0, LIFT, 0);
        switch (cue) {
            case FIELD -> armed(pass, view, camera, center, radius, elapsed, detail);
            case FIELD_PULSE -> triggered(pass, view, camera, center, radius, elapsed, detail);
            default -> expired(pass, view, camera, center, radius, elapsed);
        }
    }

    private void armed(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 center, float radius,
                       float elapsed, float detail) {
        float age = elapsed + (event.flags() & 65535);
        float form = smooth(age / 6);
        // 正常每 20t 刷新；包迟到时最后 4t 淡出，不硬切。
        float fade = 1 - smooth((elapsed - 20) / 4);
        float breathe = .85f + .15f * (float) Math.cos(age * Math.PI / 20);
        ground(pass, view, camera, center, radius, age, .8f * form * fade * breathe);
        spikes(pass, view, camera, center, radius, .25f * form, .95f * form * fade);

        float phase = age % 40;
        if (age >= 6 && phase < 14) {
            float p = phase / 14;
            pass.material(ForbiddenVisualMaterials.FROST_DARK, out -> quad(out, view, camera, center.add(0, .012, 0), UP,
                    radius * (.6f + .45f * smooth(p)) / RING_UV, 0, .7f * (1 - smooth(p)) * smooth(p * 6) * fade, ink));
        }

        if (detail > .5f) {
            pass.material(ForbiddenVisualMaterials.FROST_GLINT, glints -> {
                for (int i = 0; i < 6; i++) {
                    float twinkle = Math.max(0, (float) Math.sin(age * .35f + i * 1.9f));
                    if (twinkle <= .05f) continue;
                    Vec3 tip = spikeBase(center, radius, i).add(spikeAxis(i).scale(.25 * form * spikeScale(i)));
                    facing(glints, view, camera, tip, .1f, age * .05f + i, .6f * twinkle * twinkle * fade * form, GLINT);
                }
            });
        }
    }

    private void triggered(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 center, float radius,
                           float e, float detail) {
        float fade = 1 - smooth((e - 3) / 7);
        float rise = smooth(e / 3);
        float life = smooth(e / 10);
        ground(pass, view, camera, center, radius, e, .8f * fade);
        spikes(pass, view, camera, center, radius, .25f + .65f * rise, .95f * fade);

        pass.material(ForbiddenVisualMaterials.FROST_RING, out -> quad(out, view, camera, center.add(0, .02, 0), UP,
                radius * (.45f + e / 12) / RING_UV, event.instance() * .37f, .9f * (1 - life) * smooth(e / .6f), ink));

        pass.material(ForbiddenVisualMaterials.FROST_GLINT, mist -> {
            int count = detail > .5f ? 10 : 5;
            int seed = event.instance();
            for (int i = 0; i < count; i++) {
                double angle = TAU * i / count + .3 * jitter(seed, i);
                double reach = radius * (.3 + .7 * life) * (.85 + .25 * jitter(seed, i + 31));
                double y = .15 + .9 * life * (.6 + .4 * jitter(seed, i + 57));
                Vec3 at = center.add(Math.cos(angle) * reach, y, Math.sin(angle) * reach);
                facing(mist, view, camera, at, .14f + .1f * life, e * .06f + i, .55f * (1 - life) * smooth(e), GLINT);
            }
        });
    }

    private void expired(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 center, float radius, float e) {
        float k = 1 - smooth(e / 8);
        ground(pass, view, camera, center, radius, e, .8f * k);
        spikes(pass, view, camera, center, radius, .25f * k, .9f * k);
    }

    private void ground(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 center, float radius, float age,
                        float alpha) {
        pass.material(ForbiddenVisualMaterials.FROST_GROUND, out -> quad(out, view, camera, center, UP, radius / GROUND_UV,
                (event.a().hashCode() & 255) * .0245f, alpha, ink));
    }

    /** A six-way frost rosette. Each tooth unfurls into a fan when the trap springs. */
    private void spikes(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 center, float radius,
                        float height, float alpha) {
        if (height < .02f || alpha <= .005f) return;
        float grow = Math.min(1, height * 4);
        float bloom = smooth((height - .25f) / .65f);
        if (!pass.facets(out -> {
            AncientFacets ice = new AncientFacets(out, view, camera);
            for (int i = 0; i < 6; i++) {
                double h = height * spikeScale(i);
                double angle = i * TAU / 6;
                Vec3 radial = new Vec3(Math.cos(angle), 0, Math.sin(angle)), across = radial.cross(UP);
                Vec3 root = spikeBase(center, radius, i);
                Vec3 inner = root.subtract(radial.scale(radius * .61 * grow));
                Vec3 tip = root.add(spikeAxis(i).scale(h));
                double width = (.093 + .077 * bloom) * grow;
                ice.gem(inner, root.add(0, .076 * grow, 0), across.scale(.095 * radius * grow), UP.scale(.026 * grow),
                        .62, ink, 0x7EC7EF, alpha * .78f);
                ice.frost(root, tip, width, angle + .5, ink, alpha);
                for (int sign = -1; sign <= 1; sign += 2) {
                    Vec3 toe = root.subtract(radial.scale(.035)).add(across.scale(sign * .046 * grow));
                    Vec3 end = toe.add(across.scale(sign * (.18 * grow + .18 * bloom)))
                            .add(radial.scale(-.11 * grow)).add(0, h * (sign > 0 ? .63 : .48), 0);
                    ice.frost(toe, end, width * .63, sign * .61, ink, alpha * .93f);
                }
            }
        })) return;
        pass.glass(foil -> {
            for (int i = 0; i < 6; i++) {
                double angle = i * TAU / 6;
                Vec3 x = new Vec3(Math.cos(angle), 0, Math.sin(angle));
                Vec3 at = center.add(x.scale(radius * .49)).add(0, .042, 0);
                AncientPrism.RIME.plane(foil, view, camera, at, x.scale(radius * .43 * grow),
                        x.cross(UP).scale(radius * .21 * grow), .91f * alpha, 0xBCF8FF);
            }
        });
    }

    private static Vec3 spikeBase(Vec3 center, float radius, int i) {
        double angle = i * TAU / 6;
        return center.add(Math.cos(angle) * radius * .93, -.04, Math.sin(angle) * radius * .93);
    }

    /** 略向外倾的刺轴。 */
    private static Vec3 spikeAxis(int i) {
        double angle = i * TAU / 6;
        return new Vec3(Math.cos(angle) * .25, 1, Math.sin(angle) * .25).normalize();
    }

    private double spikeScale(int i) {
        return 1 + .18 * jitter(event.a().hashCode(), i);
    }
}
