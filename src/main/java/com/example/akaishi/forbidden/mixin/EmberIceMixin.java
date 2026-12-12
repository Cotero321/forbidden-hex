package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.ember.EmberGate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(IceBlock.class)
abstract class EmberIceMixin {
    // Vanilla melt replaces ice directly with water. The pour hook would consume
    // the water without removing the original ice, repeating the effect forever.
    @Inject(method = "melt", at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$evaporateMelt(BlockState state, Level level, BlockPos pos, CallbackInfo ci) {
        if (!(level instanceof ServerLevel server) || server.dimension() != EmberGate.EMBER) return;
        if (server.getBlockState(pos).is(state.getBlock()) && server.removeBlock(pos, false))
            server.levelEvent(1501, pos, 0);
        ci.cancel();
    }
}
