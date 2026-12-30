package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberWorldgenProfiler;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

public final class EmberEcology extends Feature<NoneFeatureConfiguration> {
    private static final ResourceLocation EMBER = new ResourceLocation("forbidden_hex", "ember");

    public EmberEcology() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel world = ctx.level();
        if (!EMBER.equals(world.getLevel().dimension().location())) return false;
        long startNs = System.nanoTime();
        ChunkPos chunk = new ChunkPos(ctx.origin());
        RandomSource random = ctx.random();
        BlockPos center = chunk.getMiddleBlockPosition(0);
        EmberBasins.place(world, chunk);
        if (PalaceProtection.chunkInCore(chunk) || IncinerationRuinStructure.present(world, chunk)) {
            EmberMinerals.place(world, chunk);
            EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.ECOLOGY, System.nanoTime() - startNs, false);
            return true;
        }
        var footprint = EmberLandmarks.place(world, chunk);
        boolean landmark = footprint == EmberLandmarks.Footprint.SURFACE;
        EmberMinerals.place(world, chunk);
        int x = center.getX() + random.nextInt(3) - 1;
        int z = center.getZ() + random.nextInt(3) - 1;
        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        BlockPos ground = new BlockPos(x, top - 1, z);
        boolean nearPalace = PalaceProtection.chunkReserved(chunk, 16);
        if (nearPalace) {
            BlueprintTerrainSkirt.placeForEmberCourt(world, chunk);
        }
        boolean outpost = EmberOutpost.place(world, chunk, ground);
        boolean free = !nearPalace && !outpost && !landmark && !EmberSettlement.reserved(world, chunk)
                && !EmberRuins.candidate(world.getSeed(), chunk, false);
        boolean relief = free && footprint == EmberLandmarks.Footprint.NONE;
        boolean shaped = relief && top > 12 && top < 214 && EmberRelief.surface(world, center, region(world, ground));
        if (!nearPalace && !shaped && !landmark && !outpost && top > 12 && world.getFluidState(ground).isEmpty()) {
            switch (region(world, ground)) {
                case "salt_flats" -> {
                    if (free && top < 232 && world.getBlockState(ground).is(Blocks.CALCITE))
                        EmberSaltFlats.place(world, ground, random);
                }
                case "grove" -> tree(world, ground, 40 + random.nextInt(26), random);
                case "wastes" -> {
                    if (random.nextInt(7) == 0) tree(world, ground, 18 + random.nextInt(11), random);
                }
                case "bones" -> {
                    if (random.nextInt(5) == 0) ribs(world, ground);
                }
                case "sulfur" -> mound(world, ground, NetherTerrainBlocks.SULFUR_CRUST.get().defaultBlockState());
            }
        }
        // Reuse one of the three cave probes. Keep the vegetation RNG and ore quotas independent.
        var glow = relief ? RandomSource.create(world.getSeed() ^ Mth.getSeed(chunk.x, 2137, chunk.z)) : null;
        int probe = glow == null ? -1 : glow.nextInt(5);
        for (int i = 0; i < 3 && footprint != EmberLandmarks.Footprint.UNDERGROUND; i++) {
            cavern(world, center.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3), random,
                    free && i == 0, relief && i == 0, probe == i ? glow : null);
        }
        if (free)
            com.example.akaishi.forbidden.ember.EmberHabitat.plants(world, chunk, random);
        EmberSettlement.place(world, chunk);
        EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.ECOLOGY, System.nanoTime() - startNs, false);
        return true;
    }

    static String region(WorldGenLevel world, BlockPos pos) {
        String path = world.getBiome(pos).unwrapKey().map(key -> key.location().getPath()).orElse("");
        return path.startsWith("ember/") ? path.substring(6) : path;
    }

    private static void tree(WorldGenLevel world, BlockPos base, int height, RandomSource random) {
        if (base.getY() + height > 246) return;
        BlockState trunk = NetherVegetation.DUSKROOT_LOG.get().defaultBlockState();
        BlockState leaf = NetherVegetation.DUSKROOT_FOLIAGE.get().defaultBlockState()
                .setValue(LeavesBlock.PERSISTENT, true).setValue(LeavesBlock.DISTANCE, 1);
        int radius = height >= 54 ? 2 : 1;
        for (int y = 1; y <= height; y++) {
            int width = y > height * 4 / 5 ? radius - 1 : radius;
            disk(world, base.above(y), width, trunk);
        }
        for (int i = 0; i < 6; i++) {
            double angle = i * Math.PI / 3 + random.nextDouble() * .3;
            int branch = height - 3 - random.nextInt(height / 4);
            for (int r = 1; r <= 5; r++) {
                int dx = (int) Math.round(r * Math.cos(angle));
                int dz = (int) Math.round(r * Math.sin(angle));
                BlockPos tip = base.offset(dx, branch + r / 2, dz);
                disk(world, tip, 1, trunk);
                air(world, tip.above(), trunk);
                if (r == 5) {
                    disk(world, tip.above(2), 2, leaf);
                    disk(world, tip.above(3), 1, leaf);
                }
                BlockPos root = base.offset(dx, 5 - r, dz);
                for (int d = 0; d < 10 && world.isEmptyBlock(root.below(d)); d++)
                    world.setBlock(root.below(d), trunk, 2);
            }
        }
        disk(world, base.above(height + 1), 2, leaf);
    }

    private static void mound(WorldGenLevel world, BlockPos ground, BlockState state) {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            if (x*x + z*z > 10) continue;
            BlockPos p = ground.offset(x, 0, z);
            int y = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, p.getX(), p.getZ());
            if (Math.abs(y - ground.getY()) <= 3 && world.getBlockState(p.atY(y-1)).is(NetherTerrainBlocks.CINDER_SAND.get()))
                world.setBlock(p.atY(y-1), state, 2);
        }
    }

    private static void ribs(WorldGenLevel world, BlockPos ground) {
        BlockState bone = Blocks.BONE_BLOCK.defaultBlockState();
        for (int z = -5; z <= 5; z++) {
            air(world, ground.offset(0, 1, z), bone);
            if (z % 3 != 0) continue;
            for (int side : new int[]{-1, 1}) {
                for (int y = 0; y <= 6; y++) {
                    int x = side * (y < 3 ? y + 1 : y < 5 ? 4 : 9 - y);
                    air(world, ground.offset(x, y+1, z), bone);
                    air(world, ground.offset(x, y+2, z), bone);
                }
            }
        }
    }

    private static void cavern(WorldGenLevel world, BlockPos column, RandomSource random, boolean large,
                               boolean relief, RandomSource glow) {
        int ceiling = Integer.MIN_VALUE;
        int candidates = 0;
        BlockPos seam = null;
        boolean hanging = false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = 32; y >= -234; y--) {
            p.set(column.getX(), y, column.getZ());
            if (world.isEmptyBlock(p)) continue;
            int height = ceiling == Integer.MIN_VALUE ? 0 : ceiling - y - 1;
            ceiling = y;
            if (height < 9 || !world.getFluidState(p).isEmpty()) continue;
            BlockPos base = p.immutable();
            String biome = region(world, base.above(height / 2));
            if (glow != null && !biome.equals("dark") && glow.nextInt(++candidates) == 0) {
                // Reservoir sampling avoids biasing every deposit towards the uppermost chamber.
                hanging = glow.nextBoolean();
                seam = hanging ? base.above(height + 1) : base;
            }
            switch (biome) {
                case "black_hollows", "dark", "ash_caves", "ravine" -> {
                    if (relief && height >= 16) EmberRelief.spikes(world, base, height);
                }
                case "heart_fungi" -> {
                    if (large && height >= 23 && world.getBlockState(base).isSolidRender(world, base))
                        heartFungus(world, base, Math.min(height - 3, 20 + random.nextInt(41)), random);
                    else if (world.getBlockState(base).is(Blocks.WARPED_NYLIUM))
                        air(world, base.above(), UpperFarmContent.HEARTCAP.get().wild(random.nextInt(6)==0));
                }
                case "pillars" -> {
                    if (height < 110 && world.getFluidState(base.above(height + 1)).isEmpty()) for (int i = 1; i <= height; i++) {
                        int radius = Math.min(i, height + 1 - i) <= 3 ? 3 : 1;
                        disk(world, base.above(i), radius, Blocks.OBSIDIAN.defaultBlockState());
                    }
                }
                case "fungi" -> {
                    if (height < 17) continue;
                    int h = Math.min(height - 2, 15 + random.nextInt(21));
                    for (int i = 1; i <= h; i++)
                        air(world, base.above(i), Blocks.WARPED_STEM.defaultBlockState());
                    disk(world, base.above(h), 4, Blocks.WARPED_WART_BLOCK.defaultBlockState());
                    disk(world, base.above(h + 1), 3, Blocks.WARPED_WART_BLOCK.defaultBlockState());
                    air(world, base.above(h - 1).east(), Blocks.SHROOMLIGHT.defaultBlockState());
                }
                case "crystals" -> {
                    if (relief && height >= 14 && EmberRelief.geode(world, base)) continue;
                    int h = Math.min(height - 1, 8 + random.nextInt(12));
                    for (int i = 1; i <= h; i++) {
                        disk(world, base.above(i).east(i / 6), (h - i) * 3 / h,
                                Blocks.AMETHYST_BLOCK.defaultBlockState());
                    }
                }
            }
        }
        if (seam != null) EmberRelief.glow(world, seam, hanging, glow);
    }

    private static void heartFungus(WorldGenLevel world, BlockPos base, int height, RandomSource random) {
        // Stay in the owner's chunk even when the sampled column is three blocks off centre.
        int radius = Math.min(6, Math.min(Math.min(base.getX() & 15, 15 - (base.getX() & 15)),
                Math.min(base.getZ() & 15, 15 - (base.getZ() & 15))));
        var stem = Blocks.MUSHROOM_STEM.defaultBlockState();
        var cap = Blocks.RED_MUSHROOM_BLOCK.defaultBlockState();
        var gills = Blocks.NETHER_WART_BLOCK.defaultBlockState();
        for (int i = 1; i <= height; i++)
            disk(world, base.above(i), i <= 3 ? 2 : 1, stem);
        int side = random.nextBoolean() ? 1 : -1;
        for (int i = height; i >= 8; i -= 8 + random.nextInt(5)) {
            int r = i == height ? radius : radius - 2;
            var top = base.offset(i == height ? 0 : side * 2, i, 0);
            side = -side;
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                int d = x*x + z*z;
                if (d > r*r + 1) continue;
                int y = d <= r*r/3 ? 1 : d < r*r*3/4 ? 0 : -1;
                var p = top.offset(x, y, z);
                air(world, p, cap);
                if (!world.getBlockState(p).is(Blocks.RED_MUSHROOM_BLOCK)) continue;
                air(world, p.below(), d >= r*r ? cap : (Math.abs(x) == r-1 && z == 0
                        ? Blocks.SHROOMLIGHT.defaultBlockState() : gills));
                if (d > 1 && d < r*r && random.nextInt(9) == 0)
                    air(world, p.above(), UpperFarmContent.HEARTCAP.get().wild(random.nextInt(6)==0));
                else if (d < r*r/2 && random.nextInt(6) == 0 && Blocks.BROWN_MUSHROOM.defaultBlockState()
                        .canSurvive(world, p.above())) air(world, p.above(), Blocks.BROWN_MUSHROOM.defaultBlockState());
            }
        }
    }

    private static void disk(WorldGenLevel world, BlockPos center, int radius, BlockState state) {
        for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
            if (dx * dx + dz * dz <= radius * radius + radius / 2)
                air(world, center.offset(dx, 0, dz), state);
        }
    }

    private static void air(WorldGenLevel world, BlockPos pos, BlockState state) {
        if (world.isEmptyBlock(pos)) world.setBlock(pos, state, 2);
    }
}
