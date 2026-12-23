package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.visual.api.effect.VisualEffectAsset;
import com.example.akaishi.forbidden.visual.api.effect.VisualEffectAsset.Layer;
import net.minecraft.world.phys.Vec3;

import java.util.SplittableRandom;

/** Scene-local positions in blocks. Rotation keys are degrees, simulation time is in ticks. */
final class EffectMotion {
    private EffectMotion() {}

    static float smooth(float value) {
        float t = Math.max(0, Math.min(1, value));
        return t * t * (3 - 2 * t);
    }

    static Vec3 rotateZ(Vec3 point, float degrees) {
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a);
        return new Vec3(c * point.x - s * point.y, s * point.x + c * point.y, point.z);
    }

    static Vec3 tip(Layer layer, float age) {
        return tip(layer, age, null);
    }

    static Vec3 tip(Layer layer, float age, Vec3 span) {
        float tick = age - layer.startTick();
        var key = layer.sample(tick);
        Vec3 from = span != null ? Vec3.ZERO : layer.vector("from");
        Vec3 to = span != null ? span : layer.vector("to");
        if (layer.kind() == VisualEffectAsset.Kind.BEAM) {
            return from.add(rotateZ(to.subtract(from), key.spin())).add(key.offset());
        }
        float t = Math.max(0, Math.min(1, tick / layer.durationTicks()));
        return from.lerp(to, t).add(0, layer.number("lift") * Math.sin(Math.PI * t), 0).add(key.offset());
    }

    static Vec3 center(VisualEffectAsset asset, Layer layer, float age) {
        return center(asset, layer, age, null);
    }

    static Vec3 center(VisualEffectAsset asset, Layer layer, float age, Vec3 span) {
        Vec3 local = layer.vector("position").add(layer.sample(age - layer.startTick()).offset());
        String follow = layer.text("follow");
        if (!follow.isEmpty()) {
            for (Layer parent : asset.layers()) {
                if (follow.equals(parent.id())) return tip(parent, age, span).add(local);
            }
        }
        return local;
    }

    private static Vec3 sphere(double u, double v) {
        double y = 1 - 2 * u, r = Math.sqrt(Math.max(0, 1 - y * y)), a = 2 * Math.PI * v;
        return new Vec3(r * Math.cos(a), y, r * Math.sin(a));
    }

    private static Vec3 oriented(Vec3 axis, double cos, double azimuth) {
        Vec3 side = axis.cross(Math.abs(axis.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        double a = 2 * Math.PI * azimuth;
        Vec3 rim = side.scale(Math.cos(a)).add(axis.cross(side).scale(Math.sin(a)));
        return axis.scale(cos).add(rim.scale(Math.sqrt(Math.max(0, 1 - cos * cos))));
    }

    record Particle(int born, Vec3 base, Vec3 drift, Vec3 scatter, float radius, int color) {
        Vec3 position(Layer layer, float age, float spin) {
            double angle = Math.toRadians(age * layer.number("swirl") + spin);
            double c = Math.cos(angle), s = Math.sin(angle), drag = layer.number("drag");
            double travel = drag == 0 ? age : -Math.expm1(-drag * age) / drag;
            return base.add(drift.add(c * scatter.x + s * scatter.z, scatter.y,
                    c * scatter.z - s * scatter.x).scale(travel))
                    .add(0, -.5 * layer.number("gravity") * age * age, 0);
        }
    }

    static Particle spawn(Layer layer, int seed, int born, long ordinal, Vec3 origin) {
        // Same independent Java 17 random stream as the offline animation track (32-bit ordinal product).
        var rng = new SplittableRandom((long) seed + (int) ordinal * 73856093);
        double u = rng.nextDouble(), v = rng.nextDouble(), w = rng.nextDouble();
        Vec3 velocity = layer.vector("velocity");
        double speed = velocity.length(), spread = layer.number("spread"), extent = layer.number("extent");
        Vec3 axis = speed > 0 ? velocity.scale(1 / speed) : new Vec3(0, 1, 0);
        Vec3 scatter = sphere(u, v).scale(spread * Math.cbrt(w));
        String shape = layer.text("shape");
        switch (shape) {
            case "cone" -> {
                double cos = 1 - u * (1 - Math.cos(Math.toRadians(layer.number("cone"))));
                scatter = oriented(axis, cos, v).scale(Math.max(0, speed + (2 * w - 1) * spread));
                velocity = Vec3.ZERO;
            }
            case "disc", "ring" -> origin = origin.add(oriented(axis, 0, rng.nextDouble())
                    .scale(extent * (shape.equals("disc") ? Math.sqrt(rng.nextDouble()) : 1)));
            case "volume", "shell" -> origin = origin.add(sphere(rng.nextDouble(), rng.nextDouble())
                    .scale(extent * (shape.equals("volume") ? Math.cbrt(rng.nextDouble()) : 1)));
        }
        float radius = layer.number("radius") * (float) (.55 + rng.nextDouble() * .72);
        return new Particle(born, origin, velocity, scatter, radius,
                rng.nextDouble() > .78 ? layer.accent() : layer.color());
    }
}
