package com.example.akaishi.forbidden.nether.vegetation;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.ember.EmberMasonry;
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
import net.minecraft.world.level.block.Blocks;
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
        if (ember(level)) {
            // Never grow a small tree just because a fourth sapling is across an unloaded border.
            if (!level.hasChunksAt(origin.offset(-1,0,-1), origin.offset(1,0,1))) return false;
            for (int x = -1; x <= 0; x++) for (int z = -1; z <= 0; z++) {
                BlockPos corner = origin.offset(x, 0, z);
                var roots = Set.of(corner, corner.east(), corner.south(), corner.east().south());
                if (!roots.stream().allMatch(p -> level.getBlockState(p).is(NetherVegetation.DUSKROOT_SAPLING.get())))
                    continue;
                if (!roots.stream().allMatch(p -> level.getBlockState(p.below()).is(SUBSTRATES))) return false;
                return placePlan(level, corner, largeTree(corner, random), roots,
                        p -> level.hasChunkAt(p) && level.getWorldBorder().isWithinBounds(p)
                                && (p.getY() != corner.getY() || clearRoot(level, p)));
            }
        }
        return place(level,origin,random,p->level.hasChunkAt(p));
    }

    private static boolean clearRoot(ServerLevel level, BlockPos p) {
        var floor = level.getBlockState(p.below());
        return !floor.is(EmberGate.CORE.get()) && !floor.is(EmberGate.STONE.get())
                && !floor.is(Blocks.POLISHED_BLACKSTONE_BRICKS) && !floor.is(EmberMasonry.BRICKS.get())
                && !floor.is(Blocks.DEEPSLATE_TILES) && !floor.is(NetherVegetation.DUSKROOT_PLANKS.get());
    }

    private static Map<BlockPos,BlockState> largeTree(BlockPos origin, RandomSource random) {
        var result = new LinkedHashMap<BlockPos,BlockState>();
        var log = NetherVegetation.DUSKROOT_LOG.get().defaultBlockState();
        int height = 30 + random.nextInt(13);
        for (int x = 0; x <= 1; x++) for (int z = 0; z <= 1; z++)
            for (int y = 0; y < height; y++) result.put(origin.offset(x, y, z), log);
        int turn = random.nextInt(4);
        for (int i = 0; i < 4; i++) {
            var side = Direction.from2DDataValue((turn + i) & 3);
            var base = origin.offset(side == Direction.EAST || side == Direction.SOUTH ? 1 : 0, 0,
                    side == Direction.SOUTH || side == Direction.WEST ? 1 : 0);
            var branch = log.setValue(RotatedPillarBlock.AXIS, side.getAxis());
            int length = 4 + random.nextInt(3);
            int y = height - 4 - 2*i;
            for (int r = 1; r <= length; r++) {
                var column = base.relative(side, r);
                if (r <= 3) for (int h = 0; h <= 3-r; h++) result.put(column.above(h), log);
                result.put(column.above(y), branch);
                if ((r & 1) == 0) result.put(column.above(++y), log);
            }
            crown(result, base.relative(side, length).above(y));
        }
        crown(result, origin.above(height-1));
        return result;
    }

    private static void crown(Map<BlockPos,BlockState> result, BlockPos tip) {
        var leaves = NetherVegetation.DUSKROOT_FOLIAGE.get().defaultBlockState()
                .setValue(LeavesBlock.PERSISTENT, false);
        for (int dy = 0; dy <= 1; dy++) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            if (x*x + z*z > (dy == 0 ? 5 : 2)) continue;
            int distance = Math.abs(x) + Math.abs(z) + dy;
            if (distance > 0) result.putIfAbsent(tip.offset(x,dy,z), leaves.setValue(LeavesBlock.DISTANCE, distance));
        }
    }

    public static boolean place(LevelAccessor level,BlockPos origin,RandomSource random,Predicate<BlockPos> allowed){
        if(!inLayer(level,origin)||!level.getBlockState(origin.below()).is(SUBSTRATES))return false;
        return placePlan(level, origin, plan(origin,random), Set.of(origin), allowed);
    }

    private static boolean placePlan(LevelAccessor level, BlockPos origin, Map<BlockPos,BlockState> plan,
                                     Set<BlockPos> roots, Predicate<BlockPos> allowed) {
        boolean divided = !ember(level);
        var previous=new LinkedHashMap<BlockPos,BlockState>();
        for(var p:plan.keySet()){
            if(!inLayer(level,p)||(divided && (p.getY()<128)!=(origin.getY()<128))||!allowed.test(p))return false;
            var state=level.getBlockState(p);
            if(!state.getFluidState().isEmpty()||!state.isAir()&&!(roots.contains(p)&&state.is(NetherVegetation.DUSKROOT_SAPLING.get())))return false;
            previous.put(p,state);
        }
        for(var entry:plan.entrySet())if(!level.setBlock(entry.getKey(),entry.getValue(),2)){
            previous.forEach((p,s)->level.setBlock(p,s,2));return false;
        }
        return true;
    }
}
