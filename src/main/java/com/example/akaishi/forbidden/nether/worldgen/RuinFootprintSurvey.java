package com.example.akaishi.forbidden.nether.worldgen;

import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import it.unimi.dsi.fastutil.objects.ObjectLists;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.Structure;

/** Terrain-only survey for the furnace platform within a single, aligned upper Nether chunk. */
final class RuinFootprintSurvey extends NoiseChunk {
    private static final int RADIUS = 6;
    private final BlockState defaultBlock;

    private RuinFootprintSurvey(int cells, int chunkX, int chunkZ, NoiseSettings noise,
                                NoiseGeneratorSettings settings, RandomState random) {
        // The fast path samples only above the global fluid surface and requires disabled aquifers.
        super(cells, random, chunkX, chunkZ, noise, new Beardifier(emptyIterator(), emptyIterator()),
                settings, upperFluidPicker(settings), Blender.empty());
        defaultBlock = settings.defaultBlock();
    }

    private static <T> ObjectListIterator<T> emptyIterator() {
        return ObjectLists.<T>emptyList().listIterator();
    }

    private static Aquifer.FluidPicker upperFluidPicker(NoiseGeneratorSettings settings) {
        var fluid = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());
        return (x, y, z) -> fluid;
    }

    static boolean fits(NoiseBasedChunkGenerator generator, Structure.GenerationContext context,
                        int centerX, int feet, int centerZ) {
        var settings = generator.generatorSettings().value();
        var noise = settings.noiseSettings().clampToHeightAccessor(context.heightAccessor());
        int width = noise.getCellWidth();
        int height = noise.getCellHeight();
        int supportY = feet - 3;
        int maxY = context.heightAccessor().getMaxBuildHeight() - 1;
        if (settings.isAquifersEnabled() || settings.oreVeinsEnabled()
                || supportY < Math.max(-54, settings.seaLevel()) || noise.minY() > supportY
                || noise.minY() + noise.height() <= maxY || 16 % width != 0
                || Math.floorMod(noise.minY(), height) != 0 || noise.height() % height != 0) {
            return fitsColumnByColumn(generator, context, centerX, feet, centerZ);
        }
        int chunkX = context.chunkPos().getMinBlockX();
        int chunkZ = context.chunkPos().getMinBlockZ();
        var sampler = new RuinFootprintSurvey(16 / width, chunkX, chunkZ, noise, settings, context.randomState());
        return sampler.scan(noise, chunkX, chunkZ, centerX, supportY, centerZ, maxY);
    }

    private boolean scan(NoiseSettings noise, int chunkX, int chunkZ,
                         int centerX, int supportY, int centerZ, int maxY) {
        int width = noise.getCellWidth();
        int height = noise.getCellHeight();
        initializeForFirstCellX();
        try {
            for (int cellX = 0; cellX < 16 / width; cellX++) {
                advanceCellX(cellX);
                int baseX = chunkX + cellX * width;
                for (int cellZ = 0; cellZ < 16 / width; cellZ++) {
                    int baseZ = chunkZ + cellZ * width;
                    for (int cellY = (maxY - noise.minY()) / height; cellY >= (supportY - noise.minY()) / height; cellY--) {
                        selectCellYZ(cellY, cellZ);
                        int baseY = noise.minY() + cellY * height;
                        for (int y = Math.min(maxY, baseY + height - 1); y >= Math.max(supportY, baseY); y--) {
                            updateForY(y, (double) (y - baseY) / height);
                            for (int x = Math.max(centerX - RADIUS, baseX); x <= Math.min(centerX + RADIUS, baseX + width - 1); x++) {
                                updateForX(x, (double) (x - baseX) / width);
                                for (int z = Math.max(centerZ - RADIUS, baseZ); z <= Math.min(centerZ + RADIUS, baseZ + width - 1); z++) {
                                    updateForZ(z, (double) (z - baseZ) / width);
                                    BlockState state = getInterpolatedState();
                                    if (!valid(state == null ? defaultBlock : state, y, supportY)) return false;
                                }
                            }
                        }
                    }
                }
                swapSlices();
            }
            return true;
        } finally {
            stopInterpolation();
        }
    }

    static boolean fitsColumnByColumn(NoiseBasedChunkGenerator generator, Structure.GenerationContext context,
                                      int centerX, int feet, int centerZ) {
        int support = feet - 3;
        for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                var column = generator.getBaseColumn(centerX + dx, centerZ + dz, context.heightAccessor(), context.randomState());
                for (int y = support; y < context.heightAccessor().getMaxBuildHeight(); y++) {
                    if (!valid(column.getBlock(y), y, support)) return false;
                }
            }
        }
        return true;
    }

    private static boolean valid(BlockState state, int y, int support) {
        return state.getFluidState().isEmpty() && !state.is(Blocks.BEDROCK)
                && (y != support || state.canOcclude()) && (y < support + 5 || state.isAir());
    }
}