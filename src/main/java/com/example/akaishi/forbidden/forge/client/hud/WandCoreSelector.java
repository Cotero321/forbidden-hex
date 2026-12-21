package com.example.akaishi.forbidden.forge.client.hud;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.forge.client.WandSocketKeybind;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.visual.api.client.gui.GuiPrimitives;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.wand.WandSelectionNetwork;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.visual.ItemTooltipMode;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.ArrayList;

/** A non-focusing HUD overlay. Keyboard mappings continue to belong to the game. */
public final class WandCoreSelector {
    private static final WandCoreSelector INSTANCE = new WandCoreSelector();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int FEEDBACK_MS = 460;
    private static WandSelectionNetwork.Snapshot snapshot;
    private static WandWheelTiming timing;
    private static ItemStack wand = ItemStack.EMPTY;
    private static InteractionHand hand;
    private static int selectedSlot;
    private static Object level;
    private static boolean open, restoreGrab, tooltipDrawing, pageNeedsMotion;
    private static long generation, hoverSince, openedAt;
    private static int page, hovered = -1;
    private static int lastWidth, lastHeight;
    private static double mouseX, mouseY, pageMouseX, pageMouseY;
    private static List<Component> tooltip = List.of();
    private static ItemTooltipMode tooltipMode = ItemTooltipMode.SUMMARY;

    private enum Action { SOCKET, SWAP, UNSOCKET, REJECT }

    private record PendingSelection(long token, long requestId, ClientLevel world, LocalPlayer player,
                                    Action action, ItemStack incoming, ItemStack outgoing, double angle, long deadline) {
        boolean current(long now) { return MC.level == world && MC.player == player && now < deadline; }
    }

    private record Feedback(ClientLevel world, LocalPlayer player, Action action, ItemStack incoming,
                            ItemStack outgoing, double angle, long start) {
        boolean current(long now) {
            return MC.level == world && MC.player == player && validPlayer() && now < start + FEEDBACK_MS;
        }
    }

    private static PendingSelection pending;
    private static Feedback feedback;

    private WandCoreSelector() { }

    public static void register(IEventBus bus) {
        bus.register(INSTANCE);
        WandSelectionNetwork.installClientHandlers(WandCoreSelector::receive, WandCoreSelector::receiveResult, update -> {
            if (open && timing != null && valid()) timing.receive(update, MC.player.tickCount);
        });
    }

    public static boolean isOpen() { return open; }

    public static void tick(boolean pressed, boolean down) {
        long now = Util.getMillis();
        if (pending != null && !pending.current(now)) pending = null;
        if (feedback != null && !feedback.current(now)) feedback = null;
        if (open) {
            if (!valid() || System.nanoTime() - openedAt > 29_000_000_000L) close(false);
            else if (!down) close(true);
        } else if (pressed && down && validPlayer()) {
            ItemStack held = WandItem.heldWand(MC.player);
            if (held.isEmpty()) return;
            hand = MC.player.getMainHandItem() == held ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            wand = stableWand(held);
            selectedSlot = MC.player.getInventory().selected;
            level = MC.level;
            open = true;
            feedback = null;
            openedAt = System.nanoTime();
            snapshot = null;
            page = 0;
            hovered = -1;
            tooltip = List.of();
            lastWidth = lastHeight = 0;
            restoreGrab = MC.mouseHandler.isMouseGrabbed();
            MC.mouseHandler.releaseMouse();
            try {
                WandSelectionNetwork.requestOptions(++generation);
            } catch (RuntimeException exception) {
                close(false);
                LOGGER.error("Unable to open wand core wheel", exception);
                MC.player.displayClientMessage(Component.translatable("gui.forbidden_hex.wand.selection.unavailable"), true);
            }
        }
    }

    private static boolean validPlayer() {
        return MC.player != null && MC.level != null && MC.player.isAlive() && !MC.player.isSpectator()
                && MC.screen == null && !MC.options.hideGui && MC.isWindowActive();
    }

    private static boolean valid() {
        return validPlayer() && MC.level == level && MC.player.getInventory().selected == selectedSlot
                && ItemStack.isSameItemSameTags(stableWand(MC.player.getItemInHand(hand)), wand);
    }

    private static ItemStack stableWand(ItemStack stack) {
        ItemStack copy = stack.copy();
        copy.removeTagKey(WandItem.TAG_EXTRA_REGEN_AT);
        copy.removeTagKey(WandItem.TAG_COOLDOWN_SECONDS);
        copy.removeTagKey(WandItem.TAG_EXTRA_EXACT);
        for (MagicSource source : MagicSource.values()) copy.removeTagKey(WandItem.TAG_EXTRA_PREFIX + source.id());
        return copy;
    }

    private static void receive(WandSelectionNetwork.Snapshot options) {
        if (!open || options.requestId() != generation || !valid()) {
            WandSelectionNetwork.cancel(options.token());
            return;
        }
        snapshot = options;
        timing = new WandWheelTiming(options,wand);
        hovered = -99;
        if (options.hand() != hand) { close(false); return; }
        updateHover();
    }

    private static void receiveResult(WandSelectionNetwork.Result result) {
        if (MC.player == null) return;
        long now = Util.getMillis();
        if (result.token() == 0) {
            if (!open || !valid() || result.requestId() != generation) return;
            MC.player.displayClientMessage(result.message(), true);
            close(false);
            showFeedback(Action.REJECT, ItemStack.EMPTY, ItemStack.EMPTY, 0, now);
            return;
        }
        PendingSelection request = pending;
        // A stale request can have lost its server session and return only the token.
        if (request == null || !request.current(now) || request.token != result.token()
                || (request.requestId != result.requestId() && (result.success() || result.requestId() != 0))) return;
        pending = null;
        MC.player.displayClientMessage(result.message(), true);
        showFeedback(result.success() ? request.action : Action.REJECT, request.incoming, request.outgoing, request.angle, now);
    }

    private static void showFeedback(Action action, ItemStack incoming, ItemStack outgoing, double angle, long now) {
        if (!validPlayer()) return;
        if (!open) feedback = new Feedback(MC.level, MC.player, action, incoming, outgoing, angle, now);
        var sound = switch (action) {
            case SOCKET -> AkaishiForbiddenSounds.WAND_SOCKET;
            case SWAP -> AkaishiForbiddenSounds.WAND_SWAP;
            case UNSOCKET -> AkaishiForbiddenSounds.WAND_UNSOCKET;
            case REJECT -> AkaishiForbiddenSounds.WORD_UI_REJECT;
        };
        com.example.akaishi.forbidden.forge.magic.sound.SpellSoundHandler.INSTANCE.playPlan(
                com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.ui(sound.get(), action == Action.REJECT));
    }

    private static void submit(int slot, ItemStack incoming, double angle) {
        ItemStack outgoing = snapshot.equipped();
        Action action = slot == WandSelectionNetwork.REMOVE_SLOT ? Action.UNSOCKET
                : outgoing.isEmpty() ? Action.SOCKET : Action.SWAP;
        pending = new PendingSelection(snapshot.token(), snapshot.requestId(), MC.level, MC.player,
                action, incoming.copy(), outgoing.copy(), angle, Util.getMillis() + 10_000);
        WandSelectionNetwork.select(snapshot.token(), slot);
    }

    public static void close(boolean confirm) {
        if (!open) return;
        if (confirm && valid()) updateHover();
        boolean choose = confirm && valid() && snapshot != null && hovered >= 0 && !pageNeedsMotion;
        if (snapshot != null && MC.getConnection() != null) {
            if (choose) {
                var candidate = snapshot.candidates().get(hovered);
                double angle = Math.PI * 2 * (hovered - page * perPage()) / visibleCount() - Math.PI / 2;
                submit(candidate.slot(), candidate.stack(), angle);
            } else WandSelectionNetwork.cancel(snapshot.token());
        }
        finishClose();
    }

    /** Local cleanup after either a confirmation or a cancellation has already been sent. */
    private static void finishClose() {
        open = false;
        snapshot = null;
        timing = null;
        level = null;
        tooltip = List.of();
        wand = ItemStack.EMPTY;
        if (restoreGrab && MC.screen == null && MC.player != null && MC.isWindowActive()) MC.mouseHandler.grabMouse();
        restoreGrab = false;
        pageNeedsMotion = false;
    }

    private static int perPage() { return MC.getWindow().getGuiScaledHeight() < 260 ? 4 : 8; }
    private static int pages() { return snapshot == null ? 1 : Math.max(1, (snapshot.candidates().size() + perPage() - 1) / perPage()); }
    private static int visibleCount() { return snapshot == null ? 0 : Math.min(perPage(), snapshot.candidates().size() - page * perPage()); }
    private static double diameter() { return Math.max(48, Math.min(192, Math.min(MC.getWindow().getGuiScaledWidth() - 40, MC.getWindow().getGuiScaledHeight() - 84))); }
    private static double cx() { return MC.getWindow().getGuiScaledWidth() / 2.0; }
    private static double cy() { return MC.getWindow().getGuiScaledHeight() / 2.0 - 16; }

    private static void updateHover() {
        var window = MC.getWindow();
        int width = window.getGuiScaledWidth(), height = window.getGuiScaledHeight();
        mouseX = MC.mouseHandler.xpos() * width / Math.max(1, window.getScreenWidth());
        mouseY = MC.mouseHandler.ypos() * height / Math.max(1, window.getScreenHeight());
        if (width != lastWidth || height != lastHeight) {
            if (lastHeight > 0 && snapshot != null) {
                pageNeedsMotion = true;
                pageMouseX = mouseX;
                pageMouseY = mouseY;
            }
            lastWidth = width;
            lastHeight = height;
            page = Math.min(page, pages() - 1);
        }
        if (pageNeedsMotion && Math.hypot(mouseX - pageMouseX, mouseY - pageMouseY) > 3) pageNeedsMotion = false;
        int next = -1;
        double dx = mouseX - cx(), dy = mouseY - cy(), distance = Math.hypot(dx, dy);
        double radius = diameter() / 2;
        if (distance < radius * .30) next = -2; // Center is the equipped core, never a preview.
        else if (!pageNeedsMotion && distance <= radius + 9 && visibleCount() > 0) {
            double angle = Math.atan2(dy, dx) + Math.PI / 2;
            int sector = Math.floorMod((int) Math.floor(angle / (Math.PI * 2) * visibleCount() + .5), visibleCount());
            next = page * perPage() + sector;
        }
        var mode = ItemTooltipMode.select(Screen.hasShiftDown(), Screen.hasControlDown());
        if (next != hovered || mode != tooltipMode) {
            if (next != hovered) hoverSince = System.nanoTime();
            hovered = next;
            tooltipMode = mode;
            ItemStack stack = next == -2 && snapshot != null ? snapshot.equipped()
                    : next >= 0 ? snapshot.candidates().get(next).stack() : ItemStack.EMPTY;
            tooltip = stack.isEmpty() ? next == -2 ? List.of(Component.translatable("gui.forbidden_hex.wand.selection.no_core")) : List.of() : Screen.getTooltipFromItem(MC, stack).stream().map(line -> {
                var copy = line.copy();
                var color = copy.getStyle().getColor();
                if (color != null && color.getValue() == 0x555555) copy.withStyle(style -> style.withColor(0xb7bcc8));
                return (Component) copy;
            }).toList();
            if (next == -2 && !stack.isEmpty()) {
                List<Component> lines = new ArrayList<>(tooltip);
                lines.add(Component.translatable("gui.forbidden_hex.wand.selection.remove_hint"));
                tooltip = List.copyOf(lines);
            }
        }
    }

    private static void turnPage(int direction) {
        if (pages() <= 1) return;
        page = Math.floorMod(page + direction, pages());
        hovered = -1;
        tooltip = List.of();
        pageNeedsMotion = true;
        pageMouseX = mouseX;
        pageMouseY = mouseY;
    }


    private static void renderWheel(GuiGraphics graphics) {
        int centerX = (int) Math.round(cx()), centerY = (int) Math.round(cy());
        int radius = (int) Math.round(diameter() / 2);
        int tileRadius = (int) Math.round(Math.min(32, diameter() * .19) / 2);
        int opacity = (int) (255 * ForbiddenVisualConfig.WAND_WHEEL_OPACITY.get());
        int count = visibleCount();
        graphics.drawManaged(() -> {
            GuiPrimitives.outlinedDisk(graphics, centerX, centerY, radius, 1, 0xB3BEAC82, opacity << 24 | 0x0C101A);
            for (int index = 0; index < count; index++) {
                double angle = Math.PI * 2 * index / count - Math.PI / 2;
                int iconX = centerX + (int) Math.round(Math.cos(angle) * radius * .74);
                int iconY = centerY + (int) Math.round(Math.sin(angle) * radius * .74);
                boolean selected = page * perPage() + index == hovered;
                GuiPrimitives.outlinedDisk(graphics, iconX, iconY, tileRadius, selected ? 3 : 1,
                        selected ? 0xFFFFDF88 : 0xA69A96A8, selected ? 0xCC6A532A : 0xB81C1E2C);
            }
            GuiPrimitives.outlinedDisk(graphics, centerX, centerY, tileRadius, hovered == -2 ? 3 : 2,
                    hovered == -2 ? 0xFFFFDF88 : 0xFFB7A57E, 0xCC282430);
        });
        for (int index = 0; index < count; index++) {
            double angle = Math.PI * 2 * index / count - Math.PI / 2;
            int iconX = centerX + (int) Math.round(Math.cos(angle) * radius * .74);
            int iconY = centerY + (int) Math.round(Math.sin(angle) * radius * .74);
            drawIcon(graphics, snapshot.candidates().get(page * perPage() + index).stack(), iconX, iconY, tileRadius);
            if (timing != null) timing.badge(graphics, MC.font, page * perPage() + index, iconX, iconY,
                    tileRadius, MC.player.tickCount);
        }
        drawIcon(graphics, snapshot == null ? WandItem.spell(wand) : snapshot.equipped(), centerX, centerY, tileRadius);
        if (timing != null) {
            timing.badge(graphics, MC.font, -2, centerX, centerY, tileRadius, MC.player.tickCount);
            timing.center(graphics, centerX, centerY, tileRadius, MC.player.tickCount);
        }
        Component channel = timing == null ? null : timing.channelStatus();
        Component title = channel == null ? Component.translatable("gui.forbidden_hex.wand.selection.title") : channel;
        var lines = MC.font.split(title, Math.max(1, lastWidth - 12));
        int titleY = centerY - radius - 14 - (lines.size()-1) * MC.font.lineHeight;
        for (var line : lines) {
            graphics.drawCenteredString(MC.font, line, centerX, titleY, channel == null ? 0xFFEEE7D7 : 0xFFB2F6F0);
            titleY += MC.font.lineHeight;
        }
        if (pages() > 1) {
            graphics.drawCenteredString(MC.font, Component.translatable("gui.forbidden_hex.wand.selection.pages", page + 1, pages()),
                    centerX, centerY + radius + 5, 0xFFFFDF88);
        }
        Component hint = Component.translatable(snapshot == null ? "gui.forbidden_hex.wand.selection.loading"
                : snapshot.candidates().isEmpty() ? "gui.forbidden_hex.wand.selection.empty"
                : pages() > 1 ? "gui.forbidden_hex.wand.selection.hint" : "gui.forbidden_hex.wand.selection.hint_single",
                WandSocketKeybind.mapping().getTranslatedKeyMessage());
        int hintY = centerY + radius + 19;
        for (var line : MC.font.split(hint, Math.max(1, Math.min(280, lastWidth - 12)))) {
            graphics.drawCenteredString(MC.font, line, centerX, hintY, 0xFFC4C6D0);
            hintY += MC.font.lineHeight;
        }
        if (snapshot != null && !snapshot.equipped().isEmpty()) {
            Component removeHint = Component.translatable("gui.forbidden_hex.wand.selection.remove_hint");
            for (var line : MC.font.split(removeHint, Math.max(1, Math.min(280, lastWidth - 12)))) {
                graphics.drawCenteredString(MC.font, line, centerX, hintY, 0xFFC4C6D0);
                hintY += MC.font.lineHeight;
            }
        }
    }

    private static void drawIcon(GuiGraphics graphics, ItemStack stack, int centerX, int centerY, int tileRadius) {
        if (stack.isEmpty()) return;
        float scale = Math.min(1, (tileRadius - 1) / 8f);
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(centerX, centerY, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.renderItem(stack, -8, -8);
        } finally {
            graphics.pose().popPose();
        }
    }

    private static void renderFeedback(GuiGraphics graphics, Feedback cue, long elapsed) {
        // Keep the moving icon and the widest ring clear of the aim reticle.
        int x = (int) Math.round(cx()), y = (int) Math.round(cy() - 9);
        int radius = (int) Math.round(Math.min(25, diameter() * .19) / 2);
        if (cue.action == Action.REJECT) {
            int strength = (int) (210 * Math.max(0, 1 - elapsed / 280f));
            if (strength == 0) return;
            int color = strength << 24 | 0xf09283;
            graphics.drawManaged(() -> {
                graphics.vLine(x - radius, y - 5, y + 5, color);
                graphics.vLine(x + radius, y - 5, y + 5, color);
                graphics.hLine(x - 3, x + 3, y + radius, color);
            });
            return;
        }

        boolean removing = cue.action == Action.UNSOCKET;
        int rgb = removing ? 0xc6b6df : 0xffd58d;
        float travel = Math.min(1, elapsed / (removing ? 210f : 155f));
        double reach = Math.min(33, diameter() * .28);
        double startX = Math.cos(cue.angle) * reach;
        double startY = Math.min(5, Math.sin(cue.angle) * reach);
        if (removing) {
            drawExitingCore(graphics, cue.outgoing, x, y, radius, travel, rgb);
        } else {
            if (cue.action == Action.SWAP) {
                drawExitingCore(graphics, cue.outgoing, x, y, Math.max(3, radius - 1), travel, 0xc6b6df);
            }
            double remaining = (1 - travel) * (1 - travel);
            int iconX = x + (int) Math.round(startX * remaining);
            int iconY = y + (int) Math.round(startY * remaining);
            if (elapsed < 310) drawIcon(graphics, cue.incoming, iconX, iconY, radius);
        }

        float edgeAge = removing ? elapsed / 360f : (elapsed - 100) / 360f;
        if (edgeAge < 0 || edgeAge >= 1) return;
        int edgeRadius = radius + (removing ? Math.round(4 * edgeAge) : 3 - Math.round(3 * Math.min(1, edgeAge * 3)));
        int alpha = (int) (228 * (1 - edgeAge * edgeAge));
        graphics.drawManaged(() -> GuiPrimitives.outlinedDisk(graphics, x, y, edgeRadius, 1, alpha << 24 | rgb, 0));
    }

    private static void drawExitingCore(GuiGraphics graphics, ItemStack core, int x, int y, int radius, float t, int rgb) {
        if (t >= 1 || core.isEmpty()) return;
        float distance = t * (.65f + .35f * t);
        int ox = x + Math.round(27 * distance), oy = y - Math.round(15 * distance);
        int alpha = (int) (185 * (1 - t));
        graphics.fill(ox - 4, oy + 2, ox - 2, oy + 3, alpha << 24 | rgb);
        drawIcon(graphics, core, ox, oy, Math.max(2, Math.round(radius * (1 - .66f * t))));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void mouseButton(InputEvent.MouseButton.Pre event) {
        if (!open) return;
        // Let vanilla clear keys held before opening (e.g. right-click casting).
        if (event.getAction() == GLFW.GLFW_RELEASE) return;
        // The wheel key can itself be rebound to a mouse button; let that mapping see both edges.
        if (WandSocketKeybind.mapping().matchesMouse(event.getButton())) return;
        updateHover();
        if (event.getAction() == GLFW.GLFW_PRESS && event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                && valid() && snapshot != null && hovered == -2 && !snapshot.equipped().isEmpty()
                && MC.getConnection() != null) {
            submit(WandSelectionNetwork.REMOVE_SLOT, ItemStack.EMPTY, 0);
            finishClose();
            event.setCanceled(true);
            return;
        }
        if (event.getAction() == GLFW.GLFW_PRESS && event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT && pages() > 1
                && mouseY >= cy() + diameter() / 2 && mouseY <= cy() + diameter() / 2 + 20
                && Math.abs(mouseX - cx()) <= 60) turnPage(mouseX < cx() ? -1 : 1);
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void scroll(InputEvent.MouseScrollingEvent event) {
        if (!open) return;
        updateHover();
        if (event.getScrollDelta() != 0) turnPage(event.getScrollDelta() < 0 ? 1 : -1);
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void interaction(InputEvent.InteractionKeyMappingTriggered event) {
        if (!open) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public void frame(TickEvent.RenderTickEvent event) {
        if (!open || event.phase != TickEvent.Phase.START) return;
        if (!valid()) { close(false); return; }
        updateHover();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void render(RenderGuiEvent.Post event) {
        long now = Util.getMillis();
        if (open ? !valid() : feedback == null || !feedback.current(now)) return;
        var graphics = event.getGuiGraphics();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300);
        try {
            if (!open) {
                renderFeedback(graphics, feedback, now - feedback.start);
                return;
            }
            updateHover();
            renderWheel(graphics);
            graphics.flush();
            if (tooltip.isEmpty() || System.nanoTime() - hoverSince < ForbiddenVisualConfig.WAND_WHEEL_TOOLTIP_DELAY.get() * 1_000_000L) return;
            tooltipDrawing = true;
            try {
                var lines = timing == null ? tooltip : timing.tooltip(tooltip, hovered, MC.player.tickCount);
                graphics.renderComponentTooltip(MC.font,lines,(int)mouseX,(int)mouseY);
            }
            finally { tooltipDrawing = false; }
        } finally {
            graphics.flush();
            graphics.pose().popPose();
        }
    }

    @SubscribeEvent
    public void tooltipColor(RenderTooltipEvent.Color event) {
        if (!tooltipDrawing) return;
        int alpha = (int) (255 * ForbiddenVisualConfig.WAND_WHEEL_TOOLTIP_OPACITY.get());
        event.setBackgroundStart(alpha << 24 | 0x10101c);
        event.setBackgroundEnd(alpha << 24 | 0x10101c);
    }

    @SubscribeEvent
    public void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        close(false);
        pending = null;
        feedback = null;
        generation++;
    }
}
