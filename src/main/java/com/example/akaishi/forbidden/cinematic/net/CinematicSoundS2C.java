package com.example.akaishi.forbidden.cinematic.net;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public record CinematicSoundS2C(UUID sessionId, int tick, ResourceLocation sound, float volume, Vec3 origin) {}
