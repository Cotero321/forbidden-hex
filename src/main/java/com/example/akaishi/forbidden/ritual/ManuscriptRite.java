package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/** Server lifecycle of a codex ritual. Only prepare runs for a book or altar preview. */
public interface ManuscriptRite {
    @Nullable Component prepare(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state);
    @Nullable Component apply(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state);

    default @Nullable Component describe(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) { return null; }
    default @Nullable Component check(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) { return null; }
    default void started(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {}
    default boolean awaitingDestination(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) { return false; }
    default int rate(String type, CompoundTag state, int stage, int baseRate) { return baseRate; }
    default int duration(String type, CompoundTag state, int stage, int baseSeconds) { return baseSeconds; }
    default int sustainSeconds(String type, CompoundTag state) { return 0; }
    default int sustainRate(String type, CompoundTag state) { return 0; }
    default void pulse(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state, int elapsedSeconds) {}
    default void stopped(ServerLevel level, BlockPos core, String type, CompoundTag state) {}
}
