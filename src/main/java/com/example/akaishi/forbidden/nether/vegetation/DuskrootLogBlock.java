package com.example.akaishi.forbidden.nether.vegetation;

import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;

public final class DuskrootLogBlock extends RotatedPillarBlock {
    private final boolean stripped;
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
