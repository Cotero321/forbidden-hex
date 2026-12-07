package com.example.akaishi.forbidden.forge.client.cinematic;

/** Client-owned monotonic clip time, measured in ticks from the first authored frame. */
public final class CinematicClock {
    private static final double TOLERANCE = 2;
    private static final double CORRECTION = 0.25;
    private double tick;
    private double target;
    private double step = 1;

    public void start(int clipTick) {
        tick = clipTick;
        target = clipTick;
        step = 1;
    }

    public void synchronize(int serverClipTick) {
        target = serverClipTick;
    }

    public void advance() {
        target++;
        tick += step;
        double error = target - tick;
        step = error > TOLERANCE ? 1 + CORRECTION : error < -TOLERANCE ? 1 - CORRECTION : 1;
    }

    /** Interpolation uses the same step as the next tick, so slowing down never reverses a frame. */
    public double sample(float partialTick) {
        return tick + Math.max(0, Math.min(partialTick, 1)) * step;
    }
}
