package com.example.akaishi.forbidden.visual.api.client.effect;

import com.example.akaishi.forbidden.visual.internal.client.VisualEffectRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Client-only entry point for playing data-driven visual effects at confirmed world positions. */
public final class VisualEffectPlayer {
    private VisualEffectPlayer() { }

    /** Starts an effect from the current resource-pack snapshot. Returns a handle, or -1 if it is unavailable. */
    public static long play(ResourceLocation effectId, Vec3 worldOrigin) {
        return VisualEffectRuntime.play(effectId, worldOrigin);
    }

    /** Stops one client visual instance without changing gameplay state. */
    public static boolean stop(long handle) {
        return VisualEffectRuntime.stop(handle);
    }

    /** Stops all instances, such as when their authoritative host event is cancelled. */
    public static void stopAll() {
        VisualEffectRuntime.stopAll();
    }
}
