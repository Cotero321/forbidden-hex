package com.example.akaishi.forbidden.boss.agaitolos;

/** Persisted values 1-3 are combat acts. Zero is retained only to decode legacy data. */
public enum AgaitolosPhase {
    RESPAWN(0), PHASE_1(1), PHASE_2(2), PHASE_3(3);
    private final int ordinalInSave;
    AgaitolosPhase(int ordinalInSave) { this.ordinalInSave = ordinalInSave; }
    public int combatOrdinal() { return ordinalInSave; }

    /** Resolve the final act once, including a hit crossing both thresholds. Never advance a lethal hit. */
    public AgaitolosPhase afterDamage(float health, float maximum) {
        if (!(health > 0 && maximum > 0) || !Float.isFinite(maximum) || this == RESPAWN) return this;
        if (this != PHASE_3 && health <= (float)(maximum * PHASE_2.healthThresholdRatio())) return PHASE_3;
        if (this == PHASE_1 && health <= (float)(maximum * PHASE_1.healthThresholdRatio())) return PHASE_2;
        return this;
    }
    public AgaitolosPhase nextCombatPhase() {
        return switch (this) { case RESPAWN -> PHASE_1; case PHASE_1 -> PHASE_2; default -> PHASE_3; };
    }
    public double healthThresholdRatio() {
        return switch (this) { case PHASE_1 -> .70D; case PHASE_2 -> .35D; default -> -1D; };
    }
    public static AgaitolosPhase byCombatOrdinal(int ord) {
        return switch (ord) { case 0 -> RESPAWN; case 2 -> PHASE_2; case 3 -> PHASE_3; default -> PHASE_1; };
    }
}
