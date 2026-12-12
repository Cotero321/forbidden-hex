package com.example.akaishi.forbidden.nether.vegetation;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;

public final class DuskrootSaplingBlock extends BushBlock implements BonemealableBlock {
    public static final IntegerProperty STAGE=BlockStateProperties.STAGE;
    public DuskrootSaplingBlock(Properties properties){super(properties);registerDefaultState(stateDefinition.any().setValue(STAGE,0));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(STAGE);}
    @Override protected boolean mayPlaceOn(BlockState state,BlockGetter level,BlockPos pos){return state.is(DuskrootGrowth.SUBSTRATES);}
    @Override public boolean isRandomlyTicking(BlockState state){return true;}
    @Override public void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random){
        if((level.dimensionType().ultraWarm()||level.getMaxLocalRawBrightness(pos.above())>=9)&&random.nextInt(7)==0)advance(state,level,pos,random);
    }
    private void advance(BlockState state,ServerLevel level,BlockPos pos,RandomSource random){
        if(!state.canSurvive(level,pos)||!DuskrootGrowth.inLayer(level,pos))return;
        if(state.getValue(STAGE)==0)level.setBlock(pos,state.setValue(STAGE,1),2);
        else DuskrootGrowth.grow(level,pos,random);
    }
    @Override public boolean isValidBonemealTarget(LevelReader level,BlockPos pos,BlockState state,boolean client){return state.canSurvive(level,pos)&&DuskrootGrowth.inLayer(level,pos);}
    @Override public boolean isBonemealSuccess(Level level,RandomSource random,BlockPos pos,BlockState state){return true;}
    @Override public void performBonemeal(ServerLevel level,RandomSource random,BlockPos pos,BlockState state){advance(state,level,pos,random);}
}
