package com.example.akaishi.forbidden.cinematic.net;

import java.util.UUID;

/** Exact clock state following an operator command. */
public record CinematicPreviewClockS2C(UUID sessionId, int clipTick, boolean paused, boolean seek) {}
