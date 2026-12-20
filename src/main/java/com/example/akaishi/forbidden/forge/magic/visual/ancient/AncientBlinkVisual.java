package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/** Confirmed blink from the server event, shown as an origin and destination exchange. */
final class AncientBlinkVisual implements AncientFxDirector.GraphEffect {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int LIFE = 12;
    private static final float RING_UV = .88f, VORTEX_UV = .9f;
    private static final float MIN_ANGLE = .0045f;

    private AncientSpellFx event;
    private int ink = 0x6FD3E8;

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
                && caster == Minecraft.getInstance().player && Minecraft.getInstance().options.getCameraType().isFirstPerson();
        float self = firstPerson ? .3f : 1f;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 start = event.a(), end = event.b();
        float spin = (float) (event.instance() * .37);

        pass.material(ForbiddenVisualMaterials.BLINK_RING, ring -> {
            if (detail > .5f) groundQuad(ring, view, camera, start.add(0, .05, 0),
                    (.4f + 1.2f * smooth(age / 6)) / RING_UV, spin + age * .08f,
                    .8f * smooth(age / .8f) * (1 - smooth((age - 2) / 6)), ink);
            groundQuad(ring, view, camera, end.add(0, .05, 0),
                    (1.4f - 1.1f * smooth(age / 3)) / RING_UV, -spin - age * .1f,
                    .8f * smooth(age / .6f) * (1 - smooth((age - 2) / 1.5f)) * self, ink);
        });
        float open = smooth(age / 1.5f) * (1 - smooth((age - 1.5f) / 7));
        float openEnd = smooth((age - 2) / 1.5f) * (1 - smooth((age - 3.5f) / 6.5f));
        pass.material(ForbiddenVisualMaterials.BLINK_SLIT, slit -> {
            this.slit(slit, view, camera, start, .55f * open, 2.1f, .9f * open, ink);
            this.slit(slit, view, camera, end, .35f * openEnd, 1.9f, .75f * openEnd * self, ink);
        });

        pass.material(ForbiddenVisualMaterials.BLINK_STREAK, streak ->
                streaks(streak, view, camera, start, end, age, detail <= .5f ? 3 : 6));

        if (age > 2.5f) pass.material(ForbiddenVisualMaterials.BLINK_VORTEX, vortex ->
                groundQuad(vortex, view, camera, end.add(0, .07, 0),
                        (.3f + smooth((age - 2.5f) / 5)) / VORTEX_UV, spin - age * .3f,
                        .75f * smooth(age - 2.5f) * (1 - smooth((age - 6) / 5)) * self, ink));

        Vec3 direction = end.subtract(start).normalize();
        pass.facets(out -> {
            AncientZephyr.blinkFacets(AncientInlay.at(out, view, camera, start, detail), direction,
                    false, age, open, ink);
            AncientZephyr.blinkFacets(AncientInlay.at(out, view, camera, end, detail), direction,
                    true, age, openEnd * self, ink);
        });
        if (detail > .5f) pass.glass(out -> {
            AncientZephyr.blinkFoil(out, view, camera, start, direction, false, age, open);
            AncientZephyr.blinkFoil(out, view, camera, end, direction, true, age, openEnd * self);
        });
    }

    private void streaks(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 start, Vec3 end,
                         float age, int count) {
        Vec3 path = end.subtract(start);
        double length = path.length();
        if (length < .1) return;
        Vec3 axis = path.scale(1 / length);
        Vec3 side = axis.cross(UP);
        side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 lift = side.cross(axis).normalize();
        float head = smooth(age / 3);
        float tail = smooth((age - 1.5f) / 5);
        float fade = 1 - smooth((age - 7) / 4);
        if (head - tail < .01f || fade <= 0) return;
        int samples = Mth.clamp((int) Math.ceil(length * 3 * (head - tail)) + 2, 3, 40);
        Vec3 base = start.add(0, .9, 0);
        for (int k = 0; k < count; k++) {
            double phase = k * 2 * Math.PI / count + event.instance() * .5;
            Vec3[] points = new Vec3[samples + 1];
            float[] alphas = new float[samples + 1], widths = new float[samples + 1];
            for (int i = 0; i <= samples; i++) {
                float f = (float) i / samples;
                double s = tail + (head - tail) * f;
                double angle = phase + s * length * 1.7;
                double radius = .12 + .28 * Math.sin(Math.PI * s);
                points[i] = base.add(path.scale(s)).add(side.scale(Math.cos(angle) * radius))
                        .add(lift.scale(Math.sin(angle) * radius));
                alphas[i] = .75f * fade * smooth(f / .5f) * (1 - .6f * smooth((f - .9f) / .1f));
                widths[i] = .05f;
            }
            ribbon(out, view, camera, points, alphas, widths, ink);
        }
    }

    private static void slit(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 feet,
                             float halfWidth, float height, float alpha, int rgb) {
        if (halfWidth <= .005f || alpha <= .005f) return;
        Vec3 middle = feet.add(0, height / 2, 0);
        float a = alpha * near(middle, camera);
        if (a <= .005f) return;
        Vec3 toCamera = new Vec3(camera.x - feet.x, 0, camera.z - feet.z);
        Vec3 across = toCamera.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : UP.cross(toCamera).normalize();
        across = across.scale(Math.max(halfWidth, MIN_ANGLE * middle.distanceTo(camera) / 2));
        Vec3 bottom = feet.add(0, -.05, 0), top = feet.add(0, height, 0);
        float low = a * near(bottom, camera), high = a * near(top, camera);
        emit(out, view, camera, bottom.subtract(across), 0, 0, rgb, low);
        emit(out, view, camera, bottom.add(across), 1, 0, rgb, low);
        emit(out, view, camera, top.add(across), 1, 1, rgb, high);
        emit(out, view, camera, top.subtract(across), 0, 1, rgb, high);
    }

    private static void groundQuad(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 center,
                                   float half, float spin, float alpha, int rgb) {
        if (half <= .01f || alpha <= .005f) return;
        float a = alpha * near(center, camera);
        Vec3 ex = new Vec3(Math.cos(spin), 0, Math.sin(spin)).scale(half);
        Vec3 ez = new Vec3(-Math.sin(spin), 0, Math.cos(spin)).scale(half);
        emit(out, view, camera, center.subtract(ex).subtract(ez), 0, 0, rgb, a);
        emit(out, view, camera, center.add(ex).subtract(ez), 1, 0, rgb, a);
        emit(out, view, camera, center.add(ex).add(ez), 1, 1, rgb, a);
        emit(out, view, camera, center.subtract(ex).add(ez), 0, 1, rgb, a);
    }
}
