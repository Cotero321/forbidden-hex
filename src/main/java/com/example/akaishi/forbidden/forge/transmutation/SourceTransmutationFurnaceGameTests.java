package com.example.akaishi.forbidden.forge.transmutation;

import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.brewing.BrewingFumeItem;
import com.example.akaishi.forbidden.brewing.BrewingFumes;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.item.RedMaterialItems;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceBlock;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceBlockEntity;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class SourceTransmutationFurnaceGameTests {
    private static final BlockPos MACHINE = new BlockPos(7, 3, 7);
    private static final BlockPos ALTAR = new BlockPos(2, 3, 2);

    private SourceTransmutationFurnaceGameTests() { }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void philosopherStoneRecipeUsesNineInputs(GameTestHelper helper) {
        SourceTransmutationFurnaceBlockEntity furnace = machine(helper);
        String[] ids = {"transmutation_core", "ash_crystal", "source_energy_crystal", "dream_crystal",
                "alchemical_white_salt", "starlight_stone", "antimagic_crystal", "moon_salt", "red_material"};
        for (int i = 0; i < ids.length; i++) furnace.setItem(i, redInput(ids[i]));
        SourceAltarBlockEntity underfunded = fundedAltar(helper, 1499);
        tick(helper, furnace, 1);
        helper.assertTrue(furnace.status() == SourceTransmutationFurnaceBlockEntity.STATUS_WAITING_ENERGY
                        && furnace.costHalfUnits() == 1500 && furnace.duration() == 60
                        && !furnace.getItem(0).isEmpty() && !furnace.getItem(8).isEmpty() && underfunded.energyUnits() == 1499,
                "A high cost recipe must show its limits and wait without downgrading or consuming inputs");
        SourceAltarBlockEntity altar = fundedAltar(helper, 1500);
        tick(helper, furnace, 1);
        helper.assertTrue(furnace.status() == SourceTransmutationFurnaceBlockEntity.STATUS_PROCESSING
                        && furnace.getItem(0).isEmpty() && furnace.getItem(8).isEmpty()
                        && altar.energyUnits() == 0, "Nine-input recipe did not charge atomically");
        tick(helper, furnace, 59);
        furnace.load(furnace.saveWithoutMetadata());
        helper.assertTrue(furnace.costHalfUnits() == 1500 && furnace.progress() == 59 && furnace.duration() == 60
                        && furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).isEmpty(),
                "Pending recipe did not retain its paid cost and exact progress on reload");
        tick(helper, furnace, 1);
        helper.assertTrue(furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).is(
                        SourceAltarContent.item("philosophers_stone")) && altar.energyUnits() == 0,
                "Philosopher's stone was not produced after reload, or the paid cost was charged again");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void philosopherStoneCatalystIsNotConsumed(GameTestHelper helper) {
        SourceTransmutationFurnaceBlockEntity furnace = machine(helper);
        furnace.setItem(SourceTransmutationFurnaceBlockEntity.INPUT,
                FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack("aurum")));
        furnace.setItem(1,
                new ItemStack(SourceAltarContent.item("philosophers_stone")));
        SourceAltarBlockEntity altar = fundedAltar(helper, 500);
        tick(helper, furnace, 1);
        helper.assertTrue(furnace.status() == SourceTransmutationFurnaceBlockEntity.STATUS_PROCESSING,
                "Philosopher's stone did not accept a valid generic conversion input");
        helper.assertTrue(furnace.getItem(1).getCount() == 1,
                "Catalyst changed before a valid recipe");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void sageAlloyKeepsCatalyst(GameTestHelper helper) {
        SourceTransmutationFurnaceBlockEntity furnace = machine(helper);
        String[] ids = {"aurum", "sinking_lead", "fool_gold_block", "blood_iron", "star_mithril",
                "source_superconducting_gold", "conductive_alloy", "red_material"};
        for (int i = 0; i < ids.length; i++) {
            ItemStack stack = i == ids.length - 1 ? redInput(ids[i])
                    : FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack(ids[i]));
            furnace.setItem(i, stack);
        }
        furnace.setItem(ids.length,
                new ItemStack(SourceAltarContent.item("philosophers_stone")));
        SourceAltarBlockEntity altar = fundedAltar(helper, 1500);
        tick(helper, furnace, 1);
        tick(helper, furnace, 60);
        helper.assertTrue(furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).is(
                        FamiliarMaterialItems.item("sage_alloy").get())
                        && furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).getCount() == 4
                        && furnace.getItem(ids.length).getCount() == 1,
                "Sage alloy recipe consumed the philosopher's stone or produced the wrong output");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void sageBrocadeKeepsCatalyst(GameTestHelper helper) {
        SourceTransmutationFurnaceBlockEntity furnace = machine(helper);
        String[] ids = {"source_superconducting_fabric", "source_weave", "source_silk", "dream_gauze",
                "frost_spun_silk", "flourishing_brocade", "soul_binding_band", "red_material"};
        for (int i = 0; i < ids.length; i++) furnace.setItem(i, i == ids.length - 1
                ? redInput(ids[i]) : FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack(ids[i])));
        furnace.setItem(ids.length, new ItemStack(SourceAltarContent.item("philosophers_stone")));
        SourceAltarBlockEntity altar = fundedAltar(helper, 1500);
        tick(helper, furnace, 1);
        tick(helper, furnace, 60);
        helper.assertTrue(furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).is(
                        FamiliarMaterialItems.item("sage_brocade").get())
                        && furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).getCount() == 4
                        && furnace.getItem(ids.length).getCount() == 1,
                "Sage brocade recipe consumed the philosopher's stone or produced the wrong output");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void sageHideKeepsCatalyst(GameTestHelper helper) {
        SourceTransmutationFurnaceBlockEntity furnace = machine(helper);
        String[] ids = {"glow_hide", "bone_leather", "thunder_beast_hide", "pure_dragon_hide", "dream_skin",
                "strong_acid_soft_hide", "star_dragon_hide", "red_material"};
        for (int i = 0; i < ids.length; i++) furnace.setItem(i, i == ids.length - 1
                ? redInput(ids[i]) : FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack(ids[i])));
        furnace.setItem(ids.length, new ItemStack(SourceAltarContent.item("philosophers_stone")));
        SourceAltarBlockEntity altar = fundedAltar(helper, 1500);
        tick(helper, furnace, 1);
        tick(helper, furnace, 60);
        helper.assertTrue(furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).is(
                        FamiliarMaterialItems.item("sage_hide").get())
                        && furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).getCount() == 4
                        && furnace.getItem(ids.length).getCount() == 1,
                "Sage hide recipe consumed the philosopher's stone or produced the wrong output");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void philosopherStoneConvertsOneGenericItem(GameTestHelper helper) {
        SourceTransmutationFurnaceBlockEntity furnace = machine(helper);
        furnace.setItem(0, new ItemStack(Items.DIAMOND));
        furnace.setItem(1, new ItemStack(SourceAltarContent.item("philosophers_stone")));
        SourceAltarBlockEntity altar = fundedAltar(helper, 500);
        tick(helper, furnace, 1);
        helper.assertTrue(furnace.costHalfUnits() == 500 && furnace.duration() == 20 && altar.energyUnits() == 0,
                "Generic conversion did not apply its fixed cost and time");
        tick(helper, furnace, 20);
        helper.assertTrue(furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).is(Items.RAW_GOLD)
                        && furnace.getItem(1).getCount() == 1,
                "Generic philosopher's stone conversion did not preserve the catalyst");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void leatherExpansionMatchesExactFumeNbt(GameTestHelper helper) {
        SourceTransmutationFurnaceBlockEntity furnace = machine(helper);
        furnace.setItem(0, new ItemStack(Items.LEATHER));
        furnace.setItem(1, BrewingFumeItem.create(BrewingFumes.EARTH_BREATH));
        tick(helper, furnace, 1);
        helper.assertTrue(furnace.status() == SourceTransmutationFurnaceBlockEntity.STATUS_INVALID_INPUT,
                "Leather expansion accepted the wrong fume kind");
        furnace.clearContent();
        furnace.setItem(0, new ItemStack(Items.LEATHER));
        furnace.setItem(1, BrewingFumeItem.create(BrewingFumes.GLOOM_BREATH));
        SourceAltarBlockEntity altar = fundedAltar(helper, 1000);
        tick(helper, furnace, 1);
        helper.assertTrue(furnace.costHalfUnits() == 1000 && furnace.duration() == 40 && altar.energyUnits() == 0,
                "Material transmutation did not apply its fixed cost and time");
        tick(helper, furnace, 40);
        helper.assertTrue(furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).is(
                        FamiliarMaterialItems.item("shadow_beast_hide").get()),
                "Leather plus gloom breath did not produce shadow beast hide");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void soulAndVoidTextileExpansionsUseAuxiliaryMaterials(GameTestHelper helper) {
        SourceTransmutationFurnaceBlockEntity furnace = machine(helper);
        furnace.setItem(0, FamiliarMaterialItems.stack("windwhisper_thread"));
        furnace.setItem(1, FamiliarMaterialItems.stack("soul_bone_block"));
        SourceAltarBlockEntity altar = fundedAltar(helper, 2000);
        tick(helper, furnace, 1);
        tick(helper, furnace, 40);
        helper.assertTrue(furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).is(
                        FamiliarMaterialItems.item("soul_binding_band").get()),
                "Windwhisper thread plus soul bone did not produce soul binding band");

        furnace.clearContent();
        furnace.setItem(0, FamiliarMaterialItems.stack("windwhisper_thread"));
        furnace.setItem(1, FamiliarMaterialItems.stack("void_obsidian"));
        tick(helper, furnace, 1);
        tick(helper, furnace, 40);
        helper.assertTrue(furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).is(
                        FamiliarMaterialItems.item("void_fine_silk").get()),
                "Windwhisper thread plus void obsidian did not produce void fine silk");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void activatedMaterialCannotSatisfyOrdinaryComposite(GameTestHelper helper) {
        SourceTransmutationFurnaceBlockEntity furnace = machine(helper);
        furnace.setItem(0, FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack("moonlight_brocade")));
        furnace.setItem(1, FamiliarMaterialItems.stack("aurum"));
        furnace.setItem(2, FamiliarMaterialItems.stack("alchemical_white_salt"));
        tick(helper, furnace, 1);
        helper.assertTrue(furnace.status() == SourceTransmutationFurnaceBlockEntity.STATUS_INVALID_INPUT
                        && furnace.getItem(0).getCount() == 1,
                "Activated material incorrectly satisfied an ordinary textile composite");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void removedManualTierLoadsOldBlockAndPaidBatch(GameTestHelper helper) {
        var furnace = machine(helper);
        var state = NbtUtils.writeBlockState(furnace.getBlockState()
                .setValue(SourceTransmutationFurnaceBlock.FACING, Direction.WEST)
                .setValue(SourceTransmutationFurnaceBlock.WORKING, true));
        state.getCompound("Properties").putString("tier", "1");
        var restored = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), state);
        helper.assertTrue(restored.getBlock() == SourceTransmutationFurnaceContent.BLOCK.get()
                        && restored.getValue(SourceTransmutationFurnaceBlock.FACING) == Direction.WEST
                        && restored.getValue(SourceTransmutationFurnaceBlock.WORKING)
                        && restored.getBlock().getStateDefinition().getProperty("tier") == null,
                "Older blockstate failed to retain orientation and light after removing its tier");

        var saved = furnace.saveWithoutMetadata();
        saved.putInt("Tier", 1);
        saved.putInt("Progress", 39);
        saved.putInt("Duration", 40);
        saved.putInt("Status", SourceTransmutationFurnaceBlockEntity.STATUS_PROCESSING);
        saved.put("PendingOutput", new ItemStack(Items.RAW_GOLD).save(new CompoundTag()));
        furnace.load(saved);
        helper.assertTrue(furnace.costHalfUnits() == 1000 && furnace.progress() == 39 && furnace.duration() == 40,
                "An old pending batch lost its original paid cost or duration");
        tick(helper, furnace, 1);
        helper.assertTrue(furnace.getItem(SourceTransmutationFurnaceBlockEntity.OUTPUT).is(Items.RAW_GOLD)
                        && furnace.costHalfUnits() == 0 && !furnace.saveWithoutMetadata().contains("Tier"),
                "An old paid batch failed to finish without a source altar or wrote the obsolete tier");
        helper.succeed();
    }

    private static ItemStack redInput(String id) {
        if (id.equals("dream_crystal") || id.equals("alchemical_white_salt") || id.equals("antimagic_crystal")) {
            return FamiliarMaterialItems.stack(id);
        }
        if (id.equals("moon_salt")) return new ItemStack(com.example.akaishi.forbidden.alchemy.AlchemyMaterials.item(id));
        return new ItemStack(RedMaterialItems.item(id).get());
    }

    private static SourceTransmutationFurnaceBlockEntity machine(GameTestHelper helper) {
        helper.setBlock(MACHINE, SourceTransmutationFurnaceContent.BLOCK.get());
        SourceTransmutationFurnaceBlockEntity furnace = (SourceTransmutationFurnaceBlockEntity) helper.getBlockEntity(MACHINE);
        helper.assertTrue(furnace != null, "Source transmutation furnace block entity was not created");
        return furnace;
    }

    private static void tick(GameTestHelper helper, SourceTransmutationFurnaceBlockEntity furnace, int ticks) {
        for (int i = 0; i < ticks; i++) SourceTransmutationFurnaceBlockEntity.tick(
                helper.getLevel(), furnace.getBlockPos(), furnace.getBlockState(), furnace);
    }

    private static SourceAltarBlockEntity fundedAltar(GameTestHelper helper, long energy) {
        for (int i = 0; i < 6; i++) helper.setBlock(ALTAR.offset(i % 3, 0, i / 3), SourceAltarContent.SOURCE_ALTAR.get());
        helper.setBlock(ALTAR.above(), Blocks.DRAGON_EGG);
        helper.setBlock(ALTAR.offset(1, 1, 0), Blocks.DRAGON_HEAD);
        helper.setBlock(ALTAR.offset(2, 1, 0), Blocks.WITHER_SKELETON_SKULL);
        BlockPos absolute = helper.absolutePos(ALTAR);
        SourceAltarStructure.refresh(helper.getLevel(), absolute);
        SourceAltarBlockEntity altar = (SourceAltarBlockEntity) helper.getLevel().getBlockEntity(absolute);
        helper.assertTrue(altar != null && altar.isMaster(), "Source altar fixture did not form");
        for (int i = 0; i < 8192 && !altar.isOperational(); i++) altar.scanStep(8192);
        CompoundTag saved = altar.saveWithoutMetadata();
        saved.putLong("SourceEnergyHalfUnits", energy);
        altar.load(saved);
        for (int i = 0; i < 8192 && !altar.isOperational(); i++) altar.scanStep(8192);
        helper.assertTrue(altar.isOperational() && altar.energyUnits() == energy, "Source altar fixture was not scan-ready");
        SourceEnergyNetwork.add(helper.getLevel(), absolute);
        return altar;
    }
}
