package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.world.phys.Vec3;

/** Per-resident routine-only path decisions. No world, entity, async work or persisted state. */
public final class RemnantNavigationBudget {
    private boolean accepted;
    private int failures;
    private long retryAt;
    private long sampleAt;
    private int stationaryTicks;
    private Vec3 sample = Vec3.ZERO;

    public void reset() {
        accepted = false; failures = 0; retryAt = Long.MIN_VALUE; stationaryTicks = 0;
    }

    public RemnantNavigationBudget() { reset(); }

    public boolean shouldRequest(long now, Vec3 position, boolean navigationDone) {
        if (!accepted || navigationDone) return now >= retryAt;
        if (now - sampleAt < 20) return false;
        // Normal authored walking is about .048 blocks/tick, well above .25 blocks/20 ticks.
        stationaryTicks = position.distanceToSqr(sample) >= .0625 ? 0 : stationaryTicks + 20;
        sample = position; sampleAt = now;
        return stationaryTicks >= 40 && now >= retryAt;
    }

    public void attempted(long now, Vec3 position, boolean moving, int phase) {
        accepted = moving; sample = position; sampleAt = now; stationaryTicks = 0;
        if (moving) {
            failures = 0;
            retryAt = now + 10; // Short partial paths cannot trigger a request every tick.
        } else {
            failures = Math.min(4, failures + 1);
            int delay = Math.min(100, (20 << (failures - 1)) + Math.floorMod(phase, 10));
            retryAt = now + delay;
        }
    }

    /** Align later checks across residents; callers still perform initial/changed checks immediately. */
    public static int nextPeriodicDelay(long now, int phase, int period) {
        if (period <= 0) throw new IllegalArgumentException("Positive period required");
        return period - (int) Math.floorMod(Math.floorMod(now, (long) period) + Math.floorMod(phase, period), period);
    }
}
