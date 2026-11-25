package com.example.akaishi.forbidden.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameRenderer.class)
public interface WandHandCameraAccess {
    @Accessor("renderHand") boolean forbiddenHex$shouldRenderHand();
    @Invoker("getFov") double forbiddenHex$handFov(Camera camera, float partial, boolean useWorldFov);
    @Invoker("bobHurt") void forbiddenHex$bobHurt(PoseStack pose, float partial);
    @Invoker("bobView") void forbiddenHex$bobView(PoseStack pose, float partial);
}
