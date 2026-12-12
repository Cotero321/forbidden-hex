package com.example.akaishi.forbidden.nether.vegetation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

public class NetherWildPlantBlock extends BushBlock implements BonemealableBlock {
    private final TagKey<Block> substrates;
    private final boolean flower;
    public NetherWildPlantBlock(String name,Properties properties){
        super(properties); substrates=TagKey.create(Registries.BLOCK,new ResourceLocation("forbidden_hex","nether_plants/"+name));
        flower=!name.equals("ash_grass");
    }
    @Override protected boolean mayPlaceOn(BlockState state,BlockGetter world,BlockPos pos){return state.is(substrates);}
    @Override public boolean isValidBonemealTarget(LevelReader level,BlockPos pos,BlockState state,boolean client){return flower&&state.canSurvive(level,pos);}
    @Override public boolean isBonemealSuccess(Level level,RandomSource random,BlockPos pos,BlockState state){return true;}
    @Override public void performBonemeal(ServerLevel level,RandomSource random,BlockPos pos,BlockState state){
        for(int i=0;i<4;i++){
            var p=pos.offset(random.nextInt(5)-2,random.nextInt(3)-1,random.nextInt(5)-2);
            if(DuskrootGrowth.inLayer(level,p)&&level.hasChunkAt(p)&&level.isEmptyBlock(p)
                    &&level.getFluidState(p).isEmpty()&&state.canSurvive(level,p))level.setBlock(p,state,3);
        }
    }
}
