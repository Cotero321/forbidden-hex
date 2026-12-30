package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.WorldGenRegion;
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

    private static final ResourceKey<NoiseGeneratorSettings> EMBER =
            ResourceKey.create(Registries.NOISE_SETTINGS,
                    new ResourceLocation("forbidden_hex", "ember"));

    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext c) {
        if (!(c.chunkGenerator() instanceof NoiseBasedChunkGenerator gen) || !gen.stable(EMBER)) return Optional.empty();
        var chunk = c.chunkPos();
        if (PalaceProtection.chunkReserved(chunk, 32)) return Optional.empty();
        var placement = PerChunkLandmarkPlacement.find(c.registryAccess(), RUIN_SET);
        if (placement != null && !placement.rolls(c.seed(), chunk.x, chunk.z)) return Optional.empty();
        int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
        var sampler = c.randomState().sampler();
        if (EmberSettlement.plan(c.seed(), sampler, chunk) != null) return Optional.empty();
        var vent = EmberBasins.vent(c.seed(), sampler, chunk);
        if (vent != null && Math.hypot(x - vent.x(), z - vent.z()) < 90) return Optional.empty();
        int feet = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                c.heightAccessor(), c.randomState());
        if (feet < 60 || feet > 244 || !c.validBiome().test(c.biomeSource().getNoiseBiome(
                QuartPos.fromBlock(x), QuartPos.fromBlock(feet), QuartPos.fromBlock(z), sampler))) return Optional.empty();
        if (!RuinFootprintSurvey.fits(gen, c, x, feet, z)) return Optional.empty();
        BlockPos home = new BlockPos(x, feet, z);
        return Optional.of(new GenerationStub(home, builder -> builder.addPiece(new IncinerationRuinPiece(home))));
    }

    static boolean present(WorldGenLevel world, ChunkPos chunk) {
        var manager = world.getLevel().structureManager();
        if (world instanceof WorldGenRegion region) manager = manager.forWorldGenRegion(region);
        return !manager.startsForStructure(chunk, s -> s instanceof IncinerationRuinStructure).isEmpty();
    }
}
