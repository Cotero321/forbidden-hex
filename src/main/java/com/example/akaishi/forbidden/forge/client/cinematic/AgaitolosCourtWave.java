package com.example.akaishi.forbidden.forge.client.cinematic;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/** The door-facing half of the wave on the palace's north-facing blackstone staircase. */
final class AgaitolosCourtWave {
    private static final int ARC_SEGMENTS = 64;
    private static final double HALF_STEP = .5;
    private static final double CLEARANCE = .025;
    private static final double LIMIT = 17.25;

    private AgaitolosCourtWave() {}

    record Sample(Vec3 point, double travel) {}
    record Quad(Sample a, Sample b, Sample c, Sample d) {}

    static double distance(double age) {
        return Math.min(LIMIT, .31 * Math.min(Math.max(age, .5), 20) + .65 * Math.max(0, age - 20));
    }

    // Travel is horizontal distance from K plus the descent already crossed. Clip each band to
    // each individual tread and riser before joining its angular samples.
    static void band(double back, double front, Consumer<Quad> emit) {
        double from = 0;
        for (int step = 0; from + step * HALF_STEP < front; step++) {
            double drop = step * HALF_STEP;
            // K is at v111.5. The first risers are at v113.5 and v114, then repeat every two blocks.
            double edge = 2 + 2 * (step / 2) + HALF_STEP * (step % 2);
            strip(back, front, from, edge, drop, false, emit);
            strip(back, front, edge, edge, drop, true, emit);
            from = edge;
        }
    }

    private static void strip(double back, double front, double from, double edge, double drop,
                              boolean riser, Consumer<Quad> emit) {
        double reach = front - drop;
        if (reach <= from) return;
        double start = Math.asin(from / reach);
        double inner = back - drop - (riser ? HALF_STEP : 0);
        if (inner > edge) {
            double end = Math.asin(edge / inner);
            arc(start, end, back, front, from, edge, drop, riser, emit);
            arc(Math.PI - end, Math.PI - start, back, front, from, edge, drop, riser, emit);
        } else {
            arc(start, Math.PI - start, back, front, from, edge, drop, riser, emit);
        }
    }

    private static void arc(double start, double end, double back, double front, double from, double edge,
                            double drop, boolean riser, Consumer<Quad> emit) {
        double span = end - start;
        int segments = Math.max(1, (int) Math.ceil(ARC_SEGMENTS * span / Math.PI));
        Slice previous = slice(start, back, front, from, edge, drop, riser);
        for (int i = 1; i <= segments; i++) {
            double angle = start + span * i / segments;
            Slice next = slice(angle, back, front, from, edge, drop, riser);
            if (previous.hasWidth() || next.hasWidth()) {
                emit.accept(new Quad(previous.back(), next.back(), next.front(), previous.front()));
            }
            previous = next;
        }
    }

    private static Slice slice(double angle, double back, double front, double from, double edge,
                               double drop, boolean riser) {
        double sin = Math.sin(angle);
        double cos = Math.cos(angle);
        if (riser) {
            double radius = edge / sin;
            double upper = Mth.clamp(back - drop - radius, 0, HALF_STEP);
            double lower = Mth.clamp(front - drop - radius, 0, HALF_STEP);
            double x = radius * cos;
            return new Slice(new Sample(new Vec3(x, -drop - upper + CLEARANCE, edge + CLEARANCE),
                            radius + drop + upper),
                    new Sample(new Vec3(x, -drop - lower + CLEARANCE, edge + CLEARANCE),
                            radius + drop + lower), lower > upper);
        }
        double min = from == 0 ? 0 : from / sin;
        double max = sin < 1e-8 ? Double.POSITIVE_INFINITY : edge / sin;
        double inner = Mth.clamp(back - drop, min, max);
        double outer = Mth.clamp(front - drop, min, max);
        return new Slice(new Sample(new Vec3(inner * cos, -drop + CLEARANCE, inner * sin), inner + drop),
                new Sample(new Vec3(outer * cos, -drop + CLEARANCE, outer * sin), outer + drop), outer > inner);
    }

    private record Slice(Sample back, Sample front, boolean hasWidth) {}
}
