package com.example.akaishi.forbidden.mixin;

import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Zero-reflection access to world seed via StructureManager.worldOptions for BiomeManager zoom alignment. */
@Mixin(StructureManager.class)
public interface EmberStructureManagerAccessor {
    @Accessor("worldOptions")
    WorldOptions forbiddenHex$worldOptions();
}
