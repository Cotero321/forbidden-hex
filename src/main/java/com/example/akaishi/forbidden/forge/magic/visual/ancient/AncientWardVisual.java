package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.geometry.VisualPulseRenderer;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStatusFx;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.magic.ancient.AncientSpellFx.Phase;

/** One lease for the orbit, with independent short-lived contacts at the selected plate. */
final class AncientWardVisual implements AncientFxDirector.GraphEffect {
    private static final double RADIUS = 1.7;
    private static final double HEIGHT = .75;
    private static final int RIM = 0xc9e0e9, PEAK = 0xfff1c9, SHADE = 0x334b60;
    private static final double[][] OUTLINE = {{0,.43}, {.28,.30}, {.25,-.07}, {.15,-.30}, {0,-.43},
            {-.15,-.30}, {-.25,-.07}, {-.28,.30}};
    private static final VisualPulseRenderer.Profile ABSORB = new VisualPulseRenderer.Profile(.52f, .07f, 8, 0x91bdd1, PEAK);
    private static final VisualPulseRenderer.Profile SHATTER = new VisualPulseRenderer.Profile(.74f, .09f, 12, 0xacbecd, PEAK);

    private AncientSpellFx event;
    private long birth, expiry, stopped = Long.MAX_VALUE, redistribute;
    private double[] previousOffsets = new double[0];
    private double contactOffset = Double.NaN;

    static boolean isContact(AncientSpellFx packet) {
        return packet.phase() == Phase.PULSE || packet.phase() == Phase.HIT;
    }

    boolean captureContact(AncientWardVisual orbit, AncientSpellFx contact) {
        int slot = contact.casterId();
        if (orbit.event == null || orbit.event.phase() != Phase.UPDATE || orbit.stopped != Long.MAX_VALUE
                || orbit.event.targetId() != contact.targetId() || orbit.previousOffsets.length != contact.p0()
                || slot < 0 || slot >= orbit.previousOffsets.length) return false;
        contactOffset = orbit.offset(slot, contact.worldTick());
        return true;
    }

    @Override public boolean fadeOnStop() { return true; }

    @Override public void onEvent(ClientLevel level, AncientSpellFx packet) {
        long now = packet.worldTick();
        if (packet.phase() == Phase.STOP || packet.phase() == Phase.END) {
            stopped = Math.min(stopped, now);
            expiry = stopped + 4;
            return;
        }
        if (event == null) birth = now;
        event = packet;
        if (isContact(packet)) {
            expiry = now + (packet.phase() == Phase.HIT ? SHATTER.durationTicks() : ABSORB.durationTicks());
            return;
        }
        int count = Mth.clamp((int) packet.p0(), 0, 64);
        if (count != previousOffsets.length) {
            int removed = (packet.flags() & 255) - 1;
            double[] offsets = new double[count];
            for (int i = 0; i < count; i++) {
                int old = i >= removed ? i + 1 : i;
                offsets[i] = removed >= 0 && count + 1 == previousOffsets.length && old < previousOffsets.length
                        ? offset(old, now) : 360d * i / count;
            }
            previousOffsets = offsets;
            redistribute = now;
        }
        expiry = now + 9;
    }

    private double offset(int slot, double now) {
        double even = 360d * slot / previousOffsets.length;
        double t = Mth.clamp((now - redistribute) / 6, 0, 1);
        return even + Mth.wrapDegrees(previousOffsets[slot] - even) * (1 - t);
    }

    @Override public boolean tick(ClientLevel level) {
        return event != null && level.getGameTime() < expiry;
    }

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (event == null) return;
        double now = level.getGameTime() + (double) frame.partialTick();
        if (now < birth || now >= expiry) return;
        boolean contact = isContact(event);
        var wearer = level.getEntity(event.targetId());
        // Keep detached contact fragments where the shield intercepted the damage.
        if (!contact && wearer == null) return;
        Vec3 center = (contact ? event.b() : wearer.getPosition(frame.partialTick())).add(0, HEIGHT, 0);
        float detail = ClientVisualBudget.detailScale(level, center);
        if (detail <= 0) return;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        float age = (float) (now - birth);
        if (contact) {
            double angle = AncientStatusFx.orbitPhase(birth, event.p1()) + (Double.isFinite(contactOffset)
                    ? contactOffset : 360d * event.casterId() / Math.max(1, event.p0()));
            renderContact(pass, view, center, camera, angle, age, detail, event.phase() == Phase.HIT);
            return;
        }
        float strength = Math.min(1, age / 4);
        if (stopped != Long.MAX_VALUE) strength *= (float) ((expiry - now) / 4);
        float opacity = strength;
        double phase = AncientStatusFx.orbitPhase(now, event.p1());
        pass.facets(surface -> {
            var ink = new Ink(surface, view, camera);
            for (int slot = 0; slot < previousOffsets.length; slot++)
                plate(ink, new Panel(center, phase + offset(slot, now)), opacity, detail);
            for (int slot = 0; slot < previousOffsets.length; slot++) {
                Panel panel = new Panel(center, phase + offset(slot, now));
                AncientAegis.ward(AncientInlay.at(surface, view, camera, panel.origin, detail),
                        panel.side, panel.normal, opacity);
            }
        });
        if (detail >= .72f) pass.material(VisualMaterials.FLOW_ACCENT, flow -> {
            var ink = new Ink(flow, view, camera);
            for (int slot = 0; slot < previousOffsets.length; slot++) {
                Panel panel = new Panel(center, phase + offset(slot, now));
                for (int section = 0; section < 6; section++) {
                    double angle = panel.degrees - 11 - section * 3.9;
                    float alpha = opacity * .39f * (1f - section / 6f);
                    ink.quad(orbitPoint(center, angle, RADIUS - .032), orbitPoint(center, angle, RADIUS + .032),
                            orbitPoint(center, angle - 3.9, RADIUS + .021), orbitPoint(center, angle - 3.9, RADIUS - .021),
                            RIM, alpha, section / 6f, (section + 1) / 6f);
                }
            }
        });
    }

    private static void plate(Ink ink, Panel panel, float strength, float detail) {
        Vec3 ridge = panel.point(0, .065, .081);
        for (int i = 0; i < OUTLINE.length; i++) {
            int next = (i + 1) % OUTLINE.length;
            ink.triangle(ridge, panel.corner(i, .003), panel.corner(next, .003), i < 4 ? SHADE : 0x7096ad, .40f * strength);
            ink.quad(panel.corner(i, -.036), panel.corner(next, -.036), panel.corner(next, .003), panel.corner(i, .003),
                    SHADE, .72f * strength, 0, 1);
            ink.quad(panel.corner(i, .011), panel.corner(next, .011), panel.inset(next), panel.inset(i), RIM,
                    (i == 0 || i == 7 ? .92f : .66f) * strength, 0, 1);
        }
        if (detail < .60f) return;
        Vec3 top = panel.point(0, .19, .079), right = panel.point(.072, .058, .091);
        Vec3 bottom = panel.point(0, -.12, .070), left = panel.point(-.072, .058, .091);
        ink.triangle(top, right, bottom, PEAK, .86f * strength);
        ink.triangle(top, bottom, left, RIM, .48f * strength);
    }

    private static void renderContact(AncientPass pass, Matrix4f view, Vec3 center, Vec3 camera,
                                      double angle, float age, float detail, boolean broken) {
        Panel panel = new Panel(center, angle);
        var profile = broken ? SHATTER : ABSORB;
        float t = age / profile.durationTicks();
        Vec3 anchor = panel.point(0, .04, .10 + .16 * t);
        Matrix4f pulsePose = new Matrix4f(view).translate((float) (anchor.x - camera.x),
                (float) (anchor.y - camera.y), (float) (anchor.z - camera.z));
        pass.material(VisualMaterials.PULSE_FRONT, pulse ->
                VisualPulseRenderer.paint(pulse, pulsePose, panel.normal, profile, age, detail));
        pass.facets(vertices -> {
            var ink = new Ink(vertices, view, camera);
            float flash = Math.max(0, 1 - age / 3.5f);
            if (flash > 0) {
                Vec3 upper = anchor.add(0, .11 * flash, 0), lower = anchor.add(0, -.11 * flash, 0);
                Vec3 side = panel.side.scale(.055 * flash);
                ink.quad(upper, anchor.add(side), lower, anchor.subtract(side), PEAK, flash, 0, 1);
            }
            if (!broken) return;
            for (int i = 0; i < OUTLINE.length; i += detail >= .65f ? 1 : 2) {
                int next = (i + 1) % OUTLINE.length;
                double x = (OUTLINE[i][0] + OUTLINE[next][0]) * .5;
                double y = (OUTLINE[i][1] + OUTLINE[next][1]) * .5;
                double travel = t * (1.5 - .5 * t);
                Vec3 fragment = panel.point(x * (1 + travel), y + y * travel - .46 * t * t,
                        .08 + (.16 + .09 * (i % 3)) * travel);
                double shrink = 1 - .62 * t;
                Vec3 edge = panel.side.scale((OUTLINE[next][0] - OUTLINE[i][0]) * .40 * shrink)
                        .add(0, (OUTLINE[next][1] - OUTLINE[i][1]) * .40 * shrink, 0);
                Vec3 point = fragment.add(panel.side.scale(-x * .6 * shrink))
                        .add(panel.normal.scale(.13 * t)).add(0, -y * .47 * shrink, 0);
                ink.triangle(fragment.subtract(edge), fragment.add(edge), point,
                        i % 3 == 0 ? PEAK : RIM, .88f * (1 - t));
            }
        });
    }

    private static Vec3 orbitPoint(Vec3 center, double angle, double radius) {
        double radians = Math.toRadians(angle);
        return center.add(Math.cos(radians) * radius, -.24, Math.sin(radians) * radius);
    }

    private static final class Panel {
        final Vec3 origin, normal, side;
        final double degrees;

        Panel(Vec3 center, double degrees) {
            this.degrees = degrees;
            double radians = Math.toRadians(degrees);
            normal = new Vec3(Math.cos(radians), 0, Math.sin(radians));
            side = new Vec3(-normal.z, 0, normal.x);
            origin = center.add(normal.scale(RADIUS));
        }

        Vec3 point(double x, double y, double depth) {
            return origin.add(side.scale(x)).add(normal.scale(depth)).add(0, y, 0);
        }

        Vec3 corner(int i, double depth) { return point(OUTLINE[i][0], OUTLINE[i][1], depth); }
        Vec3 inset(int i) { return point(OUTLINE[i][0] * .85, OUTLINE[i][1] * .91, .020); }
    }

    private record Ink(EnergyGeometry.Sink vertices, Matrix4f pose, Vec3 camera) {
        void triangle(Vec3 a, Vec3 b, Vec3 c, int rgb, float alpha) { quad(a, b, c, c, rgb, alpha, 0, 1); }

        void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, float alpha, float u0, float u1) {
            vertex(a, rgb, alpha, u0, 0);
            vertex(b, rgb, alpha, u0, 1);
            vertex(c, rgb, alpha, u1, 1);
            vertex(d, rgb, alpha, u1, 0);
        }

        private void vertex(Vec3 point, int rgb, float alpha, float u, float v) {
            EnergyGeometry.vertex(vertices, pose, (float) (point.x - camera.x), (float) (point.y - camera.y),
                    (float) (point.z - camera.z), u, v, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f,
                    (rgb & 255) / 255f, alpha);
        }
    }
}
