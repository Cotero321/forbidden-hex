package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The vanilla ceiling descent enters the lower cavity, skipping the upper surface. */
@Mixin(NaturalSpawner.class)
public abstract class WitheredPigGenerationHeightMixin {
    @Inject(method = "getTopNonCollidingPos", at = @At("HEAD"), cancellable = true, require = 1)
    private static void forbiddenHex$upperLivestockSurface(LevelReader world, EntityType<?> type, int x, int z,
                                                     CallbackInfoReturnable<BlockPos> cir) {
        if ((type != AkaishiForbiddenEntities.WITHERED_PIG.get()
                && type != AkaishiForbiddenEntities.WITHERED_COW.get()
                && type != AkaishiForbiddenEntities.WITHERED_SHEEP.get()
                && type != AkaishiForbiddenEntities.WITHERED_HOGLIN.get())
                || !(world instanceof ServerLevelAccessor accessor)) return;
        int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        var level = accessor.getLevel();
        if (NetherSurvivalRules.isUpperHabitat(level.dimension(), level.getChunkSource().getGenerator(), y)) {
            // The regular Forge placement predicate still checks habitat, floor and hazards.
            cir.setReturnValue(new BlockPos(x, y, z));
        }
    }
}
