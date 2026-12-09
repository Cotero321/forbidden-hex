package com.example.akaishi.forbidden.mixin;

import com.example.akaishi.forbidden.nether.worldgen.NetherRoofStructureRelocation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.datafixers.util.Either;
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
        StructurePiecesBuilder[] prepared = new StructurePiecesBuilder[1];
        var accepted = original.call(candidate, (Predicate<Structure.GenerationStub>) stub -> {
            if (predicate.test(stub)) return true;
            if (!NetherRoofStructureRelocation.acceptsLowerBiome((Structure) (Object) this, context, stub)) return false;
            var pieces = stub.getPiecesBuilder();
            if (!NetherRoofStructureRelocation.entirelyAboveRoof(pieces)) return false;
            prepared[0] = pieces;
            return true;
        });
        // Reuse the fallback builder so random layout is generated exactly once.
        return prepared[0] == null ? accepted
                : accepted.map(stub -> new Structure.GenerationStub(stub.position(), Either.right(prepared[0])));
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
