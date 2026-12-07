package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.survival.AshFarmlandBlock;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class UpperFarmGameTests {
    private UpperFarmGameTests() {}

    @GameTest(template = "brewing_empty")
    public static void sinkingWaterEnablesFiveLocalCrops(GameTestHelper helper) {
        var level = helper.getLevel();
        var soilPos = helper.absolutePos(new BlockPos(1, 2, 1));
        var field = UpperFarmContent.FARMLAND.get();
        var dry = field.defaultBlockState();
        var sourcePos = soilPos.east();
        var player = helper.makeMockPlayer();
        var top = new BlockHitResult(Vec3.atCenterOf(soilPos).add(0, .5, 0), Direction.UP, soilPos, false);
        for (var ground : new Block[] { NetherTerrainBlocks.ASH_SOIL.get(), NetherTerrainBlocks.ASHEN_TURF.get() }) {
            level.setBlockAndUpdate(soilPos, ground.defaultBlockState());
            var hoe = Items.IRON_HOE.getDefaultInstance();
            player.setItemInHand(InteractionHand.MAIN_HAND, hoe);
            hoe.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, top));
            helper.assertTrue(level.getBlockState(soilPos).is(field), "Hoe failed to till " + ground);
        }
        level.setBlockAndUpdate(sourcePos, Blocks.WATER.defaultBlockState());
        helper.assertTrue(!AshFarmlandBlock.hasIrrigation(level, soilPos), "Vanilla water irrigated an ash field");
        for (CropKind kind : CropKind.values()) {
            var crop = kind.crop();
            var seedling = crop.getStateForAge(0);
            var plantPos = soilPos.above();
            level.removeBlock(plantPos, false);
            level.setBlockAndUpdate(soilPos, dry);
            var seed = kind.seed().getDefaultInstance();
            player.setItemInHand(InteractionHand.MAIN_HAND, seed);
            seed.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, top));
            helper.assertTrue(level.getBlockState(plantPos).equals(seedling), "Seed did not plant " + kind);
            helper.assertTrue(!crop.isValidBonemealTarget(level, plantPos, seedling, false), "Dry bonemeal: " + kind);
            crop.randomTick(seedling, level, plantPos, level.random);
            helper.assertTrue(level.getBlockState(plantPos).equals(seedling), "Dry growth: " + kind);
            level.setBlockAndUpdate(sourcePos, UpperFluidContent.BLOCK.get().defaultBlockState());
            field.randomTick(dry, level, soilPos, level.random);
            helper.assertTrue(level.getBlockState(soilPos).getValue(FarmBlock.MOISTURE) == FarmBlock.MAX_MOISTURE,
                    "Sinking water did not hydrate the field");
            helper.assertTrue(crop.isValidBonemealTarget(level, plantPos, seedling, false), "Moist bonemeal: " + kind);
            crop.performBonemeal(level, level.random, plantPos, seedling);
            helper.assertTrue(crop.getAge(level.getBlockState(plantPos)) > 0, "No growth on moist field: " + kind);
            var mature = crop.getStateForAge(crop.getMaxAge());
            level.setBlockAndUpdate(plantPos, mature);
            var harvest = Block.getDrops(mature, level, plantPos, null);
            helper.assertTrue(harvest.stream().anyMatch(stack -> stack.is(kind.seed()))
                    && harvest.stream().anyMatch(stack -> stack.is(kind.harvest())), "Mature harvest: " + kind);
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void upperAnimalsBreedOnTheirLocalCrop(GameTestHelper helper) {
        checkDiet(helper, AkaishiForbiddenEntities.WITHERED_COW.get(), CropKind.BEAN);
        checkDiet(helper, AkaishiForbiddenEntities.WITHERED_PIG.get(), CropKind.POTATO);
        checkDiet(helper, AkaishiForbiddenEntities.WITHERED_SHEEP.get(), CropKind.WHEAT);
        checkDiet(helper, AkaishiForbiddenEntities.WITHERED_MOUNTAIN_HORSE.get(), CropKind.WHEAT);
        checkDiet(helper, AkaishiForbiddenEntities.WITHERED_HOGLIN.get(), CropKind.POTATO);
        checkDiet(helper, AkaishiForbiddenEntities.GRAYTAIL_ROCK_RAT.get(), CropKind.BEAN);
        checkDiet(helper, AkaishiForbiddenEntities.ASH_BEETLE.get(), CropKind.BEAN);
        checkDiet(helper, AkaishiForbiddenEntities.EMBER_MOTH.get(), CropKind.FRUIT);
        checkDiet(helper, AkaishiForbiddenEntities.CINDER_FEATHER_CROW.get(), CropKind.FRUIT);
        checkDiet(helper, AkaishiForbiddenEntities.GRAY_MANE_HUNTER.get(), CropKind.PEPPER);
        checkDiet(helper, AkaishiForbiddenEntities.OBSIDIAN_AMBUSH_LIZARD.get(), CropKind.PEPPER);
        helper.succeed();
    }

    private static void checkDiet(GameTestHelper helper, EntityType<? extends Animal> species, CropKind diet) {
        var level = helper.getLevel();
        var adult = species.create(level);
        var mate = species.create(level);
        helper.assertTrue(adult != null && mate != null, "Could not create " + species);
        for (CropKind crop : CropKind.values()) {
            helper.assertTrue(adult.isFood(new ItemStack(crop.harvest())) == (crop == diet), "Wrong diet: " + species + " " + crop);
        }
        for (var item : new net.minecraft.world.item.Item[] { Items.WHEAT, Items.CARROT, Items.GOLDEN_CARROT }) {
            helper.assertTrue(!adult.isFood(new ItemStack(item)), "Vanilla food accepted: " + species);
        }
        var offspring = adult.getBreedOffspring(level, mate);
        helper.assertTrue(offspring != null && offspring.getType() == species, "Wrong offspring: " + species);
    }
}
