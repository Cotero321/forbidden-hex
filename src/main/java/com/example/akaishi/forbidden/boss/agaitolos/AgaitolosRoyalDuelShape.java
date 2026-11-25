package com.example.akaishi.forbidden.boss.agaitolos;

public final class AgaitolosRoyalDuelShape {
    public static final double MAX_REACH = 3;
    public static final double SWEEP_INNER = 1.2;
    public static final double SWEEP_HALF_ANGLE = 67.5;
    public static final double CHOP_HALF_WIDTH = 0.43;
    public static final double THRUST_HALF_WIDTH = 0.34;
    public static final double HOOK_INNER = 0.6;
    public static final double HOOK_OUTER = 2.2;
    public static final double HOOK_MIN_ANGLE = -16;
    public static final double HOOK_MAX_ANGLE = 94;

    private AgaitolosRoyalDuelShape() { }

    public static boolean contains(String clip, double along, double side) {
        double distance = Math.hypot(along, side);
        if (!(distance <= MAX_REACH)) return false;
        double bearing = Math.toDegrees(Math.atan2(side, along));
        return switch (clip) {
            case "q_sweep" -> distance >= SWEEP_INNER && Math.abs(bearing) <= SWEEP_HALF_ANGLE;
            case "q_chop" -> along >= 0 && Math.abs(side) <= CHOP_HALF_WIDTH;
            case "q_thrust" -> along >= 0 && Math.abs(side) <= THRUST_HALF_WIDTH;
            case "q_hook" -> distance >= HOOK_INNER && distance <= HOOK_OUTER
                    && bearing >= HOOK_MIN_ANGLE && bearing <= HOOK_MAX_ANGLE;
            default -> false;
        };
    }
}
