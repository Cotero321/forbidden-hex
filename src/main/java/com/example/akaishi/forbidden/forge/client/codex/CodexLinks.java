package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.forge.client.codex.CodexHeldNav.Level;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldNav.View;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.IEventBus;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.List;

final class CodexLinks {
    private static final String KEY = "gui.forbidden_hex.codex.link.";
    private static final int HISTORY_LIMIT = 32;
    private static final int REQUEST_TIMEOUT = 80;
    private record Visit(View view, CodexReadingScreen.Position list) {}
    private static final ArrayDeque<Visit> HISTORY = new ArrayDeque<>();
    private static ClientLevel world;
    private static Request pending;
    private static final long HOLD_MILLIS = 500;
    private static long heldSince = -1;
    private static boolean consumed;
    private static Screen heldScreen;
    private static ItemStack pointed = ItemStack.EMPTY;

    private static View producerOrigin;
    private static View pointedLink;
    private static long pointedAt;

    private record Request(CodexLinkCatalog.Target prose, List<CodexHeldReferencePages.RecipeLink> recipes,
                           ItemStack source, long expires) {}

    private CodexLinks() {}

    static void register(IEventBus bus) {
        bus.addListener(CodexLinks::screenKey);
        bus.addListener(CodexLinks::screenClick);
        bus.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, CodexLinks::tooltip);
    }

    static void pointAt(ItemStack stack) {
        pointed = stack;
        producerOrigin = null;
    }

    static void pointAtProducer(ItemStack stack, View origin) {
        pointed = stack;
        producerOrigin = origin;
    }

    static void pointAtLink(View target, Component label) {
        pointedLink = target;
        pointedAt = Util.getMillis();
    }

    static boolean openPointedLink() {
        Minecraft client = Minecraft.getInstance();
        var target = pointedLink;
        if (target == null || Util.getMillis() - pointedAt > 200 || client.player == null
                || !CodexHeldBook.isReading(client.player) || CodexHeldBook.busyTicks() != 0) return false;
        if (target.level() == Level.BODY) {
            var entry = CodexHeldIndex.entry(target.volume(), target.entry());
            if (!entry.state().readable() || entry.progress().visibleStages() == 0) return false;
        }
        pointAtLink(null, null);
        visit(client.player, target);
        return true;
    }

    static boolean hasLink(ItemStack stack) {
        return !stack.isEmpty() && (CodexIdentification.article(stack) != null || !CodexIdentification.identified(stack) || CodexLinkCatalog.item(stack) != null
                || !CodexHeldReferencePages.links(stack.getItem()).isEmpty());
    }

    private static void tooltip(ItemTooltipEvent event) {
        var client = Minecraft.getInstance();
        var stack = event.getItemStack();
        if (client.player != null && (event.getEntity() == null || event.getEntity() == client.player)
                && !CodexIdentification.identified(stack)) {
            var lines = event.getToolTip();
            lines.clear();
            lines.add(CodexIdentification.name(stack));
            lines.add(CodexIdentification.description(stack).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        if (client.screen instanceof AbstractContainerScreen<?> && hasLink(stack)) {
            event.getToolTip().add(Component.translatable(KEY + "tooltip").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    private static void screenKey(ScreenEvent.KeyPressed.Pre event) {
        if ((event.getModifiers() & GLFW.GLFW_MOD_CONTROL) != 0
                && event.getKeyCode() != GLFW.GLFW_KEY_LEFT_CONTROL && event.getKeyCode() != GLFW.GLFW_KEY_RIGHT_CONTROL) {
            consumed = true;
        }
    }

    private static void screenClick(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getScreen() instanceof ChatScreen && event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && openPointedLink()) {
            Minecraft.getInstance().setScreen(null);
            event.setCanceled(true);
        }
    }

    static void clear() {
        world = null;
        pending = null;
        pointAt(ItemStack.EMPTY);
        pointAtLink(null, null);
        HISTORY.clear();
        heldSince = -1;
        heldScreen = null;
        consumed = false;
    }

    private static boolean heldLookup(Minecraft client) {
        long window = client.getWindow().getWindow();
        boolean ctrl = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL);
        if (!ctrl) {
            heldSince = -1;
            consumed = false;
            return false;
        }
        boolean eligibleScreen = client.screen == null || client.screen instanceof AbstractContainerScreen<?>
                || client.screen instanceof ChatScreen && CodexHeldBook.isReading(client.player);
        boolean sprinting = client.screen == null && !CodexHeldBook.isReading(client.player)
                && client.player.input.hasForwardImpulse();
        if (!client.isWindowActive() || !eligibleScreen || sprinting
                || client.screen == null && CodexHeldBook.bookHand(client.player) == null) consumed = true;
        if (heldSince < 0) {
            heldSince = Util.getMillis();
            heldScreen = client.screen;
        }
        if (heldScreen != client.screen) consumed = true;
        if (consumed || Util.getMillis() - heldSince < HOLD_MILLIS) return false;
        consumed = true;
        return true;
    }

    private static boolean lookupScreen(Screen screen) {
        if (screen instanceof AbstractContainerScreen<?> container) {
            var slot = container.getSlotUnderMouse();
            return slot != null && lookupItem(Minecraft.getInstance(), slot.getItem(), true);
        }
        var client = Minecraft.getInstance();
        return screen instanceof ChatScreen && client.player != null && CodexHeldBook.isReading(client.player)
                && lookupPointed(client, true);
    }

    static void tick(Minecraft client) {
        if (world != client.level) {
            clear();
            world = client.level;
        }
        boolean back = CodexBookKeys.drain(CodexBookKeys.RETURN) > 0;
        LocalPlayer player = client.player;
        if (player == null || !player.isAlive() || player.isSpectator() || player.isSleeping()) {
            clear();
            return;
        }
        if (heldLookup(client)) {
            if (client.screen == null) lookupWorld(client);
            else lookupScreen(client.screen);
        }
        if (client.screen == null) {
            if (back && CodexHeldBook.isReading(player) && CodexHeldBook.busyTicks() == 0 && !HISTORY.isEmpty()) {
                pending = null;
                var visit = HISTORY.removeLast();
                var view = visit.view();
                int page = view.level() == Level.BODY ? Math.min(view.page(), CodexHeldPages.bodySpreads(view) - 1) : view.page();
                CodexHeldBook.followLink(player, new View(view.level(), view.volume(), view.entry(), page, view.material()), true);
                if (visit.list() != null) client.setScreen(new CodexReadingScreen(visit.list()));
            }
        }
        if (pending == null) return;
        if (world == null || CodexHeldBook.bookHand(player) == null || !CodexHeldBook.isReading(player)) {
            pending = null;
        } else if (world.getGameTime() >= pending.expires()) {
            player.displayClientMessage(Component.translatable(KEY + "unavailable"), true);
            pending = null;
        } else if (client.screen == null && CodexHeldIndex.ready() && CodexHeldBook.busyTicks() == 0) {
            var request = pending;
            pending = null;
            jump(player, request);
        }
    }

    private static void lookupWorld(Minecraft client) {
        if (CodexHeldBook.isReading(client.player) && lookupPointed(client, false)) return;
        if (client.level == null) return;
        if (client.hitResult instanceof EntityHitResult hit) {
            open(client, CodexLinkCatalog.entity(hit.getEntity()), List.of(), ItemStack.EMPTY, false);
        } else if (client.hitResult instanceof BlockHitResult hit && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            var state = client.level.getBlockState(hit.getBlockPos());
            var recipes = CodexHeldReferencePages.links(state.getBlock().asItem());
            open(client, CodexLinkCatalog.block(state), recipes, ItemStack.EMPTY, false);
        }
    }

    private static boolean lookupPointed(Minecraft client, boolean closeScreen) {
        if (pointedLink != null && Util.getMillis() - pointedAt <= 200) {
            if (closeScreen) client.setScreen(null);
            return openPointedLink();
        }
        if (producerOrigin == null) return lookupItem(client, pointed, closeScreen);
        if (!producerOrigin.equals(CodexHeldBook.view()) || CodexHeldBook.busyTicks() != 0) return true;
        var link = CodexHeldReferencePages.producer(pointed);
        if (link == null) return true;
        if (closeScreen) client.player.closeContainer();
        visit(client.player, link.view());
        return true;
    }

    private static boolean lookupItem(Minecraft client, ItemStack stack, boolean closeScreen) {
        if (stack.isEmpty()) return false;
        if (CodexIdentification.article(stack) != null) return open(client, null, List.of(), stack, closeScreen);
        return open(client, CodexLinkCatalog.item(stack), CodexHeldReferencePages.links(stack.getItem()), stack, closeScreen);
    }

    private static boolean open(Minecraft client, CodexLinkCatalog.Target prose,
                                List<CodexHeldReferencePages.RecipeLink> recipes, ItemStack source, boolean closeScreen) {
        var player = client.player;
        if (client.level == null || player == null || !player.isAlive() || player.isSpectator() || player.isSleeping()
                || prose == null && recipes.isEmpty() && CodexIdentification.article(source) == null
                && (source.isEmpty() || CodexIdentification.identified(source))) return false;
        if (CodexHeldBook.bookHand(player) == null) {
            player.displayClientMessage(Component.translatable(KEY + "hold_book"), false);
            return true;
        }
        if (closeScreen) {
            if (client.screen instanceof AbstractContainerScreen<?> && !player.containerMenu.getCarried().isEmpty()) {
                player.displayClientMessage(Component.translatable(KEY + "place_stack"), false);
                return true;
            }
            player.closeContainer();
        }
        CodexHeldBook.prepareLink(player);
        pending = new Request(prose, prose == null ? recipes : List.of(), source.copy(), client.level.getGameTime() + REQUEST_TIMEOUT);
        return true;
    }

    private static void jump(LocalPlayer player, Request request) {
        View prose = request.prose() == null ? null : CodexHeldIndex.locate(
                CodexTopicReferences.owner(request.prose().node(), request.prose().reference()));
        var article = CodexIdentification.article(request.source());
        if (article != null || !request.source().isEmpty() && !CodexIdentification.identified(request.source())) {
            View anchor = CodexHeldBook.view();
            if (article != null && CodexIdentification.identified(request.source())) {
                var chapter = CodexHeldIndex.locate(article.chapter());
                if (chapter != null) anchor = chapter;
            }
            visit(player, new View(Level.SPECIMEN, anchor.volume(), anchor.entry(), 0,
                    CodexIdentification.materialKey(request.source())));
            return;
        }
        if (prose != null) {
            var entry = CodexHeldIndex.entry(prose.volume(), prose.entry());
            var target = request.prose();
            int page = -1;
            if (entry.canReadStage(target.stage()) && CodexHeldIndex.canShowItem(request.source())) {
                page = target.reference() == null ? CodexHeldPages.spread(entry, target.stage(), target.paragraph())
                        : CodexHeldReferencePages.spread(entry, target.reference());
            }
            if (page >= 0) {
                visit(player, new View(Level.BODY, prose.volume(), prose.entry(), page));
                return;
            }
        }
        View blocked = prose;
        // A catalogued target owns its discovery gate. Only uncatalogued items use inferred recipes.
        for (var recipe : request.recipes()) {
            var view = CodexHeldIndex.locate(recipe.node());
            if (view == null) continue;
            var entry = CodexHeldIndex.entry(view.volume(), view.entry());
            int page = CodexHeldReferencePages.spread(entry, new CodexGuideReferences.Key(CodexGuideReferences.Kind.RECIPE, recipe.recipe()));
            if (page >= 0) {
                visit(player, new View(Level.BODY, view.volume(), view.entry(), page));
                return;
            }
            if (blocked == null) blocked = view;
        }
        if (blocked != null) {
            var entry = CodexHeldIndex.entry(blocked.volume(), blocked.entry());
            if (entry.state() != CodexHeldIndex.State.HIDDEN) {
                visit(player, new View(Level.ENTRIES, blocked.volume(), blocked.entry(), 0));
            }
            player.displayClientMessage(Component.translatable(KEY + "locked"), true);
        }
    }

    private static void visit(LocalPlayer player, View destination) {
        visit(player, destination, null);
    }

    static void visit(LocalPlayer player, View destination, CodexReadingScreen.Position list) {
        var origin = CodexHeldBook.view();
        if (origin.equals(destination)) return;
        if (HISTORY.size() == HISTORY_LIMIT) HISTORY.removeFirst();
        HISTORY.addLast(new Visit(origin, list));
        pointAt(ItemStack.EMPTY);
        CodexHeldBook.followLink(player, destination, false);
    }
}
