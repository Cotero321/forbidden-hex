package com.example.akaishi.forbidden.forge.altar;

import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.altar.workbench.SourceCrafting;
import com.example.akaishi.forbidden.altar.workbench.SourceWorkbenchContent;
import com.example.akaishi.forbidden.altar.workbench.SourceWorkbenchMenu;
import com.example.akaishi.forbidden.codex.CodexReward;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.ore.ForbiddenOres;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinFirstEncounters;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class SourceWorkbenchGameTests {
    private static final BlockPos WORKBENCH = new BlockPos(6, 3, 6);
    private static final BlockPos ALTAR = new BlockPos(2, 3, 2);

    @GameTest(template = "source_altar_empty")
    public static void lockedMaterialRecipeThenAtomicCraft(GameTestHelper helper) {
        helper.setBlock(WORKBENCH, SourceWorkbenchContent.BLOCK.get());
        var level = helper.getLevel();
        var pos = helper.absolutePos(WORKBENCH);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "source-test"));
        player.setPos(Vec3.atCenterOf(pos));
        var menu = new SourceWorkbenchMenu(1, player.getInventory(), ContainerLevelAccess.create(level, pos));
        player.containerMenu = menu;
        var center = FamiliarMaterialItems.stack("moonlight_brocade");
        menu.getSlot(0).set(center.copyWithCount(2));
        menu.getSlot(7).set(FamiliarMaterialItems.stack("alchemical_white_salt").copyWithCount(2));
        menu.getSlot(3).set(FamiliarMaterialItems.stack("aurum").copyWithCount(2));
        SourceCrafting recipe = menu.recipe();
        helper.assertTrue(recipe != null && recipe.getId().getPath().equals("materials/source_silk"),
                "The source workbench did not find the migrated composite recipe");
        var state = SanityServiceImpl.state(player);
        helper.assertFalse(menu.clickMenuButton(player, SourceWorkbenchMenu.CRAFT), "Crafted without knowledge");
        state.markCodexUnlock(recipe.knowledge().toString());
        helper.assertFalse(menu.clickMenuButton(player, SourceWorkbenchMenu.CRAFT), "Crafted without source energy");
        helper.assertTrue(menu.getSlot(0).getItem().getCount() == 2, "Rejection consumed the center ingredient");
        var altar = fundedAltar(helper);
        try {
            long before = altar.energyUnits();
            helper.assertTrue(menu.clickMenuButton(player, SourceWorkbenchMenu.CRAFT), "Unlocked, funded craft failed");
            helper.assertTrue(menu.getSlot(SourceWorkbenchMenu.RESULT).getItem().is(FamiliarMaterialItems.item("source_silk").get()),
                    "Workbench returned the wrong material");
            helper.assertTrue(altar.energyUnits() == before - recipe.halfUnits()
                    && menu.getSlot(0).getItem().getCount() == 1 && menu.getSlot(7).getItem().getCount() == 1,
                    "Workbench did not settle all costs exactly once");
            helper.assertFalse(menu.clickMenuButton(player, SourceWorkbenchMenu.CRAFT), "Crafted into the occupied result");
            helper.assertTrue(altar.energyUnits() == before - recipe.halfUnits(), "Occupied result drained source");
            ItemStack expected = menu.getSlot(SourceWorkbenchMenu.RESULT).getItem().copy();
            helper.assertTrue(FamiliarMaterialItems.isMaterial(expected), "Crafted silk did not resolve to a material");
            ItemStack moved = menu.quickMoveStack(player, SourceWorkbenchMenu.RESULT);
            helper.assertTrue(ItemStack.matches(moved, expected), "Shift-take returned " + moved + " instead of " + expected);
            helper.assertTrue(menu.getSlot(SourceWorkbenchMenu.RESULT).getItem().isEmpty(), "Shift-take left the result occupied");
            helper.assertTrue(player.getInventory().contains(expected), "Shift-take did not deliver the result to inventory");
            for (int input = 0; input < SourceWorkbenchMenu.INPUTS; input++) menu.getSlot(input).set(ItemStack.EMPTY);
            state.markCodexUnlock(SourceCrafting.key("wand_parts").toString());
            for (boolean active : new boolean[]{false, true}) {
                ItemStack silk = FamiliarMaterialItems.stack("antimagic_silk");
                if (active) silk = FamiliarMaterialItems.activatedCopy(silk);
                silk.getOrCreateTag().putString("TestMarker", "tagged");
                menu.getSlot(0).set(silk);
                menu.getSlot(1).set(new ItemStack(Items.AMETHYST_SHARD));
                menu.getSlot(3).set(new ItemStack(ForbiddenOres.MAGIC_STONE.get()));
                menu.getSlot(6).set(new ItemStack(Items.AMETHYST_SHARD));
                String partId = "forbidden_hex:forbidden_hex_wand_core_antimagic_silk" + (active ? "_active" : "");
                long energy = altar.energyUnits();
                helper.assertTrue(menu.clickMenuButton(player, SourceWorkbenchMenu.CRAFT), "Could not craft " + partId);
                ItemStack part = menu.quickMoveStack(player, SourceWorkbenchMenu.RESULT);
                helper.assertTrue(BuiltInRegistries.ITEM.getKey(part.getItem()).toString().equals(partId),
                        "Wrong wand core for the material's activation state: " + part);
                helper.assertTrue(altar.energyUnits() == energy - (active ? 90 : 60), "Incorrect cost for " + partId);
            }
            menu.removed(player);
        } finally {
            SourceEnergyNetwork.remove(level, altar.getBlockPos());
            player.containerMenu = player.inventoryMenu;
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void discoveryBookAndFragmentUseRealPlayerProgress(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "codex-test"));
        var state = SanityServiceImpl.state(player);
        var book = new ItemStack(AkaishiCodexItems.forbiddenCodex.get());
        var service = SanityServiceImpl.instance();
        helper.assertTrue(service.reportFirstEncounter(player, SanityBuiltinFirstEncounters.DEEP_DARK_VISIT),
                "First encounter fixture failed");
        helper.assertTrue(player.getInventory().contains(book) && state.hasCodexNode("forbidden_hex:forbidden_codex"),
                "First encounter did not award the book and introduction");
        player.getInventory().clearContent();
        service.reportFirstEncounter(player, SanityBuiltinFirstEncounters.MOOSHROOM);
        helper.assertFalse(player.getInventory().contains(book), "Later encounter reissued the book");
        var fragment = new ItemStack(AkaishiCodexItems.knowledgeFragment.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, fragment);
        int before = MagicStates.state(player).wordCount();
        fragment.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(fragment.isEmpty() && MagicStates.state(player).wordCount() == before + 1
                && state.hasCodexNode("forbidden_hex:words"), "Fragment did not teach a word and unlock the words entry");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void sourceMigrationAndProgressionKeysResolve(GameTestHelper helper) {
        var manager = helper.getLevel().getRecipeManager();
        var ring = manager.getAllRecipesFor(SourceWorkbenchContent.RECIPES.get());
        for (String id : new String[]{"armor_forge", "familiar_refitter", "alchemy/distiller",
                "alchemy/source_crusher", "alchemy/source_distiller", "forbidden_hex_wand", "soul_crystal_tier",
                "materials/source_silk", "materials/chimera_stitched_hide"}) {
            var recipe = manager.byKey(new ResourceLocation("forbidden_hex", id)).orElseThrow();
            helper.assertTrue(ring.contains(recipe) && !manager.getAllRecipesFor(RecipeType.CRAFTING).contains(recipe),
                    "Recipe did not migrate exclusively to the workbench: " + id);
        }
        var nodes = CodexTable.all();
        var keys = nodes.stream()
                .filter(node -> node.reward() != null && node.reward().type() == CodexReward.Type.UNLOCK)
                .map(node -> node.reward().unlockKey())
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        helper.assertTrue(ring.stream().allMatch(recipe -> recipe.knowledge() == null || keys.contains(recipe.knowledge())),
                "A source workbench recipe has no learnable key");
        for (var node : nodes) {
            for (var recipeId : node.recipes()) {
                helper.assertTrue(manager.byKey(recipeId).isPresent(),
                        "Codex entry " + node.id() + " refers to a missing recipe: " + recipeId);
            }
        }
        helper.succeed();
    }

    private static SourceAltarBlockEntity fundedAltar(GameTestHelper helper) {
        for (int i = 0; i < 6; i++) helper.setBlock(ALTAR.offset(i % 3, 0, i / 3), SourceAltarContent.SOURCE_ALTAR.get());
        helper.setBlock(ALTAR.above(), Blocks.DRAGON_EGG);
        helper.setBlock(ALTAR.offset(1, 1, 0), Blocks.DRAGON_HEAD);
        helper.setBlock(ALTAR.offset(2, 1, 0), Blocks.WITHER_SKELETON_SKULL);
        BlockPos absolute = helper.absolutePos(ALTAR);
        var altar = (SourceAltarBlockEntity) helper.getLevel().getBlockEntity(absolute);
        SourceAltarStructure.refresh(helper.getLevel(), absolute);
        var saved = altar.saveWithoutMetadata();
        saved.putLong("SourceEnergyHalfUnits", 500);
        altar.load(saved);
        for (int i = 0; i < 8192 && !altar.isOperational(); i++) altar.scanStep(8192);
        helper.assertTrue(altar.isOperational(), "Source altar fixture did not form");
        SourceEnergyNetwork.add(helper.getLevel(), absolute);
        return altar;
    }
}
