package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.forbidden.ember.EmberConstruction;
import com.example.akaishi.forbidden.nether.worldgen.EmberSettlement;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;

/** A dry, replaceable cell holds back lateral flow until its scheduled return tide.
 * The chunk saves both the marker and the scheduled tick. Rebuilding cancels restoration. */
final class EmberTide extends Block implements LiquidBlockContainer {
    private static RegistrySupplier<Block> lava, harbor;
    private final boolean molten;

    private EmberTide(boolean molten) {
        super(Properties.of().noCollission().noOcclusion().replaceable().noLootTable()
                .strength(-1, 3600000).pushReaction(PushReaction.BLOCK).randomTicks());
        this.molten = molten;
    }

    static void register(Registrar<Block> blocks) {
        lava = blocks.register(UpperFluidContent.id("lava_ebb"), () -> new EmberTide(true));
        harbor = blocks.register(UpperFluidContent.id("harbor_ebb"), () -> new EmberTide(false));
    }

    static boolean inRange(ServerLevel level, BlockPos pos, boolean molten) {
        if (molten) return Math.abs(pos.getY()+158) <= 18;
        return Math.abs(pos.getY()+222) <= 22 && EmberSettlement.deepExposure(level, pos) == 2;
    }

    static boolean canStart(ServerLevel level, BlockPos origin, boolean molten) {
        if (!inRange(level, origin, molten)) return false;
        var site = molten ? null : EmberSettlement.cityAt(level, origin);
        if (!molten && site == null) return false;
        var source = molten ? Blocks.LAVA : UpperFluidContent.BLOCK.get();
        for (int x = -9; x <= 9; x += 3) for (int z = -9; z <= 9; z += 3) {
            var p = new BlockPos(origin.getX()+x, molten ? -158 : -222, origin.getZ()+z);
            if (site != null && !dock(site, p)) continue;
            if (level.hasChunkAt(p) && level.getBlockState(p).is(source) && level.getFluidState(p).isSource()
                    && level.getBlockState(p.below()).is(source) && level.isEmptyBlock(p.above())
                    && !EmberConstruction.nearby(level, p)) return true;
        }
        return false;
    }

    private static boolean dock(BlockPos site, BlockPos p) {
        int x = p.getX()-site.getX(), d = site.getZ()+132-p.getZ();
        return x >= -95 && x <= 94 && d >= 157 && d <= 244;
    }

    static int ebb(ServerLevel level, BlockPos origin, boolean molten, int budget) {
        BlockPos center = new BlockPos(origin.getX(), molten ? -158 : -222, origin.getZ());
        Block source = molten ? Blocks.LAVA : UpperFluidContent.BLOCK.get();
        var dry = (molten ? lava : harbor).get().defaultBlockState();
        BlockPos site = molten ? null : EmberSettlement.cityAt(level, center);
        if (!molten && site == null) return 0;
        int changed = 0;
        // Sweep one narrow strip per pulse, keeping work bounded even over a wide sea.
        int offset = level.random.nextInt(21)-10;
        for (int dx = -10; dx <= 10; dx++) for (int dz = offset; dz <= offset+2; dz++) {
            BlockPos p = center.offset(dx, 0, dz);
            if (site != null && !dock(site, p)) continue;
            if (!level.hasChunksAt(p.offset(-1,0,-1), p.offset(1,0,1))
                    || !level.getWorldBorder().isWithinBounds(p) || !level.getBlockState(p).is(source)
                    || !level.getFluidState(p).isSource() || !level.getBlockState(p.below()).is(source)
                    || !level.isEmptyBlock(p.above()) || EmberConstruction.nearby(level, p)) continue;
            if (level.setBlockAndUpdate(p, dry) && ++changed >= budget) return changed;
        }
        return changed;
    }

    @Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (!level.isClientSide) level.scheduleTick(pos, this, 40 + level.random.nextInt(20));
    }

    @Override public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        tick(state, level, pos, random);
    }

    @Override public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (UpperWeather.receding(level, molten)) {
            level.scheduleTick(pos, this, 60 + random.nextInt(20));
            return;
        }
        if (level.getBlockState(pos).is(this))
            level.setBlockAndUpdate(pos, molten ? Blocks.LAVA.defaultBlockState()
                    : UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock());
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public boolean canPlaceLiquid(BlockGetter world, BlockPos pos, BlockState state, Fluid fluid) {
        return false;
    }
    @Override public boolean placeLiquid(LevelAccessor world, BlockPos pos, BlockState state, FluidState fluid) {
        return false;
    }
}
