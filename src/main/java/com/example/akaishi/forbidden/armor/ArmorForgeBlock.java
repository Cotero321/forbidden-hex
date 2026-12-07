package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.transmutation.machine.MachineJobDrops;
import dev.architectury.registry.menu.MenuRegistry;
import net.minecraft.core.BlockPos;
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

public final class ArmorForgeBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WORKING = BlockStateProperties.LIT;
    // Boxes follow models/block/armor_forge.json in its north-facing frame (hearth and horn toward north).
    private static final double[][] SHAPE_BOXES = {
            {0, 0, 0, 16, 1, 16},     // foot
            {1, 1, 3, 15, 5, 15},     // base
            {1, 1, 1, 4, 5, 3},       // left cheek
            {12, 1, 1, 15, 5, 3},     // right cheek
            {4, 4, 1, 12, 5, 3},      // hearth lintel
            {3, 5, 4, 13, 6, 12},     // anvil step
            {5, 6, 6, 11, 9, 10},     // anvil waist
            {2, 9, 4, 14, 13, 12},    // anvil face
            {4, 10, 12, 12, 12, 14},  // anvil heel
            {6, 10, 1, 10, 12, 4},    // anvil horn
            {7, 10, 0, 9, 11, 1},     // horn tip
            {3, 13, 10, 10, 14, 11},  // hammer haft
            {10, 13, 9, 13, 15, 12}   // hammer head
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
    public ArmorForgeBlock() {
        super(Properties.of().mapColor(MapColor.METAL).strength(4.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()
                .lightLevel(state -> state.getValue(WORKING) ? 7 : 0));
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(WORKING, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, WORKING); }
    @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) { return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()); }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPES[state.getValue(FACING).get2DDataValue()]; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ArmorForgeBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ArmorForgeContent.BLOCK_ENTITY.get(), ArmorForgeBlockEntity::tick);
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof ArmorForgeBlockEntity forge)) return InteractionResult.PASS;
        if (state.getValue(WORKING) && player.getItemInHand(hand).is(ArmorForgeContent.FORGING_HAMMER.get())) {
            if (!level.isClientSide) forge.strikeWithHammer(player, hand);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!level.isClientSide && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            MenuRegistry.openExtendedMenu(serverPlayer, forge);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        var drops = super.getDrops(state, builder);
        if (builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof ArmorForgeBlockEntity machine) {
            return MachineJobDrops.preserve(drops, asItem(), machine, "PendingOutput",
                    "Progress", "Duration", "PendingOutputSlot", "NextPage");
        }
        return drops;
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && level instanceof net.minecraft.server.level.ServerLevel server
                && level.getBlockEntity(pos) instanceof ArmorForgeBlockEntity forge) {
            forge.dropContents(server);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
