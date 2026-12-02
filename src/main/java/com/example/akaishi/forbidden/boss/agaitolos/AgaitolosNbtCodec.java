package com.example.akaishi.forbidden.boss.agaitolos;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

/** Persist only the encounter, never an attack timeline, danger area, or delivery of damage. */
final class AgaitolosNbtCodec {
    static final String LAST_HIT = "AgaitolosLastHealthLoss";
    private static final String PHASE = "AgaitolosPhase", FIRST = "AgaitolosInitialRespawnDone",
            INTRO = "AgaitolosRespawnTicks", PLAYERS = "AgaitolosPlayerCount",
            GROUND = "AgaitolosGroundStance", TRIAL = "AgaitolosThroneTrial",
            FIXED_HEALTH = "AgaitolosFixedHealth";
    private AgaitolosNbtCodec() { }

    static void save(AgaitolosEntity boss, CompoundTag tag) {
        tag.putInt(PHASE, boss.getPhase().combatOrdinal());
        tag.putBoolean(FIRST, boss.initialRespawnDone);
        tag.putInt(INTRO, boss.isRespawning() && boss.getPhase() == AgaitolosPhase.PHASE_1 ? boss.respawnTicks : 0);
        tag.putInt(PLAYERS, boss.scaledPlayerCount);
        tag.putBoolean(TRIAL, boss.isTrialMode());
        tag.putBoolean(GROUND, boss.perched);
        tag.putBoolean(FIXED_HEALTH, true);
        if (boss.lastHurtGameTime >= 0) tag.putLong(LAST_HIT, boss.lastHurtGameTime);
    }
    static void load(AgaitolosEntity boss, CompoundTag tag) {
        AgaitolosPhase phase = AgaitolosPhase.byCombatOrdinal(tag.getInt(PHASE));
        boss.setPhase(phase == AgaitolosPhase.RESPAWN ? AgaitolosPhase.PHASE_1 : phase);
        boss.initialRespawnDone = tag.getBoolean(FIRST) || boss.getPhase() != AgaitolosPhase.PHASE_1;
        // Old phase-two/three saves may contain a regeneration countdown. It is not an intro.
        boss.respawnTicks = boss.getPhase() == AgaitolosPhase.PHASE_1 && boss.initialRespawnDone
                ? Math.min(AgaitolosPhaseMachine.RESPAWN_DURATION_TICKS, Math.max(0, tag.getInt(INTRO))) : 0;
        boss.setRespawning(boss.respawnTicks > 0);
        boss.setTrialMode(tag.getBoolean(TRIAL));
        AgaitolosScaling.applyFor(boss, tag.contains(PLAYERS) ? tag.getInt(PLAYERS) : 1);
        if (!AgaitolosSaveProtection.restore(boss, tag)) restoreLegacyHealth(boss, tag);
        AgaitolosPerchMachine.restore(boss, !tag.contains(GROUND) || tag.getBoolean(GROUND));
        boss.guardTicks = boss.guardCooldownTicks = boss.diveTicks = boss.diveSweepCooldownTicks = 0;
        boss.groundedTicks = boss.scytheSealTicks = boss.chargeTicks = boss.minionCooldownTicks = 0;
        boss.blinkCooldownTicks = boss.kickCooldownTicks = boss.meleeCooldownTicks = boss.rangedCooldownTicks = 0;
        boss.chargeDamageTaken = 0;
        boss.setGuarding(false);
        boss.setCharging(false);
        boss.introTicks = 0;
        boss.setIntroPlaying(false);
        boss.setDeltaMovement(Vec3.ZERO);
    }

    private static void restoreLegacyHealth(AgaitolosEntity boss, CompoundTag tag) {
        boss.lastHurtGameTime = tag.contains(LAST_HIT) ? clampLastHit(boss, tag.getLong(LAST_HIT)) : -100L;
        if (tag.getBoolean(FIXED_HEALTH) && tag.contains("Health", Tag.TAG_ANY_NUMERIC)) {
            float savedHealth = tag.getFloat("Health");
            if (Float.isFinite(savedHealth)) boss.setEncounterHealth(savedHealth);
        }
    }

    static long clampLastHit(AgaitolosEntity boss, long tick) {
        return Math.max(-100L, Math.min(boss.level().getGameTime(), tick));
    }
}
