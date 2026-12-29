package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.ember.EmberMineralContent;
import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.survival.UpperMiningContent;
import com.example.akaishi.forbidden.ore.ForbiddenOres;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/** Natural rock only. Run after terrain and lake carving, before roads and buildings. */
final class EmberMinerals {
    private EmberMinerals() {}

    // Initial overworld mineral blocks per 10,000 hosts, not attempts per chunk.
    // Proxies for fire essence, ember iron and ember gems are cinnabar, iron and diamond.
    private record Deposit(Supplier<Block> block, int low, int peak, int high,
                           int small, int large, double baseline, double multiplier, Set<String> districts) {}

    private static final Deposit SULFUR = new Deposit(() -> NetherTerrainBlocks.NETHER_SULFUR_ORE.get(),
            -174, -142, 152, 3, 7, 1.8, .70, Set.of("ember/lava", "ember/sulfur", "ember/peaks"));

    private static final List<Deposit> ORES = List.of(
            new Deposit(() -> EmberMineralContent.RED_FIRE_ESSENCE_ORE.get(), -192, -154, -104,
                    1, 3, 2.4, .55, Set.of("ember/lava")),
            new Deposit(() -> ForbiddenOres.DEEPSLATE_SILVER_ORE.get(), -120, -36, 64,
                    3, 6, 5.5, .70, Set.of("ember/ash_caves", "ember/cinnabar")),
            new Deposit(() -> UpperMiningContent.EMBER_IRON_ORE.get(), -100, 24, 120,
                    4, 8, 22, .80, Set.of("ember/rift", "ember/peaks", "ember/black_hollows")),
            new Deposit(() -> UpperMiningContent.EMBER_GEM_ORE.get(), -204, -176, -66,
                    1, 2, 1.9, .50, Set.of("ember/abyss", "ember/pillars")),
            new Deposit(() -> ForbiddenOres.DEEPSLATE_CINNABAR_ORE.get(), -130, -68, 12,
                    3, 6, 2.4, .75, Set.of("ember/cinnabar")),
            new Deposit(() -> Blocks.DEEPSLATE_DIAMOND_ORE, -232, -202, -116,
                    1, 3, 1.9, .45, Set.of("ember/abyss", "ember/dark")),
            new Deposit(() -> ForbiddenOres.DEEPSLATE_MAGIC_STONE_ORE.get(), -236, -170, -32,
                    4, 9, .20, 1.60, Set.of("ember/abyss", "ember/dark", "ember/crystals")),
            SULFUR);

    static boolean isMineralHost(BlockState state) {
        return state.is(Blocks.NETHERRACK) || state.is(NetherTerrainBlocks.CINDERSTONE.get())
                || state.is(NetherTerrainBlocks.BANDED_CINDERSTONE.get()) || state.is(NetherTerrainBlocks.POROUS_CINDERSTONE.get())
                || state.is(NetherTerrainBlocks.SULFUR_CRUST.get()) || state.is(NetherTerrainBlocks.PALE_SOULSTONE.get());
    }

    static void place(WorldGenLevel world, ChunkPos chunk) {
        RandomSource random = RandomSource.create(world.getSeed() ^ Mth.getSeed(chunk.x, 873, chunk.z));
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int hosts = 0;
        // Stratify the 389-block ore column, so an empty cavern never counts as ore-bearing rock.
        for (int y = -236; y <= 152; y += 3) {
            cursor.set(chunk.getMinBlockX() + random.nextInt(16), y + random.nextInt(Math.min(3, 153 - y)),
                    chunk.getMinBlockZ() + random.nextInt(16));
            if (host(world.getBlockState(cursor))) hosts += Math.min(3, 153 - y) * 256;
        }
        for (Deposit ore : ORES) {
            double veins = hosts * ore.baseline * ore.multiplier / (5000.0 * (ore.large + ore.small));
            int attempts = Mth.floor(veins + random.nextDouble());
            BlockState mineral = ore.block.get().defaultBlockState();
            for (int attempt = 0; attempt < attempts; attempt++) {
                int length = random.nextIntBetweenInclusive(ore.small, ore.large);
                // A district gets more site choices. Stop at the first valid host.
                for (int site = 0; site < 6; site++) {
                    int y = elevation(ore, random);
                    cursor.set(chunk.getMinBlockX() + random.nextInt(16), y,
                            chunk.getMinBlockZ() + random.nextInt(16));
                    if (!host(world.getBlockState(cursor))) continue;
                    boolean local = world.getBiome(cursor).unwrapKey()
                            .map(key -> ore.districts.contains(key.location().getPath())).orElse(false);
                    if (!local && (site >= 4 || random.nextBoolean())) continue;
                    grow(world, chunk, cursor, mineral, ore, length, random);
                    break;
                }
            }
        }
    }

    private static int elevation(Deposit ore, RandomSource random) {
        // The high sulfur peak shares the existing quota with the lava shore.
        boolean mountain = ore == SULFUR && random.nextInt(3) == 0;
        int peak = mountain ? 96 : ore.peak;
        int low = mountain ? 40 : ore.low;
        int high = ore == SULFUR && !mountain ? -90 : ore.high;
        double split = (double) (peak - low) / (high - low);
        double roll = random.nextDouble();
        double height = roll < split ? low + Math.sqrt(roll / split) * (peak - low)
                : high - Math.sqrt((1 - roll) / (1 - split)) * (high - peak);
        return (int) Math.round(height);
    }

    private static void grow(WorldGenLevel world, ChunkPos chunk, BlockPos.MutableBlockPos cursor,
                             BlockState ore, Deposit deposit, int length, RandomSource random) {
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        for (int i = 0; i < length; i++) {
            world.setBlock(cursor, ore, 2);
            if (i == length - 1) return;
            boolean moved = false;
            int start = random.nextInt(6);
            for (int j = 0; j < 6; j++) {
                next.set(cursor).move(Direction.from3DDataValue((start + j) % 6));
                if ((next.getX() >> 4) != chunk.x || (next.getZ() >> 4) != chunk.z
                        || next.getY() < deposit.low || next.getY() > deposit.high
                        || !host(world.getBlockState(next))) continue;
                cursor.set(next);
                moved = true;
                break;
            }
            if (!moved) return;
        }
    }

    static boolean host(BlockState state) {
        return state.is(NetherTerrainBlocks.CINDERSTONE.get()) || state.is(NetherTerrainBlocks.BANDED_CINDERSTONE.get())
                || state.is(Blocks.DEEPSLATE) || state.is(Blocks.BLACKSTONE) || state.is(Blocks.BASALT)
                || state.is(Blocks.TUFF) || state.is(Blocks.RED_TERRACOTTA)
                || state.is(EmberMasonry.DEEP.get()) || state.is(EmberMasonry.SINTER.get())
                || state.is(EmberMasonry.CRUST.get()) || state.is(EmberMasonry.BRECCIA.get())
                || state.is(EmberMasonry.VEIN.get()) || state.is(EmberMasonry.TUFF.get());
    }
}
