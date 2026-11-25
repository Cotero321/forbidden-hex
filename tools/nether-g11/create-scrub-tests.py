from pathlib import Path
root=Path(__file__).resolve().parents[2]/'build/nether-g11e-snapshot-v1'
directory=root/'src/main/java/com/example/akaishi/forbidden/forge/nether'
old=(directory/'NetherGroundcoverGameTests.java').read_text(encoding='utf-8')
prefix=old[:old.index('    @GameTest')]
prefix=prefix.replace('NetherGroundcoverGameTests','NetherScrubGameTests').replace('nether/g11d_v1/','nether/g11e_v1/').replace('G11d','G11e')
prefix=prefix.replace('    private static final class Fixture {','    private static final class Fixture {')
prefix=prefix.replace('NetherGroundcoverFeature.placePatch(world, chunk, origin(lower), RandomSource.create(seed), masks)', 'NetherScrubFeature.placeAt(world, chunk, origin(lower), RandomSource.create(seed), masks, new int[]{128})')
prefix=prefix.replace('NetherGroundcoverFeature.placeInChunk(world, chunk, RandomSource.create(seed), List.of())','NetherScrubFeature.placeInChunk(world, chunk, RandomSource.create(seed), List.of())')
prefix=prefix.replace('import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;', '''import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.scrub.*;
import com.example.akaishi.forbidden.nether.worldgen.NetherScrubFeature;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraftforge.common.ForgeHooks;''')
tests='''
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
            int n=a.run(seed);h.assertTrue(n==b.run(seed)&&a.writes.equals(b.writes),"Nondeterministic scrub");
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
'''
(directory/'NetherScrubGameTests.java').write_text(prefix+tests,encoding='utf-8')
print('Four G11e scrub behavior GameTests staged')
