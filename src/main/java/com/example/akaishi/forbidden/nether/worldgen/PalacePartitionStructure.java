package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import java.util.Optional;

/** Each accepted fixed 8-chunk lattice slot is its own start, sharing one pure G07 palace plan. */
public final class PalacePartitionStructure extends Structure {
    public static final Codec<PalacePartitionStructure> CODEC=RecordCodecBuilder.create(i->i.group(
            settingsCodec(i),Codec.intRange(10,16).optionalFieldOf("generation_version",10).forGetter(s->s.generationVersion)
    ).apply(i,PalacePartitionStructure::new));
    private final int generationVersion;
    public PalacePartitionStructure(StructureSettings settings){this(settings,10);}
    public PalacePartitionStructure(StructureSettings settings,int generationVersion){super(settings);this.generationVersion=generationVersion;}
    @Override public StructureType<?> type(){return NetherWorldgen.PALACE_STRUCTURE.get();}
    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext c){
        if(!(c.chunkGenerator() instanceof NoiseBasedChunkGenerator gen)||!gen.stable(generationVersion==16?NetherWorldgen.G14_SETTINGS:generationVersion==15?NetherWorldgen.G11F_SETTINGS:generationVersion==14?NetherWorldgen.G11E_SETTINGS:generationVersion==13?NetherWorldgen.G11D_SETTINGS:generationVersion==12?NetherWorldgen.G11C_SETTINGS:generationVersion==11?NetherWorldgen.G11_SETTINGS:NetherWorldgen.G10_SETTINGS)
                ||!(gen.getBiomeSource() instanceof PlannedNetherBiomeSource)||c.heightAccessor().getMinBuildHeight()!=0||c.heightAccessor().getHeight()!=256)return Optional.empty();
        var planner=generationVersion>=11?NetherPlanningContext.forG11(gen,c.randomState()):NetherPlanningContext.forG10(gen,c.randomState());
        int x=c.chunkPos().getMinBlockX(),z=c.chunkPos().getMinBlockZ();
        var partition=planner.partitionAt(x,z);
        if(partition.isEmpty())return Optional.empty();
        var part=partition.get();
        var p=new PalacePrototypeLayout.Plan((int)part.area().minX()-part.gridX()*128,(int)part.area().minZ()-part.gridZ()*128,part.quarterTurns(),part.gridX(),part.gridZ());
        // No biome-dependent per-part rejection: all parts use the same core-center query or all reject.
        var biome=c.biomeSource().getNoiseBiome((p.coreX()+256)>>2,PalacePrototypeLayout.FEET_Y>>2,(p.coreZ()+256)>>2,c.randomState().sampler());
        if(!c.validBiome().test(biome))return Optional.empty();
        return Optional.of(new GenerationStub(new BlockPos(p.coreX()+256,PalacePrototypeLayout.FEET_Y,p.coreZ()+256),builder->builder.addPiece(new PalacePartitionPiece(p))));
    }
}
