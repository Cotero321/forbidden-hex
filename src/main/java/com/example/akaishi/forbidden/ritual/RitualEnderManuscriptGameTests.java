package com.example.akaishi.forbidden.ritual;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

import static com.example.akaishi.forbidden.ritual.EnderRituals.*;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class RitualEnderManuscriptGameTests {
    private static final String TEMPLATE = "source_altar_empty", BATCH = "ritual_manuscript";
    private RitualEnderManuscriptGameTests() {}

    @GameTest(template=TEMPLATE,batch=BATCH)
    public static void waystoneRelocationPreservesFrozenGroupAndRejectsReplacement(GameTestHelper h) {
        var level = h.getLevel();
        var actor = FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"waystone-qa"));
        var source = new BlockPos(7,3,7);
        var dest = new BlockPos(19,3,19);
        BlockPos core = h.absolutePos(source), stone = h.absolutePos(dest);
        for (var anchor : java.util.List.of(source,dest)) {
            for (int x=-3;x<=3;x++) for (int z=-3;z<=3;z++) h.setBlock(anchor.offset(x,-1,z),Blocks.STONE);
        }
        h.setBlock(dest,WaystoneContent.STONE.get());
        var stoneEntity = (WaystoneContent.StoneEntity)level.getBlockEntity(stone);
        stoneEntity.owner = actor.getUUID();
        var identity = stoneEntity.identity;
        var target = new WaystoneTarget(level.dimension(),stone,identity,"");
        var credential = target.save();
        credential.putUUID("Owner",actor.getUUID());
        var mark = new ItemStack(WaystoneContent.MARK.get());
        mark.addTagElement("Waystone",credential);
        int[] offset = RitualLayout.PEDESTALS.get(0);
        var pedestal = source.offset(offset[0],0,offset[1]);
        h.setBlock(pedestal,RitualContent.PEDESTAL.get());
        ((RitualPedestalBlockEntity)level.getBlockEntity(h.absolutePos(pedestal))).put(mark);
        var cow = h.spawn(EntityType.COW,source);
        var state = new CompoundTag();
        var ritual = new EnderRituals();
        h.assertTrue(ritual.prepare(level,core,actor,MIGRATE,state)==null,"Single cow and valid mark must quote");
        var late = h.spawn(EntityType.COW,source.east(2));
        Vec3 stayed = late.position();
        h.assertTrue(ritual.apply(level,core,actor,MIGRATE,state)==null,"Frozen batch must move");
        h.assertTrue(cow.distanceToSqr(Vec3.atCenterOf(stone))<14 && stayed.equals(late.position()),"Later entrant travelled or original cow stayed");
        h.setBlock(dest,Blocks.AIR);
        h.setBlock(dest,WaystoneContent.STONE.get());
        h.assertTrue(!target.valid(level),"Replaced stone reused an identity");
        h.assertTrue(ritual.prepare(level,core,actor,WARP,new CompoundTag())!=null,"Stale mark passed");
        h.succeed();
    }

    @GameTest(template=TEMPLATE,batch=BATCH)
    public static void groupPriceAndExcavationSizeUseFrozenInputs(GameTestHelper h) {
        var ritual = new EnderRituals();
        var state = new CompoundTag();
        state.putInt("Count",8);
        state.putInt("Tier",2);
        h.assertTrue(ritual.rate(MIGRATE,state,0,3)==6 && ritual.rate(MIGRATE,state,1,3)==22,"Full far group must cost 420 in total");
        h.assertTrue(ritual.sustainSeconds(GATE,state)==60 && ritual.sustainRate(GATE,state)==8,"Far gate must cost eight per second");
        var actor = FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"excavate-qa"));
        BlockPos core = h.absolutePos(new BlockPos(12,3,12));
        EnderExcavation.prepare(core,actor,state);
        h.assertTrue(state.getInt("Side")==7 && ritual.rate(DIG,state,0,4)==10,"7 cubed requires six additional energy per second");
        actor.setShiftKeyDown(true);
        EnderExcavation.prepare(core,actor,state);
        h.assertTrue(state.getInt("Side")==3 && ritual.rate(DIG,state,0,4)==5,"Sneaking should lock three cubed");
        if (h.getLevel().dimension()!=net.minecraft.world.level.Level.END)
            h.assertTrue(ritual.prepare(h.getLevel(),core,actor,SHULKER,new CompoundTag())!=null,"Shulker summoning must reject another dimension");
        h.succeed();
    }
}
