package com.example.akaishi.forbidden.forge.armor;

import com.example.akaishi.forbidden.armor.ArmorMaterialStats;
import com.example.akaishi.forbidden.armor.ArmorPart;
import com.example.akaishi.forbidden.armor.ArmorStyle;
import com.example.akaishi.forbidden.armor.ForgedArmorItem;
import com.example.akaishi.forbidden.armor.ArmorForgeBlockEntity;
import com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Regression checks for the server-owned material-to-armor stat conversion. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ArmorMaterialStatsGameTests {
    private ArmorMaterialStatsGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void materialContributionAndPartScaling(GameTestHelper helper) {
        ItemStack chest = forged(ArmorStyle.LIGHT, ArmorPart.CHEST);
        ArmorMaterialStats.Computed chestStats = ArmorMaterialStats.compute(ArmorStyle.LIGHT, ArmorPart.CHEST, chest);
        // Light armor seals two metal components and one leather component: (3 + 3 + 2) * 0.5.
        near(helper, chestStats.armor(), 4D, "chest armor contribution");
        near(helper, chestStats.magicResistance(), 0.05D, "light chest magic resistance");
        near(helper, chestStats.movementMultiplier(), 0.006D, "chest movement contribution");

        ItemStack helmet = forged(ArmorStyle.LIGHT, ArmorPart.HELMET);
        ArmorMaterialStats.Computed helmetStats = ArmorMaterialStats.compute(ArmorStyle.LIGHT, ArmorPart.HELMET, helmet);
        near(helper, helmetStats.armor(), 1.5D, "helmet part scaling");
        near(helper, helmetStats.magicResistance(), 0.01875D, "helmet magic part scaling");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void styleBaseAndUnknownNbtAreControlled(GameTestHelper helper) {
        ItemStack robe = forged(ArmorStyle.ROBE, ArmorPart.CHEST);
        ArmorMaterialStats.Computed robeStats = ArmorMaterialStats.compute(ArmorStyle.ROBE, ArmorPart.CHEST, robe);
        near(helper, robeStats.magicResistance(), 0.08D, "robe style plus leather");
        near(helper, robeStats.spellPower(), 0.24D, "robe style plus silk");

        ItemStack forged = new ItemStack(com.example.akaishi.forbidden.armor.ArmorForgeContent
                .armor(ArmorStyle.LIGHT, ArmorPart.CHEST).get());
        forged.getOrCreateTag().putString(ForgedArmorItem.METAL, "minecraft:diamond");
        forged.getOrCreateTag().putString(ForgedArmorItem.LEATHER, "forbidden_hex:unknown_material");
        ArmorMaterialStats.Computed unknown = ArmorMaterialStats.compute(ArmorStyle.LIGHT, ArmorPart.CHEST, forged);
        near(helper, unknown.armor(), 0D, "unknown materials do not grant armor");
        near(helper, unknown.magicResistance(), 0.04D, "only style base remains");

        ItemStack legacy = new ItemStack(com.example.akaishi.forbidden.armor.ArmorForgeContent
                .armor(ArmorStyle.LIGHT, ArmorPart.CHEST).get());
        CompoundTag legacyTag = legacy.getOrCreateTag();
        legacyTag.putInt(ForgedArmorItem.DATA_VERSION, 1);
        legacyTag.putString(ForgedArmorItem.METAL, "forbidden_hex:starfallen_iron");
        legacyTag.putString(ForgedArmorItem.LEATHER, "forbidden_hex:hardened_leather");
        legacyTag.putString(ForgedArmorItem.THREAD, "forbidden_hex:windwhisper_thread");
        legacyTag.putString(ForgedArmorItem.SILK, "forbidden_hex:moonlight_brocade");
        ArmorMaterialStats.Computed legacyStats = ArmorMaterialStats.compute(ArmorStyle.LIGHT, ArmorPart.CHEST, legacy);
        near(helper, legacyStats.armor(), 2.5D, "legacy armor keeps one contribution per category");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void heavyArmorDoesNotSealUnusedSilk(GameTestHelper helper) {
        ItemStack output = new ItemStack(com.example.akaishi.forbidden.armor.ArmorForgeContent
                .armor(ArmorStyle.HEAVY, ArmorPart.CHEST).get());
        ForgedArmorItem.writeData(output, ArmorStyle.HEAVY, ArmorPart.CHEST, ItemStack.EMPTY,
                FamiliarMaterialItems.stack("starfallen_iron"),
                FamiliarMaterialItems.stack("hardened_leather"),
                FamiliarMaterialItems.stack("windwhisper_thread"),
                FamiliarMaterialItems.stack("moonlight_brocade"));
        helper.assertTrue(output.getTag().getString(ForgedArmorItem.SILK).isEmpty()
                        && !output.getTag().getBoolean(ForgedArmorItem.SILK_ACTIVATED),
                "Heavy armor sealed an unused silk input");
        helper.assertTrue(output.getTag().getInt(ForgedArmorItem.DATA_VERSION) == 2
                        && output.getTag().getList(ForgedArmorItem.COMPONENTS, CompoundTag.TAG_COMPOUND).size() == 5,
                "Heavy armor did not write one component per used material slot");
        output.getOrCreateTag().putString(ForgedArmorItem.SILK, "forbidden_hex:moonlight_brocade");
        ArmorMaterialStats.Computed stats = ArmorMaterialStats.compute(ArmorStyle.HEAVY, ArmorPart.CHEST, output);
        near(helper, stats.spellPower(), -0.05D, "heavy armor keeps its base spell penalty");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void componentNbtIsBoundedToStylePartAndSingleMaterial(GameTestHelper helper) {
        ItemStack output = new ItemStack(com.example.akaishi.forbidden.armor.ArmorForgeContent
                .armor(ArmorStyle.LIGHT, ArmorPart.CHEST).get());
        ForgedArmorItem.writeData(output, ArmorStyle.LIGHT, ArmorPart.CHEST, ItemStack.EMPTY,
                FamiliarMaterialItems.stack("starfallen_iron"), FamiliarMaterialItems.stack("hardened_leather"),
                FamiliarMaterialItems.stack("windwhisper_thread"), FamiliarMaterialItems.stack("moonlight_brocade"));
        CompoundTag tag = output.getOrCreateTag();
        net.minecraft.nbt.ListTag components = tag.getList(ForgedArmorItem.COMPONENTS, CompoundTag.TAG_COMPOUND);
        CompoundTag forgedExtra = new CompoundTag();
        forgedExtra.putString(ForgedArmorItem.COMPONENT_TYPE, "metal");
        forgedExtra.putString(ForgedArmorItem.COMPONENT_PART, "helmet");
        forgedExtra.putString(ForgedArmorItem.COMPONENT_MATERIAL, "forbidden_hex:star_mithril");
        components.add(forgedExtra);
        CompoundTag mixed = new CompoundTag();
        mixed.putString(ForgedArmorItem.COMPONENT_TYPE, "metal");
        mixed.putString(ForgedArmorItem.COMPONENT_PART, "chest");
        mixed.putString(ForgedArmorItem.COMPONENT_MATERIAL, "forbidden_hex:star_mithril");
        components.add(mixed);
        ArmorMaterialStats.Computed stats = ArmorMaterialStats.compute(ArmorStyle.LIGHT, ArmorPart.CHEST, output);
        near(helper, stats.armor(), 4D, "invalid component entries changed armor");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void activatedMaterialSurvivesArmorCraftingAndUsesArchiveContribution(GameTestHelper helper) {
        helper.setBlock(new net.minecraft.core.BlockPos(2, 2, 2),
                com.example.akaishi.forbidden.armor.ArmorForgeContent.BLOCK.get());
        ArmorForgeBlockEntity forge = (ArmorForgeBlockEntity) helper.getBlockEntity(new net.minecraft.core.BlockPos(2, 2, 2));
        helper.assertTrue(forge != null, "Armor forge block entity was not created");

        ItemStack activeMetal = FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack("starfallen_iron"));
        helper.assertTrue(forge.canPlaceItem(ArmorForgeSlotLayout.METAL, activeMetal),
                "Activated metal should remain eligible for armor crafting");

        ItemStack output = new ItemStack(com.example.akaishi.forbidden.armor.ArmorForgeContent
                .armor(ArmorStyle.LIGHT, ArmorPart.CHEST).get());
        ForgedArmorItem.writeData(output, ArmorStyle.LIGHT, ArmorPart.CHEST, ItemStack.EMPTY,
                activeMetal, FamiliarMaterialItems.stack("hardened_leather"),
                FamiliarMaterialItems.stack("windwhisper_thread"), FamiliarMaterialItems.stack("moonlight_brocade"));
        helper.assertTrue(output.getTag().getBoolean(ForgedArmorItem.METAL_ACTIVATED),
                "Forged armor did not seal the activated material state");

        ArmorMaterialStats.Computed stats = ArmorMaterialStats.compute(ArmorStyle.LIGHT, ArmorPart.CHEST, output);
        near(helper, stats.armor(), 4.6D, "activated metal armor contribution");
        near(helper, stats.toughness(), 0.4D, "activated metal toughness contribution");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void metalProfilesUseExplicitNormalAndActivatedValues(GameTestHelper helper) {
        ItemStack normal = metalArmor("star_mithril", false);
        ItemStack active = metalArmor("star_mithril", true);
        ArmorMaterialStats.Computed normalStats = ArmorMaterialStats.compute(ArmorStyle.LIGHT, ArmorPart.CHEST, normal);
        ArmorMaterialStats.Computed activeStats = ArmorMaterialStats.compute(ArmorStyle.LIGHT, ArmorPart.CHEST, active);
        near(helper, normalStats.armor(), 5D, "star mithril normal armor");
        near(helper, normalStats.manaCapacity(), 0.09D, "star mithril normal mana capacity");
        near(helper, activeStats.armor(), 6.2D, "star mithril activated armor");
        near(helper, activeStats.manaCapacity(), 0.112D, "star mithril activated mana capacity");

        ArmorMaterialStats.Computed foolGold = ArmorMaterialStats.compute(ArmorStyle.LIGHT, ArmorPart.CHEST,
                metalArmor("fool_gold_block", true));
        near(helper, foolGold.naturalManaRegen(), 0.01D, "activated fool gold natural regeneration");
        ArmorMaterialStats.Computed conductor = ArmorMaterialStats.compute(ArmorStyle.LIGHT, ArmorPart.CHEST,
                metalArmor("conductive_alloy", true));
        near(helper, conductor.castSpeed(), 0.12D, "activated conductive alloy cast speed");
        near(helper, conductor.toughness(), 1D, "activated conductive alloy toughness");

        helper.assertTrue(FamiliarMaterialItems.activationBiomassCost(FamiliarMaterialItems.stack("starfallen_iron")) == 8
                        && FamiliarMaterialItems.activationBiomassCost(FamiliarMaterialItems.stack("polar_silver")) == 16
                        && FamiliarMaterialItems.activationBiomassCost(FamiliarMaterialItems.stack("sinking_lead")) == 32
                        && FamiliarMaterialItems.activationBiomassCost(FamiliarMaterialItems.stack("star_mithril")) == 64,
                "Metal activation biomass cost did not follow the material tier");
        helper.assertTrue(!FamiliarMaterialItems.isActivatable(FamiliarMaterialItems.stack("sage_alloy"))
                        && FamiliarMaterialItems.activationBiomassCost(FamiliarMaterialItems.stack("sage_alloy")) == 0,
                "Apex sage alloy must not be activatable");
        helper.succeed();
    }

    private static ItemStack metalArmor(String id, boolean activated) {
        ItemStack metal = FamiliarMaterialItems.stack(id);
        if (activated) metal = FamiliarMaterialItems.activatedCopy(metal);
        ItemStack output = new ItemStack(com.example.akaishi.forbidden.armor.ArmorForgeContent
                .armor(ArmorStyle.LIGHT, ArmorPart.CHEST).get());
        ForgedArmorItem.writeData(output, ArmorStyle.LIGHT, ArmorPart.CHEST, ItemStack.EMPTY,
                metal, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
        return output;
    }

    private static ItemStack forged(ArmorStyle style, ArmorPart part) {
        ItemStack output = new ItemStack(com.example.akaishi.forbidden.armor.ArmorForgeContent.armor(style, part).get());
        ForgedArmorItem.writeData(output, style, part, ItemStack.EMPTY,
                FamiliarMaterialItems.stack("starfallen_iron"),
                FamiliarMaterialItems.stack("hardened_leather"),
                FamiliarMaterialItems.stack("windwhisper_thread"),
                FamiliarMaterialItems.stack("moonlight_brocade"));
        return output;
    }

    private static void near(GameTestHelper helper, double actual, double expected, String label) {
        helper.assertTrue(Math.abs(actual - expected) < 0.00001D,
                label + ": expected " + expected + ", got " + actual);
    }
}
