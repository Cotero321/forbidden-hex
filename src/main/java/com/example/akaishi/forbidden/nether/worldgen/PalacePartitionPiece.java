package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * A world-space 128-square owner; it never asks for another chunk or writes another owner's mask.
 * <p>
 * {@code PalaceVersion} 1 = G10 传输原型（{@link PalacePrototypeLayout}），已落盘的旧分块继续按原型生成；
 * 2 = 精修王庭蓝图（{@link PalaceBlueprint}），新规划的分块默认使用。其他版本号拒绝读取。
 */
public final class PalacePartitionPiece extends StructurePiece {
    public static final int PROTOTYPE = PalacePrototypeLayout.VERSION, BLUEPRINT = 2;
    private final PalacePrototypeLayout.Plan plan;
    private final int layout;
    public PalacePartitionPiece(PalacePrototypeLayout.Plan plan){this(plan,BLUEPRINT);}
    public PalacePartitionPiece(PalacePrototypeLayout.Plan plan,int layout){
        super(NetherWorldgen.PALACE_PIECE.get(),0,plan.box());
        if(layout!=PROTOTYPE&&layout!=BLUEPRINT)throw new IllegalArgumentException("Unknown palace layout "+layout);
        this.plan=plan;this.layout=layout;setOrientation(null);
    }
    public PalacePartitionPiece(StructurePieceSerializationContext context,CompoundTag tag){
        super(NetherWorldgen.PALACE_PIECE.get(),tag);
        layout=tag.getInt("PalaceVersion");
        if(layout!=PROTOTYPE&&layout!=BLUEPRINT)throw new IllegalArgumentException("Unknown palace prototype version");
        plan=new PalacePrototypeLayout.Plan(tag.getInt("CoreX"),tag.getInt("CoreZ"),tag.getInt("Turns"),tag.getInt("GridX"),tag.getInt("GridZ"));
        if(!plan.box().equals(getBoundingBox()))throw new IllegalArgumentException("Palace partition saved box mismatch");
        setOrientation(null);
    }
    public PalacePrototypeLayout.Plan plan(){return plan;}
    public int layout(){return layout;}
    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext context,CompoundTag tag){
        tag.putInt("PalaceVersion",layout);tag.putInt("CoreX",plan.coreX());tag.putInt("CoreZ",plan.coreZ());
        tag.putInt("Turns",plan.quarterTurns());tag.putInt("GridX",plan.gridX());tag.putInt("GridZ",plan.gridZ());
    }
    @Override public void postProcess(WorldGenLevel level,StructureManager manager,ChunkGenerator generator,RandomSource random,
                                      BoundingBox clip,ChunkPos chunk,BlockPos pivot){
        var box=plan.box();
        int minX=Math.max(box.minX(),Math.max(clip.minX(),chunk.getMinBlockX())),minY=Math.max(128,clip.minY()),minZ=Math.max(box.minZ(),Math.max(clip.minZ(),chunk.getMinBlockZ()));
        int maxX=Math.min(box.maxX(),Math.min(clip.maxX(),chunk.getMaxBlockX())),maxY=Math.min(255,clip.maxY()),maxZ=Math.min(box.maxZ(),Math.min(clip.maxZ(),chunk.getMaxBlockZ()));
        if(minX>maxX||minY>maxY||minZ>maxZ)return;
        var owned=new BoundingBox(minX,minY,minZ,maxX,maxY,maxZ);
        if(layout==BLUEPRINT)PalaceBlueprint.get().visit(plan,owned,(pos,state)->level.setBlock(pos,state,2));
        else new PalacePrototypeLayout(plan).visit(owned,(pos,state)->level.setBlock(pos,state,2));
    }
}
