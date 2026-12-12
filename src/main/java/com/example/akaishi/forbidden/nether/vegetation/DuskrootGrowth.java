package com.example.akaishi.forbidden.nether.vegetation;

import com.example.akaishi.forbidden.ember.EmberGate;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

/** One bounded plan and complete obstruction check before any sapling/log/leaf write. */
public final class DuskrootGrowth {
    public static final TagKey<Block> SUBSTRATES=TagKey.create(Registries.BLOCK,new ResourceLocation("forbidden_hex","nether_plants/duskroot_sapling"));
    private DuskrootGrowth() { }
    public static boolean inLayer(BlockPos p){int y=p.getY();return y>=8&&y<=122||y>=128&&y<=255;}
    private static boolean ember(LevelReader world) {
        return world instanceof Level level ? level.dimension() == EmberGate.EMBER
                : world instanceof ServerLevelAccessor server && server.getLevel().dimension() == EmberGate.EMBER;
    }
    public static boolean inLayer(LevelReader level, BlockPos p) {
        return ember(level) ? p.getY() >= -248 && p.getY() <= 248 : inLayer(p);
    }
    public static Map<BlockPos,BlockState> plan(BlockPos origin,RandomSource random){
        var result=new LinkedHashMap<BlockPos,BlockState>(); int height=6+random.nextInt(3);
        var log=NetherVegetation.DUSKROOT_LOG.get().defaultBlockState();
        for(int y=0;y<height;y++)result.put(origin.above(y),log);
        int turn=random.nextInt(4);var side=Direction.from2DDataValue(turn);
        result.put(origin.above(height-2).relative(side),log.setValue(RotatedPillarBlock.AXIS,side.getAxis()));
        result.put(origin.above(height-3).relative(side.getOpposite()),log.setValue(RotatedPillarBlock.AXIS,side.getAxis()));
        var logs=List.copyOf(result.keySet());
        for(int y=height-3;y<=height;y++)for(int z=-2;z<=2;z++)for(int x=-2;x<=2;x++){
            int radius=y==height?1:2;
            if(Math.abs(x)>radius||Math.abs(z)>radius||Math.abs(x)+Math.abs(z)>radius+1)continue;
            var p=origin.offset(x,y,z);if(result.containsKey(p))continue;
            int distance=logs.stream().mapToInt(l->l.distManhattan(p)).min().orElseThrow();
            result.put(p,NetherVegetation.DUSKROOT_FOLIAGE.get().defaultBlockState()
                    .setValue(LeavesBlock.DISTANCE,Math.min(6,distance)).setValue(LeavesBlock.PERSISTENT,false));
        }
        return result;
    }
    public static boolean grow(ServerLevel level,BlockPos origin,RandomSource random){
        return place(level,origin,random,p->level.hasChunkAt(p));
    }
    public static boolean place(LevelAccessor level,BlockPos origin,RandomSource random,Predicate<BlockPos> allowed){
        if(!inLayer(level,origin)||!level.getBlockState(origin.below()).is(SUBSTRATES))return false;
        boolean divided = !ember(level);
        var plan=plan(origin,random);var previous=new LinkedHashMap<BlockPos,BlockState>();
        for(var p:plan.keySet()){
            if(!inLayer(level,p)||(divided && (p.getY()<128)!=(origin.getY()<128))||!allowed.test(p))return false;
            var state=level.getBlockState(p);
            if(!state.getFluidState().isEmpty()||!state.isAir()&&!(p.equals(origin)&&state.is(NetherVegetation.DUSKROOT_SAPLING.get())))return false;
            previous.put(p,state);
        }
        for(var entry:plan.entrySet())if(!level.setBlock(entry.getKey(),entry.getValue(),2)){
            previous.forEach((p,s)->level.setBlock(p,s,2));return false;
        }
        return true;
    }
}
