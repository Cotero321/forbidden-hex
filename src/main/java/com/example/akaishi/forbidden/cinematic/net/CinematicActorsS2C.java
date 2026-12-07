package com.example.akaishi.forbidden.cinematic.net;

import java.util.Map;
import java.util.UUID;

/** Decoy entity ID to source player entity ID; an empty map clears this session's substitutions. */
public record CinematicActorsS2C(UUID sessionId, Map<Integer, Integer> decoys) {
    public CinematicActorsS2C {
        decoys = Map.copyOf(decoys);
    }
}
