package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.ember.EmberFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
abstract class EmberLevelMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"), cancellable = true)
    private void forbiddenHex$emberPlacement(BlockPos pos, BlockState state, int flags, int depth,
                                              CallbackInfoReturnable<Boolean> cir) {
        if (!((Object)this instanceof ServerLevel level) || level.dimension() != EmberGate.EMBER) return;
        if (pos.getY() < -248 || pos.getY() > 248) {
            cir.setReturnValue(false);
            return;
        }
        if (!EmberFluids.forbidden(state)) return;
        BlockState dry = EmberFluids.dry(state);
        if (!dry.isAir() && level.getBlockState(pos) != dry && !level.setBlock(pos, dry, flags, depth)) {
            cir.setReturnValue(false);
            return;
        }
        // Report a completed pour to buckets and dispensers without ever placing a forbidden source.
        level.levelEvent(1501, pos, 0);
        cir.setReturnValue(true);
    }
}
