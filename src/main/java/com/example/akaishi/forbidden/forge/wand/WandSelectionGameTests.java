package com.example.akaishi.forbidden.forge.wand;

import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.wand.WandSelectionNetwork;
import com.example.akaishi.forbidden.wand.WandSelectionService;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class WandSelectionGameTests {
    private WandSelectionGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void noWandEmptyOptionsAndRequestGenerationAreHandled(GameTestHelper helper) {
        withPlayer(helper, player -> {
            player.getInventory().clearContent();
            helper.assertTrue(WandSelectionService.open(player, 10) == null,
                    "A selection opened without a real held wand");
            ItemStack wand = equip(player);
            var empty = Objects.requireNonNull(WandSelectionService.open(player, 11));
            helper.assertTrue(empty.requestId() == 11 && empty.equipped().isEmpty()
                            && empty.candidates().isEmpty(),
                    "An empty wand/inventory did not produce a valid empty snapshot");
            player.getInventory().setItem(1, core(1));
            var latest = Objects.requireNonNull(WandSelectionService.open(player, 12));
            WandSelectionService.cancel(player, empty.token());
            var result = WandSelectionService.confirm(player, latest.token(), 1);
            helper.assertTrue(result.success() && result.requestId() == 12
                            && same(WandItem.spell(wand), core(1)),
                    "An older response/cancel invalidated the current request generation");
        });
    }

    @GameTest(template = "brewing_empty")
    public static void thirdCoreIsSelectableAndOldCoreReturnsToItsExactSlot(GameTestHelper helper) {
        withPlayer(helper, player -> {
            ItemStack wand = equip(player);
            ItemStack old = core(10);
            WandItem.setSpell(wand, old);
            for (int slot = 1; slot <= 3; slot++) player.getInventory().setItem(slot, core(slot));
            var snapshot = open(player);
            helper.assertTrue(snapshot.candidates().size() == 3 && same(snapshot.equipped(), old),
                    "Opening lost a candidate or changed the center core");
            ItemStack third = player.getInventory().getItem(3).copy();
            helper.assertTrue(WandSelectionService.confirm(player, snapshot.token(), 3).success(),
                    "Explicit selection could not reach the third core");
            helper.assertTrue(same(WandItem.spell(wand), third) && same(player.getInventory().getItem(3), old)
                            && same(player.getInventory().getItem(1), core(1))
                            && same(player.getInventory().getItem(2), core(2)),
                    "Swap lost, duplicated, or moved an unselected core");
            helper.assertTrue(!WandSelectionService.confirm(player, snapshot.token(), 1).success()
                            && same(WandItem.spell(wand), third) && same(player.getInventory().getItem(3), old),
                    "Replayed token performed a second swap");
        });
    }

    @GameTest(template = "brewing_empty")
    public static void sameNameCoresRemainSeparateAndNbtMutationRejectsConfirmation(GameTestHelper helper) {
        withPlayer(helper, player -> {
            ItemStack wand = equip(player);
            player.getInventory().setItem(4, core(4));
            player.getInventory().setItem(8, core(8));
            var snapshot = open(player);
            helper.assertTrue(snapshot.candidates().size() == 2
                            && snapshot.candidates().get(0).slot() == 4 && snapshot.candidates().get(1).slot() == 8
                            && snapshot.candidates().get(0).stack().getHoverName()
                            .equals(snapshot.candidates().get(1).stack().getHoverName()),
                    "Same-name, different-NBT physical cores were merged or reordered");
            player.getInventory().getItem(8).getOrCreateTag().putInt(MagicCoreItem.LEVEL_TAG, 999);
            helper.assertTrue(!WandSelectionService.confirm(player, snapshot.token(), 8).success()
                            && WandItem.spell(wand).isEmpty()
                            && player.getInventory().getItem(8).getTag().getInt(MagicCoreItem.LEVEL_TAG) == 999,
                    "Changed candidate was equipped or overwritten by an old snapshot");
            helper.assertTrue(WandSelectionService.confirm(player, open(player).token(), 8).success(),
                    "Refreshed selection rejected an uninscribed core");
        });
    }

    @GameTest(template = "brewing_empty")
    public static void snapshotCannotSupplyItemsAndForgedSlotConsumesSession(GameTestHelper helper) {
        withPlayer(helper, player -> {
            ItemStack wand = equip(player);
            player.getInventory().setItem(1, core(1));
            var snapshot = open(player);
            snapshot.candidates().get(0).stack().getOrCreateTag().putInt(MagicCoreItem.LEVEL_TAG, 99);
            helper.assertTrue(WandSelectionService.confirm(player, snapshot.token(), 1).success()
                            && same(WandItem.spell(wand), core(1)),
                    "Mutable display snapshot altered server-authoritative item contents");
            player.getInventory().setItem(1, core(2));
            var forged = open(player);
            helper.assertTrue(!WandSelectionService.confirm(player, forged.token(), 40).success()
                            && !WandSelectionService.confirm(player, forged.token(), 1).success()
                            && same(WandItem.spell(wand), core(1)),
                    "Forged slot selected an item or its failed session could be replayed");
        });
    }

    @GameTest(template = "brewing_empty")
    public static void movingInventoryOrChangingHotbarRejectsStaleSelection(GameTestHelper helper) {
        withPlayer(helper, player -> {
            ItemStack wand = equip(player);
            player.getInventory().setItem(1, core(1));
            var moved = open(player);
            player.getInventory().setItem(2, player.getInventory().removeItemNoUpdate(1));
            helper.assertTrue(!WandSelectionService.confirm(player, moved.token(), 1).success()
                            && same(player.getInventory().getItem(2), core(1)) && WandItem.spell(wand).isEmpty(),
                    "Moved inventory core was selected using its previous slot");
            var changedHotbar = open(player);
            player.getInventory().selected = 3;
            helper.assertTrue(!WandSelectionService.confirm(player, changedHotbar.token(), 2).success()
                            && WandItem.spell(wand).isEmpty(),
                    "Selection followed a changed hotbar target");
        });
    }

    @GameTest(template = "brewing_empty")
    public static void identicalReplacementWandAndChangedWandNbtAreRejected(GameTestHelper helper) {
        withPlayer(helper, player -> {
            ItemStack original = equip(player);
            player.getInventory().setItem(1, core(1));
            var replaced = open(player);
            player.setItemInHand(InteractionHand.MAIN_HAND, original.copy());
            helper.assertTrue(!WandSelectionService.confirm(player, replaced.token(), 1).success(),
                    "A different wand with identical contents inherited the old wand's session");
            var changed = open(player);
            player.getMainHandItem().setHoverName(Component.literal("changed wand"));
            helper.assertTrue(!WandSelectionService.confirm(player, changed.token(), 1).success()
                            && WandItem.spell(player.getMainHandItem()).isEmpty(),
                    "Changed wand identity/content was accepted");
        });
    }

    @GameTest(template = "brewing_empty")
    public static void mainHandHasPriorityAndOffhandSelectionStaysBound(GameTestHelper helper) {
        withPlayer(helper, player -> {
            ItemStack main = equip(player);
            ItemStack off = new ItemStack(AkaishiWandItems.wand.get());
            player.setItemInHand(InteractionHand.OFF_HAND, off);
            player.getInventory().setItem(1, core(1));
            var both = open(player);
            helper.assertTrue(both.hand() == InteractionHand.MAIN_HAND
                            && WandSelectionService.confirm(player, both.token(), 1).success()
                            && same(WandItem.spell(main), core(1)) && WandItem.spell(off).isEmpty(),
                    "Two-wand selection did not prefer the main hand");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            player.getInventory().setItem(1, core(2));
            var offOnly = open(player);
            helper.assertTrue(offOnly.hand() == InteractionHand.OFF_HAND
                            && WandSelectionService.confirm(player, offOnly.token(), 1).success()
                            && same(WandItem.spell(off), core(2)) && player.getInventory().getItem(1).isEmpty(),
                    "Offhand selection failed or left an extra copy of a core");
            var offStale = open(player);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AkaishiWandItems.wand.get()));
            helper.assertTrue(!WandSelectionService.confirm(player, offStale.token(), 1).success(),
                    "An offhand session survived a change in the real target hand");
        });
    }

    @GameTest(template = "brewing_empty")
    public static void regenAndCastingAccountsStayLiveWhileChoosing(GameTestHelper helper) {
        withPlayer(helper, player -> {
            ItemStack wand = equip(player);
            player.getInventory().setItem(1, core(1));
            ItemStack storedWand = new ItemStack(AkaishiWandItems.wand.get());
            player.getInventory().setItem(2, storedWand);
            var snapshot = open(player);
            WandItem.setExtra(wand, MagicSource.LIFE, 13.5f);
            WandItem.setExtraRegenAt(wand, 12345L);
            WandItem.setCooldownSeconds(wand, 2.5f);
            WandItem.setExtra(storedWand, MagicSource.DARK, 4.25f);
            WandItem.setExtraRegenAt(storedWand, 12345L);
            player.startUsingItem(InteractionHand.MAIN_HAND);
            helper.assertTrue(WandSelectionService.confirm(player, snapshot.token(), 1).success(),
                    "Existing using-item or account updates acquired a new swapping restriction");
            helper.assertTrue(WandItem.extra(wand, MagicSource.LIFE) == 13.5f
                            && WandItem.extraRegenAt(wand) == 12345L && WandItem.cooldownSeconds(wand) == 2.5f
                            && WandItem.extra(storedWand, MagicSource.DARK) == 4.25f
                            && same(WandItem.spell(wand), core(1)),
                    "Selection restored stale resources/cooldown or lost the selected core");
        });
    }

    @GameTest(template = "brewing_empty")
    public static void cancelReopenAndWrongTokensCannotExchangeItems(GameTestHelper helper) {
        withPlayer(helper, player -> {
            ItemStack wand = equip(player);
            player.getInventory().setItem(1, core(1));
            var cancelled = open(player);
            WandSelectionService.cancel(player, cancelled.token());
            helper.assertTrue(!WandSelectionService.confirm(player, cancelled.token(), 1).success(),
                    "Cancelled selection still exchanged items");
            var older = open(player);
            var newer = open(player);
            WandSelectionService.cancel(player, older.token());
            helper.assertTrue(!WandSelectionService.confirm(player, older.token(), 1).success()
                            && WandSelectionService.confirm(player, newer.token(), 1).success()
                            && same(WandItem.spell(wand), core(1)),
                    "An old token affected a newer session");
        });
    }

    @GameTest(template = "brewing_empty")
    public static void lifecycleCleanupAndDeathRejectOldSelections(GameTestHelper helper) {
        withPlayer(helper, player -> {
            ItemStack wand = equip(player);
            player.getInventory().setItem(1, core(1));
            var logout = open(player);
            WandSelectionLifecycle.logout(new PlayerEvent.PlayerLoggedOutEvent(player));
            helper.assertTrue(!WandSelectionService.confirm(player, logout.token(), 1).success(),
                    "Logout left a live session");
            var dimension = open(player);
            WandSelectionLifecycle.dimension(new PlayerEvent.PlayerChangedDimensionEvent(player, Level.OVERWORLD,
                    Level.NETHER));
            helper.assertTrue(!WandSelectionService.confirm(player, dimension.token(), 1).success(),
                    "Dimension-change event left a live session");
            var dead = open(player);
            player.setHealth(0f);
            helper.assertTrue(!WandSelectionService.confirm(player, dead.token(), 1).success()
                            && WandItem.spell(wand).isEmpty() && same(player.getInventory().getItem(1), core(1)),
                    "Dead player exchanged items");
        });
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 640)
    public static void idleSelectionExpiresWithoutChangingInventory(GameTestHelper helper) {
        Player player = helper.makeMockPlayer();
        player.setUUID(UUID.randomUUID());
        ItemStack wand = equip(player);
        player.getInventory().setItem(1, core(1));
        var snapshot = open(player);
        helper.runAfterDelay(WandSelectionService.SESSION_TICKS + 1L, () -> {
            try {
                helper.assertTrue(!WandSelectionService.confirm(player, snapshot.token(), 1).success()
                                && WandItem.spell(wand).isEmpty() && same(player.getInventory().getItem(1), core(1)),
                        "Expired selection exchanged or lost items");
                helper.succeed();
            } finally {
                WandSelectionService.clear(player);
                player.discard();
            }
        });
    }

    private static ItemStack equip(Player player) {
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        ItemStack wand = new ItemStack(AkaishiWandItems.wand.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        return wand;
    }

    private static ItemStack core(int level) {
        ItemStack core = new ItemStack(AkaishiMagicItems.core(MagicSource.LIFE).get());
        core.getOrCreateTag().putInt(MagicCoreItem.LEVEL_TAG, level);
        return core;
    }

    private static WandSelectionNetwork.Snapshot open(Player player) {
        return Objects.requireNonNull(WandSelectionService.open(player), "Cannot open a valid selection");
    }

    private static boolean same(ItemStack left, ItemStack right) {
        return left.getCount() == right.getCount() && ItemStack.isSameItemSameTags(left, right);
    }

    private static void withPlayer(GameTestHelper helper, Consumer<Player> test) {
        Player player = helper.makeMockPlayer();
        player.setUUID(UUID.randomUUID());
        try {
            test.accept(player);
        } finally {
            WandSelectionService.clear(player);
            player.discard();
        }
        helper.succeed();
    }

}
