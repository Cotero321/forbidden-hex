package com.example.akaishi.forbidden.familiar.refit;

import dev.architectury.registry.menu.ExtendedMenuProvider;
import dev.architectury.registry.menu.MenuRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FamiliarRefitterBlock extends HorizontalDirectionalBlock {
    // Boxes follow models/block/familiar_refitter.json in its north-facing frame (tool tray toward north).
    private static final double[][] SHAPE_BOXES = {
            {0, 0, 0, 16, 3, 16},     // iron-banded base
            {1, 3, 1, 15, 5, 15},     // stone deck
            {5, 5, 5, 11, 6, 11},     // core socket
            {1, 5, 6, 4, 14, 10},     // west upright
            {12, 5, 6, 15, 14, 10},   // east upright
            {1, 14, 6, 15, 16, 10},   // gilded crossbar
            {4, 9, 7, 6, 11, 9},      // west clamp
            {10, 9, 7, 12, 11, 9},    // east clamp
            {6, 8, 6, 10, 12, 10}     // familiar core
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

    public FamiliarRefitterBlock() {
        super(Properties.of().mapColor(MapColor.METAL).strength(4.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion());
    }

    @Override public VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            var access = ContainerLevelAccess.create(level, pos.immutable());
            MenuRegistry.openExtendedMenu(serverPlayer, new ExtendedMenuProvider() {
                @Override public Component getDisplayName() {
                    return state.getBlock().getName();
                }

                @Override public void saveExtraData(FriendlyByteBuf buffer) { }

                @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player opener) {
                    return new FamiliarRefitterMenu(id, inventory, access);
                }
            });
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
