package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.groundcover.GroundcoverBlock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

/** Small additive, transactional rock landforms. No noise terrain replacement or neighboring chunk access. */
public final class NetherOutcropFeature extends Feature<NoneFeatureConfiguration> {
    public enum Kind { OBSIDIAN_KNOLL, CINDER_RIDGE }
    public static final int MAX_BLOCKS_PER_LAYER = 160;
    public static final int MAX_BLOCKS_PER_CHUNK = 320;
    private static final String BIOME_PREFIX = "nether/g11e_v1/";
    // Three joined lobes, with the largest summit approached through heights 1, 2, 3.
    private static final int[][] KNOLL = {
            {0, 0, 1, 1, 1, 0, 0},
            {0, 1, 1, 2, 1, 1, 0},
            {1, 1, 2, 2, 2, 1, 0},
            {1, 2, 2, 3, 2, 1, 1},
            {1, 2, 1, 2, 2, 2, 1},
            {0, 1, 1, 1, 1, 1, 0},
            {0, 0, 0, 1, 1, 0, 0}
    };
    private static final int[][] RIDGE = {
            {0, 0, 1, 1, 1, 1, 1, 0, 0},
            {0, 1, 1, 2, 2, 2, 1, 1, 0},
            {1, 1, 2, 2, 2, 2, 2, 1, 1},
            {0, 1, 1, 1, 2, 2, 1, 1, 0},
            {0, 0, 0, 1, 1, 1, 1, 0, 0}
    };
    private static final int[][] SHORT_RIDGE = {
            {0, 0, 1, 1, 1, 0, 0},
            {0, 1, 1, 2, 1, 1, 0},
            {1, 1, 2, 2, 2, 1, 1},
            {0, 1, 1, 2, 2, 1, 0},
            {0, 0, 1, 1, 1, 0, 0}
    };

    public NetherOutcropFeature() { super(NoneFeatureConfiguration.CODEC); }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var world = context.level();
        if (!world.getLevel().dimension().equals(Level.NETHER)
                || !(context.chunkGenerator() instanceof NoiseBasedChunkGenerator generator)
                || !(generator.stable(NetherWorldgen.G11E_SETTINGS)||NetherWorldgen.isG11F(generator)||NetherWorldgen.isG14(generator))
                || !(NetherWorldgen.originalBiomeSource(generator.getBiomeSource()) instanceof PlannedNetherBiomeSource)
                || world.getMinBuildHeight() != 0 || world.getHeight() != 256) return false;
        var owner = new ChunkPos(context.origin());
        var planner = NetherPlanningContext.forG11(generator, world.getLevel().getChunkSource().randomState());
        return placeInChunk(world, owner, context.random(), NetherEcologyReservations.forDecoration(world, planner, owner, generator)) > 0;
    }

    /** One candidate per layer; the supplied random source determines all sampling and orientation. */
    public static int placeInChunk(WorldGenLevel world, ChunkPos owner, RandomSource random,
                                   List<NetherEcologyReservations.Mask> masks) {
        int placed = 0;
        int x = owner.getMinBlockX() + 4 + random.nextInt(8);
        int z = owner.getMinBlockZ() + 4 + random.nextInt(8);
        var upper = upperSurface(world, x, z);
        if (upper != null) {
            String habitat = biome(world, upper);
            Kind kind = habitat.equals("obsidian_tables") ? Kind.OBSIDIAN_KNOLL : Kind.CINDER_RIDGE;
            if ((habitat.equals("obsidian_tables") || habitat.equals("cinder_hills"))
                    && random.nextInt(kind == Kind.OBSIDIAN_KNOLL ? 10 : 16) == 0)
                placed += placeOutcrop(world, owner, upper, kind, random, masks);
        }
        if (random.nextInt(20) == 0) {
            x = owner.getMinBlockX() + 4 + random.nextInt(8);
            z = owner.getMinBlockZ() + 4 + random.nextInt(8);
            BlockPos selected = null;
            int found = 0;
            for (int y = 8; y <= 122; y++) {
                var at = new BlockPos(x, y, z);
                if (allowed(Kind.CINDER_RIDGE, true, biome(world, at)) && surface(world, at)
                        && random.nextInt(++found) == 0) selected = at;
            }
            if (selected != null) placed += placeOutcrop(world, owner, selected, Kind.CINDER_RIDGE, random, masks);
        }
        return placed;
    }

    /** Inspect the entire rectangular envelope, including the gaps between lobes, before writing anything. */
    public static int placeOutcrop(WorldGenLevel world, ChunkPos owner, BlockPos anchor, Kind kind,
                                    RandomSource random, List<NetherEcologyReservations.Mask> masks) {
        if (!owned(anchor, owner) || !inLayer(anchor.getY())
                || !LayeredNetherPatchFeature.writable(anchor, masks)) return 0;
        boolean lower = anchor.getY() < 128;
        String habitat = biome(world, anchor);
        if (!allowed(kind, lower, habitat)) return 0;
        int[][] shape = kind == Kind.OBSIDIAN_KNOLL ? KNOLL : RIDGE;
        if (kind == Kind.CINDER_RIDGE && NetherHabitatTransitions.isF(world, anchor)
                && NetherHabitatTransitions.field(world.getSeed(), anchor.getX(), anchor.getZ()) < .55) shape = SHORT_RIDGE;
        int rotation = random.nextInt(4), halfZ = shape.length / 2, halfX = shape[0].length / 2;
        Map<BlockPos, Integer> columns = new LinkedHashMap<>();
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (int v = -halfZ; v <= halfZ; v++) for (int u = -halfX; u <= halfX; u++) {
            int dx = rotation == 0 ? u : rotation == 1 ? -v : rotation == 2 ? -u : v;
            int dz = rotation == 0 ? v : rotation == 1 ? u : rotation == 2 ? -v : -u;
            var column = anchor.offset(dx, 0, dz);
            // Reject BEFORE any read beyond owner; no clipped half-landforms at chunk boundaries.
            if (!owned(column, owner)) return 0;
            BlockPos floor = nearbySurface(world, column, lower);
            if (floor == null) return 0;
            minY = Math.min(minY, floor.getY()); maxY = Math.max(maxY, floor.getY());
            if (maxY - minY > 1) return 0;
            columns.put(floor, shape[v + halfZ][u + halfX]);
        }
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>(), previous = new LinkedHashMap<>();
        for (var column : columns.entrySet()) {
            var floor = column.getKey();
            var support = floor.below();
            if (masks.stream().anyMatch(mask -> mask.contains(support))
                    || !biome(world, support).equals(habitat)) return 0;
            // Align terraces to one datum, so a one-block ground variation cannot create a four-block peak.
            int topY = Math.max(floor.getY() - 1, minY + column.getValue() - 1);
            for (int y = floor.getY(); y <= topY + 2; y++) {
                var at = new BlockPos(floor.getX(), y, floor.getZ());
                if (!inLayer(y) || (y < 128) != lower || !LayeredNetherPatchFeature.writable(at, masks)
                        || !biome(world, at).equals(habitat)) return 0;
                var old = world.getBlockState(at);
                if (!old.isAir() || !old.getFluidState().isEmpty()) return 0;
                if (y <= topY) {
                    BlockState state = kind == Kind.OBSIDIAN_KNOLL
                            ? NetherTerrainBlocks.OBSIDIAN_SCREE.get().defaultBlockState()
                            : (Math.floorMod(y - minY, 2) == 0 ? NetherTerrainBlocks.CINDERSTONE
                            : NetherTerrainBlocks.BANDED_CINDERSTONE).get().defaultBlockState();
                    plan.put(at, state); previous.put(at, old);
                }
            }
        }
        if (plan.isEmpty() || plan.size() > MAX_BLOCKS_PER_LAYER) return 0;
        List<BlockPos> attempted = new ArrayList<>();
        for (var entry : plan.entrySet()) {
            // Include the current position even when setBlock mutates then returns false or throws.
            attempted.add(entry.getKey());
            boolean written;
            try {
                written = world.setBlock(entry.getKey(), entry.getValue(), 2)
                        && world.getBlockState(entry.getKey()).equals(entry.getValue());
            } catch (RuntimeException | Error failure) {
                try { rollback(world, attempted, previous); }
                catch (RuntimeException | Error recovery) { recovery.addSuppressed(failure); throw recovery; }
                throw failure;
            }
            if (!written) { rollback(world, attempted, previous); return 0; }
        }
        if (Boolean.getBoolean("forbidden_hex.netherPatchProbe"))
            org.slf4j.LoggerFactory.getLogger(NetherOutcropFeature.class)
                    .info("NETHER_G11E_OUTCROP kind={} anchor={} writes={}", kind, anchor, plan.size());
        return plan.size();
    }

    private static void rollback(WorldGenLevel world, List<BlockPos> attempted, Map<BlockPos, BlockState> previous) {
        IllegalStateException failure = null;
        for (int i = attempted.size() - 1; i >= 0; i--) {
            var at = attempted.get(i); var old = previous.get(at);
            try {
                if (!world.getBlockState(at).equals(old)) world.setBlock(at, old, 2);
                if (!world.getBlockState(at).equals(old))
                    throw new IllegalStateException("Restoration did not restore " + at);
            } catch (RuntimeException | Error cause) {
                if (failure == null) failure = new IllegalStateException("Could not restore rejected G11e outcrop at " + at, cause);
                else failure.addSuppressed(cause);
            }
        }
        if (failure != null) throw failure;
    }

    private static BlockPos nearbySurface(WorldGenLevel world, BlockPos column, boolean lower) {
        for (int dy : new int[]{0, -1, 1}) {
            var at = column.offset(0, dy, 0);
            if (inLayer(at.getY()) && (at.getY() < 128) == lower && surface(world, at)) return at;
        }
        return null;
    }
    private static boolean surface(WorldGenLevel world, BlockPos at) {
        var air = world.getBlockState(at); var host = world.getBlockState(at.below());
        return air.isAir() && air.getFluidState().isEmpty() && host.getFluidState().isEmpty()
                && GroundcoverBlock.naturalHost(host) && host.isCollisionShapeFullBlock(world, at.below());
    }
    private static BlockPos upperSurface(WorldGenLevel world, int x, int z) {
        for (int y = 254; y >= 128; y--) {
            var at = new BlockPos(x, y, z);
            if (!world.getBlockState(at).isAir()) return y < 254 ? at.above() : null;
        }
        return null;
    }
    private static boolean allowed(Kind kind, boolean lower, String habitat) {
        return kind == Kind.OBSIDIAN_KNOLL ? !lower && habitat.equals("obsidian_tables")
                : lower ? habitat.equals("ash_caverns") || habitat.equals("sulfur_rifts") : habitat.equals("cinder_hills");
    }
    private static boolean inLayer(int y) { return y >= 8 && y <= 122 || y >= 128 && y <= 254; }
    private static boolean owned(BlockPos at, ChunkPos owner) { return (at.getX() >> 4) == owner.x && (at.getZ() >> 4) == owner.z; }
    private static String biome(WorldGenLevel world, BlockPos at) {
        return world.getBiome(at).unwrapKey().map(key -> {
            var id = key.location();
            String prefix = id.getPath().startsWith(NetherHabitatTransitions.PREFIX)
                    ? NetherHabitatTransitions.PREFIX : BIOME_PREFIX;
            return id.getNamespace().equals("forbidden_hex") && id.getPath().startsWith(prefix)
                    ? id.getPath().substring(prefix.length()) : "";
        }).orElse("");
    }
}
