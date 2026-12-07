package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

public final class T1PassageStructure extends Structure {
    public static final Codec<T1PassageStructure> CODEC=RecordCodecBuilder.create(i->i.group(
            settingsCodec(i),Codec.intRange(9,16).optionalFieldOf("generation_version",9).forGetter(s->s.generationVersion)
    ).apply(i,T1PassageStructure::new));
    private final int generationVersion;
    public record Selection(T1PassageLayout.Plan plan,int ordinal,int surveyed,int sampledColumns,List<String> rejected,long surveyNanos) { }
    private record Region(int x,int z,long seed) { }
    // Instance/world registry scoped; neither values nor keys capture a level. Both generator and RandomState keys are weak.
    private final Map<ChunkGenerator,Map<RandomState,LinkedHashMap<Region,Map<Integer,T1PassageSurvey.Result>>>> cache=new WeakHashMap<>();
    private final java.util.concurrent.atomic.AtomicLong surveyComputations=new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong columnComputations=new java.util.concurrent.atomic.AtomicLong();
    private long cacheEpoch;
    public long surveyComputations(){return surveyComputations.get();}
    public long columnComputations(){return columnComputations.get();}
    public void clearSurveyCache(){synchronized(cache){cacheEpoch++;cache.clear();}}
    public T1PassageStructure(StructureSettings settings){this(settings,9);}
    public T1PassageStructure(StructureSettings settings,int generationVersion){super(settings);this.generationVersion=generationVersion;}
    @Override public StructureType<?> type(){return NetherWorldgen.T1_STRUCTURE.get();}
    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext context){
        if(!(context.chunkGenerator() instanceof NoiseBasedChunkGenerator gen)||!supports(gen)
                ||!(gen.getBiomeSource() instanceof PlannedNetherBiomeSource)||context.heightAccessor().getMinBuildHeight()!=0
                ||context.heightAccessor().getHeight()!=256)return Optional.empty();
        var chosen=selection(context);
        var p=chosen.plan();
        if(p==null||(p.x()>>4)!=context.chunkPos().x||(p.z()>>4)!=context.chunkPos().z)return Optional.empty();
        // Selection is frozen before querying the additional, bounded settlement footprint.
        var settlements = generationVersion >= 15
                ? settlements(context, gen, p, generationVersion == 16)
                : List.<NetherSettlementLayout.Plan>of();
        return Optional.of(new GenerationStub(new BlockPos(p.x(),p.upper(),p.z()), builder -> {
            builder.addPiece(new T1PassagePiece(p));
            boolean hasStall = settlements.stream().anyMatch(plan -> plan.kind() == NetherSettlementLayout.Kind.STALL);
            for (var settlement : settlements) builder.addPiece(new NetherSettlementPiece(settlement, hasStall));
        }));
    }
    public Selection selection(GenerationContext context){
        if(!(context.chunkGenerator() instanceof NoiseBasedChunkGenerator gen)||!supports(gen)
                ||!(gen.getBiomeSource() instanceof PlannedNetherBiomeSource)||context.heightAccessor().getMinBuildHeight()!=0
                ||context.heightAccessor().getHeight()!=256)throw new IllegalArgumentException("G09 selection profile/height");
        if (generationVersion == 15 || generationVersion == 16) {
            var id = generationVersion == 16 ? PerChunkLandmarkPlacement.PASSAGE_SET : PerChunkLandmarkPlacement.PASSAGE_F_SET;
            var placement = PerChunkLandmarkPlacement.find(context.registryAccess(), id);
            if (placement != null) return selectChunk(context, gen, placement);
        }
        var key=new Region(Math.floorDiv(context.chunkPos().x,96),Math.floorDiv(context.chunkPos().z,96),context.seed());
        return calculate(context,gen,key);
    }

    private Selection selectChunk(GenerationContext c, NoiseBasedChunkGenerator gen, PerChunkLandmarkPlacement placement) {
        long start = System.nanoTime();
        int x = c.chunkPos().x, z = c.chunkPos().z;
        if (!placement.rolls(c.seed(), x, z)) return rejectedChunk("CHUNK_ROLL", 0, 0, start);
        // Shafts and their optional settlements extend up to 44 blocks from the chunk center.
        for (int dz = -5; dz <= 0; dz++) for (int dx = -5; dx <= 5; dx++) {
            if (dz == 0 && dx >= 0) break;
            if (placement.rolls(c.seed(), x + dx, z + dz)) return rejectedChunk("NEARBY_PASSAGE", 0, 0, start);
        }
        var planner = NetherPlanningContext.forG11(gen, c.randomState());
        var candidate = planner.passageAtChunk(x, z);
        if (candidate.status() != NetherLandmarkPlanner.Status.PENDING_TERRAIN)
            return rejectedChunk(candidate.status().name(), 0, 0, start);
        var survey = survey(c, gen, new Region(x, z, c.seed()), candidate, planner);
        if (survey.status() != T1PassageSurvey.Status.ACCEPTED)
            return rejectedChunk(survey.status() + ":" + survey.detail(), 1, survey.columns(), start);
        var p = survey.plan();
        if (!c.validBiome().test(c.biomeSource().getNoiseBiome(QuartPos.fromBlock(p.x()), QuartPos.fromBlock(p.upper()),
                QuartPos.fromBlock(p.z()), c.randomState().sampler()))) return rejectedChunk("INVALID_BIOME", 1, survey.columns(), start);
        return new Selection(p, 0, 1, survey.columns(), List.of(), System.nanoTime() - start);
    }

    private static Selection rejectedChunk(String reason, int surveyed, int columns, long start) {
        return new Selection(null, -1, surveyed, columns, List.of("0:" + reason), System.nanoTime() - start);
    }
    private T1PassageSurvey.Result survey(GenerationContext c,NoiseBasedChunkGenerator gen,Region key,
                                           NetherLandmarkPlanner.PassageCandidate candidate,NetherLandmarkPlanner planner){
        return survey(c,gen,key,candidate,planner,0);
    }
    private T1PassageSurvey.Result survey(GenerationContext c,NoiseBasedChunkGenerator gen,Region key,
                                           NetherLandmarkPlanner.PassageCandidate candidate,NetherLandmarkPlanner planner,int retries){
        long epoch;
        synchronized(cache){epoch=cacheEpoch;var worlds=cache.get(gen);if(worlds!=null){var regions=worlds.get(c.randomState());if(regions!=null){var entries=regions.get(key);if(entries!=null&&entries.containsKey(candidate.ordinal()))return entries.get(candidate.ordinal());}}}
        surveyComputations.incrementAndGet();
        var result=protectedStartNearby(c,(int)candidate.x(),(int)candidate.z(),candidate.horizontalBudget()+10)
                ?new T1PassageSurvey.Result(T1PassageSurvey.Status.PROTECTED_STRUCTURE,null,0,"baseline protected start/piece envelope")
                :T1PassageSurvey.survey(candidate,(x,z)->{columnComputations.incrementAndGet();return gen.getBaseColumn(x,z,c.heightAccessor(),c.randomState());},planner);
        synchronized(cache){if(epoch==cacheEpoch){var worlds=cache.computeIfAbsent(gen,unused->new WeakHashMap<>());
            var regions=worlds.computeIfAbsent(c.randomState(),unused->new LinkedHashMap<>(16,.75F,true));
            var entries=regions.computeIfAbsent(key,unused->new java.util.HashMap<>());
            var known=entries.putIfAbsent(candidate.ordinal(),result);
            while(regions.size()>16)regions.remove(regions.keySet().iterator().next());
            return known==null?result:known;}}
        if(retries>=2)throw new IllegalStateException("T1 survey interrupted by repeated resource reloads");
        return survey(c,gen,key,candidate,planner,retries+1);
    }
    private Selection calculate(GenerationContext c,NoiseBasedChunkGenerator gen,Region key){
        long start=System.nanoTime();var planner=LayeredNetherPatchFeature.supports(gen)?NetherPlanningContext.forG11(gen,c.randomState()):gen.stable(NetherWorldgen.G10_SETTINGS)?NetherPlanningContext.forG10(gen,c.randomState()):NetherPlanningContext.forG09(gen,c.randomState());
        List<String> rejected=new ArrayList<>();int surveyed=0,columns=0;
        for(var candidate:planner.passages(key.x,key.z)){
            if(candidate.status()!=NetherLandmarkPlanner.Status.PENDING_TERRAIN){rejected.add(candidate.ordinal()+":"+candidate.status());continue;}
            var survey=survey(c,gen,key,candidate,planner);
            surveyed++;columns+=survey.columns();
            if(survey.status()!=T1PassageSurvey.Status.ACCEPTED){rejected.add(candidate.ordinal()+":"+survey.status()+":"+survey.detail());continue;}
            var p=survey.plan();
            if(!c.validBiome().test(c.biomeSource().getNoiseBiome(QuartPos.fromBlock(p.x()),QuartPos.fromBlock(p.upper()),QuartPos.fromBlock(p.z()),c.randomState().sampler()))) {
                rejected.add(candidate.ordinal()+":INVALID_BIOME");continue;
            }
            return new Selection(p,candidate.ordinal(),surveyed,columns,List.copyOf(rejected),System.nanoTime()-start);
        }
        return new Selection(null,-1,surveyed,columns,List.copyOf(rejected),System.nanoTime()-start);
    }
    static boolean protectedStartNearby(GenerationContext c,int x,int z,int footprint){
        // Pure conservative reservations for the baseline's large structures; no world/start queries or generation-order dependence.
        var sets=c.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
        for(String id:new String[]{"nether_complexes","ruined_portals"}){
            var set=sets.get(new ResourceLocation("minecraft",id));
            if(set==null||!(set.placement() instanceof RandomSpreadStructurePlacement placement))throw new IllegalStateException("Missing baseline protected structure set "+id);
            int margin=256+footprint;
            int spacing=placement.spacing();
            int minRx=Math.floorDiv((x-margin)>>4,spacing),maxRx=Math.floorDiv((x+margin)>>4,spacing);
            int minRz=Math.floorDiv((z-margin)>>4,spacing),maxRz=Math.floorDiv((z+margin)>>4,spacing);
            for(int rz=minRz;rz<=maxRz;rz++)for(int rx=minRx;rx<=maxRx;rx++){
                var pos=placement.getPotentialStructureChunk(c.seed(),rx*spacing,rz*spacing);
                for(var entry:set.structures()) {
                    var protectedStructure=entry.structure().value();
                    if(protectedStructure instanceof T1PassageStructure)throw new IllegalStateException("Recursive protected structure set");
                    var start=protectedStructure.generate(c.registryAccess(),c.chunkGenerator(),c.biomeSource(),c.randomState(),
                            c.structureTemplateManager(),c.seed(),pos,0,c.heightAccessor(),protectedStructure.biomes()::contains);
                    if(start.isValid()&&start.getBoundingBox().inflatedBy(16).intersects(new net.minecraft.world.level.levelgen.structure.BoundingBox(
                            x-footprint,70,z-footprint,x+footprint,194,z+footprint)))return true;
                }
            }
        }
        return false;
    }
    private static List<NetherSettlementLayout.Plan> settlements(GenerationContext c, NoiseBasedChunkGenerator gen,
                                                               T1PassageLayout.Plan p,
                                                               boolean includeLowerCamp) {
        if (protectedStartNearby(c, p.x(), p.z(), 44)) return List.of();
        var planner = NetherPlanningContext.forG11(gen, c.randomState());
        var envelope = new NetherLandmarkPlanner.Area((long)p.x()-44, (long)p.z()-44, (long)p.x()+45, (long)p.z()+45);
        for (var palace : planner.nearbyPalaces(p.x(), p.z()))
            if (palace.status() == NetherLandmarkPlanner.Status.PENDING_TERRAIN && palace.reservation().overlaps(envelope)) return List.of();
        var biome = c.biomeSource().getNoiseBiome(QuartPos.fromBlock(p.x()), QuartPos.fromBlock(p.upper()),
                QuartPos.fromBlock(p.z()), c.randomState().sampler());
        String path = biome.unwrapKey().map(key -> key.location().getPath()).orElse("");
        String habitat = path.substring(path.lastIndexOf('/') + 1);
        if (java.util.Set.of("ashen_meadow", "duskroot_woodland", "soullight_hollows",
                "obsidian_tables", "cinder_hills").contains(habitat))
            return NetherSettlementSurvey.village(p, (x,z) -> gen.getBaseColumn(x,z,c.heightAccessor(),c.randomState()),
                    habitat, includeLowerCamp, c.seed());
        return NetherSettlementSurvey.survey(p, (x,z) -> gen.getBaseColumn(x,z,c.heightAccessor(),c.randomState()),
                habitat.equals("ashen_meadow"), includeLowerCamp);
    }

    private boolean supports(NoiseBasedChunkGenerator gen){return generationVersion==16?gen.stable(NetherWorldgen.G14_SETTINGS):generationVersion==15?gen.stable(NetherWorldgen.G11F_SETTINGS):generationVersion==14?gen.stable(NetherWorldgen.G11E_SETTINGS):generationVersion==13?gen.stable(NetherWorldgen.G11D_SETTINGS):generationVersion==12?gen.stable(NetherWorldgen.G11C_SETTINGS):generationVersion==11?gen.stable(NetherWorldgen.G11_SETTINGS):gen.stable(NetherWorldgen.G09_SETTINGS)||gen.stable(NetherWorldgen.G10_SETTINGS);}
}
