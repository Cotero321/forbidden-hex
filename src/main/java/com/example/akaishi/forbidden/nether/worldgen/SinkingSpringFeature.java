package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

public final class SinkingSpringFeature extends Feature<NoneFeatureConfiguration> {
    public SinkingSpringFeature() { super(NoneFeatureConfiguration.CODEC); }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        var world = ctx.level();
        if (world.getLevel().dimension() != Level.NETHER
                || !(ctx.chunkGenerator() instanceof NoiseBasedChunkGenerator generator)
                || !LayeredNetherPatchFeature.supports(generator)) return false;
        var chunk = new ChunkPos(ctx.origin());
        int x = chunk.getMinBlockX() + 4 + ctx.random().nextInt(8);
        int z = chunk.getMinBlockZ() + 4 + ctx.random().nextInt(8);
        var bank = new BlockPos(x, world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, z);
        if (bank.getY() < 132 || bank.getY() > 249 || !natural(world, bank)
                || !world.getBiome(bank).is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BIOME,
                        new net.minecraft.resources.ResourceLocation("forbidden_hex", "sinking_springs")))) return false;
        var planner = NetherPlanningContext.forG11(generator, world.getLevel().getChunkSource().randomState());
        var masks = NetherEcologyReservations.forDecoration(world, planner, chunk, generator);
        for (BlockPos p : BlockPos.betweenClosed(bank.offset(-2,-2,-2), bank.offset(2,0,2))) {
            if (!natural(world, p) || !LayeredNetherPatchFeature.writable(p, masks)) return false;
        }
        var source = UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock();
        // A shallow shelf around one deeper pocket, everything inside the generating chunk.
        for (int dx=-1; dx<=1; dx++) for (int dz=-1; dz<=1; dz++) {
            if (Math.abs(dx) + Math.abs(dz) == 2) continue;
            var water = bank.offset(dx, 0, dz);
            if (dx == 0 && dz == 0) world.setBlock(water.below(), source, 2);
            world.setBlock(water, source, 2);
            world.scheduleTick(water, UpperFluidContent.SINKING_WATER.get(), 10);
        }
        return true;
    }

    private static boolean natural(LevelAccessor world, BlockPos p) {
        var state = world.getBlockState(p);
        return LayeredNetherPatchFeature.mineralHost(state) || state.is(NetherTerrainBlocks.SOUL_SILT.get())
                || state.is(NetherTerrainBlocks.ASH_SOIL.get()) || state.is(NetherTerrainBlocks.ASHEN_TURF.get())
                || state.is(NetherTerrainBlocks.PACKED_ASH.get());
    }
}
