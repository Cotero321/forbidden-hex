package com.example.akaishi.forbidden.nether.vegetation;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.ember.EmberMineralContent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;

public final class DuskrootLogBlock extends RotatedPillarBlock {
    private final boolean stripped;

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        if (!stripped && !moving && level instanceof ServerLevel server && level.dimension() == EmberGate.EMBER
                && next.is(NetherVegetation.STRIPPED_DUSKROOT_LOG.get()) && server.random.nextInt(3) == 0)
            popResource(level, pos, new ItemStack(EmberMineralContent.RESIN.get()));
    }
    public DuskrootLogBlock(Properties properties){this(properties,false);}
    public DuskrootLogBlock(Properties properties,boolean stripped){super(properties);this.stripped=stripped;}
    @Override public BlockState getToolModifiedState(BlockState state,UseOnContext context,ToolAction action,boolean simulate){
        if(!stripped&&action==ToolActions.AXE_STRIP&&context.getItemInHand().canPerformAction(action))
            return NetherVegetation.STRIPPED_DUSKROOT_LOG.get().defaultBlockState().setValue(AXIS,state.getValue(AXIS));
        return super.getToolModifiedState(state,context,action,simulate);
    }
    @Override public int getFlammability(BlockState state,net.minecraft.world.level.BlockGetter level,net.minecraft.core.BlockPos pos,net.minecraft.core.Direction face){return 5;}
    @Override public int getFireSpreadSpeed(BlockState state,net.minecraft.world.level.BlockGetter level,net.minecraft.core.BlockPos pos,net.minecraft.core.Direction face){return 5;}
}
