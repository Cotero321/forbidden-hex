package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class UpperWeatherContent {
    public static RegistrySupplier<Block> RAIN_CISTERN, STONE_GUTTER;
    public static final IntegerProperty FILL = IntegerProperty.create("fill", 0, 3);
    private UpperWeatherContent() {}

    public static void register() {
        var blocks = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.BLOCK);
        RAIN_CISTERN = AkaishiBlockRegistrar.registerMachineBlock(blocks, "rain_cistern", Cistern::new);
        STONE_GUTTER = AkaishiBlockRegistrar.registerMachineBlock(blocks, "stone_gutter", Gutter::new);
    }

    private static class Gutter extends net.minecraft.world.level.block.RotatedPillarBlock {
        private static final VoxelShape X = Shapes.or(box(0, 0, 4, 16, 2, 12),
                box(0, 2, 4, 16, 5, 6), box(0, 2, 10, 16, 5, 12));
        private static final VoxelShape Z = Shapes.or(box(4, 0, 0, 12, 2, 16),
                box(4, 2, 0, 6, 5, 16), box(10, 2, 0, 12, 5, 16));
        Gutter() {
            super(BlockBehaviour.Properties.copy(Blocks.STONE).noOcclusion());
            registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.X));
        }
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            return defaultBlockState().setValue(AXIS, ctx.getHorizontalDirection().getAxis());
        }
        @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
            return state.getValue(AXIS) == Direction.Axis.Z ? Z : X;
        }
    }

    private static class Cistern extends Block {
        private static final VoxelShape WALLS = Shapes.join(box(1, 0, 1, 15, 15, 15),
                box(3, 3, 3, 13, 16, 13), BooleanOp.ONLY_FIRST);
        Cistern() {
            super(BlockBehaviour.Properties.copy(Blocks.STONE).noOcclusion());
            registerDefaultState(defaultBlockState().setValue(FILL, 0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FILL);
        }
        @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
            return WALLS;
        }
        @Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
            if (!level.isClientSide && !old.is(this) && state.getValue(FILL) < 3) level.scheduleTick(pos, this, 200);
        }
        @Override public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            int full = state.getValue(FILL);
            if (full == 3) return;
            if (collectsRain(level, pos)) level.setBlockAndUpdate(pos, state.setValue(FILL, ++full));
            if (full < 3) level.scheduleTick(pos, this, 200);
        }
        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                                InteractionHand hand, BlockHitResult hit) {
            ItemStack held = player.getItemInHand(hand);
            if (!held.is(Items.BUCKET) || state.getValue(FILL) != 3) return InteractionResult.PASS;
            if (!level.isClientSide) {
                level.setBlockAndUpdate(pos, state.setValue(FILL, 0));
                level.scheduleTick(pos, this, 200);
                player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(UpperFluidContent.BUCKET.get())));
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level,
                        com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.blockInteraction(
                                SoundEvents.BUCKET_FILL, pos, 1.0F, 0.85F));
                level.gameEvent(player, GameEvent.FLUID_PICKUP, pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        // Structure pieces may install blocks in protochunks, without a live-level placement callback.
        @Override public boolean isRandomlyTicking(BlockState state) { return state.getValue(FILL) < 3; }
        @Override public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 200);
        }
    }

    public static boolean collectsRain(Level level, BlockPos cistern) {
        if (UpperWeather.rainingAt(level, cistern.above())) return true;
        for (int height = 1; height <= 4; height++) {
            var outlet = cistern.above(height);
            var block = level.getBlockState(outlet);
            if (block.isAir()) continue;
            if (!block.is(STONE_GUTTER.get())) return false;
            if (UpperWeather.rainingAt(level, outlet.above())) return true;
            var axis = block.getValue(Gutter.AXIS);
            for (var direction : Direction.Plane.HORIZONTAL) {
                if (direction.getAxis() != axis) continue;
                for (int distance = 1; distance <= 3; distance++) {
                    var inlet = outlet.relative(direction, distance);
                    if (!level.hasChunkAt(inlet)) break;
                    var gutter = level.getBlockState(inlet);
                    if (!gutter.is(STONE_GUTTER.get()) || gutter.getValue(Gutter.AXIS) != axis) break;
                    if (UpperWeather.rainingAt(level, inlet.above())) return true;
                }
            }
            return false;
        }
        return false;
    }
}
