package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.groundcover.GroundcoverBlock;
import com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover;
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

/** G11d shallow surface habitats, with at most one small complete patch in each layer per chunk. */
public final class NetherGroundcoverFeature extends Feature<NoneFeatureConfiguration> {
    public static final int MAX_PATCH_DIAMETER = 9;
    public static final int MAX_PATCH_BLOCKS = MAX_PATCH_DIAMETER * MAX_PATCH_DIAMETER;
    public static final int MAX_BLOCKS_PER_CHUNK = MAX_PATCH_BLOCKS * 2;
    private static final String BIOME_PREFIX = "nether/g11d_v1/";

    public NetherGroundcoverFeature() { super(NoneFeatureConfiguration.CODEC); }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var world = context.level();
        if (!world.getLevel().dimension().equals(Level.NETHER)
                || !(context.chunkGenerator() instanceof NoiseBasedChunkGenerator generator)
                || !(generator.stable(NetherWorldgen.G11D_SETTINGS)||generator.stable(NetherWorldgen.G11E_SETTINGS)||NetherWorldgen.isG11F(generator)||NetherWorldgen.isG14(generator))
                || !(NetherWorldgen.originalBiomeSource(generator.getBiomeSource()) instanceof PlannedNetherBiomeSource)
                || world.getMinBuildHeight() != 0 || world.getHeight() != 256) return false;
        var chunk = new ChunkPos(context.origin());
        var planner = NetherPlanningContext.forG11(generator, world.getLevel().getChunkSource().randomState());
        return placeInChunk(world, chunk, context.random(), NetherEcologyReservations.forDecoration(world, planner, chunk, generator)) > 0;
    }

    /** Bounded sampling; never reads another owner chunk, requests a chunk, replaces terrain or outputs a resource plant. */
    public static int placeInChunk(WorldGenLevel world, ChunkPos chunk, RandomSource random,
                                   List<NetherEcologyReservations.Mask> masks) {
        int placed = 0;
        int[] neighborBudget = {NetherHabitatTransitions.GROUNDCOVER_NEIGHBOR_READS};
        // The second candidate is a bounded retry for obstructed terrain, not a second successful upper patch.
        for (int attempt = 0; attempt < 2; attempt++) {
            int x = chunk.getMinBlockX() + 4 + random.nextInt(8);
            int z = chunk.getMinBlockZ() + 4 + random.nextInt(8);
            var at = upperSurface(world, x, z);
            if (at == null || !(upperBiome(biome(world, at)) || NetherHabitatTransitions.isF(world, at)
                    && biome(world, at).equals("duskroot_woodland"))) continue;
            String habitat = biome(world, at);
            int chance = habitat.equals("obsidian_tables") ? 2 : habitat.equals("ashen_meadow") ? 4 : 6;
            if (random.nextInt(chance) != 0) continue;
            int count = placePatch(world, chunk, at, random, masks, neighborBudget);
            if (count > 0) { placed += count; break; }
        }
        if (random.nextInt(3) == 0) {
            int x = chunk.getMinBlockX() + 4 + random.nextInt(8);
            int z = chunk.getMinBlockZ() + 4 + random.nextInt(8);
            var at = lowerSurface(world, x, z, random);
            if (at != null) placed += placePatch(world, chunk, at, random, masks, neighborBudget);
        }
        return placed;
    }

    /** Entire footprint is inspected before any write; a mask/obstacle/biome boundary rejects the whole habitat. */
    public static int placePatch(WorldGenLevel world, ChunkPos owner, BlockPos anchor, RandomSource random,
                                 List<NetherEcologyReservations.Mask> masks) {
        return placePatch(world, owner, anchor, random, masks,
                new int[]{NetherHabitatTransitions.GROUNDCOVER_NEIGHBOR_READS});
    }

    private static int placePatch(WorldGenLevel world, ChunkPos owner, BlockPos anchor, RandomSource random,
                                  List<NetherEcologyReservations.Mask> masks, int[] neighborBudget) {
        if (!owned(anchor, owner) || !LayeredNetherPatchFeature.writable(anchor, masks)) return 0;
        boolean lower = anchor.getY() < 128;
        String habitat = biome(world, anchor);
        boolean transition = NetherHabitatTransitions.isF(world, anchor);
        if (transition && (anchor.getY() < 8 || anchor.getY() > 254
                || anchor.getY() >= 123 && anchor.getY() <= 127)) return 0;
        if (!(lower ? lowerBiome(habitat) : upperBiome(habitat)
                || transition && habitat.equals("duskroot_woodland"))) return 0;
        int radius = 2 + random.nextInt(3), rotation = random.nextInt(4), pattern = random.nextInt(12);
        var site = transition ? NetherHabitatTransitions.sample(world, owner, anchor,
                world.getBlockState(anchor), world.getBlockState(anchor.below()), neighborBudget) : null;
        if (transition && habitat.equals("obsidian_tables") && site.field()
                + (site.sediment() ? .12 : 0) + (site.relief() ? .18 : 0) < .38) return 0;
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>(), previous = new LinkedHashMap<>();
        for (int dz = -radius; dz <= radius; dz++) for (int dx = -radius; dx <= radius; dx++) {
            // An oval with a small notch: coherent sediment masses, rather than isolated per-block random speckles.
            int u = rotation == 0 ? dx : rotation == 1 ? -dz : rotation == 2 ? -dx : dz;
            int v = rotation == 0 ? dz : rotation == 1 ? dx : rotation == 2 ? -dz : -dx;
            if (2 * u * u + 3 * v * v > 2 * radius * radius || u == radius - 1 && v == -1) continue;
            int x = anchor.getX() + dx, z = anchor.getZ() + dz;
            if ((x >> 4) != owner.x || (z >> 4) != owner.z) return 0;
            var pos = lower ? nearbyLowerSurface(world, x, anchor.getY(), z) : upperSurface(world, x, z);
            if (pos == null || Math.abs(pos.getY() - anchor.getY()) > 1
                    || transition && pos.getY() > 254
                    || (pos.getY() < 128) != lower || !LayeredNetherPatchFeature.writable(pos, masks)
                    || !biome(world, pos).equals(habitat)) return 0;
            var existing = world.getBlockState(pos);
            var host = world.getBlockState(pos.below());
            if (!existing.isAir() || !existing.getFluidState().isEmpty()
                    || !host.getFluidState().isEmpty() || !GroundcoverBlock.naturalHost(host)) return 0;
            BlockState state = transition ? transitionCover(host, habitat, u, v, radius, pattern, site)
                    : cover(host, u, v, radius, pattern);
            if (state == null) continue;
            if (!state.canSurvive(world, pos)) return 0;
            plan.put(pos.immutable(), state);
            previous.put(pos.immutable(), existing);
        }
        if (transition) return applyTransition(world, plan, previous);
        List<BlockPos> applied = new ArrayList<>();
        for (var entry : plan.entrySet()) {
            var pos = entry.getKey();
            if (!world.setBlock(pos, entry.getValue(), 2)) {
                // A faulty writer may mutate and still return false; include that position in recovery when needed.
                if (!world.getBlockState(pos).equals(previous.get(pos))) applied.add(pos);
                for (int i = applied.size() - 1; i >= 0; i--) {
                    var written = applied.get(i); var old = previous.get(written);
                    if (!world.getBlockState(written).equals(old)) world.setBlock(written, old, 2);
                    if (!world.getBlockState(written).equals(old))
                        throw new IllegalStateException("Could not restore rejected G11d habitat at " + written);
                }
                return 0;
            }
            applied.add(pos);
        }
        return plan.size();
    }

    private static int applyTransition(WorldGenLevel world, Map<BlockPos, BlockState> plan,
                                       Map<BlockPos, BlockState> previous) {
        List<BlockPos> attempted = new ArrayList<>();
        for (var entry : plan.entrySet()) {
            var pos = entry.getKey();
            attempted.add(pos);
            boolean written;
            try {
                written = world.setBlock(pos, entry.getValue(), 2)
                        && world.getBlockState(pos).equals(entry.getValue());
            } catch (RuntimeException | Error failure) {
                try { restoreTransition(world, attempted, previous); }
                catch (RuntimeException | Error recovery) { recovery.addSuppressed(failure); throw recovery; }
                throw failure;
            }
            if (!written) { restoreTransition(world, attempted, previous); return 0; }
        }
        return plan.size();
    }

    private static void restoreTransition(WorldGenLevel world, List<BlockPos> attempted,
                                          Map<BlockPos, BlockState> previous) {
        IllegalStateException failed = null;
        for (int i = attempted.size() - 1; i >= 0; i--) {
            var pos = attempted.get(i); var state = previous.get(pos);
            try {
                if (!world.getBlockState(pos).equals(state)) world.setBlock(pos, state, 2);
                if (!world.getBlockState(pos).equals(state)) throw new IllegalStateException("State not restored " + pos);
            } catch (RuntimeException | Error failure) {
                if (failed == null) failed = new IllegalStateException("Could not restore rejected G11f habitat at " + pos, failure);
                else failed.addSuppressed(failure);
            }
        }
        if (failed != null) throw failed;
    }

    private static BlockState cover(BlockState host, int u, int v, int radius, int pattern) {
        int band = Math.floorMod(u + 2 * v + pattern, 12);
        boolean edge = Math.abs(u) + Math.abs(v) >= radius;
        if (u == 0 && v == 0 && GroundcoverBlock.rockHost(host)) return NetherGroundcover.SCREE_RUBBLE.get().defaultBlockState();
        if (edge && (band == 2 || band == 3)) return NetherGroundcover.DRY_GRASS_TUFT.get().defaultBlockState();
        if (GroundcoverBlock.rockHost(host) && (band == 7 || band == 8)) return NetherGroundcover.DARK_CRUST_LICHEN.get().defaultBlockState();
        return NetherGroundcover.THIN_ASH_LAYER.get().defaultBlockState();
    }

    private static BlockState transitionCover(BlockState host, String habitat, int u, int v,
                                              int radius, int pattern, NetherHabitatTransitions.Site site) {
        int band = Math.floorMod(u + 2 * v + pattern, 12);
        boolean edge = Math.abs(u) + Math.abs(v) >= radius;
        // Small breaks keep edges irregular without raising the existing patch footprint or density budget.
        if (edge && Math.floorMod(u + 3 * v + pattern, 7) == 0) return null;
        if (habitat.equals("rootbound_caves")) {
            if (band < 3) return NetherGroundcover.SCREE_RUBBLE.get().defaultBlockState();
            if (band < 6) return NetherGroundcover.DRY_GRASS_TUFT.get().defaultBlockState();
        } else if (habitat.equals("sulfur_rifts")) {
            if (band < 4) return NetherGroundcover.SCREE_RUBBLE.get().defaultBlockState();
            if (band < 6) return NetherGroundcover.DARK_CRUST_LICHEN.get().defaultBlockState();
            if (band < 9) return NetherGroundcover.DRY_GRASS_TUFT.get().defaultBlockState();
        } else if (habitat.equals("ash_caverns")) {
            if (edge && band == 2) return NetherGroundcover.DRY_GRASS_TUFT.get().defaultBlockState();
            if (band == 7 && GroundcoverBlock.rockHost(host)) return NetherGroundcover.SCREE_RUBBLE.get().defaultBlockState();
            return NetherGroundcover.THIN_ASH_LAYER.get().defaultBlockState();
        } else if (habitat.equals("obsidian_tables")) {
            if (GroundcoverBlock.rockHost(host) && (band < 3 || site.field() < .42))
                return NetherGroundcover.DARK_CRUST_LICHEN.get().defaultBlockState();
            if (u == 0 && v == 0) return NetherGroundcover.SCREE_RUBBLE.get().defaultBlockState();
            if (edge && band < 5) return NetherGroundcover.DRY_GRASS_TUFT.get().defaultBlockState();
        } else if (habitat.equals("cinder_hills")) {
            if (GroundcoverBlock.rockHost(host) && band < (site.relief() ? 4 : 2))
                return NetherGroundcover.SCREE_RUBBLE.get().defaultBlockState();
            if (edge && band < 7) return NetherGroundcover.DRY_GRASS_TUFT.get().defaultBlockState();
        } else if (edge && band < 4) {
            return NetherGroundcover.DRY_GRASS_TUFT.get().defaultBlockState();
        }
        return NetherGroundcover.THIN_ASH_LAYER.get().defaultBlockState();
    }

    private static BlockPos upperSurface(WorldGenLevel world, int x, int z) {
        for (int y = 255; y >= 128; y--) {
            var ground = new BlockPos(x, y, z);
            if (!world.getBlockState(ground).isAir()) return y < 255 ? ground.above() : null;
        }
        return null;
    }

    private static BlockPos lowerSurface(WorldGenLevel world, int x, int z, RandomSource random) {
        BlockPos selected = null; int found = 0;
        for (int y = 8; y <= 122; y++) {
            var at = new BlockPos(x, y, z);
            if (lowerSite(world, at) && random.nextInt(++found) == 0) selected = at;
        }
        return selected;
    }

    private static BlockPos nearbyLowerSurface(WorldGenLevel world, int x, int y, int z) {
        for (int dy : new int[]{0, -1, 1}) {
            var at = new BlockPos(x, y + dy, z);
            if (lowerSite(world, at)) return at;
        }
        return null;
    }

    private static boolean lowerSite(WorldGenLevel world, BlockPos pos) {
        if (pos.getY() < 8 || pos.getY() > 122) return false;
        var state = world.getBlockState(pos);
        return state.isAir() && state.getFluidState().isEmpty() && lowerBiome(biome(world, pos))
                && GroundcoverBlock.naturalHost(world.getBlockState(pos.below()));
    }

    private static boolean upperBiome(String name) {
        return name.equals("obsidian_tables") || name.equals("ashen_meadow")
                || name.equals("cinder_hills") || name.equals("soullight_hollows");
    }
    private static boolean lowerBiome(String name) {
        return name.equals("ash_caverns") || name.equals("rootbound_caves") || name.equals("sulfur_rifts");
    }
    private static boolean owned(BlockPos pos, ChunkPos chunk) { return (pos.getX() >> 4) == chunk.x && (pos.getZ() >> 4) == chunk.z; }
    private static String biome(WorldGenLevel world, BlockPos pos) {
        return world.getBiome(pos).unwrapKey().map(key -> {
            var id = key.location();
            String prefix = id.getPath().startsWith(NetherHabitatTransitions.PREFIX) ? NetherHabitatTransitions.PREFIX
                    : id.getPath().startsWith("nether/g11e_v1/") ? "nether/g11e_v1/" : BIOME_PREFIX;
            return id.getNamespace().equals("forbidden_hex") && id.getPath().startsWith(prefix)
                    ? id.getPath().substring(prefix.length()) : "";
        }).orElse("");
    }
    public static boolean isGroundcover(BlockState state) {
        return state.getBlock() instanceof GroundcoverBlock;
    }
}
