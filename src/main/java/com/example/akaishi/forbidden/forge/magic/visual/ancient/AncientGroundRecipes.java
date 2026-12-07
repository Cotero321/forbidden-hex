package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.visual.SpellCircleAnimation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.*;
import static com.example.akaishi.forbidden.magic.ancient.AncientSpell.*;

final class AncientGroundRecipes {
    private static final Vec3 GROUND = new Vec3(0, .06, 0);

    private AncientGroundRecipes() { }

    static void paint(AncientFieldBrush brush, AncientSpellFx event, Cue cue, float age, float elapsed, Vec3 end, double distance) {
        float radius = event.p0();
        if (cue == Cue.FIELD_PULSE) {
            pulse(brush, event, elapsed, end);
            return;
        }
        if (cue == Cue.FINISH) {
            if (event.spell() == SANCTUARY) AncientSanctuaryVisual.release(brush, radius, elapsed);
            if (event.spell() == FROST_TRAP) frostSpikes(brush, 6, radius, .25f * (1 - elapsed / 8), 0);
            return;
        }
        switch (event.spell()) {
            case METEOR -> {
                if (age < event.p1()) {
                    if (distance <= 48) {
                        ritual(brush, 4, radius, age, .75f);
                        brush.ring(GROUND.add(0, 2.7, 0), radius * .25f, .08f, .55f, brush.rim);
                    } else if (age < event.p1() - 20) brush.ring(GROUND, radius, .16f, .7f, brush.rim);
                    float fraction = (age - event.p1() + 20) / 20;
                    if (fraction >= 0) {
                        Vec3 center = end.scale(1 - fraction * fraction);
                        Vec3 tail = center.add(end.normalize().scale(6));
                        brush.tube(center, tail, .6f, .012f, brush.ink, .50f);
                        brush.tube(center, tail, .15f, .005f, CORE, .70f);
                        brush.crystal(center, .75f, .82f, age * 9, brush.ink, .48f);
                        brush.crystal(center, .60f, .70f, age * 9, brush.shade, .85f);
                    }
                } else {
                    brush.ring(GROUND, radius, radius, .16f, brush.shade);
                    cracks(brush, radius, event.instance(), .6f);
                }
            }
            case FROST_TRAP -> {
                float rime = .45f + .15f * (float) Math.cos(age * Math.PI / 20);
                brush.ring(GROUND, radius, .075f, brush.shaded ? Math.max(.8f, rime) : rime, brush.rim);
                frostSpikes(brush, 6, radius, .25f, 0);
            }
            case SANCTUARY -> AncientSanctuaryVisual.field(brush, radius, age);
            case HEALING_FIELD, TORMENT -> {
                ritual(brush, event.spell().tier(), radius, age, .72f);
                if (event.spell() == TORMENT) spikes(brush, 4, radius * .7f, .55f, Math.PI / 4);
            }
            case GRAVITY_WELL -> AncientGravityVisual.field(brush, radius, age, event.instance());
            case THUNDERCLOUD -> AncientThundercloudVisual.field(brush, radius, age, event.instance());
            case ARCANE_STORM -> {
                brush.ring(GROUND, radius, .1f, .65f, brush.rim);
                brush.spiral(GROUND.add(0, .08, 0), radius, 3, 1, age * 4.5f, .7f);
                if ((int) age % 6 < 3) {
                    double angle = Math.floor(age / 6) * 2.4 + event.instance();
                    Vec3 start = radial(angle, 1.1, .2), knee = start.add(.4, .7, .25);
                    brush.tube(start, knee, .06f, .04f, brush.rim, .8f);
                    brush.tube(knee, start.add(.2, 1.5, -.1), .055f, .01f, CORE, .8f);
                }
            }
            default -> { }
        }
    }

    private static void pulse(AncientFieldBrush brush, AncientSpellFx event, float elapsed, Vec3 end) {
        float radius = event.p0();
        float fade = Math.max(0, 1 - elapsed / 10);
        switch (event.spell()) {
            case FROST_TRAP -> {
                frostSpikes(brush, 6, radius, (.25f + .65f * Math.min(1, elapsed / 3)) * fade, 0);
                brush.ring(GROUND, radius * (.45f + elapsed / 12), .1f, fade, brush.rim);
            }
            case GRAVITY_WELL -> AncientGravityVisual.pulse(brush, radius, elapsed, event.instance());
            default -> {
                float expansion = .28f + .87f * (1 - fade);
                brush.ring(GROUND.add(0, .025, 0), radius * expansion, .12f, .82f * fade, brush.rim);
            }
        }
    }

    private static void ritual(AncientFieldBrush brush, int layers, float radius, float age, float alpha) {
        for (int index = 0; index < layers; index++) {
            float progress = SpellCircleAnimation.layerProgress(3 - index, Math.min(1, (age + 1) / 16));
            float size = SpellCircleAnimation.radius(index, radius * 1.08f, 1);
            Vec3 at = GROUND.add(0, .04 * index, 0);
            float spin = SpellCircleAnimation.spin(index, age / 20);
            brush.arc(at, UP, size, .06f, spin, 360 * progress, alpha, brush.ink);
            if (brush.detail > .5f && progress > .6f) for (int seal = 0; seal < 4; seal++) {
                brush.arc(at, UP, size * .92f, .1f, spin + seal * 90, 20, alpha * .8f, brush.rim);
                if (seal == index) brush.groundMark(at.add(radial(Math.toRadians(-spin - seal * 90), size * .81f, .012)), .12f, index + 1, alpha * .75f);
            }
        }
    }

    private static void cracks(AncientFieldBrush brush, float radius, int seed, float alpha) {
        for (int arm = 0; arm < 6; arm++) {
            double angle = arm * Math.PI / 3 + seed * .63;
            Vec3 middle = radial(angle + .24 * (arm % 2 == 0 ? 1 : -1), radius * .52, .06);
            brush.tube(GROUND, middle, .065f, .04f, brush.ink, alpha);
            brush.tube(middle, radial(angle, radius, .06), .04f, .008f, brush.rim, alpha);
        }
    }

    private static void spikes(AncientFieldBrush brush, int count, float radius, float height, double angle) {
        for (int index = 0; index < count; index++)
            brush.crystal(radial(angle + index * 2 * Math.PI / count, radius * .93, .06 + height / 2),
                    .08f, height / 2, index * 37, brush.rim, .72f);
    }

    /** II06 冰霜陷阱尖刺：光影启用时走发光晶体，否则与 {@link #spikes} 完全相同。 */
    private static void frostSpikes(AncientFieldBrush brush, int count, float radius, float height, double angle) {
        if (!brush.shaded) {
            spikes(brush, count, radius, height, angle);
            return;
        }
        for (int index = 0; index < count; index++)
            brush.glowCrystal(radial(angle + index * 2 * Math.PI / count, radius * .93, .06 + height / 2),
                    .08f, height / 2, index * 37, brush.rim, .85f);
    }

}
