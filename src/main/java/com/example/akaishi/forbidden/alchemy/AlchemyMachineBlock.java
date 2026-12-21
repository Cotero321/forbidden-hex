package com.example.akaishi.forbidden.alchemy;

import dev.architectury.registry.menu.MenuRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.context.BlockPlaceContext;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class AlchemyMachineBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WORKING = BlockStateProperties.LIT;
    private final AlchemyContent.Kind kind;
    /** North-facing model-space boxes (batch-5 remake). Mortar: plinth, four bowl walls, grit floor (pestle, handle and spout pass through). */
    private static final double[][] MORTAR_BOXES = {
            {1, 0, 1, 15, 2, 15}, {2, 2, 2, 4, 10, 14}, {12, 2, 2, 14, 10, 14}, {4, 2, 2, 12, 10, 4}, {4, 2, 12, 12, 10, 14}, {4, 2, 4, 12, 7, 12}
    };
    /** Tower: firebox base, boiler, helmet, neck, receiving flask (pipes pass through). The flask sits on model east. */
    private static final double[][] TOWER_BOXES = {
            {1, 0, 1, 15, 4, 15}, {2, 4, 4, 11, 11, 12}, {3, 11, 5, 10, 13, 11}, {5, 13, 7, 8, 15, 9}, {11, 4, 6, 15, 8, 10}
    };
    private static final VoxelShape[] MORTAR = rotatedShapes(MORTAR_BOXES);
    private static final VoxelShape[] TOWER = rotatedShapes(TOWER_BOXES);

    /** Rotates north-facing boxes clockwise (viewed from above) to match the blockstate y rotation, indexed by get2DDataValue. */
    private static VoxelShape[] rotatedShapes(double[][] boxes) {
        VoxelShape[] shapes = new VoxelShape[4];
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            int turns = switch (facing) { case EAST -> 1; case SOUTH -> 2; case WEST -> 3; default -> 0; };
            VoxelShape shape = Shapes.empty();
            for (double[] b : boxes) {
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
            shapes[facing.get2DDataValue()] = shape.optimize();
        }
        return shapes;
    }
    public AlchemyMachineBlock(AlchemyContent.Kind kind) {
        super(Properties.of().mapColor(MapColor.STONE).strength(3.5F).sound(SoundType.STONE).requiresCorrectToolForDrops()
                .noOcclusion().lightLevel(state -> state.getValue(WORKING) ? 7 : 0));
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(WORKING, false));
    }
    public AlchemyContent.Kind kind() { return kind; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, WORKING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()); }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return (kind.crusher() ? MORTAR : TOWER)[state.getValue(FACING).get2DDataValue()]; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new AlchemyMachineBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, AlchemyContent.MACHINE_ENTITY.get(), AlchemyMachineBlockEntity::tick);
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof AlchemyMachineBlockEntity machine)) return InteractionResult.PASS;
        ItemStack stack = player.getItemInHand(hand);
        boolean bucket = stack.is(Items.WATER_BUCKET);
        boolean bottle = stack.is(Items.POTION) && PotionUtils.getPotion(stack) == Potions.WATER;
        if (kind == AlchemyContent.Kind.DISTILLER && (bucket || bottle)) {
            int amount = bucket ? 1000 : 250;
            if (!level.isClientSide && machine.fillWater(amount, true) == amount) {
                machine.fillWater(amount, false);
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(bucket ? Items.BUCKET : Items.GLASS_BOTTLE)));
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level,
                        com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.blockInteraction(
                                net.minecraft.sounds.SoundEvents.BOTTLE_EMPTY, pos, 0.7F, 1.0F));
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) MenuRegistry.openExtendedMenu(serverPlayer, machine);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && level.getBlockEntity(pos) instanceof AlchemyMachineBlockEntity machine) {
            Containers.dropContents(level, pos, machine);
            level.updateNeighbourForOutputSignal(pos, this);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
