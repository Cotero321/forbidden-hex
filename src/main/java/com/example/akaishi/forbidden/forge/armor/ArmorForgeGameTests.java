package com.example.akaishi.forbidden.forge.armor;

import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.armor.ArmorForgeBlockEntity;
import com.example.akaishi.forbidden.armor.ArmorForgeContent;
import com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout;
import com.example.akaishi.forbidden.armor.ArmorPart;
import com.example.akaishi.forbidden.armor.ArmorStyle;
import com.example.akaishi.forbidden.armor.ArmorTemplateItems;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Server-side regression for exact armor material deduction. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ArmorForgeGameTests {
    private static final BlockPos MACHINE = new BlockPos(7, 3, 7);
    private static final BlockPos ALTAR = new BlockPos(2, 3, 2);

    private ArmorForgeGameTests() { }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void lightChestConsumesOnlyRequiredMaterialCounts(GameTestHelper helper) {
        helper.setBlock(MACHINE, ArmorForgeContent.BLOCK.get());
        ArmorForgeBlockEntity forge = (ArmorForgeBlockEntity) helper.getBlockEntity(MACHINE);
        helper.assertTrue(forge != null, "Armor forge block entity was not created");
        forge.setItem(ArmorForgeSlotLayout.TEMPLATE, ArmorTemplateItems.stack(ArmorStyle.LIGHT, ArmorPart.CHEST));
        forge.setItem(ArmorForgeSlotLayout.METAL, FamiliarMaterialItems.stack("starfallen_iron").copyWithCount(5));
        forge.setItem(ArmorForgeSlotLayout.LEATHER, FamiliarMaterialItems.stack("hardened_leather").copyWithCount(3));
        forge.setItem(ArmorForgeSlotLayout.THREAD, FamiliarMaterialItems.stack("windwhisper_thread").copyWithCount(2));
        forge.setItem(ArmorForgeSlotLayout.SILK, FamiliarMaterialItems.stack("moonlight_brocade").copyWithCount(4));
        SourceAltarBlockEntity altar = fundedAltar(helper, 4000L);

        ArmorForgeBlockEntity.tick(helper.getLevel(), MACHINE, forge.getBlockState(), forge);
        helper.assertTrue(forge.status() == ArmorForgeBlockEntity.STATUS_PROCESSING,
                "Armor forge did not enter processing");
        helper.assertTrue(forge.getItem(ArmorForgeSlotLayout.TEMPLATE).isEmpty()
                        && forge.getItem(ArmorForgeSlotLayout.METAL).getCount() == 3
                        && forge.getItem(ArmorForgeSlotLayout.LEATHER).getCount() == 2
                        && forge.getItem(ArmorForgeSlotLayout.THREAD).getCount() == 1
                        && forge.getItem(ArmorForgeSlotLayout.SILK).getCount() == 3
                        && altar.energyUnits() == 0,
                "Armor forge did not deduct exact required counts");
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    private static SourceAltarBlockEntity fundedAltar(GameTestHelper helper, long energy) {
        for (int i = 0; i < 6; i++) {
            helper.setBlock(ALTAR.offset(i % 3, 0, i / 3), SourceAltarContent.SOURCE_ALTAR.get());
        }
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
                "Source altar fixture was not scan-ready");
        SourceEnergyNetwork.add(helper.getLevel(), absolute);
        return altar;
    }
}
