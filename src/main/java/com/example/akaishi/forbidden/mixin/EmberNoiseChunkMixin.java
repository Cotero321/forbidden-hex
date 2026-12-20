package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.EmberStrataRule;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.material.MaterialRuleList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NoiseChunk.class)
abstract class EmberNoiseChunkMixin {
    @Shadow @Final private Aquifer aquifer;
    @Shadow @Final @Mutable private NoiseChunk.BlockStateFiller blockStateRule;

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/levelgen/DensityFunctions;add(Lnet/minecraft/world/level/levelgen/DensityFunction;Lnet/minecraft/world/level/levelgen/DensityFunction;)Lnet/minecraft/world/level/levelgen/DensityFunction;"), require = 0)
    private DensityFunction forbiddenHex$constantEmptyStructureDensity(
            DensityFunction density, DensityFunction structureMarker, Operation<DensityFunction> add,
            @Local(argsOnly = true) DensityFunctions.BeardifierOrMarker beardifier,
            @Local(argsOnly = true) NoiseGeneratorSettings settings) {
        if (settings.surfaceRule() instanceof EmberStrataRule
                && structureMarker instanceof DensityFunctions.BeardifierOrMarker
                && structureMarker.getClass().getEnclosingClass() == DensityFunctions.class
                && beardifier.getClass() == Beardifier.class) {
            var data = (EmberBeardifierAccessor) beardifier;
            var pieces = data.forbiddenHex$pieceIterator();
            var junctions = data.forbiddenHex$junctionIterator();
            if (!pieces.hasNext() && !pieces.hasPrevious() && !junctions.hasNext() && !junctions.hasPrevious()) {
                // Vanilla adds +0.0 here. A constant uses its in-place addition and preserves signed zero.
                structureMarker = DensityFunctions.constant(0.0);
            }
        }
        return add.call(density, structureMarker);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void forbiddenHex$selectEmberMaterialRule(
            int horizontalCells, RandomState random, int x, int z, NoiseSettings noise,
            DensityFunctions.BeardifierOrMarker beardifier, NoiseGeneratorSettings settings,
            Aquifer.FluidPicker fluidPicker, Blender blender, CallbackInfo ci,
            @Local DensityFunction finalDensity) {
        if (!(settings.surfaceRule() instanceof EmberStrataRule) || !(blockStateRule instanceof MaterialRuleList rules)
                || rules.materialRuleList().size() != 1) return;
        if (settings.isAquifersEnabled()) {
            blockStateRule = rules.materialRuleList().get(0);
            return;
        }

        // The cell cache already includes structure density. Vanilla skips AIR before writing the section.
        int seaLevel = settings.seaLevel();
        var air = Blocks.AIR.defaultBlockState();
        blockStateRule = context -> {
            double density = finalDensity.compute(context);
            if (density > 0.0) return null; // generator's default rock
            if (context.blockY() >= seaLevel) return air;
            return aquifer.computeSubstance(context, density);
        };
    }
}
