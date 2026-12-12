package com.example.akaishi.forbidden.ember;

import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover;
import com.example.akaishi.forbidden.nether.scrub.NetherScrub;
import com.example.akaishi.forbidden.nether.scrub.WeatheredRootBlock;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;

public final class EmberHabitat {
    private EmberHabitat() {}

    /** Keep the whole patch inside its owning chunk, above solid, dry terrain. */
    public static void plants(WorldGenLevel world, ChunkPos chunk, RandomSource random) {
        if (world.getLevel().dimension() != EmberGate.EMBER) return;
        int cx = chunk.getMinBlockX() + 2 + random.nextInt(12);
        int cz = chunk.getMinBlockZ() + 2 + random.nextInt(12);
        boolean crops = random.nextInt(4) == 0;
        boolean cover = !crops && random.nextBoolean();
        for (int attempt = 0; attempt < 6; attempt++) {
            int x = cx + random.nextInt(5) - 2;
            int z = cz + random.nextInt(5) - 2;
            int y = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y < -248 || y > 248) continue;
            BlockPos pos = new BlockPos(x, y, z);
            if (!world.isEmptyBlock(pos) || !world.getFluidState(pos.below()).isEmpty()) continue;
            String biome = world.getBiome(pos.below()).unwrapKey().map(k -> k.location().getPath()).orElse("");
            Block plant = cover && !biome.equals("ember/sulfur") ? cover(biome, random) : switch (biome) {
                case "ember/wastes" -> crops ? CropKind.WHEAT.wild() : NetherVegetation.ASH_GRASS.get();
                case "ember/grove" -> crops ? CropKind.BEAN.wild() : NetherVegetation.ASH_GRASS.get();
                case "ember/marsh" -> crops ? CropKind.FRUIT.wild() : NetherVegetation.SOUL_BELL.get();
                case "ember/sulfur" -> crops ? CropKind.PEPPER.wild() : NetherVegetation.SULFUR_BLOOM.get();
                case "ember/rift" -> crops ? CropKind.POTATO.wild() : null;
                default -> null;
            };
            if (plant == null) continue;
            var state = plant.defaultBlockState();
            if (plant instanceof WeatheredRootBlock)
                state = state.setValue(WeatheredRootBlock.FACING, Direction.from2DDataValue(random.nextInt(4)));
            if (state.canSurvive(world, pos)) world.setBlock(pos, state, 2);
        }
    }

    private static Block cover(String biome, RandomSource random) {
        int band = random.nextInt(8);
        return switch (biome) {
            case "ember/wastes" -> (band < 3 ? NetherScrub.ASH_THORN_SHRUB : band < 5 ? NetherScrub.ASH_STAR_FLOWER
                    : band < 7 ? NetherGroundcover.DRY_GRASS_TUFT : NetherGroundcover.THIN_ASH_LAYER).get();
            case "ember/grove" -> (band < 5 ? NetherScrub.WEATHERED_ROOT_REMAINS : NetherScrub.ASH_STAR_FLOWER).get();
            case "ember/marsh" -> NetherScrub.ASH_STAR_FLOWER.get();
            case "ember/rift" -> (band < 5 ? NetherScrub.CINDER_SCRUB : NetherGroundcover.SCREE_RUBBLE).get();
            case "ember/peaks" -> (band < 3 ? NetherGroundcover.DARK_CRUST_LICHEN
                    : band < 6 ? NetherGroundcover.SCREE_RUBBLE : NetherScrub.ASH_THORN_SHRUB).get();
            default -> null;
        };
    }
}
