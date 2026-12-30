package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

import java.util.Arrays;

/** One bounded FIFO per render thread. Never time the pack between the two independent stages. */
final class WorldFrameCost {
    private static final int SIZE = 6;
    private static final Sample[] frames = new Sample[SIZE];
    private static final Stats world = new Stats(), optics = new Stats();
    private static int head, count, skipped, generation;
    private static boolean supported, active, trace, adaptive;
    private static Sample current;

    static {
        for (int i = 0; i < SIZE; i++) frames[i] = new Sample();
    }

    private WorldFrameCost() { }

    private static final class Interval {
        int startId, endId;
        long start, cpu;

        void init() {
            startId = GL15.glGenQueries();
            endId = GL15.glGenQueries();
        }

        void close() {
            GL15.glDeleteQueries(startId);
            GL15.glDeleteQueries(endId);
        }

        void begin() {
            if (cpu != 0 || start != 0) return;
            if (supported) GL33.glQueryCounter(startId, GL33.GL_TIMESTAMP);
            start = System.nanoTime();
        }

        void end() {
            if (start == 0) return;
            cpu = Math.max(1, System.nanoTime() - start);
            start = 0;
            if (supported) GL33.glQueryCounter(endId, GL33.GL_TIMESTAMP);
        }

        boolean ready() {
            return cpu == 0 || !supported || (GL15.glGetQueryObjecti(endId, GL15.GL_QUERY_RESULT_AVAILABLE) != 0
                    && GL15.glGetQueryObjecti(startId, GL15.GL_QUERY_RESULT_AVAILABLE) != 0);
        }

        long read() {
            if (cpu == 0) return 0;
            if (!supported) return -1;
            long elapsed = GL33.glGetQueryObjectui64(endId, GL15.GL_QUERY_RESULT)
                    - GL33.glGetQueryObjectui64(startId, GL15.GL_QUERY_RESULT);
            return elapsed > 0 && elapsed < 5_000_000_000L ? elapsed : -1;
        }
    }

    private static final class Sample {
        final Interval layers = new Interval(), lens = new Interval();
        int capture;
        boolean adjust;
        void collect() {
            long g1 = layers.read(), g2 = lens.read();
            if (capture == generation) {
                world.add(layers.cpu, g1);
                optics.add(lens.cpu, g2);
            }
            ClientVisualBudget.observeWorld(layers.cpu + lens.cpu, g1 < 0 || g2 < 0 ? -1 : g1 + g2, adjust);
        }
    }

    private static final class Stats {
        private final long[] cpu = new long[240], gpu = new long[240];
        int n, gpuN;
        void add(long submission, long elapsed) {
            if (submission == 0 || n >= cpu.length) return;
            cpu[n++] = submission;
            if (elapsed >= 0) gpu[gpuN++] = elapsed;
        }
        private String distribution(long[] times, int size) {
            if (size == 0) return "-";
            var sorted = Arrays.copyOf(times, size);
            Arrays.sort(sorted);
            return sorted[(size - 1) / 2] / 1000 + "/" + sorted[(95 * size - 1) / 100] / 1000
                    + "/" + sorted[size - 1] / 1000;
        }
        String summary() {
            return "CPU " + distribution(cpu, n) + " GPU " + distribution(gpu, gpuN)
                    + " us p50/p95/peak n=" + n + " gpuN=" + gpuN;
        }
    }

    static void beginCapture() {
        generation++;
        skipped = world.n = world.gpuN = optics.n = optics.gpuN = 0;
    }

    static void prepare(boolean recording) {
        boolean changed = ClientVisualBudget.syncWorldSettings();
        var settings = VisualLibrary.settings();
        adaptive = settings.adaptiveDetail();
        boolean telemetry = Double.isFinite(settings.worldBudgetMillis()) && settings.worldBudgetMillis() > 0;
        trace = recording;
        if (!active && !trace && !adaptive && !telemetry) return;
        if (!active) {
            supported = GL.getCapabilities().OpenGL33 && GL15.glGetQueryi(GL33.GL_TIMESTAMP, GL15.GL_QUERY_COUNTER_BITS) > 0;
            if (supported) for (Sample sample : frames) {
                sample.layers.init();
                sample.lens.init();
            }
            active = true;
        }
        current = null;
        if (changed) for (Sample sample : frames) sample.adjust = false;
        while (count > 0) {
            Sample sample = frames[head];
            if (!sample.layers.ready() || !sample.lens.ready()) break;
            sample.collect();
            head = (head + 1) % SIZE;
            count--;
        }
        if (!trace && !adaptive && !telemetry && count == 0) releaseQueries();
    }

    private static void start(boolean lens) {
        boolean telemetry = Double.isFinite(VisualLibrary.settings().worldBudgetMillis())
                && VisualLibrary.settings().worldBudgetMillis() > 0;
        if (!active || (!trace && !adaptive && !telemetry)) return;
        if (current == null) {
            if (count == SIZE) {
                if (trace) skipped++;
                return;
            }
            current = frames[(head + count++) % SIZE];
            current.capture = trace ? generation : -1;
            current.adjust = adaptive && !trace;
            current.layers.cpu = current.lens.cpu = current.layers.start = current.lens.start = 0;
        }
        (lens ? current.lens : current.layers).begin();
    }

    static void begin() { start(false); }
    static void end() { if (current != null) current.layers.end(); }
    static void beginLens() { start(true); }
    static void endLens() { if (current != null) current.lens.end(); }

    static void release() {
        beginCapture();
        releaseQueries();
    }

    private static void releaseQueries() {
        if (supported) for (Sample sample : frames) {
            sample.layers.close();
            sample.lens.close();
        }
        active = supported = false;
        current = null;
        head = count = 0;
    }

    static String summary() {
        int pending = 0;
        for (int i = 0; i < count; i++) if (frames[(head + i) % SIZE].capture == generation) pending++;
        return world.summary() + " pendingViews=" + pending + " skippedIntervals=" + skipped;
    }

    static String lensSummary() { return optics.summary(); }
}
