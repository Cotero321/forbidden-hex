package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import java.util.function.BiConsumer;

/** G10 partition transport prototype, not an export or replacement of the user's palace. */
public final class PalacePrototypeLayout {
    public static final int VERSION=1, ORIGIN_Y=128, FEET_Y=152;
    /** Core corner must be chunk-aligned (16): every world chunk then maps to one source chunk column under all four turns. */
    public record Plan(int coreX,int coreZ,int quarterTurns,int gridX,int gridZ) {
        public Plan {
            if(Math.floorMod(coreX,16)!=0||Math.floorMod(coreZ,16)!=0||quarterTurns<0||quarterTurns>3
                    ||gridX<0||gridX>3||gridZ<0||gridZ>3||coreX<-NetherLandmarkPlanner.WORLD_LIMIT+128
                    ||coreZ<-NetherLandmarkPlanner.WORLD_LIMIT+128||(long)coreX+640>NetherLandmarkPlanner.WORLD_LIMIT
                    ||(long)coreZ+640>NetherLandmarkPlanner.WORLD_LIMIT)throw new IllegalArgumentException("G10 partition bounds");
        }
        public int minX(){return coreX+128*gridX;}
        public int minZ(){return coreZ+128*gridZ;}
        public BoundingBox box(){return new BoundingBox(minX(),128,minZ(),minX()+127,255,minZ()+127);}
        public BlockPos world(int u,int y,int v){
            int x=u,z=v;
            for(int i=0;i<quarterTurns;i++){int old=x;x=511-z;z=old;}
            return new BlockPos(coreX+x,y,coreZ+z);
        }
        /** Canonical source coordinates, inverse of the one shared whole-palace rotation. */
        public int[] source(int x,int z){
            int u=x-coreX,v=z-coreZ;
            for(int i=0;i<quarterTurns;i++){int old=u;u=v;v=511-old;}
            return new int[]{u,v};
        }
    }
    private final Plan plan;
    public PalacePrototypeLayout(Plan plan){this.plan=plan;}
    public Plan plan(){return plan;}
    private static boolean near(int value,int center,int radius){return Math.abs(value-center)<=radius;}
    public static boolean road(int u,int v){
        return near(Math.floorMod(u,128),64,2)||near(Math.floorMod(v,128),64,2)
                ||near(u,256,2)||near(v,256,2)||near(u,8,2)||near(v,8,2)||near(u,503,2)||near(v,503,2);
    }
    /** Returns null outside the exact owned write mask; bedrock and unoccupied natural terrain are untouched. */
    public BlockState stateAt(int x,int y,int z){
        if(!plan.box().isInside(x,y,z))return null;
        int[] p=plan.source(x,z);return sourceState(p[0],y,p[1]);
    }
    private static BlockState sourceState(int u,int y,int v){
        int dx=Math.floorMod(u,128)-64,dz=Math.floorMod(v,128)-64;
        boolean hall=Math.abs(dx)<=12&&Math.abs(dz)<=12;
        if(!hall&&!road(u,v))return null;
        if(y<FEET_Y-1)return Blocks.BLACKSTONE.defaultBlockState();
        if(y==FEET_Y-1)return (hall?Blocks.NETHER_BRICKS:Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState();
        if(hall){
            if(y==158)return Blocks.NETHER_BRICKS.defaultBlockState();
            if(y==157&&Math.abs(dx)==10&&Math.abs(dz)==10)return Blocks.SHROOMLIGHT.defaultBlockState();
            boolean boundary=Math.abs(dx)==12||Math.abs(dz)==12;
            boolean door=(Math.abs(dx)==12&&Math.abs(dz)<=2)||(Math.abs(dz)==12&&Math.abs(dx)<=2);
            if(boundary&&y<158&&!(door&&y<156))return Blocks.NETHER_BRICKS.defaultBlockState();
            int bit=(dx+3)/2,index=(u/128)+4*(v/128);
            if(y==159&&dz==-8&&dx>=-3&&dx<=3&&Math.floorMod(dx+3,2)==0)
                return ((index&(1<<bit))!=0?Blocks.GOLD_BLOCK:Blocks.RED_NETHER_BRICKS).defaultBlockState();
        }
        return Blocks.AIR.defaultBlockState();
    }
    public void visit(BoundingBox clip,BiConsumer<BlockPos,BlockState> write){
        var box=plan.box();
        for(int z=Math.max(box.minZ(),clip.minZ());z<=Math.min(box.maxZ(),clip.maxZ());z++)
            for(int x=Math.max(box.minX(),clip.minX());x<=Math.min(box.maxX(),clip.maxX());x++){
                int[] uv=plan.source(x,z);int dx=Math.floorMod(uv[0],128)-64,dz=Math.floorMod(uv[1],128)-64;
                if(!(Math.abs(dx)<=12&&Math.abs(dz)<=12)&&!road(uv[0],uv[1]))continue;
                for(int y=Math.max(128,clip.minY());y<=Math.min(255,clip.maxY());y++){
                    var state=sourceState(uv[0],y,uv[1]);if(state!=null)write.accept(new BlockPos(x,y,z),state);
                }
            }
    }
}
