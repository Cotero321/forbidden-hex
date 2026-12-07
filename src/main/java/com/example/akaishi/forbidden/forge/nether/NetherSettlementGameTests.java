package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.worldgen.*;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import com.example.akaishi.forbidden.nether.survival.UpperSettlementContent;
import com.mojang.serialization.JsonOps;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherSettlementGameTests {
    private NetherSettlementGameTests() { }

    private static NoiseColumn terrain(int lower, int upper) {
        var blocks = new BlockState[256];
        for (int y=0; y<256; y++) blocks[y] = (y<lower || y>=120 && y<upper)
                ? Blocks.NETHERRACK.defaultBlockState() : Blocks.AIR.defaultBlockState();
        return new NoiseColumn(0,blocks);
    }

    @GameTest(template="brewing_empty",timeoutTicks=600)
    public static void g14BoundedSurveyAndLiquidCliffRejection(GameTestHelper h) {
        var p = new T1PassageLayout.Plan(-24,40,95,150,1,0);
        var calls = new AtomicInteger();
        var good = NetherSettlementSurvey.survey(p,(x,z) -> { calls.incrementAndGet(); return terrain(95,150); });
        h.assertTrue(good.size()==5,"Flat dry two-layer terrain must support every settlement module: "+good);
        h.assertTrue(calls.get()<=NetherSettlementSurvey.MAX_COLUMNS,"Survey exceeded declared column budget");
        var liquid = new BlockState[256]; java.util.Arrays.fill(liquid,Blocks.LAVA.defaultBlockState());
        h.assertTrue(NetherSettlementSurvey.survey(p,(x,z)->new NoiseColumn(0,liquid)).isEmpty(),"Lava admitted a settlement");
        var empty = new BlockState[256]; java.util.Arrays.fill(empty,Blocks.AIR.defaultBlockState());
        h.assertTrue(NetherSettlementSurvey.survey(p,(x,z)->new NoiseColumn(0,empty)).isEmpty(),"Unsupported cliff admitted a settlement");
        // Inject a single roof-adjacent fluid column while preserving ordinary support and air elsewhere.
        var home = new NetherSettlementLayout(good.get(0));
        var top = home.blocks().keySet().stream().max(java.util.Comparator.comparingInt(BlockPos::getY)).orElseThrow().above();
        var rejected = NetherSettlementSurvey.survey(p,(x,z)-> {
            var column=terrain(95,150);
            if (x==top.getX() && z==top.getZ()) column.setBlock(top.getY(),Blocks.LAVA.defaultBlockState());
            return column;
        });
        h.assertTrue(rejected.stream().noneMatch(plan->plan.upper()),"Fluid roof column bypassed paired-home rejection");
        pass(h,"survey: five dry modules; budget, cliff, lava and one-column roof hazard");
    }

    @GameTest(template="brewing_empty",timeoutTicks=600)
    public static void g14RouteSupportsAndDisjointOldShaft(GameTestHelper h) {
        for (int sign : new int[]{-1,1}) for (int extra : new int[]{0,32}) {
            var passage = new T1PassageLayout.Plan(-24,40,95,150,sign,extra);
            var shaft = new T1PassageLayout(passage);
            var program = new HashMap<BlockPos,BlockState>(shaft.blocks());
            var feet = new HashSet<BlockPos>();
            for (var kind : NetherSettlementLayout.Kind.V1_MODULES) {
                var layout = new NetherSettlementLayout(new NetherSettlementLayout.Plan(passage,kind));
                for (var e : layout.blocks().entrySet()) {
                    h.assertTrue(!shaft.blocks().containsKey(e.getKey()),"Settlement rewrites persisted T1 geometry");
                    var old=program.putIfAbsent(e.getKey(),e.getValue());
                    h.assertTrue(old==null || old.equals(e.getValue()),"Module intersection has conflicting states");
                }
                feet.addAll(layout.route());
                h.assertTrue(layout.box().minX()>=passage.x()-44 && layout.box().maxX()<=passage.x()+44
                        && layout.box().minZ()>=passage.z()-44 && layout.box().maxZ()<=passage.z()+44,"Outside reservation");
            }
            for (var p : feet) {
                h.assertTrue(program.containsKey(p.below()) && !program.get(p.below()).isAir(),"Route missing support "+p);
                for (int y=0;y<3;y++) h.assertTrue(program.containsKey(p.above(y)) && program.get(p.above(y)).isAir(),"Route obstructed "+p.above(y));
            }
            // Every programmed route tile must reach its corresponding shaft exit by flat cardinal walking.
            for (var origin : new BlockPos[]{passage.upperExit(),passage.lowerExit()}) {
                var queue=new ArrayDeque<BlockPos>(); var seen=new HashSet<BlockPos>(); queue.add(origin); seen.add(origin);
                while (!queue.isEmpty()) {
                    var current=queue.removeFirst();
                    for (var d : Direction.Plane.HORIZONTAL) {
                        var next=current.relative(d);
                        if (feet.contains(next) && seen.add(next)) queue.add(next);
                    }
                }
                for (var tile : feet) if (tile.getY()==origin.getY())
                    h.assertTrue(seen.contains(tile),"Disconnected settlement route "+tile+" from "+origin);
            }
        }
        pass(h,"four sign/connector layouts; final roads, envelope, old-shaft protection and intersections");
    }

    @GameTest(template="brewing_empty",timeoutTicks=600)
    public static void g14PieceNbtAndActualChunkClipping(GameTestHelper h) {
        var serialization=StructurePieceSerializationContext.fromLevel(h.getLevel());
        var passage=new T1PassageLayout.Plan(-24,40,95,150,-1,32);
        for (var kind : NetherSettlementLayout.Kind.values()) {
            var plan=new NetherSettlementLayout.Plan(passage,kind);
            var piece=new NetherSettlementPiece(plan);
            var copy=new NetherSettlementPiece(serialization,piece.createTag(serialization));
            h.assertTrue(copy.plan().equals(plan) && copy.getBoundingBox().equals(piece.getBoundingBox()),"NBT contract changed");
            var layout=new NetherSettlementLayout(plan);
            var writes=new HashMap<BlockPos,BlockState>();
            var level=(WorldGenLevel)java.lang.reflect.Proxy.newProxyInstance(NetherSettlementGameTests.class.getClassLoader(),new Class<?>[]{WorldGenLevel.class},(proxy,method,args)-> {
                if (method.getName().equals("setBlock")) { writes.put(((BlockPos)args[0]).immutable(),(BlockState)args[1]); return true; }
                if (method.getName().equals("getLevel")) return h.getLevel(); // No resident can spawn in the Overworld.
                throw new AssertionError("Unexpected world read "+method.getName());
            });
            piece.postProcess(level,null,null,RandomSource.create(0),new BoundingBox(2000,0,2000,2015,255,2015),new ChunkPos(125,125),BlockPos.ZERO);
            h.assertTrue(writes.isEmpty(),"Empty clip wrote settlement blocks");
            var chunks=layout.blocks().keySet().stream().map(ChunkPos::new).distinct().sorted(java.util.Comparator.comparingLong(ChunkPos::toLong).reversed()).toList();
            for (var cp : chunks) piece.postProcess(level,null,null,RandomSource.create(0),new BoundingBox(cp.getMinBlockX(),0,cp.getMinBlockZ(),cp.getMaxBlockX(),255,cp.getMaxBlockZ()),cp,BlockPos.ZERO);
            h.assertTrue(writes.equals(layout.blocks()),"Actual reverse chunk placement changed the complete program");
            if (plan.village()) {
                checkVillageHomes(h, plan, writes);
                var mirror = new NetherSettlementLayout.Plan(new T1PassageLayout.Plan(-24,40,95,150,1,32),kind);
                checkVillageHomes(h, mirror, new NetherSettlementLayout(mirror).blocks());
            }
        }
        pass(h,"all piece kinds saved/reloaded, chunk clipping and both orientations of village homes checked");
    }

    private static void checkVillageHomes(GameTestHelper h, NetherSettlementLayout.Plan plan, Map<BlockPos,BlockState> blocks) {
        boolean small = plan.kind() == NetherSettlementLayout.Kind.HAMLET;
        boolean town = plan.kind() == NetherSettlementLayout.Kind.MARKET_TOWN;
        var residents = UpperVillagePlan.residents(plan);
        h.assertTrue(residents.size() == (small ? 5 : town ? 14 : 8), "Unexpected census in "+plan.kind());
        var beds = new HashSet<BlockPos>();
        var bedBlock = UpperSettlementContent.EMBER_WOOL_BED.get();
        for (var resident : residents) {
            var head = blocks.get(resident.bed());
            h.assertTrue(beds.add(resident.bed()) && head != null && head.is(bedBlock)
                    && head.getValue(BedBlock.PART) == BedPart.HEAD, "Resident missing a private bed at "+resident.bed());
            var foot = blocks.get(resident.bed().relative(head.getValue(BedBlock.FACING).getOpposite()));
            h.assertTrue(foot != null && foot.is(bedBlock) && foot.getValue(BedBlock.PART) == BedPart.FOOT,
                    "Mismatched bed foot in "+plan.kind());
            for (var pos : java.util.List.of(resident.home(), resident.refuge(), resident.meeting(), resident.work()))
                h.assertTrue(blocks.containsKey(pos) && blocks.get(pos).isAir() && !blocks.get(pos.below()).isAir(),
                        "Blocked or unsupported resident destination at "+pos);
        }
        long heads = blocks.values().stream().filter(state -> state.is(bedBlock)
                && state.getValue(BedBlock.PART) == BedPart.HEAD).count();
        h.assertTrue(heads == residents.size() + (small ? 1 : town ? 3 : 2), "Guest beds unavailable in "+plan.kind());
        long farmland = blocks.values().stream().filter(state -> state.is(UpperFarmContent.FARMLAND.get())).count();
        h.assertTrue(farmland == 24 * (small ? 2 : town ? 8 : 4), "Field overlaps another module in "+plan.kind());
    }

    @GameTest(template="brewing_empty",timeoutTicks=1800)
    public static void g14CodecAndFrozenDefaultIsolation(GameTestHelper h) throws Exception {
        var fresh=(NoiseBasedChunkGenerator)NetherPrototypeGameTests.preset(h,new ResourceLocation("forbidden_hex","worldgen/world_preset/dual_layer_nether_g14_v1.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
        var ops=RegistryOps.create(JsonOps.INSTANCE,h.getLevel().registryAccess());
        var decoded=(NoiseBasedChunkGenerator)ChunkGenerator.CODEC.parse(ops,ChunkGenerator.CODEC.encodeStart(ops,fresh).getOrThrow(false,m->{})).getOrThrow(false,m->{});
        h.assertTrue(decoded.stable(NetherWorldgen.G14_SETTINGS) && NetherWorldgen.isLayered(decoded)
                && LowerNetherDecoration.enabled(decoded) && LayeredNetherPatchFeature.supports(decoded),"G14 generator dispatch failed");
        var old=NetherTransitionGameTestsGenerator(h);
        h.assertTrue(old.stable(NetherWorldgen.G11F_SETTINGS),"Default changed before G12/G13 release gate");
        var registry=h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        var s=(T1PassageStructure)registry.get(new ResourceLocation("forbidden_hex","t1_passage_g14"));
        var state=NetherPrototypeGameTests.random(h,20261112,NetherWorldgen.G11F_SETTINGS);
        var ctx=NetherPalaceGameTests.context(h,old,state,new ChunkPos(0,0),b->true);
        h.assertTrue(s.findValidGenerationPoint(ctx).isEmpty(),"New settlement leaked into saved F profile");
        pass(h,"G14 codec/lower-height gates and unchanged default/F opt-out");
    }
    private static NoiseBasedChunkGenerator NetherTransitionGameTestsGenerator(GameTestHelper h) throws Exception {
        return (NoiseBasedChunkGenerator)NetherPrototypeGameTests.preset(h,new ResourceLocation("minecraft","worldgen/world_preset/normal.json"))
                .createWorldDimensions().get(LevelStem.NETHER).orElseThrow().generator();
    }

    @GameTest(template="brewing_empty",timeoutTicks=600)
    public static void g14ExactFootprintAndNoPhantomClearing(GameTestHelper h) {
        var planner = new NetherLandmarkPlanner((x,z)->Double.NaN,(x,z)->0,(x,z)->0,(x,z)->0,(x,z)->150);
        for (int sign : new int[]{-1,1}) for (int extra : new int[]{0,32}) {
            var passage = new T1PassageLayout.Plan(-24,40,95,150,sign,extra);
            var pieces = new java.util.ArrayList<net.minecraft.world.level.levelgen.structure.StructurePiece>();
            pieces.add(new T1PassagePiece(passage));
            var program = new HashMap<BlockPos,BlockState>(new T1PassageLayout(passage).blocks());
            for (var kind : NetherSettlementLayout.Kind.V1_MODULES) {
                var plan = new NetherSettlementLayout.Plan(passage,kind);
                pieces.add(new NetherSettlementPiece(plan));
                program.putAll(new NetherSettlementLayout(plan).blocks());
            }
            var masks = new HashMap<ChunkPos,java.util.List<NetherEcologyReservations.Mask>>();
            for (var pos : program.keySet()) {
                var local = masks.computeIfAbsent(new ChunkPos(pos), cp->NetherEcologyReservations.forPieces(planner,cp,pieces));
                h.assertTrue(local.stream().anyMatch(m->m.contains(pos)),"Program or clearance unprotected "+pos);
                h.assertTrue(local.size()<=256,"Footprint exceeded owner-column bound");
            }
            var occupied = program.keySet().stream().map(p->new BlockPos(p.getX(),0,p.getZ())).collect(java.util.stream.Collectors.toSet());
            int restored = 0;
            for (int z=passage.z()-44;z<=passage.z()+44;z++) for (int x=passage.x()-44;x<=passage.x()+44;x++) {
                if (occupied.contains(new BlockPos(x,0,z))) continue;
                var pos = new BlockPos(x,150,z);
                var local = masks.computeIfAbsent(new ChunkPos(pos), cp->NetherEcologyReservations.forPieces(planner,cp,pieces));
                h.assertTrue(local.stream().noneMatch(m->m.contains(pos)),"Unused yard still reserved "+pos);
                restored++;
            }
            h.assertTrue(restored>5000,"Whole candidate square was not released");
            h.assertTrue(NetherEcologyReservations.forPieces(planner,new ChunkPos(passage.upperExit()),java.util.List.of()).isEmpty(),
                    "Failed candidate retained a phantom clearing");
        }
        // Palace reservations remain independent of whether a passage was accepted.
        var palacePlanner = new NetherLandmarkPlanner((x,z)->0,(x,z)->0,(x,z)->0,(x,z)->0,(x,z)->150);
        var palace = palacePlanner.palace(0,0);
        var pos = new BlockPos((int)palace.core().minX(),150,(int)palace.core().minZ());
        h.assertTrue(NetherEcologyReservations.forPieces(palacePlanner,new ChunkPos(pos),java.util.List.of()).stream().anyMatch(m->m.contains(pos)),
                "Palace protection removed with candidate clearing");
        pass(h,"exact footprint at negative chunk boundaries, both signs/connectors; empty candidates and palace preservation");
    }

    @GameTest(template="brewing_empty",timeoutTicks=600)
    public static void g14GrassRestoredWithoutResourceBudgetIncrease(GameTestHelper h) {
        var planner = new NetherLandmarkPlanner((x,z)->Double.NaN,(x,z)->0,(x,z)->0,(x,z)->0,(x,z)->150);
        var fixture = new NetherVegetationGameTests.Fixture(h,"ashen_meadow");
        var passage = new T1PassageLayout.Plan(fixture.chunk.getMinBlockX(),fixture.chunk.getMinBlockZ(),95,149,1,0);
        var shaft = new T1PassagePiece(passage);
        var program = new T1PassageLayout(passage).blocks();
        program.forEach((p,s)-> { if (new ChunkPos(p).equals(fixture.chunk)) fixture.overrides.put(p,s); });
        var masks = NetherEcologyReservations.forPieces(planner,fixture.chunk,java.util.List.of(shaft));
        fixture.run(false,42,masks);
        long grass = fixture.writes.values().stream().filter(s->s.is(com.example.akaishi.forbidden.nether.vegetation.NetherVegetation.ASH_GRASS.get())).count();
        h.assertTrue(grass>0 && grass<=40,"Natural decorative grass failed to return "+grass);
        h.assertTrue(fixture.writes.keySet().stream().noneMatch(program::containsKey),"Decoration entered structure/route program");
        h.assertTrue(NetherVegetationFeature.DECORATIVE_ATTEMPTS==40 && NetherVegetationFeature.FLOWER_PATCH_CHANCE==4
                && NetherVegetationFeature.FLOWER_PATCH_ATTEMPTS==3,"Resource or decoration budget changed");
        pass(h,"real vegetation entry restores grass while program blocks and resource budgets remain protected");
    }
    private static void pass(GameTestHelper h,String detail) {
        org.slf4j.LoggerFactory.getLogger(NetherSettlementGameTests.class).info("NETHER_G14_GAME_PASS {}",detail); h.succeed();
    }
}
