package com.example.akaishi.forbidden.familiar.workbench;

import com.example.akaishi.forbidden.transmutation.machine.MachineJobDrops;
import dev.architectury.registry.menu.MenuRegistry;
import net.minecraft.core.BlockPos;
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

/** Common-side block shell for the seven-slot familiar workbench. */
public final class FamiliarWorkbenchBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WORKING = BlockStateProperties.LIT;
    // Boxes follow models/block/familiar_workbench.json in its north-facing frame (sigil cabinet toward north).
    private static final double[][] SHAPE_BOXES = {
            {1, 0, 1, 15, 2, 15},     // plinth
            {2, 2, 2, 5, 10, 5},      // leg north-west
            {11, 2, 2, 14, 10, 5},    // leg north-east
            {2, 2, 11, 5, 10, 14},    // leg south-west
            {11, 2, 11, 14, 10, 14},  // leg south-east
            {4, 2, 4, 12, 10, 12},    // sigil cabinet
            {0, 10, 0, 16, 12, 16},   // tabletop slab
            {5, 12, 5, 11, 13, 11}    // crystal cradle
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

    public FamiliarWorkbenchBlock() {
        super(Properties.of().mapColor(MapColor.METAL).strength(4.0F).sound(SoundType.METAL)
                .requiresCorrectToolForDrops().noOcclusion().lightLevel(state -> state.getValue(WORKING) ? 7 : 0));
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(WORKING, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WORKING);
    }

    @Override
    public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FamiliarWorkbenchBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, FamiliarWorkbenchContent.BLOCK_ENTITY.get(), FamiliarWorkbenchBlockEntity::tick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof FamiliarWorkbenchBlockEntity workbench)) return InteractionResult.PASS;
        if (!level.isClientSide) MenuRegistry.openExtendedMenu((net.minecraft.server.level.ServerPlayer) player, workbench);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        var drops = super.getDrops(state, builder);
        if (builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof FamiliarWorkbenchBlockEntity machine) {
            return MachineJobDrops.preserve(drops, asItem(), machine, "PendingData",
                    "Progress", "Duration", "Status", "Operator");
        }
        return drops;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && level.getBlockEntity(pos) instanceof FamiliarWorkbenchBlockEntity workbench) {
            Containers.dropContents(level, pos, workbench);
            level.updateNeighbourForOutputSignal(pos, this);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
