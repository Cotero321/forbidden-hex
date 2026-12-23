package com.example.akaishi.forbidden.visual.api.client.effect;

import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.internal.client.VisualEffectRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Client-only entry point for playing data-driven visual effects at confirmed world positions. */
public final class VisualEffectPlayer {
    /**
     * Per-instance runtime overrides allowing a single declarative effect asset to adapt dynamically
     * to spell inks, magic sources, spell radii, impact axes, world target spans, isolated bloom,
     * SceneOptics spatial refraction / dynamic local lighting, and real-time entity attachment.
     *
     * @param tintRgb        primary RGB override, or {@code -1} to preserve the asset's authored colors
     * @param accentRgb      secondary/accent RGB override, or {@code -1} to derive a warm highlight from {@code tintRgb}
     * @param scale          uniform world-space scale multiplier (clamped to {@code 0.15..8.0})
     * @param alpha          uniform opacity multiplier (clamped to {@code 0.0..1.0})
     * @param axis           optional direction vector for orienting radial bursts/rings, or {@code null}
     * @param bloomTicks     optional isolated bloom window in client ticks ({@code 0} = disabled, max {@code 60})
     * @param target         optional world-space endpoint overriding BEAM/PROJECTILE endpoints, or {@code null}
     * @param opticsStrength optional SceneOptics refraction/dispersion/light intensity ({@code 0..1})
     * @param attachEntityId optional entity ID to follow in real time, or {@code -1} for world-fixed origin
     * @param attachOffset   local world offset added to the attached entity's interpolated position
     */
    public record Params(int tintRgb, int accentRgb, float scale, float alpha, Vec3 axis, int bloomTicks,
                         Vec3 target, float opticsStrength, int attachEntityId, Vec3 attachOffset) {
        public static final Params DEFAULT = new Params(-1, -1, 1f, 1f, null, 0, null, 0f, -1, null);

        public static Params tinted(int tintRgb, int accentRgb, float scale, float alpha) {
            return new Params(tintRgb, accentRgb, scale, alpha, null, 0, null, 0f, -1, null);
        }

        public static Params oriented(int tintRgb, int accentRgb, float scale, float alpha, Vec3 axis, int bloomTicks) {
            return new Params(tintRgb, accentRgb, scale, alpha, axis, bloomTicks, null, 0f, -1, null);
        }

        public static Params optical(int tintRgb, int accentRgb, float scale, float alpha, Vec3 axis,
                                     int bloomTicks, float opticsStrength) {
            return new Params(tintRgb, accentRgb, scale, alpha, axis, bloomTicks, null, opticsStrength, -1, null);
        }

        public static Params span(int tintRgb, int accentRgb, float scale, float alpha, Vec3 target,
                                  int bloomTicks, float opticsStrength) {
            return new Params(tintRgb, accentRgb, scale, alpha, null, bloomTicks, target, opticsStrength, -1, null);
        }

        public Params withEntity(int entityId, Vec3 offset) {
            return new Params(tintRgb, accentRgb, scale, alpha, axis, bloomTicks, target, opticsStrength, entityId, offset);
        }
    }

    private VisualEffectPlayer() { }

    /**
     * Registers a continuous world-effect renderer (e.g. flying projectiles, sustained beams, shields)
     * into the unified isolated selective-bloom pass alongside declarative visual effects.
     */
    public static void registerBloomContributor(ResourceLocation id, BooleanSupplier active,
                                                Consumer<VisualRenderGraph.PassContext<VisualPipelineFrame>> draw) {
        VisualEffectRuntime.registerBloomContributor(id, active, draw);
    }

    /** Starts an effect from the current resource-pack snapshot. Returns a handle, or -1 if it is unavailable. */
    public static long play(ResourceLocation effectId, Vec3 worldOrigin) {
        return VisualEffectRuntime.play(effectId, worldOrigin, Params.DEFAULT);
    }

    /** Starts an effect with dynamic tint, scale, opacity, orientation, and optional bloom overrides. */
    public static long play(ResourceLocation effectId, Vec3 worldOrigin, Params params) {
        return VisualEffectRuntime.play(effectId, worldOrigin, params == null ? Params.DEFAULT : params);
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
