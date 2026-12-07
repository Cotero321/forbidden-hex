package com.example.akaishi.forbidden.cinematic.net;

import com.example.akaishi.forbidden.cinematic.CinematicResult;
import java.util.UUID;

public record CinematicEndS2C(UUID sessionId, CinematicResult result) {}
