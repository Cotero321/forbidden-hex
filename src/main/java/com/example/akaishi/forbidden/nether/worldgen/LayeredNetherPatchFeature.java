package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.survival.UpperMiningContent;
import com.example.akaishi.forbidden.ore.ForbiddenOres;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import java.util.List;

/** Chunk-owned G11a patches. Final writes check actual Y, biome, host, fluid and reservations. */
public final class LayeredNetherPatchFeature extends Feature<LayeredNetherPatchFeature.Config> {
    public enum Mode implements StringRepresentable {
        FLOOR, CEILING, MINERAL;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public record Config(Mode mode, int attempts) implements FeatureConfiguration {
        public static final Codec<Config> CODEC = RecordCodecBuilder.create(i -> i.group(
                StringRepresentable.fromEnum(Mode::values).fieldOf("mode").forGetter(Config::mode),
                Codec.intRange(1, 64).fieldOf("attempts").forGetter(Config::attempts)
        ).apply(i, Config::new));
    }
    public LayeredNetherPatchFeature() { super(Config.CODEC); }

    @Override public boolean place(FeaturePlaceContext<Config> context) {
        var world = context.level();
        if (!world.getLevel().dimension().equals(Level.NETHER)
                || !(context.chunkGenerator() instanceof NoiseBasedChunkGenerator generator)
                || !supports(generator) || world.getMinBuildHeight() != 0 || world.getHeight() != 256) return false;
        var chunk = new ChunkPos(context.origin());
        var planner = NetherPlanningContext.forG11(generator, world.getLevel().getChunkSource().randomState());
        boolean netherOres = generator.stable(NetherWorldgen.G11F_SETTINGS) || generator.stable(NetherWorldgen.G14_SETTINGS);
        return placeInChunk(world, chunk, context.random(), NetherEcologyReservations.forDecoration(world, planner, chunk, generator), context.config(), netherOres) > 0;
    }
    public static boolean supports(NoiseBasedChunkGenerator generator) {
        return (generator.stable(NetherWorldgen.G11_SETTINGS)||generator.stable(NetherWorldgen.G11C_SETTINGS)||generator.stable(NetherWorldgen.G11D_SETTINGS)||generator.stable(NetherWorldgen.G11E_SETTINGS)||generator.stable(NetherWorldgen.G11F_SETTINGS)||generator.stable(NetherWorldgen.G14_SETTINGS)) && generator.getBiomeSource() instanceof PlannedNetherBiomeSource;
    }

    /** Same production entry for bounded WorldGenLevel fixtures; no neighboring writes or chunk requests. */
    public static int placeInChunk(WorldGenLevel world, ChunkPos chunk, RandomSource random,
                                   List<NetherEcologyReservations.Mask> reservations, Config config) {
        return placeInChunk(world, chunk, random, reservations, config, false);
    }
    /** G11f/G14 also re-host lower sulfur and quartz in local stone. */
    public static int placeInChunk(WorldGenLevel world, ChunkPos chunk, RandomSource random,
                                   List<NetherEcologyReservations.Mask> reservations, Config config, boolean netherOres) {
        // Range codecs may carry partial values while reporting errors; constructors must not throw during decode.
        if (config.mode() == null || config.attempts() < 1 || config.attempts() > 64) return 0;
        // Conversion herbs are never worldgen outputs. Even old serialized feature configs
        // receive the corrected small-mushroom budget when generating new chunks.
        if (config.mode() == Mode.FLOOR && random.nextInt(4) != 0) return 0;
        int attempts = config.mode() == Mode.FLOOR ? Math.min(config.attempts(), 2) : config.attempts();
        int placed = 0;
        for (int i = 0; i < attempts; i++) {
            int x = chunk.getMinBlockX() + random.nextInt(16), z = chunk.getMinBlockZ() + random.nextInt(16);
            if (config.mode() == Mode.MINERAL) {
                placed += vein(world, chunk, random, reservations, new BlockPos(x, 8 + random.nextInt(115), z), netherOres);
                placed += vein(world, chunk, random, reservations, new BlockPos(x, 129 + random.nextInt(62), z), netherOres);
            } else if (config.mode() == Mode.CEILING) {
                var target = lowerAnchor(world, random, x, z, true);
                if (target != null) placed += plant(world, target, Blocks.HANGING_ROOTS.defaultBlockState(), reservations);
            } else {
                // Upper surface only: stop at the first non-air block, never descend into an upper cave.
                for (int y = 255; y >= 128; y--) {
                    var ground = new BlockPos(x, y, z);
                    if (world.getBlockState(ground).isAir()) continue;
                    if (y < 255) {
                        var target = ground.above(); var state = floorState(world, target, random);
                        if (state != null) placed += plant(world, target, state, reservations);
                    }
                    break;
                }
                var target = lowerAnchor(world, random, x, z, false);
                if (target != null) {
                    var state = floorState(world, target, random);
                    if (state != null) placed += plant(world, target, state, reservations);
                }
            }
        }
        return placed;
    }
    private static BlockPos lowerAnchor(WorldGenLevel world, RandomSource random, int x, int z, boolean ceiling) {
        BlockPos selected = null; int found = 0;
        for (int y = 8; y <= 122; y++) {
            var target = new BlockPos(x, y, z);
            if (!empty(world, target)) continue;
            var host = world.getBlockState(ceiling ? target.above() : target.below());
            if (!naturalHost(host)) continue;
            String biome = biome(world, target);
            if (biome.isEmpty() || (ceiling && !biome.equals("rootbound_caves"))) continue;
            if (random.nextInt(++found) == 0) selected = target;
        }
        return selected;
    }
    private static int plant(WorldGenLevel world, BlockPos pos, BlockState state, List<NetherEcologyReservations.Mask> masks) {
        if (!writable(pos, masks) || !empty(world, pos) || !state.canSurvive(world, pos)) return 0;
        if (pos.getY() > 254 && NetherHabitatTransitions.isF(world, pos)) return 0;
        var support = world.getBlockState(state.is(Blocks.HANGING_ROOTS) ? pos.above() : pos.below());
        if (!naturalHost(support)) return 0;
        return world.setBlock(pos, state, 2) ? 1 : 0;
    }
    private static BlockState floorState(WorldGenLevel world, BlockPos pos, RandomSource random) {
        return switch (biome(world, pos)) {
            case "ashen_meadow", "duskroot_woodland", "ash_caverns" ->
                    (random.nextInt(4) == 0 ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM).defaultBlockState();
            default -> null;
        };
    }
    private static int vein(WorldGenLevel world, ChunkPos chunk, RandomSource random,
                            List<NetherEcologyReservations.Mask> masks, BlockPos origin, boolean netherOres) {
        if (origin.getY() >= 128) return upperVein(world, chunk, random, masks, origin);
        int placed = 0; var pos = origin;
        for (int i = 0; i < 5; i++) {
            if ((pos.getX() >> 4) == chunk.x && (pos.getZ() >> 4) == chunk.z && writable(pos, masks)
                    && (pos.getY() < 128) == (origin.getY() < 128)) {
                String biome = biome(world, pos); var host = world.getBlockState(pos);
                if (!biome.isEmpty() && mineralHost(host) && host.getFluidState().isEmpty()) {
                    BlockState ore = (biome.equals("sulfur_rifts") || biome.equals("cinder_hills"))
                            ? ForbiddenOres.SULFUR_ORE.get().defaultBlockState()
                            : (random.nextInt(5) == 0 ? Blocks.NETHER_GOLD_ORE : Blocks.NETHER_QUARTZ_ORE).defaultBlockState();
                    if (netherOres) ore = netherHosted(ore, host);
                    if (world.setBlock(pos, ore, 2)) placed++;
                }
            }
            pos = pos.offset(random.nextInt(3) - 1, random.nextInt(3) - 1, random.nextInt(3) - 1);
        }
        return placed;
    }

    private static int upperVein(WorldGenLevel world, ChunkPos chunk, RandomSource random,
                                 List<NetherEcologyReservations.Mask> masks, BlockPos origin) {
        String originBiome = biome(world, origin);
        var ore = switch (originBiome) {
            case "ashen_meadow" -> UpperMiningContent.EMBER_IRON_ORE.get();
            case "duskroot_woodland" -> Blocks.NETHER_GOLD_ORE;
            case "cinder_hills" -> NetherTerrainBlocks.NETHER_SULFUR_ORE.get();
            case "soullight_hollows" -> NetherTerrainBlocks.QUARTZ_CINDERSTONE.get();
            case "obsidian_tables" -> UpperMiningContent.EMBER_GEM_ORE.get();
            default -> null;
        };
        if (ore == null) return 0;
        int length = 5;
        if (ore == UpperMiningContent.EMBER_GEM_ORE.get()) {
            if (random.nextInt(4) != 0) return 0;
            length = 1 + random.nextInt(2);
        }
        BlockPos pos = origin;
        int placed = 0;
        for (int step = 0; step < length; step++) {
            if ((pos.getX() >> 4) != chunk.x || (pos.getZ() >> 4) != chunk.z || pos.getY() < 128
                    || !writable(pos, masks) || !originBiome.equals(biome(world, pos))) break;
            BlockState host = world.getBlockState(pos);
            if (host.getFluidState().isEmpty()
                    && (mineralHost(host) || host.is(NetherTerrainBlocks.OBSIDIAN_SCREE.get()))
                    && world.setBlock(pos, ore.defaultBlockState(), 2)) placed++;
            pos = pos.relative(net.minecraft.core.Direction.getRandom(random));
        }
        return placed;
    }
    /** Same draw, nether-coloured block: sulfur on any host; quartz re-hosted only in the cinderstone family. */
    public static BlockState netherHosted(BlockState ore, BlockState host) {
        if (ore.is(ForbiddenOres.SULFUR_ORE.get())) return NetherTerrainBlocks.NETHER_SULFUR_ORE.get().defaultBlockState();
        if (ore.is(Blocks.NETHER_QUARTZ_ORE) && (host.is(NetherTerrainBlocks.CINDERSTONE.get())
                || host.is(NetherTerrainBlocks.BANDED_CINDERSTONE.get()) || host.is(NetherTerrainBlocks.POROUS_CINDERSTONE.get())))
            return NetherTerrainBlocks.QUARTZ_CINDERSTONE.get().defaultBlockState();
        return ore;
    }
    public static boolean writable(BlockPos pos, List<NetherEcologyReservations.Mask> masks) {
        int y = pos.getY();
        return (y >= 8 && y <= 122 || y >= 128 && y <= 255) && masks.stream().noneMatch(mask -> mask.contains(pos));
    }
    private static boolean empty(WorldGenLevel world, BlockPos pos) {
        var state = world.getBlockState(pos);
        return state.isAir() && state.getFluidState().isEmpty();
    }
    public static boolean mineralHost(BlockState state) {
        return state.is(Blocks.NETHERRACK) || state.is(NetherTerrainBlocks.CINDERSTONE.get())
                || state.is(NetherTerrainBlocks.BANDED_CINDERSTONE.get()) || state.is(NetherTerrainBlocks.POROUS_CINDERSTONE.get())
                || state.is(NetherTerrainBlocks.SULFUR_CRUST.get()) || state.is(NetherTerrainBlocks.PALE_SOULSTONE.get());
    }
    private static boolean naturalHost(BlockState state) {
        return mineralHost(state) || state.is(NetherTerrainBlocks.ASH_SOIL.get()) || state.is(NetherTerrainBlocks.ASHEN_TURF.get())
                || state.is(NetherTerrainBlocks.PACKED_ASH.get()) || state.is(NetherTerrainBlocks.SOUL_SILT.get());
    }
    private static String biome(WorldGenLevel world, BlockPos pos) {
        return world.getBiome(pos).unwrapKey().map(key -> {
            var id = key.location(); String prefix = id.getPath().startsWith("nether/g11f_v1/")?"nether/g11f_v1/":id.getPath().startsWith("nether/g11e_v1/")?"nether/g11e_v1/":id.getPath().startsWith("nether/g11d_v1/")?"nether/g11d_v1/":id.getPath().startsWith("nether/g11c_v1/")?"nether/g11c_v1/":"nether/g11_v1/";
            return id.getNamespace().equals("forbidden_hex") && id.getPath().startsWith(prefix)
                    ? id.getPath().substring(prefix.length()) : "";
        }).orElse("");
    }
}
