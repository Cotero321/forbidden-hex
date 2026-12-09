package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.NetherRoofStructureRelocation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;
import java.util.function.Predicate;

@Mixin(Structure.class)
abstract class NetherRoofStructureMixin {
    @WrapOperation(method = "findValidGenerationPoint", at = @At(value = "INVOKE",
            target = "Ljava/util/Optional;filter(Ljava/util/function/Predicate;)Ljava/util/Optional;"), require = 1, expect = 1)
    private Optional<Structure.GenerationStub> forbiddenHex$roofBiome(Optional<Structure.GenerationStub> candidate,
            Predicate<Structure.GenerationStub> predicate, Operation<Optional<Structure.GenerationStub>> original,
            Structure.GenerationContext context) {
        return original.call(candidate, (Predicate<Structure.GenerationStub>) stub -> predicate.test(stub)
                || NetherRoofStructureRelocation.acceptsLowerBiome((Structure) (Object) this, context, stub));
    }

    @WrapOperation(method = "generate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/Structure$GenerationStub;getPiecesBuilder()Lnet/minecraft/world/level/levelgen/structure/pieces/StructurePiecesBuilder;"),
            require = 1, expect = 1)
    private StructurePiecesBuilder forbiddenHex$roofPieces(Structure.GenerationStub stub,
            Operation<StructurePiecesBuilder> original, @Local Structure.GenerationContext context) {
        var pieces = original.call(stub);
        NetherRoofStructureRelocation.relocate((Structure) (Object) this, context, stub, pieces);
        return pieces;
    }
}
