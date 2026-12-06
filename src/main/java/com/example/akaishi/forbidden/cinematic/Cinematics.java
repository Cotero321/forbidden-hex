package com.example.akaishi.forbidden.cinematic;

import com.example.akaishi.forbidden.cinematic.net.CinematicNetwork;

import java.util.Optional;

/** Public server-side entry point. Empty means the caller should use its normal flow. */
public final class Cinematics {
    private Cinematics() {}

    public static void registerNetwork() {
        CinematicNetwork.registerServer((player, packet) -> CinematicManager.INSTANCE.skip(player, packet.sessionId()),
                CinematicManager.INSTANCE::viewerFallback);
        CinematicDebugCommand.setPreview(CinematicManager.INSTANCE);
    }

    public static Optional<CinematicSession> start(CinematicRequest request) {
        return CinematicManager.INSTANCE.start(request);
    }
}
