package com.example.akaishi.forbidden.visual.api.timeline;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Immutable display tracks. A cue starts a child clip in its parent's local time.
 * The host owns the one authoritative event and passes elapsed ticks. Sampling cannot emit events.
 */
public final class FxTimeline<T> {
    public record Cue<T>(int tick, int layer, int duration, T data) {
        public Cue {
            Objects.requireNonNull(data);
            if (tick < 0 || duration < 1 || tick > 72000 - duration || layer < 0 || layer >= 64)
                throw new IllegalArgumentException("Invalid cue range");
        }
    }

    @FunctionalInterface
    public interface Painter<T> {
        void paint(Cue<T> cue, float localTick, long seed);
    }

    public static final class Builder<T> {
        private final List<Cue<T>> cues = new ArrayList<>();

        public Builder<T> add(int at, int layer, int duration, T data) {
            if (cues.size() >= 256) throw new IllegalArgumentException("Timeline too dense");
            cues.add(new Cue<>(at, layer, duration, data));
            return this;
        }

        public Builder<T> child(int at, FxTimeline<T> child, int count, int interval) {
            if (at < 0 || interval < 0 || count < 1 || count > 64 || interval > 72000
                    || cues.size() + count * child.cues.size() > 256
                    || (long) at + (count - 1L) * interval + child.duration > 72000)
                throw new IllegalArgumentException("Invalid subclip");
            for (int i = 0; i < count; i++) {
                for (Cue<T> c : child.cues) add(at + i * interval + c.tick, c.layer, c.duration, c.data);
            }
            return this;
        }

        public FxTimeline<T> build() { return new FxTimeline<>(cues); }
    }

    private final List<Cue<T>> cues;
    private final int duration;

    private FxTimeline(List<Cue<T>> input) {
        if (input.isEmpty()) throw new IllegalArgumentException("Empty timeline");
        cues = input.stream().sorted(Comparator.comparingInt(Cue::tick)).toList();
        duration = cues.stream().mapToInt(c -> c.tick + c.duration).max().orElseThrow();
    }

    public List<Cue<T>> cues() { return cues; }
    public int duration() { return duration; }

    public static float progress(float age, float ticks) {
        if (!Float.isFinite(age) || !Float.isFinite(ticks) || ticks < 0)
            throw new IllegalArgumentException("Invalid timeline");
        return age < 0 ? 0 : ticks == 0 ? 1 : Math.min(1, age / ticks);
    }

    public void sample(float tick, long enabled, long seed, Painter<T> painter) {
        if (!(tick >= 0 && tick < duration)) return;
        for (int i = 0; i < cues.size(); i++) {
            var c = cues.get(i);
            if (c.tick > tick) break;
            if ((enabled & (1L << c.layer)) != 0 && tick < c.tick + c.duration)
                painter.paint(c, tick - c.tick, seed + i * 0x9E3779B97F4A7C15L);
        }
    }

    /** Tick-only starts. A late arrival deliberately skips missed bursts, even on the first tick. */
    public final class Cursor {
        private int last = -1;
        private boolean stopped;

        public void advance(int age, Consumer<Cue<T>> start) {
            if (stopped || age <= last) return;
            last = age;
            for (var cue : cues) {
                if (stopped || cue.tick > age) break;
                if (cue.tick == age) start.accept(cue);
            }
        }

        public void stop() { stopped = true; }
    }
}
