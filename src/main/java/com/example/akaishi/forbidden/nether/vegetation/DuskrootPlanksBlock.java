package com.example.akaishi.forbidden.nether.vegetation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class DuskrootPlanksBlock extends Block {
    public DuskrootPlanksBlock(Properties properties){super(properties);}
    @Override public int getFlammability(BlockState state,BlockGetter level,BlockPos pos,Direction face){return 20;}
    @Override public int getFireSpreadSpeed(BlockState state,BlockGetter level,BlockPos pos,Direction face){return 5;}
}
