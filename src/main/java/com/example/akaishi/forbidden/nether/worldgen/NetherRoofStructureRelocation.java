package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

/** Relocates newly generated foreign roof structures before their starts and references are created. */
public final class NetherRoofStructureRelocation {
    public static final TagKey<Structure> WHOLE_STRUCTURE = tag("nether_roof_structures");
    public static final TagKey<Structure> EXCLUDED = tag("nether_roof_relocation_excluded");
    private static final int ROOF_MIN_Y = 123;
    private static final int ROOF_FIRST_AIR_Y = 128;

    private NetherRoofStructureRelocation() { }

    /** Roof structures may still use the biome below the divider as their placement condition. */
    public static boolean acceptsLowerBiome(Structure structure, Structure.GenerationContext context,
                                            Structure.GenerationStub stub) {
        if (!eligible(structure, context, stub.position())) return false;
        BlockPos pos = stub.position();
        Holder<Biome> lower = context.biomeSource().getNoiseBiome(pos.getX() >> 2, (ROOF_MIN_Y - 4) >> 2,
                pos.getZ() >> 2, context.randomState().sampler());
        return context.validBiome().test(lower);
    }

    /** The original builder is created exactly once, and every piece receives the same vertical offset. */
    public static void relocate(Structure structure, Structure.GenerationContext context,
                                Structure.GenerationStub stub, StructurePiecesBuilder pieces) {
        if (pieces.isEmpty() || !eligible(structure, context, stub.position())) return;
        var generator = (NoiseBasedChunkGenerator) context.chunkGenerator();
        var box = pieces.getBoundingBox();
        BlockPos pos = stub.position();
        int surface = generator.getBaseHeight(pos.getX(), pos.getZ(), Heightmap.Types.WORLD_SURFACE_WG,
                context.heightAccessor(), context.randomState());
        // Include corners and edge midpoints so a sloping site does not bury the building's edges.
        for (int x : new int[]{box.minX(), box.minX() + (box.maxX() - box.minX()) / 2, box.maxX()}) {
            for (int z : new int[]{box.minZ(), box.minZ() + (box.maxZ() - box.minZ()) / 2, box.maxZ()}) {
                surface = Math.max(surface, generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                        context.heightAccessor(), context.randomState()));
            }
        }
        int referenceY = tagged(structure, context, WHOLE_STRUCTURE) ? box.minY() : pos.getY();
        int delta = surface - referenceY;
        // Keep the whole building inside the upper habitat; never clip its roof or cut the divider.
        if (surface <= ROOF_FIRST_AIR_Y || (long) box.minY() + delta < ROOF_FIRST_AIR_Y
                || (long) box.maxY() + delta >= context.heightAccessor().getMaxBuildHeight()
                || overlapsPalace(context, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
            pieces.clear();
            return;
        }
        pieces.offsetPiecesVertically(delta);
    }

    private static boolean eligible(Structure structure, Structure.GenerationContext context, BlockPos anchor) {
        if (!(context.chunkGenerator() instanceof NoiseBasedChunkGenerator generator)
                || !NetherWorldgen.isLayered(generator)
                || context.heightAccessor().getMinBuildHeight() != 0 || context.heightAccessor().getHeight() != 256) return false;
        var registry = context.registryAccess().registryOrThrow(Registries.STRUCTURE);
        ResourceLocation id = registry.getKey(structure);
        if (id == null || id.getNamespace().equals("minecraft") || id.getNamespace().equals(AkaishiForbiddenMod.MOD_ID)
                || tagged(structure, context, EXCLUDED)) return false;
        return tagged(structure, context, WHOLE_STRUCTURE)
                || anchor.getY() >= ROOF_MIN_Y && anchor.getY() <= ROOF_FIRST_AIR_Y;
    }

    private static boolean tagged(Structure structure, Structure.GenerationContext context, TagKey<Structure> tag) {
        var registry = context.registryAccess().registryOrThrow(Registries.STRUCTURE);
        return registry.getResourceKey(structure).flatMap(registry::getHolder).map(holder -> holder.is(tag)).orElse(false);
    }

    private static boolean overlapsPalace(Structure.GenerationContext context, int minX, int minZ, int maxX, int maxZ) {
        if (!(NetherWorldgen.originalBiomeSource(context.biomeSource()) instanceof PlannedNetherBiomeSource)) return false;
        var planner = NetherPlanningContext.forPlacement(context.randomState());
        var palace = planner.palace(NetherLandmarkPlanner.SINGLE_PALACE_REGION, NetherLandmarkPlanner.SINGLE_PALACE_REGION);
        return palace.status() == NetherLandmarkPlanner.Status.PENDING_TERRAIN && palace.reservation().overlaps(
                new NetherLandmarkPlanner.Area(minX, minZ, (long) maxX + 1, (long) maxZ + 1));
    }

    private static TagKey<Structure> tag(String path) {
        return TagKey.create(Registries.STRUCTURE, new ResourceLocation(AkaishiForbiddenMod.MOD_ID, path));
    }
}
