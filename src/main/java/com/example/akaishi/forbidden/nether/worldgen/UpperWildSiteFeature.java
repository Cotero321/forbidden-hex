package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.groundcover.GroundcoverBlock;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class UpperWildSiteFeature extends Feature<NoneFeatureConfiguration> {
    private static final Set<String> HABITATS = Set.of("ashen_meadow", "duskroot_woodland",
            "cinder_hills", "soullight_hollows", "obsidian_tables");
    private static final ResourceLocation SUPPLIES = new ResourceLocation("forbidden_hex", "chests/upper_traveler_supplies");
    private static final ResourceLocation WORKSITE = new ResourceLocation("forbidden_hex", "chests/upper_worksite");
    private static final int MAX_WRITES = 5000;

    public UpperWildSiteFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var world = context.level();
        if (!world.getLevel().dimension().equals(Level.NETHER)
                || !(context.chunkGenerator() instanceof NoiseBasedChunkGenerator generator)
                || !(NetherWorldgen.isG11F(generator) || NetherWorldgen.isG14(generator))
                || !(NetherWorldgen.originalBiomeSource(generator.getBiomeSource()) instanceof PlannedNetherBiomeSource)
                || world.getMinBuildHeight() != 0 || world.getHeight() != 256) return false;
        var random = context.random();
        if (random.nextInt(10) != 0) return false;
        var owner = new ChunkPos(context.origin());
        int centerX = owner.getMinBlockX() + 7 + random.nextInt(2);
        int centerZ = owner.getMinBlockZ() + 7 + random.nextInt(2);
        var ground = ground(world, centerX, centerZ);
        if (ground == null) return false;
        String habitat = habitat(world, ground);
        if (!HABITATS.contains(habitat)) return false;
        var kind = choose(habitat, random);
        var planner = NetherPlanningContext.forG11(generator, world.getLevel().getChunkSource().randomState());
        var masks = NetherEcologyReservations.forDecoration(world, planner, owner, generator);
        return placeAt(world, owner, ground.above(), kind, random.nextInt(3),
                Rotation.values()[random.nextInt(4)], masks, random) > 0;
    }

    private static UpperWildSiteLayout.Kind choose(String habitat, RandomSource random) {
        int selection = random.nextInt(100);
        if (selection < 5) return UpperWildSiteLayout.Kind.WAYSTATION;
        if (selection < 10) return UpperWildSiteLayout.Kind.ABANDONED_MINE;
        if (selection < 22) return UpperWildSiteLayout.Kind.WAYMARK;
        if (selection < 29) return UpperWildSiteLayout.Kind.GRAVEYARD;
        if (selection < 40) return UpperWildSiteLayout.Kind.ROCK_SHELTER;
        return switch (habitat) {
            case "duskroot_woodland" -> selection < 70 ? UpperWildSiteLayout.Kind.FALLEN_TREE
                    : selection < 86 ? UpperWildSiteLayout.Kind.CHARCOAL_KILN : UpperWildSiteLayout.Kind.ABANDONED_GARDEN;
            case "ashen_meadow" -> selection < 62 ? UpperWildSiteLayout.Kind.ABANDONED_GARDEN
                    : selection < 84 ? UpperWildSiteLayout.Kind.SHEEPFOLD : UpperWildSiteLayout.Kind.CHARCOAL_KILN;
            case "soullight_hollows" -> selection < 74 ? UpperWildSiteLayout.Kind.CISTERN
                    : selection < 90 ? UpperWildSiteLayout.Kind.ABANDONED_GARDEN : UpperWildSiteLayout.Kind.FALLEN_TREE;
            default -> selection < 72 ? UpperWildSiteLayout.Kind.PROSPECT
                    : selection < 87 ? UpperWildSiteLayout.Kind.CHARCOAL_KILN : UpperWildSiteLayout.Kind.SHEEPFOLD;
        };
    }

    public static int placeAt(WorldGenLevel world, ChunkPos owner, BlockPos origin,
                              UpperWildSiteLayout.Kind kind, int variant, Rotation rotation,
                              List<NetherEcologyReservations.Mask> masks, RandomSource random) {
        if (!owned(origin, owner) || origin.getY() < 136 || origin.getY() > 240) return 0;
        String habitat = habitat(world, origin.below());
        if (!HABITATS.contains(habitat)) return 0;
        var local = UpperWildSiteLayout.blocks(kind, habitat, variant);
        if (local.isEmpty() || local.size() > MAX_WRITES) return 0;
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        var rotated = new LinkedHashMap<BlockPos, BlockState>();
        for (var entry : local.entrySet()) {
            var position = entry.getKey().rotate(rotation);
            if (Math.abs(position.getX()) > 6 || Math.abs(position.getZ()) > 6
                    || position.getY() < -4 || position.getY() > 11) return 0;
            minX = Math.min(minX, position.getX());
            maxX = Math.max(maxX, position.getX());
            minZ = Math.min(minZ, position.getZ());
            maxZ = Math.max(maxZ, position.getZ());
            rotated.put(position, entry.getValue().rotate(rotation));
        }
        var floors = new LinkedHashMap<BlockPos, BlockPos>();
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int offsetX = minX; offsetX <= maxX; offsetX++) {
            for (int offsetZ = minZ; offsetZ <= maxZ; offsetZ++) {
                var column = origin.offset(offsetX, 0, offsetZ);
                if (!owned(column, owner)) return 0;
                var floor = ground(world, column.getX(), column.getZ());
                if (floor == null || Math.abs(floor.getY() + 1 - origin.getY()) > 2
                        || !habitat(world, floor).equals(habitat)) return 0;
                lowest = Math.min(lowest, floor.getY());
                highest = Math.max(highest, floor.getY());
                if (highest - lowest > 2) return 0;
                floors.put(new BlockPos(offsetX, 0, offsetZ), floor);
            }
        }
        var anchor = new BlockPos(origin.getX(), highest + 1, origin.getZ());
        var program = new LinkedHashMap<BlockPos, BlockState>();
        var occupiedColumns = new java.util.HashSet<BlockPos>();
        for (var entry : rotated.entrySet()) {
            var position = anchor.offset(entry.getKey());
            if (position.getY() < 132 || position.getY() > 253) return 0;
            program.put(position, entry.getValue());
            occupiedColumns.add(new BlockPos(entry.getKey().getX(), 0, entry.getKey().getZ()));
        }
        for (var floor : floors.entrySet()) {
            int offsetX = floor.getKey().getX();
            int offsetZ = floor.getKey().getZ();
            var surface = anchor.offset(offsetX, -1, offsetZ);
            if (!occupiedColumns.contains(floor.getKey())) continue;
            for (int height = floor.getValue().getY() + 1; height <= surface.getY(); height++) {
                var support = new BlockPos(surface.getX(), height, surface.getZ());
                program.putIfAbsent(support, Blocks.BLACKSTONE.defaultBlockState());
            }
        }
        if (program.size() > MAX_WRITES) return 0;
        var bottomByColumn = new LinkedHashMap<BlockPos, BlockPos>();
        for (var position : program.keySet()) {
            var column = new BlockPos(position.getX(), 0, position.getZ());
            var bottom = bottomByColumn.get(column);
            if (bottom == null || position.getY() < bottom.getY()) bottomByColumn.put(column, position);
        }
        for (var bottom : bottomByColumn.values()) {
            var support = bottom.below();
            var state = world.getBlockState(support);
            if (!state.getFluidState().isEmpty() || !natural(state)
                    || !state.isCollisionShapeFullBlock(world, support)) return 0;
        }
        var previous = new LinkedHashMap<BlockPos, BlockState>();
        for (var entry : program.entrySet()) {
            var position = entry.getKey();
            if (!owned(position, owner) || !LayeredNetherPatchFeature.writable(position, masks)
                    || world.getBlockEntity(position) != null) return 0;
            var existing = world.getBlockState(position);
            if (!existing.getFluidState().isEmpty()
                    || !(existing.isAir() || existing.canBeReplaced() || natural(existing))) return 0;
            for (var direction : net.minecraft.core.Direction.values()) {
                var neighbor = position.relative(direction);
                if (owned(neighbor, owner) && !world.getBlockState(neighbor).getFluidState().isEmpty()) return 0;
            }
            previous.put(position, existing);
        }
        var attempted = new ArrayList<BlockPos>();
        try {
            for (var entry : program.entrySet()) {
                var position = entry.getKey();
                attempted.add(position);
                if (entry.getValue().equals(previous.get(position))) continue;
                if (!world.setBlock(position, entry.getValue(), 2)
                        || !world.getBlockState(position).equals(entry.getValue())) {
                    restore(world, attempted, previous);
                    return 0;
                }
            }
            for (var position : program.keySet()) {
                if (world.getBlockEntity(position) instanceof RandomizableContainerBlockEntity container) {
                    container.setLootTable(kind == UpperWildSiteLayout.Kind.WAYSTATION ? SUPPLIES : WORKSITE, random.nextLong());
                }
            }
            for (var entry : program.entrySet()) {
                var position = entry.getKey();
                var state = world.getBlockState(position);
                var connected = Block.updateFromNeighbourShapes(state, world, position);
                if ((!entry.getValue().isAir() && connected.isAir()) || !connected.canSurvive(world, position)) {
                    restore(world, attempted, previous);
                    return 0;
                }
                if (!connected.equals(state) && (!world.setBlock(position, connected, 2)
                        || !world.getBlockState(position).equals(connected))) {
                    restore(world, attempted, previous);
                    return 0;
                }
            }
        } catch (RuntimeException | Error failure) {
            try {
                restore(world, attempted, previous);
            } catch (RuntimeException | Error recovery) {
                failure.addSuppressed(recovery);
            }
            throw failure;
        }
        for (var entry : program.entrySet()) {
            var position = entry.getKey();
            var state = world.getBlockState(position);
            if (state.getFluidState().is(UpperFluidContent.SINKING_WATER.get())) {
                world.scheduleTick(position, UpperFluidContent.SINKING_WATER.get(), 10);
            }
        }
        if (Boolean.getBoolean("forbidden_hex.upperWildSiteProbe")) {
            org.slf4j.LoggerFactory.getLogger(UpperWildSiteFeature.class).info(
                    "UPPER_WILD_SITE kind={} variant={} habitat={} anchor={} blocks={}", kind, variant, habitat, anchor, program.size());
        }
        return program.size();
    }

    private static void restore(WorldGenLevel world, List<BlockPos> attempted, Map<BlockPos, BlockState> previous) {
        IllegalStateException failure = null;
        for (int index = attempted.size() - 1; index >= 0; index--) {
            var position = attempted.get(index);
            try {
                var state = previous.get(position);
                if (!world.getBlockState(position).equals(state)) world.setBlock(position, state, 2);
                if (!world.getBlockState(position).equals(state)) throw new IllegalStateException("Unrestored site at " + position);
            } catch (RuntimeException | Error recovery) {
                if (failure == null) failure = new IllegalStateException("Could not restore rejected upper site", recovery);
                else failure.addSuppressed(recovery);
            }
        }
        if (failure != null) throw failure;
    }

    private static BlockPos ground(WorldGenLevel world, int x, int z) {
        for (int height = 248; height >= 131; height--) {
            var position = new BlockPos(x, height, z);
            var state = world.getBlockState(position);
            if (state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty()) continue;
            return natural(state) && state.getFluidState().isEmpty()
                    && state.isCollisionShapeFullBlock(world, position) ? position : null;
        }
        return null;
    }

    private static boolean natural(BlockState state) {
        return GroundcoverBlock.naturalHost(state) || LayeredNetherPatchFeature.mineralHost(state);
    }

    private static boolean owned(BlockPos position, ChunkPos owner) {
        return (position.getX() >> 4) == owner.x && (position.getZ() >> 4) == owner.z;
    }

    private static String habitat(WorldGenLevel world, BlockPos position) {
        return world.getBiome(position).unwrapKey().map(key -> {
            var id = key.location();
            if (!id.getNamespace().equals("forbidden_hex")) return "";
            String path = id.getPath();
            return path.substring(path.lastIndexOf('/') + 1);
        }).orElse("");
    }
}
