package com.example.akaishi.forbidden.visual.api.client.motion;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.visual.api.trail.VisualTrail;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;

/**
 * Client-only crystal burst. One instance per host effect. Age zero is the release, not the cast.
 * Use the same instance for seeks. Only unseen steps perform queries and charge the supplied channel.
 */
public final class MotionSequence {
    public static final int DURATION = 80;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    record Span(Vec3 from, Vec3 to, List<VisualTrail.Sample> trail, int birth, int life,
                float size, float phase, boolean gold) { }
    record Mark(MotionContact hit, int birth, int life, float angle) { }
    record Step(List<Span> spans, List<Mark> marks) { }

    private static final class Particle {
        final int birth, life;
        final float phase, size;
        final boolean gold;
        VisualTrail trail;
        final MotionFields.DistanceEmitter distance;
        Vec3 position, velocity;
        int contacts;
        boolean marked;

        Particle(Vec3 position, Vec3 velocity, int birth, int life, float phase, float size,
                 boolean gold, boolean shard) {
            this.position = position;
            this.velocity = velocity;
            this.birth = birth;
            this.life = life;
            this.phase = phase;
            this.size = size;
            this.gold = gold;
            trail = shard ? new VisualTrail() : null;
            distance = shard ? new MotionFields.DistanceEmitter(.82) : null;
        }
    }

    private final Vec3 center, forward;
    private final long seed;
    private final double windPhase;
    private final ClientVisualBudget.Channel budget;
    private final List<Particle> particles = new ArrayList<>();
    private final List<Mark> marks = new ArrayList<>();
    private final List<Step> tape = new ArrayList<>(DURATION);
    private ClientLevel world;
    private boolean stopped;
    private int births, denied, probes, rebounds, slides, ripples, imprints, peak;

    public MotionSequence(long seed, Vec3 center, Vec3 forward, ClientVisualBudget.Channel budget) {
        if (!Double.isFinite(center.lengthSqr()) || !Double.isFinite(forward.lengthSqr())) {
            throw new IllegalArgumentException("Invalid motion anchor or direction");
        }
        this.seed = seed;
        this.windPhase = new SplittableRandom(seed).nextDouble(2 * Math.PI);
        this.center = center;
        this.forward = forward.normalize();
        this.budget = Objects.requireNonNull(budget);
    }

    public void tick(ClientLevel level, int age) {
        if (stopped) return;
        if (level == null || (world != null && world != level)) {
            clear();
            return;
        }
        if (age < 0) return;
        world = level;
        while (tape.size() <= age && tape.size() < DURATION) advance(tape.size());
    }

    /** Pass an untranslated world frame and a host-owned buffer. Never asks the level for geometry. */
    public void draw(PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffer, float age) {
        if (frame.level() != world || !(age >= 0 && age < tape.size())) return;
        float detail = ClientVisualBudget.detailScale(center.distanceToSqr(frame.camera().getPosition()));
        if (detail > 0) MotionPainter.paint(frame, buffer, tape.get((int) age), age, detail);
    }

    /** Terminal stop. Discard the instance. Scrubbing and replay use tick without clearing. */
    public void clear() {
        stopped = true;
        particles.clear();
        marks.clear();
        tape.clear();
        world = null;
        births = denied = probes = rebounds = slides = ripples = imprints = peak = 0;
    }

    public String diagnostics() {
        return "motion steps=" + tape.size() + " born=" + births + " denied=" + denied + " peak=" + peak
                + " sweeps=" + probes + " rebound=" + rebounds + " slide=" + slides
                + " imprint=" + imprints + " ripple=" + ripples;
    }

    private boolean admitted(Vec3 point) {
        if (!budget.reserve(world, point, 1)) {
            denied++;
            return false;
        }
        births++;
        return true;
    }

    private void release(int tick, float detail) {
        int count = tick == 0 ? 13 : 5;
        for (int i = 0; i < count; i++) {
            // Independent random stream per candidate. A denied birth never shifts the next sample.
            var random = new SplittableRandom(seed + tick * 127L + i);
            if (i >= Math.round(count * detail) || !admitted(center)) continue;
            Vec3 dir = MotionFields.sphere(.1 + .74 * random.nextDouble(), i * .61803398875 % 1);
            // Gold facets hover around the opening while the blue shell falls and scatters.
            boolean gold = i % 4 == 0;
            Vec3 velocity = gold ? dir.scale(.084).add(0, .062, 0)
                    : dir.scale(.14 + random.nextDouble() * .16)
                            .add(forward.scale(tick == 0 ? .085 : -.065)).add(0, .058, 0);
            particles.add(new Particle(center, velocity, tick, (gold ? 51 : 28) + random.nextInt(14),
                    random.nextFloat() * 6.283f, .034f + random.nextFloat() * .033f, gold, true));
        }
    }

    private void advance(int tick) {
        float detail = ClientVisualBudget.detailScale(world, center);
        if ((tick == 0 || tick == 4) && detail > 0) release(tick, detail);
        marks.removeIf(mark -> tick >= mark.birth + mark.life || !mark.hit.supported(world));
        List<Mark> visible = List.copyOf(marks);
        List<Span> spans = new ArrayList<>(particles.size());
        List<Particle> next = new ArrayList<>();
        for (Particle p : particles) {
            Vec3 from = p.position;
            boolean shard = p.trail != null;
            int age = tick - p.birth;
            Vec3 offset = from.subtract(center);
            boolean orbit = p.gold && shard;
            Vec3 force = MotionFields.radial(offset, age < 4 ? -.023 : orbit ? .024 : .009, 3.6)
                    .add(MotionFields.vortex(offset, UP, shard ? .013 : .022, 3.2))
                    .add(MotionFields.curl(offset, tick * .12 + windPhase).scale(shard ? .003 : .007));
            double gravity = !shard ? .001 : orbit && age < 32 ? -.002 : -.017;
            p.velocity = p.velocity.scale(shard ? .946 : .89).add(force).add(0, gravity, 0);
            Vec3 end = from.add(p.velocity);
            if (!MotionContact.loaded(world, from, end)) continue;
            probes++;
            MotionContact hit = MotionContact.sweepLoaded(world, from, end);
            p.position = hit == null ? end : hit.point();
            if (shard) {
                p.trail.add(from, tick, 3);
                if (detail >= .85f && age < 15) {
                    p.distance.sample(from, p.position, 1, at ->
                            spark(next, at, p.velocity.scale(-.09), tick + 1, p.phase, p.gold));
                }
            }
            spans.add(new Span(from, p.position, shard ? p.trail.samples() : List.of(),
                    p.birth, p.life, p.size, p.phase, p.gold));
            boolean expired = age + 1 >= p.life;
            if (hit != null) {
                if (!shard) continue;
                p.contacts++;
                if (!p.marked || hit.water()) p.marked = imprint(hit, tick + 1, p.phase);
                if (hit.water() || p.contacts > 5 || p.velocity.lengthSqr() < .0006) {
                    expired = true;
                } else {
                    boolean bounce = p.contacts == 1 && p.velocity.dot(hit.normal()) < -.055;
                    if (bounce) rebounds++; else slides++;
                    p.velocity = MotionFields.response(p.velocity, hit.normal(), bounce ? .42 : 0, .68);
                    // Never stretch the incoming ribbon through a rebound.
                    if (bounce) p.trail = new VisualTrail();
                    p.distance.reset();
                }
            }
            if (!expired) next.add(p);
            else if (shard && detail >= .7f) {
                Vec3 normal = hit == null ? UP : hit.normal();
                Vec3 side = MotionFields.disc(normal, .067, .9, p.phase / 6.283);
                spark(next, p.position, normal.scale(.068).add(side), tick + 1, p.phase, true);
                spark(next, p.position, normal.scale(.041).subtract(side), tick + 1, p.phase, false);
            }
        }
        peak = Math.max(peak, spans.size());
        particles.clear();
        particles.addAll(next);
        tape.add(new Step(List.copyOf(spans), visible));
    }

    private void spark(List<Particle> next, Vec3 at, Vec3 velocity, int birth, float phase, boolean gold) {
        if (birth < DURATION && admitted(at)) {
            next.add(new Particle(at, velocity, birth, 10, phase, .021f, gold, false));
        }
    }

    private boolean imprint(MotionContact hit, int birth, float phase) {
        if (hit.radius() < .054f || hit.normal().y < 0) return false;
        for (Mark old : marks) {
            if (old.hit.point().distanceToSqr(hit.point()) < .036 && old.hit.normal().equals(hit.normal())
                    && old.hit.water() == hit.water()) return false;
        }
        if (hit.water()) ripples++; else imprints++;
        marks.add(new Mark(hit, birth, Math.min(DURATION - birth, hit.water() ? 18 : 32), phase));
        return true;
    }
}
