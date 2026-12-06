package com.example.akaishi.forbidden.cinematic;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import software.bernie.geckolib.core.keyframe.AnimationPoint;

import java.util.List;

/** Stateless sampling of a baked stage track at fractional clip ticks. */
public final class StageTrackEvaluator {
    private StageTrackEvaluator() {
    }

    public static Pose sample(StageTrack track, double tick) {
        double time = clipTick(track, tick);
        Vec3 position = sample(track.position, time, 0);
        Vec3 rotation = track.restRotation.add(sample(track.rotation, time, 0));
        return new Pose(track.pivot, new Vec3(-position.x, position.y, position.z),
                rotation, sample(track.scale, time, 1));
    }

    /** The lens X channel is a scalar in degrees. An unauthored channel uses the presentation's base FOV. */
    public static double lensFov(StageTrack lens, double tick, double baseFov) {

        return -sample(lens.position.x(), clipTick(lens, tick), -baseFov);
    }

    private static double clipTick(StageTrack track, double tick) {
        if (!Double.isFinite(tick)) {
            throw new IllegalArgumentException("Expected a finite clip tick");
        }
        return Math.max(0, Math.min(track.durationTicks, tick));
    }

    private static Vec3 sample(StageTrack.Channels channels, double tick, double defaultValue) {
        return new Vec3(sample(channels.x(), tick, defaultValue), sample(channels.y(), tick, defaultValue),
                sample(channels.z(), tick, defaultValue));
    }

    private static double sample(List<StageTrack.Segment> segments, double tick, double defaultValue) {
        if (segments.isEmpty()) {
            return defaultValue;
        }

        // GeckoLib chooses the first segment whose end is strictly after the sample.
        int first = 0;
        int last = segments.size();
        while (first < last) {
            int middle = (first + last) >>> 1;
            if (tick < segments.get(middle).endTick()) {
                last = middle;
            } else {
                first = middle + 1;
            }
        }
        if (first == segments.size()) {
            return (float) segments.get(first - 1).endValue();
        }

        StageTrack.Segment segment = segments.get(first);
        if (segment.cutAtEnd()) {
            // Placement at the authored cut tick comes from the next segment's start.
            return segment.startValue();
        }
        double elapsed = tick - (segment.endTick() - segment.length());
        AnimationPoint point = new AnimationPoint(null, elapsed, segment.length(), segment.startValue(), segment.endValue());
        return segment.easing().apply(point, segment.easingArgument(), elapsed / segment.length());
    }

    /** Pivot and displacement are model units. Rotation is in radians, with GeckoLib's baked signs. */
    public record Pose(Vec3 pivot, Vec3 displacement, Vec3 rotation, Vec3 scale) {
        /** For a direct child of stationary cg_root. The caller applies stage scale, yaw and world origin. */
        public Vec3 positionRelativeTo(Vec3 stagePivot) {
            return pivot.subtract(stagePivot).add(displacement).scale(1.0 / 16.0);
        }

        /** Multiply Z, Y then X, the same order as GeckoLib's bone render matrix. */
        public Quaterniond orientation() {
            return new Quaterniond().rotationZYX(rotation.z, rotation.y, rotation.x);
        }
    }
}
