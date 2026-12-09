package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.vegetation.DuskrootGrowth;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import java.util.List;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** G11c only. Bounded attempts, source-chunk ownership and final-write reservation checks. */
public final class NetherVegetationFeature extends Feature<NoneFeatureConfiguration> {
    // Grass supplies visual ground cover; it does not share the useful-flower scarcity budget.
    public static final int DECORATIVE_ATTEMPTS = 40;
    public static final int FLOWER_PATCH_CHANCE = 4;
    public static final int FLOWER_PATCH_ATTEMPTS = 3;
    private final boolean trees;
    public NetherVegetationFeature(boolean trees) { super(NoneFeatureConfiguration.CODEC); this.trees = trees; }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var world = context.level();
        if (!world.getLevel().dimension().equals(Level.NETHER)
                || !(context.chunkGenerator() instanceof NoiseBasedChunkGenerator generator)
                || !(generator.stable(NetherWorldgen.G11C_SETTINGS)||generator.stable(NetherWorldgen.G11D_SETTINGS)||generator.stable(NetherWorldgen.G11E_SETTINGS)||NetherWorldgen.isG11F(generator)||NetherWorldgen.isG14(generator))
                || !(NetherWorldgen.originalBiomeSource(generator.getBiomeSource()) instanceof PlannedNetherBiomeSource)
                || world.getMinBuildHeight() != 0 || world.getHeight() != 256) return false;
        var chunk = new ChunkPos(context.origin());
        var planner = NetherPlanningContext.forG11(generator, world.getLevel().getChunkSource().randomState());
        return placeInChunk(world, chunk, context.random(), NetherEcologyReservations.forDecoration(world, planner, chunk, generator), trees) > 0;
    }

    /** Bounded attempts and owner-only reads; F tree styling adds at most24 neighboring reads per chunk. */
    public static int placeInChunk(WorldGenLevel world, ChunkPos chunk, RandomSource random,
                                   List<NetherEcologyReservations.Mask> masks, boolean trees) {
        int placed = 0;
        int[] treeNeighborBudget = {NetherHabitatTransitions.TREE_NEIGHBOR_READS};
        for (int attempt = 0; attempt < (trees ? 2 : DECORATIVE_ATTEMPTS); attempt++) {
            int x = chunk.getMinBlockX() + (trees ? 2 + random.nextInt(12) : random.nextInt(16));
            int z = chunk.getMinBlockZ() + (trees ? 2 + random.nextInt(12) : random.nextInt(16));
            var top = upperSurface(world, x, z);
            if (trees) {
                if (top != null && biome(world, top).equals("duskroot_woodland")
                        && NetherHabitatTransitions.isF(world, top)) {
                    var site = NetherHabitatTransitions.sample(world, chunk, top, world.getBlockState(top),
                            world.getBlockState(top.below()), treeNeighborBudget);
                    if (site.field() < .15 || site.meadowNeighbors() > 0 && site.field() < .55) continue;
                }
                if (top != null && biome(world, top).equals("duskroot_woodland")
                        && DuskrootGrowth.place(world, top, random, p -> owned(p, chunk)
                            && p.getY() >= 128 && LayeredNetherPatchFeature.writable(p, masks)
                            && (p.getY() <= 254 || !NetherHabitatTransitions.isF(world, top))
                            && biome(world, p).equals("duskroot_woodland"))) placed++;
            } else {
                if (top != null && (biome(world, top).equals("ashen_meadow") || biome(world, top).equals("duskroot_woodland")))
                    placed += plant(world, top, NetherVegetation.ASH_GRASS.get().defaultBlockState(), chunk, masks);
            }
        }
        if (!trees) {
            // Two independent rare, local patches: useful flowers never share the grass coverage budget.
            if (random.nextInt(FLOWER_PATCH_CHANCE) == 0) placed += flowerPatch(world, chunk, random, masks, false);
            if (random.nextInt(FLOWER_PATCH_CHANCE) == 0) placed += flowerPatch(world, chunk, random, masks, true);
        }
        if (!trees && random.nextInt(4) == 0) {
            int x = chunk.getMinBlockX() + 2 + random.nextInt(12);
            int z = chunk.getMinBlockZ() + 2 + random.nextInt(12);
            for (int i = 0; i < 4; i++) {
                var pos = upperSurface(world, x + random.nextInt(5) - 2, z + random.nextInt(5) - 2);
                if (pos == null) continue;
                var kind = CropKind.forHabitat(biome(world, pos));
                if (kind != null) placed += plant(world, pos, kind.wild().defaultBlockState(), chunk, masks);
            }
        }
        return placed;
    }

    private static int flowerPatch(WorldGenLevel world, ChunkPos chunk, RandomSource random,
                                    List<NetherEcologyReservations.Mask> masks, boolean lower) {
        int x = chunk.getMinBlockX() + 2 + random.nextInt(12), z = chunk.getMinBlockZ() + 2 + random.nextInt(12);
        BlockPos anchor = lower ? lowerSurface(world, x, z, random) : upperSurface(world, x, z);
        if (anchor == null) return 0;
        int placed = 0;
        for (int i = 0; i < FLOWER_PATCH_ATTEMPTS; i++) {
            int px = x + random.nextInt(3) - 1, pz = z + random.nextInt(3) - 1;
            BlockPos pos = lower ? nearbyLowerSurface(world, px, anchor.getY(), pz) : upperSurface(world, px, pz);
            if (pos == null || Math.abs(pos.getY() - anchor.getY()) > 1) continue;
            BlockState state = switch (biome(world, pos)) {
                case "duskroot_woodland", "soullight_hollows" -> lower ? null : NetherVegetation.SOUL_BELL.get().defaultBlockState();
                case "sulfur_rifts", "cinder_hills" -> NetherVegetation.SULFUR_BLOOM.get().defaultBlockState();
                default -> null;
            };
            if (state != null) placed += plant(world, pos, state, chunk, masks);
        }
        return placed;
    }
    private static BlockPos lowerSurface(WorldGenLevel world, int x, int z, RandomSource random) {
        BlockPos selected = null; int found = 0;
        for (int y = 8; y <= 122; y++) {
            var p = new BlockPos(x, y, z);
            if (lowerFlowerSite(world, p) && random.nextInt(++found) == 0) selected = p;
        }
        return selected;
    }
    private static BlockPos nearbyLowerSurface(WorldGenLevel world, int x, int y, int z) {
        for (int dy : new int[]{0, -1, 1}) {
            var p = new BlockPos(x, y + dy, z);
            if (lowerFlowerSite(world, p)) return p;
        }
        return null;
    }
    private static boolean lowerFlowerSite(WorldGenLevel world, BlockPos p) {
        return p.getY() >= 8 && p.getY() <= 122 && empty(world, p) && biome(world, p).equals("sulfur_rifts")
                && NetherVegetation.SULFUR_BLOOM.get().defaultBlockState().canSurvive(world, p);
    }

    private static BlockPos upperSurface(WorldGenLevel world, int x, int z) {
        for (int y = 255; y >= 128; y--) {
            var p = new BlockPos(x, y, z);
            if (!world.getBlockState(p).isAir()) return y < 255 ? p.above() : null;
        }
        return null;
    }
    private static int plant(WorldGenLevel world, BlockPos pos, BlockState state, ChunkPos chunk,
                             List<NetherEcologyReservations.Mask> masks) {
        if (!owned(pos, chunk) || !LayeredNetherPatchFeature.writable(pos, masks) || !empty(world, pos)) return 0;
        if (pos.getY() > 254 && NetherHabitatTransitions.isF(world, pos)) return 0;
        return state.canSurvive(world, pos) && world.setBlock(pos, state, 2) ? 1 : 0;
    }
    private static boolean owned(BlockPos p, ChunkPos chunk) { return (p.getX() >> 4) == chunk.x && (p.getZ() >> 4) == chunk.z; }
    private static boolean empty(WorldGenLevel world, BlockPos p) {
        var state = world.getBlockState(p); return state.isAir() && state.getFluidState().isEmpty();
    }
    private static String biome(WorldGenLevel world, BlockPos pos) {
        return world.getBiome(pos).unwrapKey().map(key -> {
            var id = key.location(); String prefix = id.getPath().startsWith(NetherHabitatTransitions.PREFIX)?NetherHabitatTransitions.PREFIX:id.getPath().startsWith("nether/g11e_v1/")?"nether/g11e_v1/":id.getPath().startsWith("nether/g11d_v1/")?"nether/g11d_v1/":"nether/g11c_v1/";
            return id.getNamespace().equals("forbidden_hex") && id.getPath().startsWith(prefix)
                    ? id.getPath().substring(prefix.length()) : "";
        }).orElse("");
    }
}
