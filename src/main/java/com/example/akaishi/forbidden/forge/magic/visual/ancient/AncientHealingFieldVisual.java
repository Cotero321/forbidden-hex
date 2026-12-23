package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.geometry.VisualPulseRenderer;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

final class AncientHealingFieldVisual implements AncientFxDirector.GraphEffect {
    private static final int FIELD_TICKS = 80, HEAL_TICKS = 15;
    private static final int MOSS = 0x459464, FERN = 0x92dab0, PALE = 0xe0f7af;
    private static final int GOLD = 0xffedb0;
    private static final float FLOOR = -.004f;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private AncientSpellFx packet;
    private long start, pulse = Long.MIN_VALUE;
    private VisualPulseRenderer.Profile wave;
    private boolean stopped, emitted;

    @Override public void onEvent(ClientLevel level, AncientSpellFx event) {
        if (event.phase() == AncientSpellFx.Phase.STOP || event.phase() == AncientSpellFx.Phase.END) {
            stopped = true;
            return;
        }
        Cue cue = Cue.from(event.flags());
        if (cue != Cue.FIELD && cue != Cue.FIELD_PULSE && cue != Cue.HEAL) return;
        long clock = Math.min(level.getGameTime(), event.worldTick());
        if (packet == null) {
            start = cue == Cue.HEAL ? clock : clock - (event.flags() & 65535);
            if (cue != Cue.HEAL) wave = new VisualPulseRenderer.Profile(Mth.clamp(event.p0(), 1, 8), .22f, 15, MOSS, PALE);
        }
        if (cue == Cue.FIELD_PULSE) pulse = clock;
        packet = event;
    }

    @Override public boolean tick(ClientLevel level) {
        if (stopped || packet == null) return false;
        long age = level.getGameTime() - start;
        if (wave != null) return age < FIELD_TICKS;
        if (age >= HEAL_TICKS) return false;
        if (!emitted && target(level) instanceof LivingEntity living) {
            emitted = true;
            if (AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_BLESSING_BLOOM)) return true;
            if (age <= 3 && ClientVisualBudget.detailScale(level, living.position()) > .5f) {
                Vec3 feet = living.position();
                double side = living.getBbWidth() * .62;
                double phase = packet.instance() * 2.399963;
                for (int i = 0; i < 2; i++, phase += Math.PI) {
                    double x = Math.cos(phase), z = Math.sin(phase);
                    AkaishiMagicParticles.photon(level, FERN, feet.x + x * side, feet.y + .24, feet.z + z * side,
                            -x * .015, .085, -z * .015, .55f, 1);
                }
            }
        }
        return true;
    }

    private net.minecraft.world.entity.Entity target(ClientLevel level) {
        var entity = level.getEntity(packet.targetId());
        return entity != null && entity.isAlive() ? entity : null;
    }

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (stopped || packet == null) return;
        float partial = frame.partialTick();
        float age = level.getGameTime() - start + partial;
        if (wave == null) {
            if (age >= 0 && age < HEAL_TICKS && target(level) instanceof LivingEntity living)
                paintHeal(level, frame, pass, living, age);
            return;
        }
        Vec3 center = packet.a();
        float detail = ClientVisualBudget.detailScale(level, center);
        float alpha = FxEnvelope.env(age, 3, 70, 7);
        if (detail <= 0 || alpha <= 0) return;
        Matrix4f base = new Matrix4f(frame.poseStack().last().pose());
        Vec3 camera = frame.camera().getPosition();
        Vec3 p = center.subtract(camera);
        Matrix4f pulseMatrix = new Matrix4f(base).translate((float) p.x, (float) (p.y + .025), (float) p.z);
        float pulseAge = pulse == Long.MIN_VALUE ? -1 : level.getGameTime() - pulse + partial;
        if (pulseAge >= 0 && pulseAge < wave.durationTicks()) {
            pass.material(VisualMaterials.PULSE_FRONT, pulseVertices ->
                    VisualPulseRenderer.paint(pulseVertices, pulseMatrix, UP, wave, pulseAge, detail));
        }
        boolean custom = GeometryPass.supportsMaterial(ForbiddenVisualMaterials.HEALING_VEIN);
        pass.facets(vertices -> {
            float radius = wave.radius();
            int segments = detail > .5f ? 56 : 32;
            float opening = FxEnvelope.smooth(age / 9f);
            float heartbeat = FxEnvelope.env(pulseAge, 1.5f, 1, 6);
            float outerBeat = FxEnvelope.env(pulseAge - 8, 2, 1, 6);
            boolean composited = PostComposite.inScope();
            Matrix4f matrix = new Matrix4f(pulseMatrix).translate(0, -.007f, 0)
                    .rotateX((float) Math.toRadians(90));
            ring(vertices, matrix, radius - (composited ? .07f : .05f), radius, segments, 0, 360,
                    composited ? PALE : MOSS, alpha * (composited ? .78f : .61f));
            ring(vertices, matrix, .15f, .31f + .13f * heartbeat, 28, 0, 360, GOLD,
                    alpha * (.22f + .60f * heartbeat));

            int branches = detail > .5f ? 6 : 3;
            int stemSteps = detail > .5f ? 12 : 7;
            for (int i = 0; i < branches; i++) {
                double angle = i * 2 * Math.PI / branches;
                ring(vertices, matrix, radius - .22f, radius - .14f, segments,
                        (float) Math.toDegrees(angle) - 16, 32, composited ? PALE : FERN,
                        alpha * (.49f + .47f * outerBeat));
                double curl = .30;
                float front = pulseAge / 10f;
                PathRibbon.emit(vertices, matrix, stemSteps, 1, 0, t -> {
                    Vec3 point = vinePoint(radius, angle, curl, opening * t);
                    double direction = angle + curl * opening * t;
                    Vec3 side = new Vec3(-Math.sin(direction), Math.cos(direction), 0);
                    double width = .033 + .022 * (1 - t);
                    float glow = pulseAge >= 0 ? frontLight((float) t, front) : 0;
                    return new PathRibbon.Section(
                            new PathRibbon.Edge(point.add(side.scale(width)), composited ? PALE : FERN,
                                    alpha * (.53f + .38f * glow)),
                            new PathRibbon.Edge(point.subtract(side.scale(width)), MOSS,
                                    alpha * (.31f + .44f * glow)));
                });
                if (pulseAge >= 0 && front < 1) {
                    Vec3 tip = vinePoint(radius, angle, curl, front * opening);
                    float spark = alpha * FxEnvelope.env(pulseAge, 1.5f, 6, 2.5f);
                    leaf(vertices, matrix, tip, angle + curl * front, .22f, .105f, GOLD, spark, false);
                }
            }
            if (!custom) paintFoliage(vertices, matrix, radius, branches, opening, age, pulseAge, alpha,
                    heartbeat, composited, detail, false);
            AncientBloom.grove(AncientInlay.at(vertices, base, camera, center, detail),
                    radius, opening, age, pulseAge, alpha);
        });
        if (custom) pass.material(ForbiddenVisualMaterials.HEALING_VEIN, out -> {
                float radius = wave.radius();
                int branches = detail > .5f ? 6 : 3;
                float opening = FxEnvelope.smooth(age / 9f);
                float heartbeat = FxEnvelope.env(pulseAge, 1.5f, 1, 6);
                boolean composited = PostComposite.inScope();
                Matrix4f matrix = new Matrix4f(pulseMatrix).translate(0, -.007f, 0)
                        .rotateX((float) Math.toRadians(90));
                paintFoliage(out, matrix, radius, branches, opening, age, pulseAge, alpha,
                        heartbeat, composited, detail, true);
            });
    }

    private static Vec3 vinePoint(float radius, double angle, double curl, double fraction) {
        double direction = angle + curl * fraction * fraction;
        double distance = radius * (.105 + .76 * fraction);
        return new Vec3(Math.cos(direction) * distance, Math.sin(direction) * distance, FLOOR);
    }

    private static float frontLight(float distance, float front) {
        return FxEnvelope.smooth(1f - Math.abs(distance - front) / .27f);
    }

    private static void paintFoliage(EnergyGeometry.Sink foliage, Matrix4f matrix, float radius, int branches,
                                     float opening, float age, float pulseAge, float alpha, float heartbeat,
                                     boolean composited, float detail, boolean custom) {
        for (int i = 0; i < branches; i++) {
            double angle = i * 2 * Math.PI / branches;
            for (int j = 0; j < 3; j++) {
                float t = .31f + j * .26f;
                float growth = FxEnvelope.smooth((age - j * 2) / 6f);
                if (growth <= 0) continue;
                float light = pulseAge >= 0 ? frontLight(t, pulseAge / 10f) : 0;
                double direction = angle + .30 * t + (j == 1 ? -.72 : .70);
                leaf(foliage, matrix, vinePoint(radius, angle, .30, t * opening), direction,
                        (.48f + .12f * j) * growth, (.14f + .02f * j) * growth,
                        light > .54f ? PALE : FERN, alpha * (.56f + .38f * light) * growth, custom);
            }
            float petal = .35f + heartbeat * .19f;
            leaf(foliage, matrix, new Vec3(.055 * Math.cos(angle), .055 * Math.sin(angle), FLOOR),
                    angle + .18, petal * opening, petal * .37f, PALE,
                    alpha * opening * (.74f + .25f * heartbeat), custom);
        }
    }

    private static void paintHeal(ClientLevel level, VisualPipelineFrame frame, AncientPass pass,
                                  LivingEntity living, float age) {
        Vec3 feet = living.getPosition(frame.partialTick());
        float detail = ClientVisualBudget.detailScale(level, feet);
        if (detail <= 0) return;
        Vec3 relative = feet.subtract(frame.camera().getPosition());
        Matrix4f matrix = new Matrix4f(frame.poseStack().last().pose())
                .translate((float) relative.x, (float) relative.y, (float) relative.z);
        float size = Math.max(living.getBbWidth() * .76f + .17f, .52f);
        float height = Mth.clamp(living.getBbHeight(), .45f, 3f);
        float rise = FxEnvelope.smooth(age / HEAL_TICKS);
        float alpha = FxEnvelope.env(age, 2, 3, 10);
        for (int arm = 0; arm < 2; arm++) {
            double phase = arm * Math.PI + age * .12;
            pass.facets(vertices -> PathRibbon.emit(vertices, matrix, detail > .5f ? 14 : 8, 1, 0, fraction -> {
                double angle = phase + fraction * 2.3;
                double radial = size * (1.08 - rise * .08 - fraction * .12);
                double y = height * (.13 + rise * .75 + fraction * .25) + .08;
                double x = Math.cos(angle) * radial, z = Math.sin(angle) * radial;
                float opacity = (float) fraction * alpha;
                double width = .108 * Math.sin(fraction * Math.PI * .82);
                return new PathRibbon.Section(new PathRibbon.Edge(new Vec3(x, y - width, z), FERN, opacity * .34f),
                        new PathRibbon.Edge(new Vec3(x, y + width, z), PALE, opacity * .91f));
            }));
        }
        float crest = FxEnvelope.env(age - 1, 3, 3, 8);
        if (crest <= 0 || living == frame.camera().getEntity() && !frame.camera().isDetached()) return;
        Matrix4f crestMatrix = new Matrix4f(matrix).translate(0, height + .19f + rise * .28f, 0)
                .rotate(frame.camera().rotation());
        float spread = FxEnvelope.smooth((age - 1f) / 6f);
        pass.facets(vertices -> {
            leaf(vertices, crestMatrix, Vec3.ZERO, .76 + .27 * spread,
                    .27f + .18f * spread, .105f + .03f * spread, PALE, crest, false);
            leaf(vertices, crestMatrix, Vec3.ZERO, 2.29 - .21 * spread,
                    .21f + .14f * spread, .084f + .025f * spread, FERN, crest * .91f, false);
        });
        pass.material(ForbiddenVisualMaterials.HEALING_VEIN, vertices -> {
            leaf(vertices, crestMatrix, Vec3.ZERO, .76 + .27 * spread,
                    .27f + .18f * spread, .105f + .03f * spread, PALE, crest, true);
            leaf(vertices, crestMatrix, Vec3.ZERO, 2.29 - .21 * spread,
                    .21f + .14f * spread, .084f + .025f * spread, FERN, crest * .91f, true);
        });
    }

    private static void ring(EnergyGeometry.Sink out, Matrix4f matrix, float inner, float outer, int segments,
                             float start, float span, int rgb, float alpha) {
        EnergyGeometry.ringBand(out, matrix, inner, outer, segments, start, span, alpha * .54f, alpha,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }

    private static void leaf(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 root, double angle, float length,
                             float width, int tint, float alpha, boolean custom) {
        Vec3 forward = new Vec3(Math.cos(angle), Math.sin(angle), 0);
        Vec3 lateral = new Vec3(-forward.y, forward.x, 0);
        Vec3 tip = root.add(forward.scale(length));
        if (custom) {
            point(out, matrix, root.subtract(lateral.scale(width)), 0, 0, tint, alpha);
            point(out, matrix, tip.subtract(lateral.scale(width)), 1, 0, tint, alpha);
            point(out, matrix, tip.add(lateral.scale(width)), 1, 1, tint, alpha);
            point(out, matrix, root.add(lateral.scale(width)), 0, 1, tint, alpha);
            return;
        }
        Vec3 middle = root.add(forward.scale(length * .48));
        Vec3 edgeA = middle.subtract(lateral.scale(width * .82));
        Vec3 edgeB = middle.add(lateral.scale(width * .82));
        point(out, matrix, root, 0, .5f, tint, alpha * .62f);
        point(out, matrix, edgeA, .48f, 0, tint, alpha * .68f);
        point(out, matrix, tip, 1, .5f, PALE, alpha * .91f);
        point(out, matrix, middle, .48f, .5f, PALE, alpha);
        point(out, matrix, root, 0, .5f, MOSS, alpha * .61f);
        point(out, matrix, middle, .48f, .5f, PALE, alpha);
        point(out, matrix, tip, 1, .5f, PALE, alpha * .91f);
        point(out, matrix, edgeB, .48f, 1, MOSS, alpha * .67f);
    }

    private static void point(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 p, float u, float v, int rgb, float alpha) {
        EnergyGeometry.vertex(out, matrix, (float) p.x, (float) p.y, (float) p.z, u, v,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }
}
