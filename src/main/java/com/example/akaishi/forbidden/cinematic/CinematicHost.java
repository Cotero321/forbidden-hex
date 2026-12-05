package com.example.akaishi.forbidden.cinematic;

/** Server-side lifecycle and authoritative event callbacks implemented by the content owner. */
public interface CinematicHost {
    default boolean containsViewer(net.minecraft.server.level.ServerPlayer player) { return true; }

    boolean allowsCinematic(CinematicDefinition definition);
    void onCinematicStart(CinematicSession session);
    void onCinematicEvent(CinematicSession session, CinematicEvent event);
    void onCinematicEnd(CinematicSession session, CinematicResult result);
    boolean isInCinematic();
}
