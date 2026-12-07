package com.example.akaishi.forbidden.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelRenderer.class)
public interface CinematicLevelRendererAccess {
    @Accessor("viewArea")
    ViewArea forbiddenHex$viewArea();
}
