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

/** One atomic start/persisted piece, deterministic chunk-clipped placement. No chunk queries or local re-selection. */
public final class T1PassagePiece extends StructurePiece {
    private final T1PassageLayout.Plan plan;
    public T1PassagePiece(T1PassageLayout.Plan plan){super(NetherWorldgen.T1_PIECE.get(),0,new T1PassageLayout(plan).box());this.plan=plan;setOrientation(null);}
    public T1PassagePiece(StructurePieceSerializationContext context,CompoundTag tag){
        super(NetherWorldgen.T1_PIECE.get(),tag);
        if(tag.getInt("T1Version")!=1)throw new IllegalArgumentException("Unsupported T1 piece version");
        plan=new T1PassageLayout.Plan(tag.getInt("X"),tag.getInt("Z"),tag.getInt("Lower"),tag.getInt("Upper"),tag.getInt("ExitSign"),tag.getInt("Extra"));
        var expected=new T1PassageLayout(plan).box();
        if(!expected.equals(getBoundingBox()))throw new IllegalArgumentException("T1 saved bounding box mismatch");
        setOrientation(null);
    }
    public T1PassageLayout.Plan plan(){return plan;}
    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext context,CompoundTag tag){
        tag.putInt("T1Version",1);tag.putInt("X",plan.x());tag.putInt("Z",plan.z());tag.putInt("Lower",plan.lower());
        tag.putInt("Upper",plan.upper());tag.putInt("ExitSign",plan.exitSign());tag.putInt("Extra",plan.extraConnection());
    }
    @Override public void postProcess(WorldGenLevel level,StructureManager manager,ChunkGenerator generator,RandomSource random,
                                      BoundingBox clip,ChunkPos chunk,BlockPos pivot){
        new T1PassageLayout(plan).blocks().forEach((pos,state)->{
            if(clip.isInside(pos)&&new ChunkPos(pos).equals(chunk))level.setBlock(pos,state,2);
        });
    }
}
