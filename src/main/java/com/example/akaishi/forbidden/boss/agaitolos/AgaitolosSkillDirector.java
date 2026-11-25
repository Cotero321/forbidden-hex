package com.example.akaishi.forbidden.boss.agaitolos;

public final class AgaitolosSkillDirector {
    public enum Move {
        DIVE_SWEEP, REVERSAL, CALAMITY, BOMBARD, TRIPLE_THROW, GRAB_SWEEP, GRAB_SMASH,
        KICK, BLINK, GUARD, RANGED, MELEE
    }

    public void tick(AgaitolosEntity boss) {
        boss.royalDuel().tick(boss);
    }
}
