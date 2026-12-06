package com.example.akaishi.forbidden.forge.client.cinematic;

import com.example.akaishi.forbidden.cinematic.camera.CameraFrame;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientExecutionCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;

/** Selects the override for the main world camera after vanilla sets it up. */
public final class CameraArbiter {
    private CameraArbiter() {}

    public static CameraFrame sample(Camera camera, float partialTick) {
        if (camera != Minecraft.getInstance().gameRenderer.getMainCamera()) return null;
        CameraFrame cinematic = CinematicClient.sampleCamera(camera, partialTick);
        if (cinematic != null) {
            AncientExecutionCamera.suppress();
            return cinematic;
        }
        if (CinematicClient.returningToVanilla(partialTick)) {
            AncientExecutionCamera.suppress();
            return null;
        }
        var execution = AncientExecutionCamera.sample(camera, partialTick);
        return execution == null ? null : new CameraFrame(execution.position(), execution.yaw(), execution.pitch());
    }
}
