package com.example.akaishi.forbidden.visual.api.client.particle;

import com.example.akaishi.forbidden.visual.internal.client.GpuParticleRuntime;

/**
 * Public client-only entry point for the OpenGL 4.3 Compute + Indirect Draw GPU particle engine.
 *
 * <p>All particle simulation (drag, gravity, divergence-free 3D curl turbulence, tangential swirl,
 * and transient world-space force fields) stays resident in GPU SSBO memory with zero CPU readback.
 * Automatically falls back to a bounded CPU simulation when OpenGL 4.3 compute shaders are unavailable
 * or {@code forceVanillaRendering} is enabled.</p>
 */
public final class GpuParticles {
    public static final int DEFAULT_CAPACITY = 32_768;
    public static final int MIN_CAPACITY = 4_096;
    public static final int MAX_CAPACITY = 65_536;
    public static final int MAX_EMIT_COUNT_PER_CALL = 4_096;

    public enum Shape {
        POINT(0),
        SPHERE(1),
        SHELL(2),
        RING(3),
        CONE(4),
        LINE(5);

        private final int code;

        Shape(int code) {
            this.code = code;
        }

        public int code() {
            return code;
        }
    }

    public enum Mode {
        BILLBOARD(0),
        VELOCITY_STRETCH(1),
        SPARK(2);

        private final int code;

        Mode(int code) {
            this.code = code;
        }

        public int code() {
            return code;
        }
    }

    /** Immutable world-space emission request submitted to the GPU particle staging queue. */
    public record EmitRequest(
            double x, double y, double z,
            float vx, float vy, float vz,
            float spread,
            float extent,
            float coneDegrees,
            float axisX, float axisY, float axisZ,
            int count,
            float minLifeSec, float maxLifeSec,
            float startSize, float endSize,
            int colorStartArgb, int colorEndArgb,
            float drag, float gravity,
            float curlStrength, float swirlStrength,
            float glowStrength, float stretchScale,
            Shape shape, Mode mode
    ) {
        public EmitRequest {
            shape = shape == null ? Shape.SPHERE : shape;
            mode = mode == null ? Mode.BILLBOARD : mode;
            count = Math.max(0, Math.min(MAX_EMIT_COUNT_PER_CALL, count));
            minLifeSec = finiteClamp(minLifeSec, 0.05f, 30f, 0.6f);
            maxLifeSec = Math.max(minLifeSec, finiteClamp(maxLifeSec, 0.05f, 30f, minLifeSec));
            startSize = finiteClamp(startSize, 0.005f, 4f, 0.08f);
            endSize = finiteClamp(endSize, 0f, 4f, 0.01f);
            spread = finiteClamp(spread, 0f, 64f, 0f);
            extent = finiteClamp(extent, 0f, 32f, 0f);
            coneDegrees = finiteClamp(coneDegrees, 1f, 180f, 35f);
            drag = finiteClamp(drag, 0f, 16f, 1.2f);
            gravity = finiteClamp(gravity, -32f, 32f, 0f);
            curlStrength = finiteClamp(curlStrength, 0f, 24f, 0f);
            swirlStrength = finiteClamp(swirlStrength, -32f, 32f, 0f);
            glowStrength = finiteClamp(glowStrength, 0f, 4f, 1.2f);
            stretchScale = finiteClamp(stretchScale, 0f, 24f, 0f);
            vx = finiteOrZero(vx);
            vy = finiteOrZero(vy);
            vz = finiteOrZero(vz);
            axisX = finiteOrZero(axisX);
            axisY = finiteOrZero(axisY);
            axisZ = finiteOrZero(axisZ);
        }

        public static EmitRequest burst(double x, double y, double z, int count, float speed, float radius,
                                        int colorStartArgb, int colorEndArgb, float lifeSec, float size,
                                        float curlStrength, Mode mode) {
            return new EmitRequest(
                    x, y, z, 0f, 0.25f, 0f, speed, radius, 45f, 0f, 1f, 0f,
                    count, lifeSec * 0.65f, lifeSec, size, size * 0.15f,
                    colorStartArgb, colorEndArgb, 1.8f, 1.6f, curlStrength, 0f,
                    1.6f, mode == Mode.BILLBOARD ? 0f : 3.2f, Shape.SHELL, mode);
        }

        public static EmitRequest vortex(double x, double y, double z, int count, float radius, float liftSpeed,
                                         int colorStartArgb, int colorEndArgb, float lifeSec, float size,
                                         float swirlStrength, float curlStrength) {
            return new EmitRequest(
                    x, y, z, 0f, liftSpeed, 0f, 0.65f, radius, 30f, 0f, 1f, 0f,
                    count, lifeSec * 0.7f, lifeSec, size, size * 0.1f,
                    colorStartArgb, colorEndArgb, 0.85f, -0.35f, curlStrength, swirlStrength,
                    1.55f, 2.2f, Shape.RING, Mode.VELOCITY_STRETCH);
        }

        public static EmitRequest fountain(double x, double y, double z,
                                           float dirX, float dirY, float dirZ,
                                           int count, float speed, float coneDegrees,
                                           int colorStartArgb, int colorEndArgb, float lifeSec, float size) {
            return new EmitRequest(
                    x, y, z, dirX * speed, dirY * speed, dirZ * speed,
                    speed * 0.25f, 0.12f, coneDegrees, dirX, dirY, dirZ,
                    count, lifeSec * 0.6f, lifeSec, size, size * 0.2f,
                    colorStartArgb, colorEndArgb, 0.7f, 6.5f, 1.4f, 0f,
                    1.75f, 4.0f, Shape.CONE, Mode.SPARK);
        }

        public static EmitRequest line(double x0, double y0, double z0,
                                       double x1, double y1, double z1,
                                       int count, float spread, int colorStartArgb, int colorEndArgb,
                                       float lifeSec, float size, float curlStrength) {
            return new EmitRequest(
                    x0, y0, z0, 0f, 0f, 0f, spread, 0f, 30f,
                    (float) (x1 - x0), (float) (y1 - y0), (float) (z1 - z0),
                    count, lifeSec * 0.6f, lifeSec, size, size * 0.15f,
                    colorStartArgb, colorEndArgb, 2.2f, 0.2f, curlStrength, 0f,
                    1.5f, 2.5f, Shape.LINE, Mode.VELOCITY_STRETCH);
        }
    }

    /**
     * Transient world-space force field acting on all nearby GPU particles.
     * Negative {@code radialStrength} pulls inward (attractor); positive pushes outward (shockwave).
     */
    public record ForceField(
            double x, double y, double z,
            float radius,
            float radialStrength,
            float swirlStrength,
            float upwardStrength,
            float durationSec
    ) {
        public ForceField {
            radius = finiteClamp(radius, 0.5f, 64f, 6f);
            radialStrength = finiteClamp(radialStrength, -64f, 64f, 0f);
            swirlStrength = finiteClamp(swirlStrength, -64f, 64f, 0f);
            upwardStrength = finiteClamp(upwardStrength, -64f, 64f, 0f);
            durationSec = finiteClamp(durationSec, 0.05f, 30f, 0.6f);
        }
    }

    /** Read-only diagnostic snapshot for client overlays and diagnostic commands. */
    public record Stats(
            String backend,
            boolean gl43Supported,
            boolean faulted,
            String faultReason,
            int maxCapacity,
            int queuedEmits,
            int activeForceFields,
            long totalEmitted,
            long totalDispatches,
            int cpuFallbackLive,
            long vramBytes
    ) { }

    private GpuParticles() {
    }

    public static void emit(EmitRequest request) {
        if (request == null || request.count() <= 0) return;
        if (!Double.isFinite(request.x()) || !Double.isFinite(request.y()) || !Double.isFinite(request.z())) return;
        GpuParticleRuntime.emit(request);
    }

    public static void addForceField(ForceField field) {
        if (field == null) return;
        if (!Double.isFinite(field.x()) || !Double.isFinite(field.y()) || !Double.isFinite(field.z())) return;
        GpuParticleRuntime.addForceField(field);
    }

    public static boolean available() {
        return GpuParticleRuntime.isGpuActive();
    }

    public static void clear() {
        GpuParticleRuntime.clearParticles();
    }

    public static Stats stats() {
        return GpuParticleRuntime.stats();
    }

    private static float finiteClamp(float value, float min, float max, float fallback) {
        if (!Float.isFinite(value)) return fallback;
        return Math.max(min, Math.min(max, value));
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0f;
    }
}
