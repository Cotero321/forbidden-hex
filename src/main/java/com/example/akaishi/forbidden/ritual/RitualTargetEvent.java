package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;

/** Protection hooks can cancel hostile target selection or a pending server-side settlement. */
@Cancelable
public final class RitualTargetEvent extends Event {
    public enum Phase { PRECHECK, SETTLEMENT }

    private final ServerLevel level;
    private final BlockPos core;
    private final ResourceLocation ritual;
    private final Player actor;
    private final LivingEntity target;
    private final Phase phase;

    public RitualTargetEvent(ServerLevel level, BlockPos core, ResourceLocation ritual, Player actor,
                             LivingEntity target, Phase phase) {
        this.level = level;
        this.core = core;
        this.ritual = ritual;
        this.actor = actor;
        this.target = target;
        this.phase = phase;
    }

    public ServerLevel level() { return level; }
    public BlockPos core() { return core; }
    public ResourceLocation ritual() { return ritual; }
    public Player actor() { return actor; }
    public LivingEntity target() { return target; }
    public Phase phase() { return phase; }
}
