package com.example.akaishi.forbidden.visual.api.client.motion;

import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/** Fixed-step operators. Positions in blocks, velocity in blocks/tick, acceleration in blocks/tick². */
public final class MotionFields {
    private MotionFields() { }

    /** Signed strength: positive pulls toward the center, negative pushes away. Soft core avoids singularities. */
    public static Vec3 radial(Vec3 offset, double strength, double radius) {
        double distance = offset.length();
        if (!(distance < radius)) return Vec3.ZERO;
        double weight = 1 - distance / radius;
        return offset.scale(-strength * weight * weight / Math.max(distance, radius * .08));
    }

    /** Acceleration about an infinite axis, with independent core and outside falloff. */
    public static Vec3 vortex(Vec3 offset, Vec3 axis, double strength, double radius) {
        Vec3 tangent = axis.normalize().cross(offset);
        double r = tangent.length();
        if (!(r < radius)) return Vec3.ZERO;
        return tangent.scale(strength * (1 - r / radius) / Math.max(r, radius * .15));
    }

    /** Analytic curl of a two-octave sinusoidal vector potential. Offset stays local to the effect. */
    public static Vec3 curl(Vec3 offset, double phase) {
        double x = offset.x * 2.1, y = offset.y * 2.1, z = offset.z * 2.1;
        // Each component is independent of its own coordinate, so divergence is zero.
        return new Vec3(
                Math.sin(z + phase) * Math.cos(y) - .38 * Math.cos(y * 2.7 - phase),
                Math.sin(x - phase) * Math.cos(z) - .38 * Math.cos(z * 2.7 + phase),
                Math.sin(y + phase) * Math.cos(x) - .38 * Math.cos(x * 2.7 + phase));
    }

    /** Uniform surface direction. Both inputs in [0, 1). */
    public static Vec3 sphere(double u, double v) {
        double y = 1 - 2 * u, r = Math.sqrt(Math.max(0, 1 - y * y));
        return new Vec3(r * Math.cos(2 * Math.PI * v), y, r * Math.sin(2 * Math.PI * v));
    }

    /** Oriented uniform disc, useful both for emission and for tangential secondary motion. */
    public static Vec3 disc(Vec3 normal, double radius, double u, double v) {
        Vec3 n = normal.normalize();
        Vec3 side = n.cross(Math.abs(n.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        double angle = 2 * Math.PI * v;
        return side.scale(Math.cos(angle)).add(n.cross(side).scale(Math.sin(angle))).scale(radius * Math.sqrt(u));
    }

    /** Set restitution to zero to slide along the face. */
    public static Vec3 response(Vec3 velocity, Vec3 normal, double restitution, double retention) {
        Vec3 n = normal.normalize();
        double speed = velocity.dot(n);
        if (speed >= 0) return velocity;
        return velocity.subtract(n.scale(speed)).scale(retention).subtract(n.scale(speed * restitution));
    }

    /** One cursor per continuous path. Drops over-budget samples without accumulating deferred bursts. */
    public static final class DistanceEmitter {
        private final double spacing;
        private double carry;

        public DistanceEmitter(double spacing) {
            if (!Double.isFinite(spacing) || spacing < 1e-5) throw new IllegalArgumentException("Invalid spacing");
            this.spacing = spacing;
        }

        public void reset() { carry = 0; }

        public void sample(Vec3 from, Vec3 to, int limit, Consumer<Vec3> emit) {
            double length = from.distanceTo(to);
            if (!Double.isFinite(length) || length > 8) {
                reset();
                return;
            }
            if (length < 1e-10) return;
            double next = spacing - carry;
            int count = (int) Math.floor((carry + length) / spacing);
            carry = Math.max(0, carry + length - count * spacing);
            for (int i = 0; i < Math.min(count, limit); i++) {
                emit.accept(from.lerp(to, Math.min(1, (next + i * spacing) / length)));
            }
        }
    }
}
