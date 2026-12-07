package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable block program. Every shaft/door/stair write belongs to this persisted structure piece. */
public final class T1PassageLayout {
    static final int MAX_UPPER_FEET = 190;
    public record Plan(int x, int z, int lower, int upper, int exitSign, int extraConnection) {
        public Plan {
            if (lower < 72 || lower > 118 || upper < 139 || upper > MAX_UPPER_FEET || upper <= lower + 14
                    || Math.abs(exitSign) != 1 || extraConnection < 0 || extraConnection > 32 || extraConnection % 8 != 0
                    || Math.abs((long)x) > NetherLandmarkPlanner.WORLD_LIMIT - 64L
                    || Math.abs((long)z) > NetherLandmarkPlanner.WORLD_LIMIT - 64L) throw new IllegalArgumentException("Invalid T1 plan");
        }
        public BlockPos lowerExit() { return new BlockPos(x, lower, z + exitSign * (8 + extraConnection)); }
        public BlockPos upperExit() { return new BlockPos(x, upper, z - exitSign * 8); }
    }
    public record Step(BlockPos feet, Direction ascent, Direction travel) { }
    private final Map<BlockPos, BlockState> blocks;
    private final List<Step> route;
    private final BoundingBox box;

    public T1PassageLayout(Plan plan) {
        var builder = new Builder(plan); builder.build();
        if(plan.exitSign<0) {
            Map<BlockPos,BlockState> mirrored=new LinkedHashMap<>();
            builder.blocks.forEach((p,s)->mirrored.put(new BlockPos(p.getX(),p.getY(),2*plan.z-p.getZ()),s));
            blocks=java.util.Collections.unmodifiableMap(mirrored);
            route=builder.route.stream().map(s->new Step(new BlockPos(s.feet.getX(),s.feet.getY(),2*plan.z-s.feet.getZ()),s.ascent,
                    s.travel.getAxis()==Direction.Axis.Z?s.travel.getOpposite():s.travel)).toList();
        } else { blocks = java.util.Collections.unmodifiableMap(builder.blocks);route = List.copyOf(builder.route); }
        box = BoundingBox.encapsulatingPositions(blocks.keySet()).orElseThrow();
    }
    public Map<BlockPos, BlockState> blocks() { return blocks; }
    public List<Step> route() { return route; }
    public BoundingBox box() { return box; }

    private static final class Builder {
        private static final BlockState STONE = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        private static final BlockState AIR = Blocks.CAVE_AIR.defaultBlockState();
        private static final BlockState WALL = Blocks.POLISHED_BLACKSTONE_BRICK_WALL.defaultBlockState();
        private final Plan p;
        private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        private final List<Step> route = new ArrayList<>();
        Builder(Plan p) { this.p=p; }
        void put(int x,int y,int z,BlockState state) { blocks.put(new BlockPos(p.x+x,y,p.z+z),state); }
        void box(int x1,int y1,int z1,int x2,int y2,int z2,BlockState state) {
            for(int x=x1;x<=x2;x++)for(int y=y1;y<=y2;y++)for(int z=z1;z<=z2;z++)put(x,y,z,state);
        }
        void step(int x,int feet,int z,Direction ascent,Direction travel) {
            route.add(new Step(new BlockPos(p.x+x,feet,p.z+z),ascent,travel));
        }
        void flatPath(int x1,int z1,int x2,int z2,int feet) {
            int distance=Math.abs(x2-x1)+Math.abs(z2-z1);
            if(x1!=x2&&z1!=z2)throw new IllegalArgumentException("Diagonal path");
            int dx=Integer.compare(x2,x1),dz=Integer.compare(z2,z1);
            Direction travel=dx>0?Direction.EAST:dx<0?Direction.WEST:dz>0?Direction.SOUTH:Direction.NORTH;
            for(int i=0;i<=distance;i++)step(x1+dx*i,feet,z1+dz*i,null,travel);
        }
        void build() {
            // Entire nonflammable outer liner, including bottom. Interior is intentionally excavated.
            box(-7,p.lower-1,-5,7,p.upper+2,5,STONE);
            box(-6,p.lower,-4,6,p.upper+2,4,AIR);
            box(-6,p.upper-1,-4,6,p.upper-1,4,STONE);
            // No roof over the top deck. Side rails prevent falling into the hollow stairwell.
            box(-7,p.upper+2,-5,7,p.upper+2,5,AIR);
            for(int y=p.lower+4;y<p.upper;y+=8){put(-7,y,0,Blocks.SHROOMLIGHT.defaultBlockState());put(7,y,0,Blocks.SHROOMLIGHT.defaultBlockState());}
            int entrance=8+p.extraConnection;
            flatPath(0,entrance,0,2,p.lower);
            flatPath(0,2,-5,2,p.lower);flatPath(-5,2,-5,-2,p.lower);flatPath(-5,-2,-4,-2,p.lower);
            int feet=p.lower,dir=1,z=-2,x=-4;
            while(feet<p.upper) {
                for(int i=0;i<7&&feet<p.upper;i++) { x+=dir; feet++;step(x,feet,z,dir>0?Direction.EAST:Direction.WEST,dir>0?Direction.EAST:Direction.WEST); }
                if(feet==p.upper)break;
                int side=dir>0?5:-5;
                box(side-1,feet-1,-3,side+1,feet-1,3,STONE);
                flatPath(x,z,side,z,feet);flatPath(side,z,side,-z,feet);
                flatPath(side,-z,dir>0?4:-4,-z,feet);
                x=dir>0?4:-4;z=-z;dir=-dir;
            }
            // Leave the high side of the last stair, then cross on the landing side, never backtrack over the slope.
            int side=dir>0?5:-5;
            flatPath(x+dir,z,side,z,p.upper);flatPath(side,z,side,-6,p.upper);
            flatPath(side,-6,0,-6,p.upper);flatPath(0,-6,0,-8,p.upper);
            box(Math.min(side,0)-1,p.upper,-8,Math.max(side,0)+1,p.upper,-8,WALL);
            box(Math.min(side,0)-1,p.upper,-4,Math.max(side,0)+1,p.upper,-4,WALL);
            // Place floors/stairs first; headroom is cleared last so intersecting high decks cannot cap a flight.
            for(Step s:route) {
                int rx=s.feet.getX()-p.x,rz=s.feet.getZ()-p.z,y=s.feet.getY();
                if(s.ascent!=null) {
                    var stair=Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,s.ascent);
                    box(rx,y-1,rz-1,rx,y-1,rz+1,stair);
                    put(rx,y,rz-2,WALL);put(rx,y,rz+2,WALL);
                } else for(int width=-1;width<=1;width++) {
                    boolean alongX=s.travel.getAxis()==Direction.Axis.X;
                    var pos=new BlockPos(p.x+rx+(alongX?0:width),y-1,p.z+rz+(alongX?width:0));
                    if(!(blocks.getOrDefault(pos,AIR).getBlock() instanceof StairBlock))blocks.put(pos,STONE);
                }
            }
            // Lower tunnel has a roof and side walls; the final three-by-three remains the untouched natural chamber.
            int end=entrance-2,begin=5;
            for(int dz=Math.min(begin,end);dz<=Math.max(begin,end);dz++) {
                box(-2,p.lower-1,dz,2,p.lower-1,dz,STONE);
                box(-2,p.lower+3,dz,2,p.lower+3,dz,STONE);
                box(-2,p.lower,dz,-2,p.lower+2,dz,STONE);box(2,p.lower,dz,2,p.lower+2,dz,STONE);
            }
            for(Step s:route) {
                int rx=s.feet.getX()-p.x,rz=s.feet.getZ()-p.z,y=s.feet.getY();
                if(s.travel.getAxis()==Direction.Axis.X) box(rx,y,rz-1,rx,y+2,rz+1,AIR);
                else box(rx-1,y,rz,rx+1,y+2,rz,AIR);
            }
            // Entire deck is open to the sky; the tunnel/stairs below remain lined.
        }
    }
}
