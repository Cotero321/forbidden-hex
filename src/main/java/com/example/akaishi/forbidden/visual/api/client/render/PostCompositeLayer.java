package com.example.akaishi.forbidden.visual.api.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Matrix4f;
import net.minecraft.client.renderer.culling.Frustum;

/**
 * A world-space layer drawn after the shader pack has composited the world. Implemented by the registering mod.
 *
 * <p>the local visual library calls {@link #render} only while a shader pack is active. In that call, unless vanilla rendering is
 * forced, {@link ClientVisualShaders#available} and {@link VisualRenderTypes#material} return the mod's own programs.
 * At every other time the layer draws itself in its usual render stage and should skip that draw while
 * {@link PostComposite#deferred()} is {@code true}, so each frame draws once.
 */
public interface PostCompositeLayer {
    /**
     * Draws into the shader pack's final image. Scene depth is intact: test depth and do not write it.
     * Use {@link PostComposite#atFarPlane} for sky-distance geometry.
     */
    default void render(Frame frame) { }

    /** Cheap, side-effect-free readiness check before allocating or restoring render state. */
    default boolean ready(Frame frame) { return true; }

    /**
     * Per-frame context. Fields may be added in later versions.
     *
     * <p>{@code poseStack} holds the camera rotation, as in the level renderer: draw camera-relative geometry with it.
     * View bobbing is already part of the bound projection. World layers receive the captured roll and frustum when available.
     * Legacy callbacks may have no frustum. Do not retain view data beyond the callback.
     */
    record Frame(ClientLevel level, Camera camera, PoseStack poseStack, Matrix4f projection, float partialTick,
                 Frustum frustum) {
        public Frame(ClientLevel level, Camera camera, PoseStack poseStack, Matrix4f projection, float partialTick) {
            this(level, camera, poseStack, projection, partialTick, null);
        }
    }
}
