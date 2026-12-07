package com.example.akaishi.forbidden.transmutation.source_furnace;

import com.example.akaishi.forbidden.transmutation.machine.MachineJobDrops;
import dev.architectury.registry.menu.MenuRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** Single-block source-energy transmutation furnace; recipe geometry is intentionally data-driven. */
public final class SourceTransmutationFurnaceBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WORKING = BlockStateProperties.LIT;
    // Boxes follow models/block/source_transmutation_furnace.json in its north-facing frame (front toward north).
    private static final double[][] SHAPE_BOXES = {
            {0, 0, 0, 16, 3, 16},
            {2, 3, 2, 14, 7, 14},
            {4, 7, 4, 12, 10, 12},
            {5.5, 10, 5.5, 10.5, 12, 10.5},
            {4, 3, 1, 6, 7, 2},
            {10, 3, 1, 12, 7, 2},
            {6, 6, 1, 10, 7, 2}
    };
    private static final VoxelShape[] SHAPES = new VoxelShape[4];
    static {
        for (net.minecraft.core.Direction facing : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            SHAPES[facing.get2DDataValue()] = rotatedShape(facing);
        }
    }

    /** Rotates the north-facing boxes clockwise (viewed from above) to match the blockstate y rotation. */
    private static VoxelShape rotatedShape(net.minecraft.core.Direction facing) {
        int turns = switch (facing) { case EAST -> 1; case SOUTH -> 2; case WEST -> 3; default -> 0; };
        VoxelShape shape = Shapes.empty();
        for (double[] b : SHAPE_BOXES) {
            double x1 = b[0], z1 = b[2], x2 = b[3], z2 = b[5];
            for (int i = 0; i < turns; i++) {
                double nx1 = 16 - z2, nx2 = 16 - z1;
                z1 = x1;
                z2 = x2;
                x1 = nx1;
                x2 = nx2;
            }
            shape = Shapes.or(shape, box(x1, b[1], z1, x2, b[4], z2));
        }
        return shape.optimize();
    }

    public SourceTransmutationFurnaceBlock() {
        super(Properties.of().mapColor(MapColor.METAL).strength(5.0F).sound(SoundType.METAL)
                .requiresCorrectToolForDrops().noOcclusion().lightLevel(state -> state.getValue(WORKING) ? 8 : 0));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(WORKING, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, WORKING); }
    @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPES[state.getValue(FACING).get2DDataValue()]; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new SourceTransmutationFurnaceBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, SourceTransmutationFurnaceContent.BLOCK_ENTITY.get(), SourceTransmutationFurnaceBlockEntity::tick);
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SourceTransmutationFurnaceBlockEntity furnace)) return InteractionResult.PASS;
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) MenuRegistry.openExtendedMenu(serverPlayer, furnace);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        var drops = super.getDrops(state, builder);
        if (builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof SourceTransmutationFurnaceBlockEntity machine) {
            return MachineJobDrops.preserve(drops, asItem(), machine, "PendingOutput",
                    "Progress", "Duration", "Status", "PendingCostHalfUnits");
        }
        return drops;
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && level.getBlockEntity(pos) instanceof SourceTransmutationFurnaceBlockEntity furnace) {
            Containers.dropContents(level, pos, furnace);
            level.updateNeighbourForOutputSignal(pos, this);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
