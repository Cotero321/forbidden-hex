package com.example.akaishi.forbidden.visual.api.timeline;

import java.util.List;
import java.util.Objects;

/** Piecewise keyframes. Each left key selects the interpolation to its right. Times are in caller units. */
public final class FxCurve {
    public enum Ease {
        STEP, LINEAR, SMOOTH, IN, OUT, BEZIER;

        public float apply(float t) {
            float x = Math.max(0, Math.min(1, t));
            return switch (this) {
                case STEP -> x < 1 ? 0 : 1;
                case LINEAR -> x;
                case SMOOTH -> x * x * (3 - 2 * x);
                case IN -> x * x;
                case OUT -> 1 - (1 - x) * (1 - x);
                case BEZIER -> cubic(x, .18f, .8f, .3f, 1);
            };
        }
    }

    public record Key(float time, float value, Ease ease, float x1, float y1, float x2, float y2) {
        public Key {
            Objects.requireNonNull(ease);
            if (!Float.isFinite(time) || !Float.isFinite(value) || !(x1 >= 0 && x1 <= 1)
                    || !(x2 >= 0 && x2 <= 1) || !(Math.abs(y1) <= 8 && Math.abs(y2) <= 8)
                    || Math.abs(time) > 1e6f || Math.abs(value) > 1e6f)
                throw new IllegalArgumentException("Invalid curve key");
        }

        public Key(float time, float value, Ease ease) {
            this(time, value, ease, .18f, .8f, .3f, 1);
        }

        public Key(float time, float value) { this(time, value, Ease.SMOOTH); }
    }

    private final List<Key> keys;

    public FxCurve(List<Key> keys) {
        if (keys.isEmpty() || keys.size() > 128) throw new IllegalArgumentException("Expected 1..128 keys");
        this.keys = List.copyOf(keys);
        for (int i = 1; i < keys.size(); i++) {
            if (keys.get(i).time <= keys.get(i - 1).time) throw new IllegalArgumentException("Keys out of order");
        }
    }

    public static FxCurve of(Key... keys) { return new FxCurve(List.of(keys)); }
    public List<Key> keys() { return keys; }

    public float value(float time) {
        if (!Float.isFinite(time)) throw new IllegalArgumentException("Invalid curve time");
        int left = 0, right = keys.size() - 1;
        if (time <= keys.get(left).time) return keys.get(left).value;
        if (time >= keys.get(right).time) return keys.get(right).value;
        while (right > left + 1) {
            int mid = (left + right) >>> 1;
            if (time < keys.get(mid).time) right = mid;
            else left = mid;
        }
        Key a = keys.get(left), b = keys.get(right);
        float u = (time - a.time) / (b.time - a.time);
        float w = a.ease == Ease.BEZIER ? cubic(u, a.x1, a.y1, a.x2, a.y2) : a.ease.apply(u);
        return a.value + (b.value - a.value) * w;
    }

    // Solve x(s) first. Treating wall time as the cubic parameter ignores the horizontal handles.
    private static float cubic(float x, float x1, float y1, float x2, float y2) {
        if (x <= 0 || x >= 1) return x;
        float lo = 0, hi = 1;
        for (int i = 0; i < 18; i++) {
            float s = (lo + hi) * .5f;
            if (component(s, x1, x2) < x) lo = s;
            else hi = s;
        }
        return component((lo + hi) * .5f, y1, y2);
    }

    private static float component(float s, float a, float b) {
        float u = 1 - s;
        return s * (3 * u * (u * a + s * b) + s * s);
    }
}
