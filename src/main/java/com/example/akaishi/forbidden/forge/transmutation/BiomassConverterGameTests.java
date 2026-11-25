package com.example.akaishi.forbidden.forge.transmutation;

import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.transmutation.LifeFurnaceRules;
import com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterBlockEntity;
import com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterContent;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Server-side contracts for the 9:1 biomass converter. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class BiomassConverterGameTests {
    private static final BlockPos MACHINE = new BlockPos(7, 3, 7);
    private static final BlockPos ALTAR = new BlockPos(2, 3, 2);

    private BiomassConverterGameTests() { }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void compressesBiomassAndPreservesSource(GameTestHelper helper) {
        BiomassConverterBlockEntity converter = machine(helper);
        ItemStack input = new ItemStack(LifeFurnaceContent.BIOMASS.get(), 9);
        input.getOrCreateTag().putString(LifeFurnaceRules.BIOMASS_ENTITY_TYPE_TAG, "minecraft:zombie");
        converter.setItem(BiomassConverterBlockEntity.INPUT, input);
        SourceAltarBlockEntity altar = fundedAltar(helper, BiomassConverterBlockEntity.SOURCE_ENERGY_HALF_UNITS);

        tick(helper, converter, 1);
        helper.assertTrue(converter.status() == BiomassConverterBlockEntity.STATUS_PROCESSING
                        && converter.getItem(BiomassConverterBlockEntity.INPUT).isEmpty()
                        && altar.energyUnits() == 0, "Converter did not atomically charge the first conversion");
        tick(helper, converter, BiomassConverterBlockEntity.PROCESSING_TICKS);
        ItemStack output = converter.getItem(BiomassConverterBlockEntity.OUTPUT);
        helper.assertTrue(output.is(LifeFurnaceContent.COMPRESSED_BIOMASS.get())
                        && output.getCount() == 1
                        && output.getTag().getString(LifeFurnaceRules.BIOMASS_ENTITY_TYPE_TAG).equals("minecraft:zombie"),
                "Compressed biomass did not preserve the source entity tag");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void compressesCompressedBiomass(GameTestHelper helper) {
        BiomassConverterBlockEntity converter = machine(helper);
        converter.setItem(BiomassConverterBlockEntity.INPUT,
                new ItemStack(LifeFurnaceContent.COMPRESSED_BIOMASS.get(), 9));
        SourceAltarBlockEntity altar = fundedAltar(helper, BiomassConverterBlockEntity.SOURCE_ENERGY_HALF_UNITS);
        tick(helper, converter, BiomassConverterBlockEntity.PROCESSING_TICKS + 1);
        helper.assertTrue(converter.getItem(BiomassConverterBlockEntity.OUTPUT).is(LifeFurnaceContent.ULTIMATE_BIOMASS.get())
                        && altar.energyUnits() == 0, "Compressed biomass did not become ultimate biomass");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void insufficientInputAndEnergyDoNotMutate(GameTestHelper helper) {
        BiomassConverterBlockEntity converter = machine(helper);
        converter.setItem(BiomassConverterBlockEntity.INPUT,
                new ItemStack(LifeFurnaceContent.BIOMASS.get(), 8));
        tick(helper, converter, 1);
        helper.assertTrue(converter.status() == BiomassConverterBlockEntity.STATUS_INVALID_INPUT
                        && converter.getItem(BiomassConverterBlockEntity.INPUT).getCount() == 8,
                "Eight biomass items were accepted");
        converter.setItem(BiomassConverterBlockEntity.INPUT,
                new ItemStack(LifeFurnaceContent.BIOMASS.get(), 9));
        tick(helper, converter, 1);
        helper.assertTrue(converter.status() == BiomassConverterBlockEntity.STATUS_WAITING_ENERGY
                        && converter.getItem(BiomassConverterBlockEntity.INPUT).getCount() == 9,
                "Missing source energy mutated the input");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void blockedOutputDoesNotCharge(GameTestHelper helper) {
        BiomassConverterBlockEntity converter = machine(helper);
        SourceAltarBlockEntity altar = fundedAltar(helper, BiomassConverterBlockEntity.SOURCE_ENERGY_HALF_UNITS * 2L);
        converter.setItem(BiomassConverterBlockEntity.INPUT, new ItemStack(LifeFurnaceContent.BIOMASS.get(), 9));
        tick(helper, converter, BiomassConverterBlockEntity.PROCESSING_TICKS + 1);
        converter.getItem(BiomassConverterBlockEntity.OUTPUT).setCount(64);
        converter.setItem(BiomassConverterBlockEntity.INPUT, new ItemStack(LifeFurnaceContent.BIOMASS.get(), 9));
        tick(helper, converter, 1);
        helper.assertTrue(converter.status() == BiomassConverterBlockEntity.STATUS_OUTPUT_BLOCKED
                        && converter.getItem(BiomassConverterBlockEntity.INPUT).getCount() == 9
                        && altar.energyUnits() == BiomassConverterBlockEntity.SOURCE_ENERGY_HALF_UNITS,
                "Blocked output consumed input or source energy");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    private static BiomassConverterBlockEntity machine(GameTestHelper helper) {
        helper.setBlock(MACHINE, BiomassConverterContent.BLOCK.get());
        BiomassConverterBlockEntity converter = (BiomassConverterBlockEntity) helper.getBlockEntity(MACHINE);
        helper.assertTrue(converter != null, "Biomass converter block entity was not created");
        return converter;
    }

    private static void tick(GameTestHelper helper, BiomassConverterBlockEntity converter, int ticks) {
        for (int i = 0; i < ticks; i++) {
            BiomassConverterBlockEntity.tick(helper.getLevel(), converter.getBlockPos(), converter.getBlockState(), converter);
        }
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
