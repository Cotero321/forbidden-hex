package com.example.akaishi.forbidden.cinematic.net;

import com.example.akaishi.forbidden.cinematic.StageAnchor;
import net.minecraft.resources.ResourceLocation;
import java.util.Map;
import java.util.UUID;

/** A start or reconnect snapshot. Negative clip ticks are the remaining lead-in. */
public record CinematicStartS2C(UUID sessionId, ResourceLocation definitionId, long startGameTime,
                               int clipTick, StageAnchor anchor, Map<String, Integer> actorIds,
                               boolean canSkip, int holdTicks, ResourceLocation animation, String clip,
                               int durationTicks, double stageScale) {
    public CinematicStartS2C {
        actorIds = Map.copyOf(actorIds);
    }
}
