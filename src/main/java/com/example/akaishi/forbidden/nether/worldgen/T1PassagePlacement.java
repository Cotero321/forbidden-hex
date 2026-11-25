package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import java.util.Optional;

/** Only coarse candidates here; the structure selects the same full-survey winner for every chunk. */
public final class T1PassagePlacement extends StructurePlacement {
    public static final Codec<T1PassagePlacement> CODEC=RecordCodecBuilder.create(i->placementCodec(i).apply(i,T1PassagePlacement::new));
    public T1PassagePlacement(Vec3i offset,FrequencyReductionMethod reduction,float frequency,int salt,Optional<ExclusionZone> exclusion) {
        super(offset,reduction,frequency,salt,exclusion);
        if(!offset.equals(Vec3i.ZERO)||frequency!=1F||exclusion.isPresent())throw new IllegalArgumentException("T1 candidates must not be independently thinned or displaced");
    }
    @Override protected boolean isPlacementChunk(ChunkGeneratorStructureState state,int cx,int cz) {
        int rx=Math.floorDiv(cx,96),rz=Math.floorDiv(cz,96);
        return NetherPlanningContext.forPlacement(state.randomState()).passages(rx,rz).stream().anyMatch(c->
                c.status()==NetherLandmarkPlanner.Status.PENDING_TERRAIN&&(c.x()>>4)==cx&&(c.z()>>4)==cz);
    }
    @Override public StructurePlacementType<?> type(){return NetherWorldgen.T1_PLACEMENT.get();}
}
