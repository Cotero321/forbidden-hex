package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.ForbiddenItemTags;
import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.familiar.activation.ActivationInfuserBlock;
import com.example.akaishi.forbidden.familiar.activation.ActivationInfuserBlockEntity;
import com.example.akaishi.forbidden.familiar.activation.ActivationInfuserContent;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Map;

/** Server-side contracts for the material activation infuser. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ActivationInfuserGameTests {
    private static final BlockPos MACHINE = new BlockPos(7, 3, 7);
    private static final BlockPos ALTAR = new BlockPos(2, 3, 2);

    private ActivationInfuserGameTests() { }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void activationConsumesInputsAndWritesTrait(GameTestHelper helper) {
        ActivationInfuserBlockEntity infuser = machine(helper);
        infuser.setItem(ActivationInfuserBlockEntity.MATERIAL, FamiliarMaterialItems.stack("starfallen_iron"));
        infuser.setItem(ActivationInfuserBlockEntity.BIOMASS,
                new ItemStack(LifeFurnaceContent.BIOMASS.get(), 8));
        SourceAltarBlockEntity altar = fundedAltar(helper, ActivationInfuserBlockEntity.SOURCE_ENERGY_HALF_UNITS);

        tick(helper, infuser, 1);
        helper.assertTrue(infuser.status() == ActivationInfuserBlockEntity.PROCESSING,
                "Activation did not enter processing");
        helper.assertTrue(infuser.getItem(ActivationInfuserBlockEntity.MATERIAL).isEmpty()
                        && infuser.getItem(ActivationInfuserBlockEntity.BIOMASS).isEmpty()
                        && altar.energyUnits() == 0,
                "Activation did not atomically consume material, biomass and source energy");
        tick(helper, infuser, ActivationInfuserBlockEntity.PROCESSING_TICKS);

        ItemStack output = infuser.getItem(ActivationInfuserBlockEntity.OUTPUT);
        helper.assertTrue(FamiliarMaterialItems.isActivated(output)
                        && output.getTag().getString(FamiliarMaterialItems.ACTIVATION_TRAIT_TAG)
                        .equals("activated:starfallen_iron"),
                "Completed activation did not preserve the active trait");
        helper.assertTrue(output.is(ForbiddenItemTags.MATERIAL_ACTIVATABLE),
                "Activated output lost its base material classification");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void insufficientResourcesDoNotMutateInputs(GameTestHelper helper) {
        ActivationInfuserBlockEntity infuser = machine(helper);
        infuser.setItem(ActivationInfuserBlockEntity.MATERIAL, FamiliarMaterialItems.stack("starfallen_iron"));
        infuser.setItem(ActivationInfuserBlockEntity.BIOMASS,
                new ItemStack(LifeFurnaceContent.BIOMASS.get(), 7));

        tick(helper, infuser, 1);
        helper.assertTrue(infuser.status() == ActivationInfuserBlockEntity.INVALID
                        && infuser.getItem(ActivationInfuserBlockEntity.MATERIAL).getCount() == 1
                        && infuser.getItem(ActivationInfuserBlockEntity.BIOMASS).getCount() == 7
                        , "Insufficient biomass changed an input");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void activatedAndAuxiliaryMaterialsAreRejected(GameTestHelper helper) {
        ActivationInfuserBlockEntity infuser = machine(helper);
        ItemStack active = FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack("starfallen_iron"));
        ItemStack auxiliary = FamiliarMaterialItems.stack("dream_crystal");
        helper.assertTrue(!FamiliarMaterialItems.isActivatable(active)
                        && !FamiliarMaterialItems.isActivatable(auxiliary),
                "Already active or registered auxiliary material had the wrong activation state");
        helper.assertTrue(!infuser.canPlaceItem(ActivationInfuserBlockEntity.MATERIAL, active)
                        && !infuser.canPlaceItem(ActivationInfuserBlockEntity.MATERIAL, auxiliary),
                "Infuser had the wrong eligibility for active or auxiliary material");
        infuser.setItem(ActivationInfuserBlockEntity.MATERIAL, active);
        helper.assertTrue(infuser.getItem(ActivationInfuserBlockEntity.MATERIAL).isEmpty(),
                "Rejected material entered the machine inventory");
        infuser.setItem(ActivationInfuserBlockEntity.MATERIAL, auxiliary);
        helper.assertTrue(infuser.getItem(ActivationInfuserBlockEntity.MATERIAL).isEmpty(),
                "Auxiliary material entered the activation machine inventory");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void allMetalActivationBandsMatchRedAlchemyContract(GameTestHelper helper) {
        Map<String, Integer> expected = Map.ofEntries(
                Map.entry("starfallen_iron", 8), Map.entry("molten_steel", 8),
                Map.entry("shadow_iron", 8), Map.entry("flawless_silver", 8),
                Map.entry("polar_silver", 16), Map.entry("moonshadow_silver", 16),
                Map.entry("storm_copper", 16), Map.entry("corroded_copper", 16),
                Map.entry("aurum", 32), Map.entry("sinking_lead", 32),
                Map.entry("fool_gold_block", 32), Map.entry("blood_iron", 32),
                Map.entry("star_mithril", 64), Map.entry("conductive_alloy", 64),
                Map.entry("source_superconducting_gold", 64));
        for (Map.Entry<String, Integer> entry : expected.entrySet()) {
            ItemStack input = FamiliarMaterialItems.stack(entry.getKey());
            helper.assertTrue(FamiliarMaterialItems.isActivatable(input)
                            && FamiliarMaterialItems.activationBiomassCost(input) == entry.getValue(),
                    "Metal activation contract mismatch for " + entry.getKey());
            ItemStack activated = FamiliarMaterialItems.activatedCopy(input);
            helper.assertTrue(!activated.isEmpty() && FamiliarMaterialItems.isActivated(activated)
                            && !FamiliarMaterialItems.isActivatable(activated),
                    "Activated metal could be activated again: " + entry.getKey());
        }
        ItemStack sageAlloy = FamiliarMaterialItems.stack("sage_alloy");
        helper.assertTrue(!FamiliarMaterialItems.isActivatable(sageAlloy)
                        && FamiliarMaterialItems.activationBiomassCost(sageAlloy) == 0,
                "Sage alloy must remain outside the activation recipe family");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void blockedOutputDoesNotChargeResources(GameTestHelper helper) {
        ActivationInfuserBlockEntity infuser = machine(helper);
        ItemStack input = FamiliarMaterialItems.stack("starfallen_iron");
        infuser.setItem(ActivationInfuserBlockEntity.MATERIAL, input);
        infuser.setItem(ActivationInfuserBlockEntity.BIOMASS,
                new ItemStack(LifeFurnaceContent.BIOMASS.get(), 8));
        SourceAltarBlockEntity altar = fundedAltar(helper, ActivationInfuserBlockEntity.SOURCE_ENERGY_HALF_UNITS * 2L);

        tick(helper, infuser, ActivationInfuserBlockEntity.PROCESSING_TICKS + 1);
        helper.assertTrue(!infuser.getItem(ActivationInfuserBlockEntity.OUTPUT).isEmpty()
                        && altar.energyUnits() == ActivationInfuserBlockEntity.SOURCE_ENERGY_HALF_UNITS,
                "Fixture activation did not leave a full output slot and one charge");
        infuser.setItem(ActivationInfuserBlockEntity.MATERIAL, FamiliarMaterialItems.stack("flawless_silver"));
        infuser.setItem(ActivationInfuserBlockEntity.BIOMASS,
                new ItemStack(LifeFurnaceContent.BIOMASS.get(), 8));

        tick(helper, infuser, 1);
        helper.assertTrue(infuser.status() == ActivationInfuserBlockEntity.OUTPUT_BLOCKED
                        && infuser.getItem(ActivationInfuserBlockEntity.MATERIAL).getCount() == 1
                        && infuser.getItem(ActivationInfuserBlockEntity.BIOMASS).getCount() == 8
                        && altar.energyUnits() == ActivationInfuserBlockEntity.SOURCE_ENERGY_HALF_UNITS,
                "Blocked output changed inputs or charged source energy");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    private static ActivationInfuserBlockEntity machine(GameTestHelper helper) {
        helper.setBlock(MACHINE, ActivationInfuserContent.BLOCK.get());
        ActivationInfuserBlockEntity infuser = (ActivationInfuserBlockEntity) helper.getBlockEntity(MACHINE);
        helper.assertTrue(infuser != null, "Activation infuser block entity was not created");
        return infuser;
    }

    private static void tick(GameTestHelper helper, ActivationInfuserBlockEntity infuser, int ticks) {
        for (int i = 0; i < ticks; i++) {
            ActivationInfuserBlockEntity.tick(helper.getLevel(), infuser.getBlockPos(),
                    infuser.getBlockState(), infuser);
        }
    }

    private static SourceAltarBlockEntity fundedAltar(GameTestHelper helper, long energy) {
        for (int i = 0; i < 6; i++) {
            helper.setBlock(ALTAR.offset(i % 3, 0, i / 3), SourceAltarContent.SOURCE_ALTAR.get());
        }
        // The infuser charge is 2,000 half-units; provide a deterministic altar
        // capacity without depending on whatever blocks happen to be in a template.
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
        helper.assertTrue(altar.isOperational() && altar.energyUnits() == energy,
                "Source altar fixture was not scan-ready: operational=" + altar.isOperational()
                        + ", energy=" + altar.energyUnits() + ", requested=" + energy
                        + ", snapshot=" + altar.snapshot());
        SourceEnergyNetwork.add(helper.getLevel(), absolute);
        return altar;
    }
}
