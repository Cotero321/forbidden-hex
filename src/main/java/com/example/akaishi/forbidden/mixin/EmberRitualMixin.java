package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.ember.EmberRitual;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockBehaviour.class)
abstract class EmberRitualMixin {
    @Inject(method = "onRemove", at = @At("TAIL"))
    private void forbiddenHex$clearObsidian(BlockState state, Level level, BlockPos pos,
                                            BlockState next, boolean moving, CallbackInfo ci) {
        if (state.is(Blocks.CRYING_OBSIDIAN) && !next.is(Blocks.CRYING_OBSIDIAN)
                && level instanceof ServerLevel server) EmberRitual.removed(server, pos);
    }
}
