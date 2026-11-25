package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import java.util.Optional;

/** A single surveyed chunk; no neighbor chunk load, terrain blending or runtime search. */
public final class IncinerationRuinStructure extends Structure {
    private static final ResourceLocation RUIN_SET = new ResourceLocation("forbidden_hex", "incineration_ruin");
    public static final Codec<IncinerationRuinStructure> CODEC = simpleCodec(IncinerationRuinStructure::new);
    public IncinerationRuinStructure(StructureSettings settings) { super(settings); }
    @Override public StructureType<?> type() { return NetherWorldgen.INCINERATION_RUIN.get(); }

    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext c) {
        if (!(c.chunkGenerator() instanceof NoiseBasedChunkGenerator gen)
                || !(gen.stable(NetherWorldgen.G11F_SETTINGS) || gen.stable(NetherWorldgen.G14_SETTINGS))
                || !(gen.getBiomeSource() instanceof PlannedNetherBiomeSource)
                || c.heightAccessor().getMinBuildHeight() != 0 || c.heightAccessor().getHeight() != 256) return Optional.empty();
        var placement = PerChunkLandmarkPlacement.find(c.registryAccess(), RUIN_SET);
        if (placement != null && !placement.rolls(c.seed(), c.chunkPos().x, c.chunkPos().z)) return Optional.empty();
        var passageSet = gen.stable(NetherWorldgen.G14_SETTINGS)
                ? PerChunkLandmarkPlacement.PASSAGE_SET : PerChunkLandmarkPlacement.PASSAGE_F_SET;
        var passagePlacement = PerChunkLandmarkPlacement.find(c.registryAccess(), passageSet);
        if (passagePlacement != null) {
            // Keep the entire ruin outside the shaft/settlement reservation, even across chunk borders.
            for (int dz = -3; dz <= 3; dz++) for (int dx = -3; dx <= 3; dx++)
                if (passagePlacement.rolls(c.seed(), c.chunkPos().x + dx, c.chunkPos().z + dz)) return Optional.empty();
        }
        int x = c.chunkPos().getMiddleBlockX(), z = c.chunkPos().getMiddleBlockZ();
        var center = gen.getBaseColumn(x, z, c.heightAccessor(), c.randomState());
        int feet = 0;
        for (int y = 252; y >= 131; y--) {
            var state = center.getBlock(y);
            if (!state.isAir()) {
                if (state.getFluidState().isEmpty() && state.canOcclude() && !state.is(Blocks.BEDROCK)) feet = y + 1;
                break;
            }
        }
        if (feet < 132 || feet > 238 || !c.validBiome().test(c.biomeSource().getNoiseBiome(
                QuartPos.fromBlock(x), QuartPos.fromBlock(feet), QuartPos.fromBlock(z), c.randomState().sampler()))) return Optional.empty();
        var site = new NetherLandmarkPlanner.Area(x-7L, z-7L, x+8L, z+8L);
        var planning = NetherPlanningContext.forG11(gen, c.randomState());
        for (var palace : planning.nearbyPalaces(x, z)) {
            if (palace.status() == NetherLandmarkPlanner.Status.PENDING_TERRAIN
                    && palace.reservation().overlaps(site.expand(24))) return Optional.empty();
        }
        if (passagePlacement == null) {
            for (int rz = NetherLandmarkPlanner.passageRegionAt(z-70); rz <= NetherLandmarkPlanner.passageRegionAt(z+70); rz++)
                for (int rx = NetherLandmarkPlanner.passageRegionAt(x-70); rx <= NetherLandmarkPlanner.passageRegionAt(x+70); rx++)
                    for (var passage : planning.passages(rx, rz))
                        if (Math.abs(passage.x()-x) < 60 && Math.abs(passage.z()-z) < 60) return Optional.empty();
        }
        if (T1PassageStructure.protectedStartNearby(c, x, z, 8)) return Optional.empty();
        if (!RuinFootprintSurvey.fits(gen, c, x, feet, z)) return Optional.empty();
        BlockPos home = new BlockPos(x, feet, z);
        return Optional.of(new GenerationStub(home, builder -> builder.addPiece(new IncinerationRuinPiece(home))));
    }
}
