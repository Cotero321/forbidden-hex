package com.example.akaishi.forbidden.boss.agaitolos;

/** Server-owned stance. A completed clip alone never grants an attack. */
public final class AgaitolosPerchMachine {
    public static final int LAND_TRANSITION_TICKS = 12, TAKEOFF_TRANSITION_TICKS = 12;
    public static final int PERCH_MIN_TICKS = 24, PERCH_AIRBORNE_MIN_TICKS = 24;
    public static final int PERCH_MAX_TICKS = 160;
    private AgaitolosPerchMachine() { }

    public static boolean isPerched(AgaitolosEntity boss) { return boss.perched; }
    static int getPerchTransitionTicks(AgaitolosEntity boss) { return boss.perchTransitionTicks; }
    static boolean changing(AgaitolosEntity boss) {
        int s = boss.getPerchState();
        return s == AgaitolosEntity.PERCH_STATE_LANDING || s == AgaitolosEntity.PERCH_STATE_TAKEOFF;
    }

    public static boolean ready(AgaitolosEntity boss, boolean ground) {
        if (!boss.isAlive() || boss.isIntroPlaying() || boss.isRespawning() || AgaitolosPhaseMachine.transitioning(boss)) return false;
        return boss.getPerchState() == steady(ground) && boss.perched == ground
                && atHeight(boss, ground, AgaitolosMoveControl.support(boss));
    }

    private static boolean atHeight(AgaitolosEntity boss, boolean ground, double floor) {
        double target = floor + (ground ? 0 : AgaitolosMoveControl.HOVER_HEIGHT);
        return Double.isFinite(floor) && Math.abs(boss.getY() - target) <= (ground ? .06 : .10)
                && AgaitolosMoveControl.fitsAt(boss, target);
    }
    private static int steady(boolean ground) {
        return ground ? AgaitolosEntity.PERCH_STATE_PERCHED : AgaitolosEntity.PERCH_STATE_AIRBORNE;
    }

    public static boolean canAssume(AgaitolosEntity boss, boolean ground) {
        double floor = AgaitolosMoveControl.support(boss);
        return Double.isFinite(floor) && AgaitolosMoveControl.fitsAt(boss, floor + (ground ? 0 : AgaitolosMoveControl.HOVER_HEIGHT));
    }

    /** Explicit request from the move director, including a scripted change between beats. */
    public static boolean request(AgaitolosEntity boss, boolean ground) {
        if (boss.level().isClientSide || !boss.isAlive() || boss.isRespawning() || boss.isIntroPlaying()
                || AgaitolosPhaseMachine.transitioning(boss) || AgaitolosRoyalSigns.active(boss)) return false;
        if (ground == boss.perched) return true;
        if (changing(boss) || (ground ? boss.airborneTicks < PERCH_AIRBORNE_MIN_TICKS : boss.perchedTicks < PERCH_MIN_TICKS)) return false;
        if (!canAssume(boss, ground)) return false;
        begin(boss, ground, true);
        return true;
    }
    /** Phase action owns the clip; landing/lift still use the same physical transition. */
    static void phaseStance(AgaitolosEntity boss, boolean ground) {
        double floor = AgaitolosMoveControl.support(boss);
        if (!ground && Double.isFinite(floor) && !AgaitolosMoveControl.fitsAt(boss, floor + AgaitolosMoveControl.HOVER_HEIGHT)) ground = true;
        begin(boss, ground, false);
    }
    private static void begin(AgaitolosEntity boss, boolean ground, boolean playClip) {
        boss.perched = ground;
        boss.perchedTicks = boss.airborneTicks = 0;
        boss.perchTransitionTicks = ground ? LAND_TRANSITION_TICKS : TAKEOFF_TRANSITION_TICKS;
        boss.setPerchState(ground ? AgaitolosEntity.PERCH_STATE_LANDING : AgaitolosEntity.PERCH_STATE_TAKEOFF);
        boss.getNavigation().stop();
        var v = boss.getDeltaMovement();
        boss.setDeltaMovement(0, v.y, 0);
        if (playClip) boss.startVisualAction(ground ? "q_land" : "q_lift", boss.perchTransitionTicks);
    }
    static void restore(AgaitolosEntity boss, boolean ground) {
        boss.perched = ground;
        boss.perchedTicks = boss.airborneTicks = boss.perchTransitionTicks = 0;
        boss.setPerchState(steady(ground));
    }
    static void tickPerchState(AgaitolosEntity boss) {
        if (!boss.isAlive() || boss.isRespawning() || boss.isIntroPlaying()) return;
        if (changing(boss)) {
            if (boss.perchTransitionTicks > 0 && --boss.perchTransitionTicks > 0) return;
            double floor = AgaitolosMoveControl.support(boss);
            if (!Double.isFinite(floor)) {
                // No support: allow navigation to recover. Neither attack family is ready over the void.
                restore(boss, false);
            } else if (atHeight(boss, boss.perched, floor)) {
                boss.perchedTicks = boss.airborneTicks = 0;
                boss.setPerchState(steady(boss.perched));
            } else if (!boss.perched && !AgaitolosMoveControl.fitsAt(boss, floor + AgaitolosMoveControl.HOVER_HEIGHT)) {
                begin(boss, true, !AgaitolosPhaseMachine.transitioning(boss));
            } else if (++boss.airborneTicks >= 24) {
                // An obstruction may have appeared during the approach. Release movement so a new stance
                // can be found; ready() still rejects both attack types until the feet physically settle.
                restore(boss, AgaitolosMoveControl.fitsAt(boss, floor));
            } else if (!AgaitolosMoveControl.fitsAt(boss, floor)) {
                restore(boss, false);
            }
            return;
        }
        if (!boss.perched && !boss.royalDuel().busy() && !AgaitolosPhaseMachine.transitioning(boss)
                && !canAssume(boss, false) && canAssume(boss, true)) {
            begin(boss, true, true);
            return;
        }
        if (boss.perched) boss.perchedTicks = Math.min(PERCH_MAX_TICKS, boss.perchedTicks + 1);
        else boss.airborneTicks = Math.min(PERCH_MAX_TICKS, boss.airborneTicks + 1);
        if (boss.royalDuel().busy() || boss.isPerformingAction() || AgaitolosPhaseMachine.transitioning(boss)
                || boss.getTarget() == null || AgaitolosRoyalSigns.active(boss)) return;
        // Both stances are available from act one, even if the player holds position.
        if ((boss.perched ? boss.perchedTicks : boss.airborneTicks) >= PERCH_MAX_TICKS)
            request(boss, !boss.perched);
    }
}
