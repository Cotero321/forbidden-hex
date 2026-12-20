package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/** Endpoint sigils, vertical rifts, and counter-moving exchange bands. */
final class AncientSwapVisual implements AncientFxDirector.GraphEffect {
    private static final int LIFE = 12;
    private static final float SIGIL_UV = .82f, BOW = .6f;

    private AncientSpellFx event;
    private int ink = 0xB9C6D8;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (next.phase() != AncientSpellFx.Phase.PULSE || Cue.from(next.flags()) != Cue.ACTION) return;
        event = next;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    @Override
    public boolean tick(ClientLevel level) {
        return event != null && level.getGameTime() - event.worldTick() < LIFE;
    }

    @Override
    public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (event == null) return;
        float age = (float) (level.getGameTime() - event.worldTick()) + frame.partialTick();
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        boolean firstPerson = level.getEntity(event.casterId()) instanceof LivingEntity caster
                && caster == net.minecraft.client.Minecraft.getInstance().player
                && net.minecraft.client.Minecraft.getInstance().options.getCameraType().isFirstPerson();
        float self = firstPerson ? .3f : 1f;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 here = event.a(), there = event.b();
        float spin = (float) (event.instance() * .37);

        if (detail > .5f) pass.material(ForbiddenVisualMaterials.SWAP_SIGIL, sigil -> {
            float radius = .4f + .6f * smooth(age / 4);
            float alpha = .85f * smooth(age / .8f) * (1 - smooth((age - 2) / 8));
            quad(sigil, view, camera, here.add(0, .05, 0), UP, radius / SIGIL_UV, spin + age * .12f, alpha, ink);
            quad(sigil, view, camera, there.add(0, .06, 0), UP, radius / SIGIL_UV,
                    -spin - age * .12f, alpha * self, ink);
        });

        float open = smooth(age / 1.5f) * (1 - smooth((age - 1.5f) / 7));
        pass.material(ForbiddenVisualMaterials.SWAP_SLIT, rift -> {
            slit(rift, view, camera, here, .45f * open, 2.1f, .9f * open);
            slit(rift, view, camera, there, .45f * open, 2.1f, .9f * open * self);
        });

        pass.material(ForbiddenVisualMaterials.SWAP_BAND, band -> {
            bow(band, view, camera, here, there, age, 1, self);
            bow(band, view, camera, there, here, age, self, 1);
        });
        pass.facets(out -> {
            AncientZephyr.swap(AncientInlay.at(out, view, camera, here, detail), there.subtract(here),
                    BOW, age, 1, self, ink);
            AncientZephyr.swap(AncientInlay.at(out, view, camera, there, detail), here.subtract(there),
                    BOW, age, self, 1, ink);
        });
    }

    private void bow(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 from, Vec3 to, float age,
                     float fromWeight, float toWeight) {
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
            float endWeight = (float) (fromWeight + (toWeight - fromWeight) * s);
            alphas[i] = .8f * fade * smooth(f / .4f) * endWeight;
            widths[i] = .1f * (.55f + .45f * (float) Math.sin(Math.PI * s));
        }
        ribbon(out, view, camera, points, alphas, widths, ink);
    }

    private void slit(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 feet, float halfWidth,
                      float height, float alpha) {
        if (halfWidth <= .005f || alpha <= .005f) return;
        Vec3 toCamera = new Vec3(camera.x - feet.x, 0, camera.z - feet.z);
        Vec3 across = toCamera.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : UP.cross(toCamera).normalize();
        Vec3 center = feet.add(0, height / 2 - .05, 0);
        panel(out, view, camera, center, across.scale(halfWidth), UP.scale(height / 2), alpha, ink);
    }
}
