package com.example.akaishi.forbidden.brewing;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class CrucibleBlock extends BaseEntityBlock {
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 3);
    /** Batch-4 remake: plinth, floor, four walls with rim, four corner pillars; the 3.5..12.5 mouth stays open. */
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0.5, 0, 0.5, 15.5, 2, 15.5),
            Block.box(3.5, 2, 3.5, 12.5, 4, 12.5),
            Block.box(1.5, 2, 1.5, 14.5, 15, 3.5), Block.box(1.5, 2, 12.5, 14.5, 15, 14.5),
            Block.box(1.5, 2, 3.5, 3.5, 15, 12.5), Block.box(12.5, 2, 3.5, 14.5, 15, 12.5),
            Block.box(0.5, 0, 0.5, 3.5, 15.5, 3.5), Block.box(12.5, 0, 0.5, 15.5, 15.5, 3.5),
            Block.box(0.5, 0, 12.5, 3.5, 15.5, 15.5), Block.box(12.5, 0, 12.5, 15.5, 15.5, 15.5)).optimize();

    public CrucibleBlock() {
        super(Properties.of().mapColor(MapColor.METAL).strength(3.5F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops());
        registerDefaultState(stateDefinition.any().setValue(LEVEL, 0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(LEVEL); }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return BrewingBlocks.CRUCIBLE_ENTITY.get().create(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, BrewingBlocks.CRUCIBLE_ENTITY.get(), CrucibleBlockEntity::tick);
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CrucibleBlockEntity pot)) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (held.is(Items.WATER_BUCKET)) {
            if (pot.fillWater(CrucibleBlockEntity.WATER_CAPACITY, false) == CrucibleBlockEntity.WATER_CAPACITY) {
                pot.fillWater(CrucibleBlockEntity.WATER_CAPACITY, true);
                if (!player.getAbilities().instabuild) player.setItemInHand(hand, new ItemStack(Items.BUCKET));
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level,
                        com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.blockInteraction(
                                SoundEvents.BUCKET_EMPTY, pos, 1.0F, 1.0F));
            } else player.displayClientMessage(pot.status(), true);
        } else if (held.is(Items.BUCKET)) {
            if (pot.drainWater(CrucibleBlockEntity.WATER_CAPACITY, false) == CrucibleBlockEntity.WATER_CAPACITY) {
                pot.drainWater(CrucibleBlockEntity.WATER_CAPACITY, true);
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                    ItemStack waterBucket = new ItemStack(Items.WATER_BUCKET);
                    if (held.isEmpty()) player.setItemInHand(hand, waterBucket);
                    else if (!player.getInventory().add(waterBucket)) player.drop(waterBucket, false);
                }
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level,
                        com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.blockInteraction(
                                SoundEvents.BUCKET_FILL, pos, 1.0F, 1.0F));
            } else player.displayClientMessage(pot.status(), true);
        } else if (held.is(Items.POTION)
                && net.minecraft.world.item.alchemy.PotionUtils.getPotion(held) == net.minecraft.world.item.alchemy.Potions.WATER
                && net.minecraft.world.item.alchemy.PotionUtils.getCustomEffects(held).isEmpty()) {
            if (pot.fillWater(BrewingPotionData.VOLUME, false) == BrewingPotionData.VOLUME) {
                pot.fillWater(BrewingPotionData.VOLUME, true);
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                    ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
                    if (held.isEmpty()) player.setItemInHand(hand, bottle);
                    else if (!player.getInventory().add(bottle)) player.drop(bottle, false);
                }
                com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level,
                        com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.blockInteraction(
                                SoundEvents.BOTTLE_EMPTY, pos, 1.0F, 1.0F));
            } else player.displayClientMessage(pot.status(), true);
        } else if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            dev.architectury.registry.menu.MenuRegistry.openExtendedMenu(serverPlayer, pot);
        }
        return InteractionResult.CONSUME;
    }
    @Override public java.util.List<ItemStack> getDrops(BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder builder) {
        java.util.List<ItemStack> drops = super.getDrops(state, builder);
        var blockEntity = builder.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY);
        if (blockEntity instanceof CrucibleBlockEntity pot && pot.preservesBatchOnBreak()) {
            for (ItemStack drop : drops) if (drop.is(asItem())) pot.saveToItem(drop);
        }
        return drops;
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof CrucibleBlockEntity pot) {
            for (ItemStack output : pot.takeContents()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), output);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
