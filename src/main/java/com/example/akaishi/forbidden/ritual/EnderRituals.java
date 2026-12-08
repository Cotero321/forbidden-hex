package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

public final class EnderRituals implements ManuscriptRite {
    static final String MIGRATE = "ender_waystone_migration", WARP = "ender_self_warp", GATE = "ender_dimension_gate";
    static final String FALL = "ender_fall_recall", PHASE = "ender_phase_body", VEIL = "ender_void_veil";
    static final String REPULSE = "ender_void_repulse", DIG = "ender_void_excavate", SHULKER = "ender_call_shulker";
    static final String LIFT = "ender_levitation_field";

    static Component message(String key, Object... args) {
        return Component.translatable("ritual.forbidden_hex.ender." + key, args);
    }
    static boolean travel(String type) { return MIGRATE.equals(type) || WARP.equals(type) || GATE.equals(type); }
    @Override public @Nullable Component prepare(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        if (actor == null) return RitualRuntime.msg("travel_actor");
        if (travel(type)) return EnderWaystoneTravel.prepare(level, core, actor, type, state);
        if (DIG.equals(type)) EnderExcavation.prepare(core, actor, state);
        return check(level, core, actor, type, state);
    }
    @Override public @Nullable Component describe(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        if (travel(type)) {
            var target = WaystoneTarget.read(state.getCompound("Target"));
            if (target == null) return null;
            return message("destination", target.description(), state.getInt("Tier"), state.getInt("Count"));
        }
        if (DIG.equals(type)) return EnderExcavation.describe(state);
        return null;
    }
    @Override public @Nullable Component check(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        if (actor == null) return RitualRuntime.msg("travel_actor");
        if (travel(type)) return EnderWaystoneTravel.check(level, core, actor, type, state);
        if (DIG.equals(type)) return EnderExcavation.check(level, state);
        if (SHULKER.equals(type)) return EnderFields.shulkerCheck(level, core, actor);
        if (FALL.equals(type) && EnderWaystoneTravel.landing(level, actor, actor, core) == null)
            return RitualRuntime.msg("travel_no_landing");
        return null;
    }
    @Override public @Nullable Component apply(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        var reason = check(level, core, actor, type, state);
        if (reason != null) return reason;
        if (travel(type)) return EnderWaystoneTravel.apply(level, core, actor, type, state);
        if (DIG.equals(type)) return EnderExcavation.start(level, core, actor, state);
        if (SHULKER.equals(type)) return EnderFields.summon(level, core, actor);
        if (FALL.equals(type) || PHASE.equals(type)) EnderFields.bless(level, core, actor, type);
        return null;
    }
    @Override public boolean awaitingDestination(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        return (WARP.equals(type) || GATE.equals(type)) && EnderGates.await(level, core, state);
    }
    @Override public int rate(String type, CompoundTag state, int stage, int baseRate) {
        if (DIG.equals(type)) {
            int side = state.getInt("Side");
            return baseRate + (side * side * side + 63) / 64;
        }
        if (!travel(type)) return baseRate;
        int extras = MIGRATE.equals(type) && stage == 1 ? state.getInt("Count") : 0;
        return (baseRate + extras) * Math.max(1, state.getInt("Tier"));
    }
    @Override public int sustainSeconds(String type, CompoundTag state) {
        return switch (type) { case GATE -> 60; case VEIL -> 120; case REPULSE -> 90; case LIFT -> 180; default -> 0; };
    }
    @Override public int sustainRate(String type, CompoundTag state) {
        return switch (type) { case GATE -> 4 * Math.max(1, state.getInt("Tier")); case VEIL, LIFT -> 2; case REPULSE -> 3; default -> 0; };
    }
    @Override public void pulse(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state, int elapsedSeconds) {
        if (GATE.equals(type)) EnderGates.power(level, state);
        else EnderFields.pulse(level, core, actor, type, elapsedSeconds);
    }
    @Override public void stopped(ServerLevel level, BlockPos core, String type, CompoundTag state) {
        EnderGates.release(level, state);
        if (GATE.equals(type)) EnderGates.close(level, state);
    }
}
