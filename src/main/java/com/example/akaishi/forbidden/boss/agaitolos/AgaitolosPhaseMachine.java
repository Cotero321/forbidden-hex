package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;

public final class AgaitolosPhaseMachine {
    public static final int RESPAWN_DURATION_TICKS = 80;

    private AgaitolosPhaseMachine() {}

    static void checkPhaseAdvance(AgaitolosEntity boss) {
        if (!boss.isAlive() || boss.isRespawning() || boss.isIntroPlaying()) return;
        AgaitolosPhase next = boss.getPhase().afterDamage(boss.getHealth(), boss.getMaxHealth());
        if (next == boss.getPhase()) return;
        boss.royalDuel().reset(boss);
        boss.setPhase(next);
        boolean ground = next == AgaitolosPhase.PHASE_3;
        AgaitolosPerchMachine.phaseStance(boss, ground);
        boss.startVisualAction(ground ? "q_phase3" : "q_phase2", ground ? 32 : 30);
        AgaitolosBattleSounds.play(boss, ground ? AkaishiForbiddenSounds.AGAITOLOS_SFX_PHASE_CROWN_CRACK
                : AkaishiForbiddenSounds.AGAITOLOS_SFX_PHASE_SEAL_OPEN);
    }

    static boolean transitioning(AgaitolosEntity boss) {
        String clip = boss.getVisualAction();
        return "q_phase2".equals(clip) || "q_phase3".equals(clip);
    }

    static void enterRespawn(AgaitolosEntity boss) {
        boss.initialRespawnDone = true;
        boss.respawnTicks = RESPAWN_DURATION_TICKS;
        boss.setRespawning(true);
    }

    static void tickRespawn(AgaitolosEntity boss) {
        if (!boss.isAlive()) return;
        if (--boss.respawnTicks > 0) {
            boss.heal(boss.getMaxHealth() / RESPAWN_DURATION_TICKS);
        } else {
            boss.setHealth(boss.getMaxHealth());
            boss.setRespawning(false);
            if (!boss.isIntroPlaying()) finishRespawnStance(boss);
        }
    }

    static void finishRespawnStance(AgaitolosEntity boss) {
        AgaitolosPerchMachine.phaseStance(boss, true);
        boss.startVisualAction("q_land", AgaitolosPerchMachine.LAND_TRANSITION_TICKS);
    }

    public static boolean isProjectileImmune(AgaitolosEntity boss) {
        return false;
    }
}
