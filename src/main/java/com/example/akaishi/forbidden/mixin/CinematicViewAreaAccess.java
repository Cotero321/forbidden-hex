package com.example.akaishi.forbidden.mixin;

import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ViewArea.class)
public interface CinematicViewAreaAccess {
    @Invoker("getRenderChunkAt")
    ChunkRenderDispatcher.RenderChunk forbiddenHex$renderChunkAt(BlockPos position);
}
