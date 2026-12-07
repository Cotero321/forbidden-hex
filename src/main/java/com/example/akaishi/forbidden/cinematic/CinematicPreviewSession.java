package com.example.akaishi.forbidden.cinematic;

import com.example.akaishi.forbidden.cinematic.net.CinematicPreviewClockS2C;
import com.example.akaishi.forbidden.cinematic.net.CinematicStartS2C;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.UUID;

/** An operator's presentation clock. It has no host, event cursor, or production participants. */
final class CinematicPreviewSession {
    private final UUID id = UUID.randomUUID();
    private final ServerPlayer operator;
    private final Entity actor;
    private final ServerLevel level;
    private final CinematicDefinition definition;
    private final StageAnchor anchor;
    private long lastGameTime;
    private int tick;
    private boolean paused;

    CinematicPreviewSession(ServerPlayer operator, Entity actor, CinematicDefinition definition, StageAnchor anchor) {
        this.operator = operator;
        this.actor = actor;
        this.level = operator.serverLevel();
        this.definition = definition;
        this.anchor = anchor;
        this.lastGameTime = level.getGameTime();
        this.tick = -definition.leadInTicks();
    }

    UUID id() { return id; }
    ServerPlayer operator() { return operator; }
    ServerLevel level() { return level; }
    int tick() { return tick; }

    boolean isValid() {
        return operator.isAlive() && operator.level() == level && !actor.isRemoved() && actor.level() == level;
    }

    CinematicStartS2C startPacket() {
        double scale = actor instanceof LivingEntity living ? living.getScale() : 1;
        return new CinematicStartS2C(id, definition.id(), lastGameTime - tick, tick, anchor,
                Map.of(CinematicRequest.Role.BOSS.id(), actor.getId()), true, definition.skip().holdTicks(),
                definition.animation(), definition.clip(), definition.durationTicks(), scale);
    }

    boolean advance() {
        long now = level.getGameTime();
        if (!paused) tick = (int) Math.min(definition.durationTicks(), tick + Math.max(0, now - lastGameTime));
        lastGameTime = now;
        return !paused && tick == definition.durationTicks();
    }

    CinematicPreviewClockS2C control(CinematicDebugCommand.Action action, int targetTick) {
        advance();
        switch (action) {
            case TOGGLE_PAUSE -> paused = !paused;
            case STEP -> {
                paused = true;
                if (tick < definition.durationTicks()) tick++;
            }
            case SCRUB -> {
                paused = true;
                tick = Math.max(0, Math.min(targetTick, definition.durationTicks()));
            }
        }
        return new CinematicPreviewClockS2C(id, tick, paused, action == CinematicDebugCommand.Action.SCRUB);
    }
}
