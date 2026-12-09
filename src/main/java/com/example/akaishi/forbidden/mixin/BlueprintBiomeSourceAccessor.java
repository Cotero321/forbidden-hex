package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.DelegatingBiomeSource;
import net.minecraft.world.level.biome.BiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "com.teamabnormals.blueprint.common.world.modification.ModdedBiomeSource", remap = false)
public interface BlueprintBiomeSourceAccessor extends DelegatingBiomeSource {
    @Override
    @Accessor("originalSource")
    BiomeSource forbiddenHex$originalSource();
}
