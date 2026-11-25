package com.example.akaishi.forbidden.familiar.chimera;

import dev.architectury.registry.menu.MenuRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class ChimeraFurnaceBlock extends BaseEntityBlock {
    private static final VoxelShape SHAPE = Shapes.block();
    public ChimeraFurnaceBlock() { super(Properties.of().mapColor(MapColor.COLOR_RED).strength(4).sound(SoundType.METAL).requiresCorrectToolForDrops()); }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new ChimeraFurnaceBlockEntity(p, s); }
    @Override public InteractionResult use(BlockState s, Level l, BlockPos p, Player player, InteractionHand h, BlockHitResult hit) { if (!l.isClientSide && l.getBlockEntity(p) instanceof ChimeraFurnaceBlockEntity be) MenuRegistry.openExtendedMenu((net.minecraft.server.level.ServerPlayer) player, be); return InteractionResult.sidedSuccess(l.isClientSide); }
    @Override public void onRemove(BlockState s, Level l, BlockPos p, BlockState r, boolean m) { if (!s.is(r.getBlock()) && l.getBlockEntity(p) instanceof ChimeraFurnaceBlockEntity be) Containers.dropContents(l, p, be); super.onRemove(s,l,p,r,m); }
}
