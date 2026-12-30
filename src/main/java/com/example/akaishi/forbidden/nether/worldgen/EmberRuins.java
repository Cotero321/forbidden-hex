package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.ember.EmberGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Selects one candidate chunk per 40-by-25 region, then fits a ruin inside that chunk. */
public final class EmberRuins extends Feature<NoneFeatureConfiguration> {
    private static final ResourceLocation EMBER = new ResourceLocation("forbidden_hex", "ember");
    private static final int REGION_WIDTH = 40, REGION_DEPTH = 25;
    private static final long NETHER_SALT = 0x9f39d56df6479a93L, EMBER_SALT = 0x3a26ac34f0a5def1L;
    private static final int[] SITE_X = {8, 5, 10, 7, 9, 6};
    private static final int[] SITE_Z = {7, 4, 6, 5};
    private static final BlockState BRICK = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
    private static final BlockState LIGHT = Blocks.SHROOMLIGHT.defaultBlockState();

    public EmberRuins() {
        super(NoneFeatureConfiguration.CODEC);
    }

    public static boolean candidate(long seed, ChunkPos chunk, boolean nether) {
        int regionX = Math.floorDiv(chunk.x, REGION_WIDTH);
        int regionZ = Math.floorDiv(chunk.z, REGION_DEPTH);
        int slot = Math.floorMod(RandomSupport.mixStafford13(seed ^ ChunkPos.asLong(regionX, regionZ)
                ^ (nether ? NETHER_SALT : EMBER_SALT)), REGION_WIDTH * REGION_DEPTH);
        return Math.floorMod(chunk.x, REGION_WIDTH) == slot % REGION_WIDTH
                && Math.floorMod(chunk.z, REGION_DEPTH) == slot / REGION_WIDTH;
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel world = ctx.level();
        if (!world.getLevel().dimension().location().equals(EMBER)) return false;
        var chunk = new ChunkPos(ctx.origin());
        if (!candidate(world.getSeed(), chunk, false)) return false;
        if (PalaceProtection.chunkReserved(chunk, 16)) return false;
        if (EmberSettlement.reserved(world, chunk)) return false;
        var manager = world.getLevel().structureManager();
        if (world instanceof WorldGenRegion region) manager = manager.forWorldGenRegion(region);
        if (!manager.startsForStructure(chunk, structure -> true).isEmpty()) return false;

        var random = RandomSource.create(Mth.getSeed(chunk.x, 911, chunk.z) ^ world.getSeed());
        BlockPos core = emberSite(world, chunk, random);
        if (core == null) return false;
        platform(world, core);
        frame(world, core, random);
        return true;
    }

    private static BlockPos emberSite(WorldGenLevel world, ChunkPos chunk, RandomSource random) {
        if (random.nextInt(100) < 45) {
            int start = random.nextInt(3) == 0 ? -148 : -16;
            var column = chunk.getBlockAt(SITE_X[0], 0, SITE_Z[0]);
            for (int y = start; y >= -220; y--) {
                BlockPos floor = column.atY(y);
                if (solid(world, floor) && world.isEmptyBlock(floor.above())
                        && world.isEmptyBlock(floor.above(7)) && fits(world, floor)) return floor;
            }
        }
        // A single candidate chunk can try different anchors without placing multiple gates.
        for (int z : SITE_Z) for (int x : SITE_X) {
            var column = chunk.getBlockAt(x, 0, z);
            int y = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, column.getX(), column.getZ()) - 1;
            if (y > 240 || y < -232 || EmberBasins.unsafeGateSite(world.getLevel(), column.getX(), column.getZ())) continue;
            BlockPos floor = column.atY(y);
            if (fits(world, floor)) return floor;
        }
        return null;
    }

    private static boolean solid(WorldGenLevel world, BlockPos p) {
        var state = world.getBlockState(p);
        return state.getFluidState().isEmpty() && state.isFaceSturdy(world, p, Direction.UP)
                && !state.is(Blocks.MAGMA_BLOCK);
    }

    private static boolean fits(WorldGenLevel world, BlockPos core) {
        for (int x = -5; x <= 5; x++) for (int z = -4; z <= 6; z++) {
            BlockPos p = core.offset(x, 0, z);
            if (!solid(world, p) && !solid(world, p.below()) && !solid(world, p.below(2))
                    && !solid(world, p.below(3))) return false;
            for (int dy = -2; dy <= 7; dy++) {
                var state = world.getBlockState(p.above(dy));
                if (state.hasBlockEntity() || !state.getFluidState().isEmpty() || state.is(Blocks.BEDROCK)
                        || (dy > 2 && !state.isAir() && !state.canBeReplaced())) return false;
            }
        }
        return true;
    }

    private static void platform(WorldGenLevel world, BlockPos core) {
        for (int x = -5; x <= 5; x++) for (int z = -4; z <= 6; z++) {
            BlockPos p = core.offset(x, 0, z);
            for (int d = 1; d <= 2 && !solid(world, p.below(d)); d++) world.setBlock(p.below(d), BRICK, 2);
            world.setBlock(p, Math.abs(x) == 4 && z == -3 ? LIGHT : BRICK, 2);
            for (int dy = 1; dy <= 7; dy++) world.setBlock(p.above(dy), Blocks.AIR.defaultBlockState(), 2);
        }
        for (int side : new int[]{-1, 1}) {
            for (int h = 1; h <= (side < 0 ? 4 : 3); h++) {
                world.setBlock(core.offset(side * 4, h, 1), BRICK, 2);
            }
            world.setBlock(core.offset(side * 4, 1, 0), Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), 2);
        }
    }

    private static void frame(WorldGenLevel world, BlockPos core, RandomSource random) {
        // Slots 0..3 are the lower two rows of both uprights. The plinth stays intact.
        int holes = 3 + random.nextInt(5);
        int missing = 1 << random.nextInt(4);
        while (Integer.bitCount(missing) < holes) missing |= 1 << random.nextInt(13);
        var stone = EmberGate.STONE.get().defaultBlockState();
        for (int x = -2; x <= 2; x++) if (x != 0) world.setBlock(core.offset(x, 0, 0), stone, 2);
        for (int slot = 0; slot < 13; slot++) {
            if ((missing & (1 << slot)) != 0) continue;
            int x = slot < 8 ? (slot % 2 == 0 ? -2 : 2) : slot - 10;
            int y = slot < 8 ? slot / 2 + 1 : 5;
            world.setBlock(core.offset(x, y, 0), stone, 2);
        }
        world.setBlock(core, EmberGate.CORE.get().defaultBlockState(), 2);
    }
}
