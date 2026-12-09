package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import com.llamalad7.mixinextras.sugar.Local;

/** The church's material/treasure split stays at the same local floor after moving its templates. */
@Pseudo
@Mixin(targets = "com.mega.revelationfix.common.structures.church.ChurchPieces$ChurchPiece", remap = false)
abstract class GoetyRevelationChurchLootHeightMixin {
    @ModifyConstant(method = "placeChurch", constant = @Constant(intValue = 128), require = 3, expect = 3)
    private int forbiddenHex$relativeLootFloor(int original, @Local(argsOnly = true) ChunkGenerator generator) {
        return generator instanceof NoiseBasedChunkGenerator noise && NetherWorldgen.isLayered(noise)
                ? ((TemplateStructurePiece) (Object) this).templatePosition().getY() + (128 - 90) : original;
    }
}
