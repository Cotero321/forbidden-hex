package com.example.akaishi.forbidden.forge.armor;

import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.armor.ArmorForgeAssembly;
import com.example.akaishi.forbidden.armor.ArmorForgeBlockEntity;
import com.example.akaishi.forbidden.armor.ArmorForgeContent;
import com.example.akaishi.forbidden.armor.ArmorForgeMenu;
import com.example.akaishi.forbidden.armor.ArmorForgePart;
import com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout;
import com.example.akaishi.forbidden.armor.ArmorMaterialStats;
import com.example.akaishi.forbidden.armor.ArmorPart;
import com.example.akaishi.forbidden.armor.ArmorStyle;
import com.example.akaishi.forbidden.armor.ArmorTemplateItems;
import com.example.akaishi.forbidden.armor.ForgedArmorItem;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.soul.SoulAffinity;
import com.example.akaishi.forbidden.soul.SoulContent;
import com.example.akaishi.forbidden.soul.SoulCrystalData;
import com.example.akaishi.forbidden.soul.SoulScoreLedger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import static com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout.*;

/** Server-side regression for exact armor material deduction. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ArmorForgeGameTests {
    private static final BlockPos MACHINE = new BlockPos(7, 3, 7);
    private static final BlockPos ALTAR = new BlockPos(2, 3, 2);

    private ArmorForgeGameTests() { }

    @GameTest(template = "source_altar_empty")
    public static void forgingHammerOnlyAdvancesPaidBatch(GameTestHelper helper) {
        ArmorForgeBlockEntity forge = makeForge(helper);
        var player = helper.makeMockPlayer();
        BlockPos pos = forge.getBlockPos();
        player.setPos(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
        InteractionHand hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, new ItemStack(ArmorForgeContent.FORGING_HAMMER.get()));
        helper.assertFalse(forge.strikeWithHammer(player, hand), "An idle forge accepted a hammer strike");
        forge.setItem(PART_TEMPLATE, new ItemStack(ArmorForgePart.LINING.template()));
        forge.setItem(PART_MATERIAL, FamiliarMaterialItems.stack("hardened_leather").copyWithCount(1));
        tick(helper, forge);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var state = forge.getBlockState();
        state.use(helper.getLevel(), player, hand, hit);
        helper.assertTrue(forge.progress() == 3 && forge.duration() == ArmorForgeBlockEntity.PROCESSING_TICKS,
                "A valid block interaction did not add exactly three ticks to the current batch");
        state.use(helper.getLevel(), player, hand, hit);
        helper.assertTrue(forge.progress() == 3, "A second strike during cooldown advanced the same batch");
        for (int step = forge.progress(); step < ArmorForgeBlockEntity.PROCESSING_TICKS; step++) tick(helper, forge);
        helper.assertTrue(forge.getItem(PART_RESULT).is(ArmorForgePart.LINING.item())
                        && forge.getItem(PART_RESULT).getCount() == 2
                        && forge.getItem(PART_MATERIAL).isEmpty() && forge.getItem(PART_TEMPLATE).getCount() == 1
                        && player.getItemInHand(hand).is(ArmorForgeContent.FORGING_HAMMER.get()),
                "The hammer duplicated output, changed paid materials, or was consumed");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void armorSoulSlotRoundTripsOneCrystalWithItsNbt(GameTestHelper helper) {
        var player = helper.makeMockPlayer();
        var menu = player.inventoryMenu;
        int hotbarSlot = 36;
        ItemStack armor = new ItemStack(ArmorForgeContent.armor(ArmorStyle.HEAVY, ArmorPart.HELMET).get());
        CompoundTag oldData = armor.getOrCreateTag();
        oldData.putInt(ForgedArmorItem.DATA_VERSION, 2);
        oldData.putString(ForgedArmorItem.SOUL, "empty");
        oldData.putString(ForgedArmorItem.METAL, "forbidden_hex:starfallen_iron");
        armor.setDamageValue(11);
        CompoundTag preserved = oldData.copy();
        player.getInventory().setItem(0, armor);

        menu.setCarried(new ItemStack(SoulContent.SOUL_CRYSTAL.get()));
        menu.clicked(hotbarSlot, 1, ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().getCount() == 1 && armor.getTag().equals(preserved),
                "An unformed crystal changed the armor or cursor");
        ItemStack crystal = new ItemStack(SoulContent.SOUL_CRYSTAL.get());
        SoulCrystalData.write(crystal.getOrCreateTag(),
                new SoulCrystalData.Data(4, 2, SoulAffinity.DILIGENCE, new SoulScoreLedger(), false, true));
        crystal.getOrCreateTag().putString("CrystalTestMarker", "kept");
        menu.setCarried(crystal.copyWithCount(2));
        menu.clicked(hotbarSlot, 1, ClickType.PICKUP, player);
        helper.assertTrue(ItemStack.matches(menu.getCarried(), crystal)
                        && armor.getTag().contains(ForgedArmorItem.SOUL, CompoundTag.TAG_COMPOUND),
                "Socketing did not move exactly one formed crystal from the cursor");
        CompoundTag filled = armor.getTag().copy();
        menu.clicked(hotbarSlot, 1, ClickType.PICKUP, player);
        helper.assertTrue(ItemStack.matches(menu.getCarried(), crystal) && filled.equals(armor.getTag()),
                "A second crystal replaced or duplicated the first");

        ItemStack restored = ItemStack.of(armor.save(new CompoundTag()));
        player.getInventory().setItem(0, restored);
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(hotbarSlot, 1, ClickType.PICKUP, player);
        helper.assertTrue(ItemStack.matches(menu.getCarried(), crystal) && preserved.equals(restored.getTag()),
                "Extraction after reload lost crystal NBT or changed previously stored armor data");
        ItemStack expectedArmor = restored.copy();
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(hotbarSlot, 1, ClickType.PICKUP, player);
        helper.assertTrue(ItemStack.matches(menu.getCarried(), expectedArmor),
                "Ordinary right-click did not pick up the armor. Expected " + expectedArmor.save(new CompoundTag())
                        + ", cursor " + menu.getCarried().save(new CompoundTag()));
        helper.assertTrue(player.getInventory().getItem(0).isEmpty(), "Ordinary right-click left armor in its old slot");
        helper.succeed();
    }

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

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void lightArmorKeepsSeparatePlatesAndActivatedBrocade(GameTestHelper helper) {
        helper.setBlock(MACHINE, ArmorForgeContent.BLOCK.get());
        ArmorForgeBlockEntity forge = (ArmorForgeBlockEntity) helper.getBlockEntity(MACHINE);
        ItemStack trim = FamiliarMaterialItems.stack("polar_silver");
        ItemStack silk = FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack("flourishing_brocade"));
        forge.setItem(TEMPLATE, ArmorTemplateItems.stack(ArmorStyle.LIGHT, ArmorPart.CHEST));
        helper.assertTrue(forge.canPlaceItem(SECONDARY_METAL, trim), "Light template rejected the secondary plate");
        forge.setItem(METAL, FamiliarMaterialItems.stack("starfallen_iron").copyWithCount(2));
        forge.setItem(SECONDARY_METAL, trim.copyWithCount(2));
        forge.setItem(LEATHER, FamiliarMaterialItems.stack("hardened_leather"));
        forge.setItem(THREAD, FamiliarMaterialItems.stack("windwhisper_thread"));
        forge.setItem(SILK, silk);
        SourceAltarBlockEntity altar = fundedAltar(helper, 4000L);

        ArmorForgeBlockEntity.tick(helper.getLevel(), helper.absolutePos(MACHINE), forge.getBlockState(), forge);
        helper.assertTrue(forge.status() == ArmorForgeBlockEntity.STATUS_PROCESSING
                        && forge.getItem(METAL).getCount() == 1 && forge.getItem(SECONDARY_METAL).getCount() == 1,
                "Mixed light armor did not deduct one primary and one secondary ingot");

        helper.succeedWhen(() -> {
            ItemStack result = forge.getItem(RESULT);
            helper.assertTrue(!result.isEmpty(), "Light armor has not finished");
            CompoundTag tag = result.getOrCreateTag();
            helper.assertTrue("forbidden_hex:starfallen_iron".equals(tag.getString(ForgedArmorItem.METAL))
                            && "forbidden_hex:polar_silver".equals(tag.getString(ForgedArmorItem.SECONDARY_METAL)),
                    "Light armor lost either plate material");
            helper.assertTrue("forbidden_hex:flourishing_brocade".equals(tag.getString(ForgedArmorItem.SILK))
                            && tag.getBoolean(ForgedArmorItem.SILK_ACTIVATED)
                            && !ForgedArmorItem.isSecondaryMetalActivated(tag),
                    "Brocade activation leaked into the plate material");
            SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        });
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void mixedLegacyHeavyLegsPaysForBothPlatesAndKeepsTheirMaterials(GameTestHelper helper) {
        helper.setBlock(MACHINE, ArmorForgeContent.BLOCK.get());
        ArmorForgeBlockEntity forge = (ArmorForgeBlockEntity) helper.getBlockEntity(MACHINE);
        ItemStack trim = FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack("polar_silver")).copyWithCount(3);
        helper.assertFalse(forge.canPlaceItem(ArmorForgeSlotLayout.SECONDARY_METAL, trim),
                "Trim was accepted without a heavy armor template");
        forge.setItem(ArmorForgeSlotLayout.TEMPLATE, ArmorTemplateItems.stack(ArmorStyle.HEAVY, ArmorPart.LEGS));
        forge.setItem(ArmorForgeSlotLayout.SECONDARY_METAL, trim);
        forge.setItem(ArmorForgeSlotLayout.METAL, FamiliarMaterialItems.stack("starfallen_iron").copyWithCount(5));
        forge.setItem(ArmorForgeSlotLayout.LEATHER, FamiliarMaterialItems.stack("hardened_leather"));
        forge.setItem(ArmorForgeSlotLayout.THREAD, FamiliarMaterialItems.stack("windwhisper_thread"));
        SourceAltarBlockEntity altar = fundedAltar(helper, 3600L);

        ArmorForgeBlockEntity.tick(helper.getLevel(), helper.absolutePos(MACHINE), forge.getBlockState(), forge);
        helper.assertTrue(forge.status() == ArmorForgeBlockEntity.STATUS_PROCESSING
                        && forge.getItem(ArmorForgeSlotLayout.METAL).getCount() == 3
                        && forge.getItem(ArmorForgeSlotLayout.SECONDARY_METAL).getCount() == 2
                        && altar.energyUnits() == 0,
                "Mixed heavy armor did not deduct two primary ingots and one trim ingot");
        helper.assertTrue(forge.removeItem(ArmorForgeSlotLayout.SECONDARY_METAL, 1).isEmpty(),
                "Automation removed trim while the forge was working");

        helper.succeedWhen(() -> {
            ItemStack result = forge.getItem(ArmorForgeSlotLayout.RESULT);
            helper.assertTrue(!result.isEmpty(), "Mixed armor hasn't finished");
            CompoundTag tag = result.getOrCreateTag();
            helper.assertTrue(tag.getString(ForgedArmorItem.METAL).equals("forbidden_hex:starfallen_iron")
                            && tag.getString(ForgedArmorItem.SECONDARY_METAL).equals("forbidden_hex:polar_silver"),
                    "The two plate materials were not sealed independently");
            helper.assertTrue(ForgedArmorItem.isSecondaryMetalActivated(tag)
                            && !tag.getBoolean(ForgedArmorItem.METAL_ACTIVATED),
                    "Only the activated secondary plate should carry activation");
            CompoundTag earlySplitTag = tag.copy();
            earlySplitTag.remove("SecondaryMetalMaterialActivated");
            helper.assertTrue(ForgedArmorItem.isSecondaryMetalActivated(earlySplitTag),
                    "Early split armor lost secondary activation during render lookup");
            ArmorMaterialStats.Computed stats = ArmorMaterialStats.compute(ArmorStyle.HEAVY, ArmorPart.LEGS, result);
            helper.assertTrue(Math.abs(stats.armor() - 6.5D * 0.75D) < 0.00001D
                            && Math.abs(stats.toughness() - 0.9D * 0.75D) < 0.00001D,
                    "The two primary and one secondary contributions were not counted");
            SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        });
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void partFabricationPreservesTemplateAndMergesOnlyEqualMaterial(GameTestHelper helper) {
        ArmorForgeBlockEntity forge = makeForge(helper);
        forge.setItem(PART_TEMPLATE, new ItemStack(ArmorForgePart.LINING.template()));
        helper.assertFalse(forge.canPlaceItem(PART_MATERIAL, FamiliarMaterialItems.stack("starfallen_iron")),
                "Metal was accepted by the lining recipe");
        forge.setItem(PART_MATERIAL, FamiliarMaterialItems.stack("hardened_leather").copyWithCount(2));
        tick(helper, forge);
        helper.assertTrue(forge.getItem(PART_MATERIAL).getCount() == 1 && forge.getItem(PART_TEMPLATE).getCount() == 1,
                "A lining batch must consume one leather and preserve its template");
        CompoundTag pending = forge.saveWithoutMetadata();
        helper.assertTrue(pending.getInt("PendingOutputSlot") == PART_RESULT, "The fabrication destination was not saved");
        forge.load(pending);
        for (int step = 0; step <= ArmorForgeBlockEntity.PROCESSING_TICKS * 2; step++) tick(helper, forge);
        helper.assertTrue(forge.getItem(PART_RESULT).is(ArmorForgePart.LINING.item())
                        && forge.getItem(PART_RESULT).getCount() == 4 && forge.getItem(RESULT).isEmpty(),
                "Two lining batches did not produce four parts in the fabrication slot");
        forge.setItem(PART_MATERIAL, FamiliarMaterialItems.stack("bone_leather"));
        tick(helper, forge);
        helper.assertTrue(!forge.getItem(PART_MATERIAL).isEmpty() && forge.getItem(PART_RESULT).getCount() == 4,
                "A second material was mixed into the first stack or charged into a blocked output");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void componentChestChargesOnceAndPreservesThreeDifferentMetals(GameTestHelper helper) {
        ArmorForgeBlockEntity forge = makeForge(helper);
        ItemStack iron = FamiliarMaterialItems.stack("starfallen_iron");
        ItemStack moltenSteel = FamiliarMaterialItems.activatedCopy(FamiliarMaterialItems.stack("molten_steel"));
        ItemStack trim = FamiliarMaterialItems.stack("polar_silver");
        ItemStack front = ArmorForgePart.CHEST_MAIN.craft(iron.copyWithCount(2));
        ItemStack back = ArmorForgePart.CHEST_MAIN.craft(moltenSteel.copyWithCount(2));
        helper.assertTrue(ArmorForgePart.CHEST_MAIN.craft(iron).isEmpty(), "One ingot made a two-ingot plate");
        helper.assertFalse(forge.canPlaceItem(TEMPLATE, ArmorTemplateItems.stack(ArmorStyle.HEAVY, ArmorPart.CHEST)),
                "The converted chestplate still accepted its legacy template");
        forge.setItem(ASSEMBLY_MAIN, front.copyWithCount(2));
        helper.assertTrue(forge.canPlaceItem(ASSEMBLY_MAIN_TWO, back),
                "The back slot rejected a different, activated main plate");
        helper.assertFalse(forge.canPlaceItem(ASSEMBLY_SECONDARY, ArmorForgePart.FACE_GUARD.craft(iron)),
                "A helmet face guard was accepted in the chestplate's side slot");
        forge.setItem(ASSEMBLY_MAIN_TWO, back);
        forge.setItem(ASSEMBLY_SECONDARY, ArmorForgePart.CHEST_SECONDARY.craft(trim));
        forge.setItem(ASSEMBLY_LINING, ArmorForgePart.LINING.craft(FamiliarMaterialItems.stack("hardened_leather")));
        forge.setItem(ASSEMBLY_THREAD, ArmorForgePart.HEAVY_THREAD.craft(FamiliarMaterialItems.stack("windwhisper_thread")));
        SourceAltarBlockEntity altar = fundedAltar(helper, 5000L);
        tick(helper, forge);
        helper.assertTrue(forge.status() == ArmorForgeBlockEntity.STATUS_PROCESSING && altar.energyUnits() == 200L
                        && forge.getItem(ASSEMBLY_MAIN).getCount() == 1 && forge.getItem(ASSEMBLY_MAIN_TWO).isEmpty()
                        && forge.getItem(ASSEMBLY_SECONDARY).isEmpty() && forge.getItem(ASSEMBLY_LINING).getCount() == 1
                        && forge.getItem(ASSEMBLY_THREAD).isEmpty(),
                "Assembly failed to consume precisely two plates and one of each remaining part");
        forge.load(forge.saveWithoutMetadata());
        tick(helper, forge);
        helper.assertTrue(forge.status() == ArmorForgeBlockEntity.STATUS_PROCESSING && altar.energyUnits() == 200L,
                "Resuming the saved chest assembly charged for it again");
        helper.succeedWhen(() -> {
            ItemStack output = forge.getItem(ASSEMBLY_RESULT);
            helper.assertTrue(output.is(ArmorForgeContent.armor(ArmorStyle.HEAVY, ArmorPart.CHEST).get()),
                    "Chestplate did not finish in the assembly slot");
            CompoundTag tag = output.getOrCreateTag();
            helper.assertTrue(ForgedArmorItem.hasBackPlate(tag)
                            && "forbidden_hex:starfallen_iron".equals(tag.getString(ForgedArmorItem.METAL))
                            && "forbidden_hex:molten_steel".equals(tag.getString(ForgedArmorItem.BACK_PLATE_METAL))
                            && "forbidden_hex:polar_silver".equals(tag.getString(ForgedArmorItem.SECONDARY_METAL))
                            && !tag.contains(ForgedArmorItem.TEMPLATE),
                    "Chestplate failed to preserve the three plate materials or sealed a template");
            helper.assertTrue(tag.getBoolean(ForgedArmorItem.BACK_PLATE_ACTIVATED)
                            && !tag.getBoolean(ForgedArmorItem.METAL_ACTIVATED)
                            && !ForgedArmorItem.isSecondaryMetalActivated(tag),
                    "Activation transferred from the back plate to another plate");
            var components = tag.getList(ForgedArmorItem.COMPONENTS, CompoundTag.TAG_COMPOUND);
            helper.assertTrue(components.size() == 5, "Chest assembly did not seal exactly five parts");
            ArmorMaterialStats.Computed stats = ArmorMaterialStats.compute(ArmorStyle.HEAVY, ArmorPart.CHEST, output);
            helper.assertTrue(Math.abs(stats.armor() - 11.5875D) < 0.00001D
                            && Math.abs(stats.toughness() - 1.005D) < 0.00001D
                            && Math.abs(stats.durabilityMultiplier() - 2.8375D) < 0.00001D,
                    "Mixed chest stats did not count each plate and its activation exactly once");
            helper.assertTrue(output.getMaxDamage() == 307 * 3
                            && output.getItem().isValidRepairItem(output, iron)
                            && !output.getItem().isValidRepairItem(output, Items.LEATHER.getDefaultInstance()),
                    "Forged item ignored material durability or main plate repair material");
            SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        });
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void allArmorRecipesUseCraftableTemplatesAndPrecisePartCounts(GameTestHelper helper) {
        ArmorForgeBlockEntity forge = makeForge(helper);
        var recipes = helper.getLevel().getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING);
        helper.assertTrue(helper.getLevel().getRecipeManager().getAllRecipesFor(
                com.example.akaishi.forbidden.altar.workbench.SourceWorkbenchContent.RECIPES.get()).stream()
                .anyMatch(r -> r.getId().equals(new ResourceLocation("forbidden_hex", "armor_forge"))
                        && r.getResultItem(helper.getLevel().registryAccess()).is(ArmorForgeContent.BLOCK_ITEM.get())),
                "Survival cannot make a forge");
        for (ArmorForgePart part : ArmorForgePart.values()) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(part.template());
            helper.assertTrue(recipes.stream().anyMatch(r -> r.getId().equals(id)
                            && r.getResultItem(helper.getLevel().registryAccess()).is(part.template())),
                    "Survival template recipe missing: " + id);
        }
        helper.assertTrue(ArmorForgePart.values().length == 22 && ArmorForgeAssembly.values().length == 12,
                "The component or armor catalog is incomplete");
        SourceAltarBlockEntity altar = fundedAltar(helper, 0L);
        for (ArmorForgeAssembly recipe : ArmorForgeAssembly.values()) {
            refillAltar(helper, altar, recipe.sourceCost() * 2);
            for (var required : recipe.requirements()) {
                ArmorForgePart part = required.part();
                String rawId = switch (part.materialTagId().getPath()) {
                    case "materials/metals" -> "starfallen_iron";
                    case "materials/leathers" -> "hardened_leather";
                    case "materials/threads" -> "windwhisper_thread";
                    case "materials/silks" -> "flourishing_brocade";
                    default -> throw new IllegalArgumentException(part.materialTagId().toString());
                };
                ItemStack batch = part.craft(FamiliarMaterialItems.stack(rawId).copyWithCount(part.inputCount()));
                helper.assertTrue(batch.getCount() == part.outputCount(), "Wrong fabrication batch: " + part.id());
                forge.setItem(required.slot(), batch.copyWithCount(required.count() + 1));
            }
            var varied = recipe.requirements().stream().filter(requirement -> requirement.count() > 1).findFirst();
            if (varied.isPresent()) {
                var required = varied.get();
                ItemStack enough = forge.getItem(required.slot()).copy();
                forge.setItem(required.slot(), enough.copyWithCount(required.count() - 1));
                long before = altar.energyUnits();
                tick(helper, forge);
                helper.assertTrue(altar.energyUnits() == before && forge.getItem(ASSEMBLY_RESULT).isEmpty(),
                        "Insufficient parts charged a job: " + recipe);
                forge.setItem(required.slot(), enough);
            }
            long energy = altar.energyUnits();
            tick(helper, forge);
            helper.assertTrue(altar.energyUnits() == energy - recipe.sourceCost() * 2, "Wrong energy: " + recipe);
            for (var required : recipe.requirements()) {
                helper.assertTrue(forge.getItem(required.slot()).getCount() == 1, "Wrong remainder: " + recipe);
            }
            for (int i = 0; i < ArmorForgeBlockEntity.PROCESSING_TICKS; i++) tick(helper, forge);
            ItemStack output = forge.removeItem(ASSEMBLY_RESULT, 1);
            helper.assertTrue(output.is(recipe.preview().getItem()) && ForgedArmorItem.usesAssemblyComponents(output),
                    "Wrong result for " + recipe);
            for (var required : recipe.requirements()) forge.removeItem(required.slot(), 64);
        }
        SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void forgeCapabilitiesEnforceSideAndBatchLimits(GameTestHelper helper) {
        ArmorForgeBlockEntity forge = makeForge(helper);
        var top = forge.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(IllegalStateException::new);
        var bottom = forge.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.DOWN).orElseThrow(IllegalStateException::new);
        helper.assertTrue(forge.getBlockState().is(BlockTags.MINEABLE_WITH_PICKAXE), "Forge lacks its harvest tool tag");
        ItemStack template = new ItemStack(ArmorForgePart.CHEST_MAIN.template());
        ItemStack metal = FamiliarMaterialItems.stack("starfallen_iron");
        for (int slot = 0; slot < top.getSlots(); slot++) {
            if (top.insertItem(slot, template, false).isEmpty()) break;
        }
        for (int i = 0; i < 2; i++) {
            for (int slot = 0; slot < top.getSlots(); slot++) {
                if (top.insertItem(slot, metal, false).isEmpty()) break;
            }
        }
        helper.assertTrue(forge.getItem(PART_MATERIAL).getCount() == 2, "Automation rejected the second single-item ingot");
        for (int slot = 0; slot < top.getSlots(); slot++) {
            helper.assertTrue(top.extractItem(slot, 1, true).isEmpty() && top.extractItem(slot, 1, false).isEmpty(),
                    "Input cannot be extracted through an input side");
        }
        tick(helper, forge);
        for (int slot = 0; slot < bottom.getSlots(); slot++) {
            helper.assertTrue(bottom.extractItem(slot, 1, true).isEmpty() && bottom.extractItem(slot, 1, false).isEmpty(),
                    "Input cannot be exposed as a ready output");
            helper.assertTrue(bottom.insertItem(slot, metal, false).getCount() == metal.getCount(), "Bottom accepted input");
        }
        for (int i = 0; i < ArmorForgeBlockEntity.PROCESSING_TICKS; i++) tick(helper, forge);
        BlockPos below = MACHINE.below();
        helper.setBlock(below, Blocks.HOPPER);
        HopperBlockEntity hopper = (HopperBlockEntity) helper.getBlockEntity(below);
        helper.assertTrue(HopperBlockEntity.suckInItems(helper.getLevel(), hopper),
                "A real hopper failed to collect the finished item from the bottom");
        helper.assertTrue(forge.getItem(PART_RESULT).isEmpty() && hopper.getItem(0).is(ArmorForgePart.CHEST_MAIN.item())
                        && hopper.getItem(0).getCount() == 1 && forge.getItem(PART_TEMPLATE).is(template.getItem()),
                "Hopper transfer did not preserve the formed item and template");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void hotbarSwapClearsForgeSlots(GameTestHelper helper) {
        ArmorForgeBlockEntity forge = makeForge(helper);
        ArmorForgePart part = ArmorForgePart.CHEST_MAIN;
        forge.setItem(PART_TEMPLATE, new ItemStack(part.template()));
        forge.setItem(PART_MATERIAL, FamiliarMaterialItems.stack("starfallen_iron").copyWithCount(2));
        tick(helper, forge);
        var player = helper.makeMockPlayer();
        BlockPos pos = forge.getBlockPos();
        player.setPos(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
        var inventory = player.getInventory();
        var menu = (ArmorForgeMenu) forge.createMenu(1, inventory, player);
        player.containerMenu = menu;
        menu.clickMenuButton(player, PARTS_PAGE);
        menu.clicked(PART_TEMPLATE, 1, ClickType.SWAP, player);
        helper.assertTrue(inventory.getItem(1).isEmpty() && forge.getItem(PART_TEMPLATE).is(part.template()),
                "Hotbar swap removed the locked template while forging");
        for (int i = 0; i < ArmorForgeBlockEntity.PROCESSING_TICKS; i++) tick(helper, forge);
        menu.clicked(PART_RESULT, 0, ClickType.SWAP, player);
        menu.clicked(PART_TEMPLATE, 1, ClickType.SWAP, player);
        helper.assertTrue(forge.getItem(PART_RESULT).isEmpty() && inventory.getItem(0).is(part.item())
                        && inventory.getItem(0).getCount() == 1,
                "Finished part was not transferred exactly once");
        helper.assertTrue(forge.getItem(PART_TEMPLATE).isEmpty() && inventory.getItem(1).is(part.template()),
                "Template was not transferred exactly once");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void breakingForgeReturnsPaidPendingProductAndSpareMaterials(GameTestHelper helper) {
        ArmorForgeBlockEntity forge = makeForge(helper);
        ItemStack metal = FamiliarMaterialItems.stack("starfallen_iron");
        forge.setItem(PART_TEMPLATE, new ItemStack(ArmorForgePart.CHEST_MAIN.template()));
        forge.setItem(PART_MATERIAL, metal.copyWithCount(4));
        tick(helper, forge);
        helper.assertTrue(forge.status() == ArmorForgeBlockEntity.STATUS_PROCESSING, "Fixture failed to start");
        helper.assertTrue(forge.getItem(PART_MATERIAL).getCount() == 2, "Fixture did not retain two spare ingots");
        BlockPos at = forge.getBlockPos();
        AABB dropArea = new AABB(at).inflate(1);
        var previousDrops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, dropArea);
        helper.setBlock(MACHINE, Blocks.AIR);
        var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, dropArea,
                entity -> !previousDrops.contains(entity));
        int outputs = 0;
        int spares = 0;
        for (ItemEntity drop : drops) {
            ItemStack stack = drop.getItem();
            if (stack.is(ArmorForgePart.CHEST_MAIN.item())) outputs += stack.getCount();
            if (stack.is(metal.getItem())) {
                helper.assertTrue(stack.getCount() <= stack.getMaxStackSize(), "Oversized stack leaked out");
                spares += stack.getCount();
            }
        }
        helper.assertTrue(outputs == 1 && spares == 2,
                "Removal should drop one paid plate and two spare ingots, got " + outputs + " plates and " + spares + " ingots");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 200)
    public static void helmetAssemblyUsesSharedPartsAndNoSecondShell(GameTestHelper helper) {
        ArmorForgeBlockEntity forge = makeForge(helper);
        ItemStack metal = FamiliarMaterialItems.stack("starfallen_iron");
        forge.setItem(ASSEMBLY_LINING, ArmorForgePart.LINING.craft(FamiliarMaterialItems.stack("hardened_leather")));
        forge.setItem(ASSEMBLY_THREAD, ArmorForgePart.HEAVY_THREAD.craft(FamiliarMaterialItems.stack("windwhisper_thread")));
        forge.setItem(ASSEMBLY_SECONDARY, ArmorForgePart.FACE_GUARD.craft(metal));
        forge.setItem(ASSEMBLY_MAIN, ArmorForgePart.HELM_SHELL.craft(metal));
        SourceAltarBlockEntity altar = fundedAltar(helper, 2400L);
        tick(helper, forge);
        helper.assertTrue(altar.energyUnits() == 0 && forge.getItem(ASSEMBLY_LINING).getCount() == 1,
                "Helmet did not charge the correct energy or retain the spare lining");
        helper.succeedWhen(() -> {
            ItemStack output = forge.getItem(ASSEMBLY_RESULT);
            helper.assertTrue(output.is(ArmorForgeContent.armor(ArmorStyle.HEAVY, ArmorPart.HELMET).get()),
                    "Helmet was not identified from its shell and face guard");
            helper.assertTrue(output.getOrCreateTag().getList(ForgedArmorItem.COMPONENTS, CompoundTag.TAG_COMPOUND).size() == 4,
                    "Helmet should store exactly four material contributions");
            SourceEnergyNetwork.remove(helper.getLevel(), altar.getBlockPos());
        });
    }

    @GameTest(template = "source_altar_empty")
    public static void oldPendingOutputResumesInLegacySlot(GameTestHelper helper) {
        ArmorForgeBlockEntity forge = makeForge(helper);
        forge.setItem(METAL, FamiliarMaterialItems.stack("starfallen_iron").copyWithCount(5));
        CompoundTag legacy = forge.saveWithoutMetadata();
        legacy.put("PendingOutput", new ItemStack(Items.IRON_HELMET).save(new CompoundTag()));
        legacy.putInt("Duration", 40);
        legacy.putInt("Progress", 39);
        forge.load(legacy);
        tick(helper, forge);
        helper.assertTrue(forge.getItem(RESULT).is(Items.IRON_HELMET) && forge.getItem(ASSEMBLY_RESULT).isEmpty()
                        && forge.getItem(PART_RESULT).isEmpty() && forge.getItem(METAL).getCount() == 5,
                "Old saved job did not finish in its original slot or changed previously stored materials");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void shiftRoutingAccumulatesRawUnitsAndRespectsActivePage(GameTestHelper helper) {
        ArmorForgeBlockEntity forge = makeForge(helper);
        var player = helper.makeMockPlayer();
        BlockPos pos = forge.getBlockPos();
        player.setPos(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
        var inventory = player.getInventory();
        var menu = (ArmorForgeMenu) forge.createMenu(1, inventory, player);
        player.containerMenu = menu;
        int hotbar = MACHINE_SLOTS + 27;
        helper.assertTrue(menu.clickMenuButton(player, PARTS_PAGE), "Could not select the fabrication page");
        inventory.setItem(0, new ItemStack(ArmorForgePart.CHEST_MAIN.template()));
        ItemStack metal = FamiliarMaterialItems.stack("starfallen_iron");
        inventory.setItem(1, metal.copy());
        inventory.setItem(2, metal.copy());
        menu.quickMoveStack(player, hotbar);
        menu.quickMoveStack(player, hotbar + 1);
        menu.quickMoveStack(player, hotbar + 2);
        helper.assertTrue(forge.getItem(PART_MATERIAL).getCount() == 2 && inventory.getItem(1).isEmpty()
                        && inventory.getItem(2).isEmpty(),
                "Shift-click lost or rejected the second normally unstackable ingot");
        helper.assertTrue(menu.clickMenuButton(player, ASSEMBLY_PAGE), "Could not select assembly");
        helper.assertTrue(menu.quickMoveStack(player, PART_MATERIAL).isEmpty()
                        && forge.getItem(PART_MATERIAL).getCount() == 2,
                "A hidden page allowed quick-moving from its raw material slot");
        ItemStack plate = ArmorForgePart.CHEST_MAIN.craft(metal.copyWithCount(2));
        inventory.setItem(0, plate.copyWithCount(2));
        menu.quickMoveStack(player, hotbar);
        helper.assertTrue(forge.getItem(ASSEMBLY_MAIN).getCount() == 1
                        && forge.getItem(ASSEMBLY_MAIN_TWO).getCount() == 1 && inventory.getItem(0).isEmpty(),
                "Quick-moving two primary plates did not fill both slots");
        menu.clickMenuButton(player, PARTS_PAGE);
        menu.quickMoveStack(player, PART_MATERIAL);
        long separateStacks = inventory.items.stream().filter(stack -> ItemStack.isSameItemSameTags(stack, metal))
                .peek(stack -> helper.assertTrue(stack.getCount() == 1, "Raw material left the forge in an oversized stack"))
                .count();
        helper.assertTrue(forge.getItem(PART_MATERIAL).isEmpty() && separateStacks == 2,
                "Removing the batched raw material did not restore both inventory items");
        helper.succeed();
    }

    private static ArmorForgeBlockEntity makeForge(GameTestHelper helper) {
        helper.setBlock(MACHINE, ArmorForgeContent.BLOCK.get());
        return (ArmorForgeBlockEntity) helper.getBlockEntity(MACHINE);
    }

    private static void tick(GameTestHelper helper, ArmorForgeBlockEntity forge) {
        ArmorForgeBlockEntity.tick(helper.getLevel(), forge.getBlockPos(), forge.getBlockState(), forge);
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
        refillAltar(helper, altar, energy);
        SourceEnergyNetwork.add(helper.getLevel(), absolute);
        return altar;
    }

    private static void refillAltar(GameTestHelper helper, SourceAltarBlockEntity altar, long energy) {
        for (int i = 0; i < 8192 && !altar.isOperational(); i++) altar.scanStep(8192);
        CompoundTag saved = altar.saveWithoutMetadata();
        saved.putLong("SourceEnergyHalfUnits", energy);
        altar.load(saved);
        for (int i = 0; i < 8192 && !altar.isOperational(); i++) altar.scanStep(8192);
        helper.assertTrue(altar.isOperational() && altar.energyUnits() == energy,
                "Source altar fixture was not scan-ready");
    }
}
