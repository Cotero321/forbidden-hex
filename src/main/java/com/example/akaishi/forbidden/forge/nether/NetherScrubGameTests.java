package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.scrub.*;
import com.example.akaishi.forbidden.nether.worldgen.NetherScrubFeature;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraftforge.common.ForgeHooks;
import com.example.akaishi.forbidden.nether.groundcover.GroundcoverBlock;
import com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover;
import com.example.akaishi.forbidden.nether.worldgen.NetherEcologyReservations;
import com.example.akaishi.forbidden.nether.worldgen.NetherGroundcoverFeature;
import com.example.akaishi.forbidden.nether.worldgen.NetherLandmarkPlanner;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class NetherScrubGameTests {
    private NetherScrubGameTests() { }

    private static final class Fixture {
        final ChunkPos chunk = new ChunkPos(-3, -5);
        final Map<BlockPos, BlockState> writes = new LinkedHashMap<>(), overrides = new HashMap<>();
        final WorldGenLevel world;
        boolean flooded, wrongHost, foreignHalf, mutateOnFailure, rejectRollback;
        int failAt = -1, calls;

        Fixture(GameTestHelper helper, String upper, String lower) {
            var registry = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
            var high = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("forbidden_hex", "nether/g11e_v1/" + upper)));
            var low = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("forbidden_hex", "nether/g11e_v1/" + lower)));
            var foreign = registry.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                    new ResourceLocation("minecraft", "nether_wastes")));
            var level = helper.getLevel().getServer().getLevel(Level.NETHER);
            InvocationHandler handler = (proxy, method, args) -> {
                String name = method.getName();
                if (name.equals("getBlockState")) {
                    var pos = (BlockPos) args[0]; checkOwner(pos);
                    if (writes.containsKey(pos)) return writes.get(pos);
                    if (overrides.containsKey(pos)) return overrides.get(pos);
                    int y = pos.getY();
                    if (y >= 123 && y <= 127) return Blocks.BEDROCK.defaultBlockState();
                    if (y > 148 || y >= 33 && y < 50) return (flooded ? Blocks.LAVA : Blocks.AIR).defaultBlockState();
                    if (wrongHost) return Blocks.STONE_BRICKS.defaultBlockState();
                    if (y == 148) return switch (upper) {
                        case "ashen_meadow" -> NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState();
                        case "soullight_hollows" -> NetherTerrainBlocks.SOUL_SILT.get().defaultBlockState();
                        case "cinder_hills" -> NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState();
                        default -> NetherTerrainBlocks.OBSIDIAN_SCREE.get().defaultBlockState();
                    };
                    return (lower.equals("sulfur_rifts") ? NetherTerrainBlocks.SULFUR_CRUST : NetherTerrainBlocks.ASH_SOIL).get().defaultBlockState();
                }
                if (name.equals("getFluidState")) return ((WorldGenLevel) proxy).getBlockState((BlockPos) args[0]).getFluidState();
                if (name.equals("getBiome")) {
                    var pos = (BlockPos) args[0]; checkOwner(pos);
                    return foreignHalf && pos.getX() > origin(false).getX() ? foreign : pos.getY() < 128 ? low : high;
                }
                if (name.equals("setBlock")) {
                    var pos = ((BlockPos) args[0]).immutable(); checkOwner(pos);
                    if (pos.getY() < 8 || pos.getY() > 255 || pos.getY() >= 123 && pos.getY() <= 127)
                        throw new AssertionError("G11e layer violation " + pos);
                    if (rejectRollback && ((BlockState)args[1]).isAir() && writes.containsKey(pos)) return false;
                    if (calls++ == failAt) {
                        if (mutateOnFailure) writes.put(pos, (BlockState)args[1]);
                        return false;
                    }
                    writes.put(pos, (BlockState) args[1]); return true;
                }
                if (name.equals("getLevel")) return level;
                if (name.equals("getMinBuildHeight")) return 0;
                if (name.equals("getHeight") && args == null || name.equals("getMaxBuildHeight")) return 256;
                if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args == null ? new Object[0] : args);
                throw new AssertionError("Unexpected G11e fixture operation " + method);
            };
            world = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class}, handler);
        }

        void checkOwner(BlockPos pos) {
            if ((pos.getX() >> 4) != chunk.x || (pos.getZ() >> 4) != chunk.z)
                throw new AssertionError("G11e neighboring chunk access " + pos);
        }
        BlockPos origin(boolean lower) { return new BlockPos(chunk.getMinBlockX() + 8, lower ? 33 : 149, chunk.getMinBlockZ() + 8); }
        int patch(boolean lower, long seed, List<NetherEcologyReservations.Mask> masks) {
            return NetherScrubFeature.placeAt(world, chunk, origin(lower), RandomSource.create(seed), masks, new int[]{128});
        }
        int run(long seed) { return NetherScrubFeature.placeInChunk(world, chunk, RandomSource.create(seed), List.of()); }
    }


    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11eScrubDecorationAndAcquisition(GameTestHelper h) {
        h.assertTrue(NetherScrub.all().size()==4,"Four decorative registrations");
        for(var supplier:NetherScrub.all()) {
            var b=supplier.get();var s=b.defaultBlockState();var item=b.asItem();
            h.assertTrue(b instanceof DecorativeScrubBlock && !(b instanceof BonemealableBlock) && !(b instanceof CropBlock)
                && !s.isRandomlyTicking() && !s.hasBlockEntity() && item.getFoodProperties()==null,"Growth/resource behavior");
            h.assertTrue(s.getCollisionShape(EmptyBlockGetter.INSTANCE,BlockPos.ZERO,CollisionContext.empty()).isEmpty(),"Scrub collision");
            h.assertTrue(ForgeHooks.getBurnTime(new ItemStack(item),RecipeType.SMELTING)==0&&!ComposterBlock.COMPOSTABLES.containsKey(item),"Fuel/compost shortcut");
            var drops=Block.getDrops(s,h.getLevel(),h.absolutePos(BlockPos.ZERO),null);
            h.assertTrue(drops.size()==1&&drops.get(0).is(item)&&drops.get(0).getCount()==1,"Decoration did not drop only itself");
            for(var recipe:h.getLevel().getRecipeManager().getRecipes())
                h.assertTrue(recipe.getIngredients().stream().noneMatch(i->i.test(new ItemStack(item))),"Decorative ingredient gained resource recipe "+recipe.getId());
        }
        var f=new Fixture(h,"ashen_meadow","ash_caverns");
        var s=NetherScrub.ASH_THORN_SHRUB.get().defaultBlockState();
        h.assertTrue(s.canSurvive(f.world,f.origin(false)),"Natural support rejected");
        f.overrides.put(f.origin(false).below(),Blocks.STONE_BRICKS.defaultBlockState());
        h.assertTrue(!s.canSurvive(f.world,f.origin(false)),"Artificial support accepted");
        var root=NetherScrub.WEATHERED_ROOT_REMAINS.get().defaultBlockState();
        for(Direction d:Direction.Plane.HORIZONTAL) h.assertTrue(root.setValue(WeatheredRootBlock.FACING,d).getShape(EmptyBlockGetter.INSTANCE,BlockPos.ZERO).max(Direction.Axis.Y)==.25,"Root rotation shape");
        pass(h,"four no-collision static decorations; actual loot self-only, no recipe ingredient/fuel/compost, root four directions");
    }
    @GameTest(template="brewing_empty",timeoutTicks=600)
    public static void g11eScrubDeterminismBudgetAndHabitats(GameTestHelper h) {
        int total=0,empty=0;java.util.Set<Block> species=new java.util.HashSet<>();
        for(String upper:List.of("ashen_meadow","duskroot_woodland","cinder_hills","soullight_hollows","obsidian_tables"))
          for(String lower:List.of("ash_caverns","rootbound_caves","sulfur_rifts"))
           for(int seed=0;seed<16;seed++) {
            var a=new Fixture(h,upper,lower);var b=new Fixture(h,upper,lower);
            // Supply one sediment patch on rocky upper hosts; bare rock is tested separately.
            for(int z=2;z<14;z++)for(int x=2;x<14;x++) {
                var at=new BlockPos(a.chunk.getMinBlockX()+x,149,a.chunk.getMinBlockZ()+z);
                a.overrides.put(at,NetherGroundcover.THIN_ASH_LAYER.get().defaultBlockState());
                b.overrides.put(at,NetherGroundcover.THIN_ASH_LAYER.get().defaultBlockState());
            }
            long sampleSeed=seed*341873128712L+132897987541L;
            int n=a.run(sampleSeed);h.assertTrue(n==b.run(sampleSeed)&&a.writes.equals(b.writes),"Nondeterministic scrub");
            h.assertTrue(n<=16,"Chunk budget");
            for(boolean low:new boolean[]{false,true})h.assertTrue(a.writes.keySet().stream().filter(p->(p.getY()<128)==low).count()<=8,"Layer budget");
            for(var e:a.writes.entrySet()){h.assertTrue(e.getValue().getBlock() instanceof DecorativeScrubBlock&&e.getValue().canSurvive(a.world,e.getKey()),"Invalid decorative output");species.add(e.getValue().getBlock());}
            total+=n;if(n==0)empty++;
        }
        h.assertTrue(total>100&&empty>0&&species.size()==4,"Missing or blanket ecology "+total+"/"+empty+"/"+species.size());
        pass(h,"240 habitat/seed cases deterministic, <=8/layer, four species, empty chunks retained; blocks="+total);
    }
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11eScrubRejectsProtectedAndUnsuitableSites(GameTestHelper h) {
        for(boolean lower:new boolean[]{false,true}) {
            var a=new Fixture(h,"ashen_meadow","ash_caverns");
            h.assertTrue(a.patch(lower,4,List.of())==1,"Positive sediment control");
            var p=a.origin(lower);
            for(var obstacle:List.of(Blocks.STONE_BRICKS.defaultBlockState(),Blocks.LAVA.defaultBlockState(),NetherGroundcover.DRY_GRASS_TUFT.get().defaultBlockState())) {
                var f=new Fixture(h,"ashen_meadow","ash_caverns");f.overrides.put(p,obstacle);
                h.assertTrue(f.patch(lower,4,List.of())==0&&f.calls==0,"Obstacle replaced");
            }
            var mask=new NetherEcologyReservations.Mask(new NetherLandmarkPlanner.Area(p.getX(),p.getZ(),p.getX()+1,p.getZ()+1),p.getY(),p.getY());
            var f=new Fixture(h,"ashen_meadow","ash_caverns");
            h.assertTrue(f.patch(lower,4,List.of(mask))==0&&f.calls==0,"Mask ignored");
            f=new Fixture(h,"ashen_meadow","ash_caverns");f.foreignHalf=true;
            h.assertTrue(NetherScrubFeature.placeAt(f.world,f.chunk,p.offset(2,0,0),RandomSource.create(0),List.of(),new int[]{128})==0&&f.calls==0,"Foreign biome");
        }
        var bare=new Fixture(h,"obsidian_tables","ash_caverns");
        h.assertTrue(bare.patch(false,0,List.of())==0&&bare.calls==0,"Bare rocky field planted");
        for(int y:new int[]{7,123,124,127,255,256}) {
            var f=new Fixture(h,"ashen_meadow","ash_caverns");
            h.assertTrue(NetherScrubFeature.placeAt(f.world,f.chunk,f.origin(false).atY(y),RandomSource.create(0),List.of(),new int[]{128})==0&&f.calls==0,"Layer violation "+y);
        }
        var f=new Fixture(h,"ashen_meadow","ash_caverns");
        h.assertTrue(NetherScrubFeature.placeAt(f.world,f.chunk,f.origin(false).offset(16,0,0),RandomSource.create(0),List.of(),new int[]{128})==0&&f.calls==0,"Foreign owner");
        pass(h,"obstacle/fluid/mask/biome/owner/divider rejection; bare rock remains bare");
    }
    @GameTest(template="brewing_empty",timeoutTicks=400)
    public static void g11eScrubFailedWriterAndNeighborBudget(GameTestHelper h) {
        for(boolean lower:new boolean[]{false,true}) {
            var f=new Fixture(h,"ashen_meadow","ash_caverns");f.failAt=0;f.mutateOnFailure=true;
            h.assertTrue(f.patch(lower,4,List.of())==0&&f.writes.values().stream().allMatch(BlockState::isAir),"False-after-write left scrub");
            f=new Fixture(h,"ashen_meadow","ash_caverns");f.failAt=0;f.mutateOnFailure=true;f.rejectRollback=true;
            boolean threw=false;try{f.patch(lower,4,List.of());}catch(IllegalStateException ex){threw=ex.getMessage().startsWith("Could not restore rejected G11e scrub");}
            h.assertTrue(threw,"Rollback failure silently accepted");
        }
        var f=new Fixture(h,"obsidian_tables","ash_caverns");int[] budget={128};
        for(int i=0;i<100;i++)NetherScrubFeature.placeAt(f.world,f.chunk,f.origin(false),RandomSource.create(i),List.of(),budget);
        h.assertTrue(budget[0]==0&&f.calls==0,"Neighbor budget or bare-rock exclusion");
        pass(h,"false-after-mutation restored, rollback failure explicit, shared128 neighbor budget exhausted without extra write");
    }
    private static void pass(GameTestHelper h,String message) {com.mojang.logging.LogUtils.getLogger().info("NETHER_G11E_GAME_PASS {}",message);h.succeed();}
}
