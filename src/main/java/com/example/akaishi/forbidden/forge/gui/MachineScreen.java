package com.example.akaishi.forbidden.forge.gui;

import com.example.akaishi.forbidden.visual.api.client.gui.GuiPrimitives;
import com.example.akaishi.forbidden.gui.RitualMenuLayout;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared machine screen. Any menu exposing {@link RitualMenuLayout} may use it; player slots are recognised by their
 * container (the player's {@link Inventory}) rather than by position, so vanilla-ordered menus (storage rows before the
 * hotbar) and {@code MachineMenu} (hotbar first) both draw correctly.
 */
public abstract class MachineScreen<T extends AbstractContainerMenu & RitualMenuLayout> extends AbstractContainerScreen<T> {
    private static final int TEXT = 0xFFF1DBBD;
    private static final int MUTED = 0xFF8E7A6E;
    private static final int EDGE = 0xFF795444;
    private static final int GOLD = 0xFFF6D090;
    private static final int WARNING = 0xFFFFC0A5;
    private final int outputSlot;
    /** Hover hints this frame, in container-local coordinates: clipped text and wordless glyphs show their full meaning. */
    private final List<Hint> hints = new ArrayList<>();

    private record Hint(int left, int top, int width, int height, Component full) { }

    protected MachineScreen(T menu, Inventory inventory, Component title, int outputSlot) {
        super(menu, inventory, title);
        imageWidth = RitualMenuLayout.WIDTH;
        imageHeight = menu.playerSlotsTop() + 89;
        this.outputSlot = outputSlot;
    }

    /** Screens that adopt the ritual-array style draw their own machine sockets in {@link #drawRitualMachine}. */
    protected boolean ritualStyle() { return false; }

    /** Bottom edge of the sunken machine bay in the ritual style. */
    protected int ritualBayBottom() { return menu.playerSlotsTop() - 14; }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        hints.clear();
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (menu.getCarried().isEmpty() && (hoveredSlot == null || !hoveredSlot.hasItem())) {
            int localX = mouseX - leftPos, localY = mouseY - topPos;
            for (Hint hint : hints) {
                if (localX >= hint.left() && localX < hint.left() + hint.width()
                        && localY >= hint.top() && localY < hint.top() + hint.height()) {
                    graphics.renderTooltip(font, hint.full(), mouseX, mouseY);
                    break;
                }
            }
        }
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        if (!ritualStyle()) {
            graphics.drawManaged(() -> drawPanel(graphics));
            return;
        }
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(leftPos, topPos, 0);
            graphics.drawManaged(() -> {
                drawRitualPanel(graphics);
                drawRitualMachine(graphics);
            });
        } finally {
            graphics.pose().popPose();
        }
    }

    private void drawPanel(GuiGraphics graphics) {
        box(graphics, -2, -2, imageWidth + 2, imageHeight + 3, 0xCC100B0F);
        box(graphics, 0, 0, imageWidth, imageHeight, EDGE);
        box(graphics, 1, 1, imageWidth - 1, imageHeight - 1, 0xFF34272B);
        // A one-pixel inner bevel lifts the plate off the world without a texture.
        box(graphics, 2, 1, imageWidth - 2, 2, 0xFF47363A);
        box(graphics, 2, imageHeight - 2, imageWidth - 2, imageHeight - 1, 0xFF261C20);
        // Title rule: a short gold lead and a dim tail under the heading.
        box(graphics, 10, 19, 34, 20, 0xFFBC9369);
        box(graphics, 34, 19, imageWidth - 10, 20, 0xFF4A363A);
        box(graphics, 6, 23, imageWidth - 6, menu.playerSlotsTop() - 18, EDGE);
        box(graphics, 7, 24, imageWidth - 7, menu.playerSlotsTop() - 19, 0xFF21191E);
        box(graphics, 9, menu.playerSlotsTop() - 3, imageWidth - 9, imageHeight - 5, 0xFF21191E);
        for (int column = 3; column <= imageWidth - 6; column += imageWidth - 9) {
            box(graphics, column, 3, column + 3, 6, 0xFFBC9369);
            box(graphics, column, imageHeight - 6, column + 3, imageHeight - 3, 0xFFBC9369);
        }
        for (int index = 0; index < menu.slots.size(); index++) {
            var slot = menu.getSlot(index);
            drawSlot(graphics, index, slot.x, slot.y);
        }
        drawMachineBackground(graphics);
    }

    /** Chamfered plate, title plaque, sunken machine bay and a lighter inventory bed; local coordinates. */
    private void drawRitualPanel(GuiGraphics g) {
        int w = imageWidth, h = imageHeight, top = menu.playerSlotsTop();
        RitualGlyphs.octagon(g, -1, 1, w + 2, h + 1, 7, 0x99000000);
        RitualGlyphs.octagon(g, 0, 0, w, h, 6, RitualGlyphs.RIM);
        RitualGlyphs.octagon(g, 1, 1, w - 2, h - 2, 5, RitualGlyphs.INK);
        g.fill(7, 1, w - 7, 2, RitualGlyphs.HI);
        int plaque = font.width(ritualTitle()) + 26, plaqueX = (w - plaque) / 2;
        RitualGlyphs.groove(g, 12, 9, plaqueX - 4, 9);
        RitualGlyphs.groove(g, plaqueX + plaque + 3, 9, w - 13, 9);
        RitualGlyphs.hexPlaque(g, plaqueX, 3, plaque, 13, RitualGlyphs.GOLD_DIM, RitualGlyphs.DEEP);
        for (int[] stud : new int[][]{{8, 8}, {w - 9, 8}, {8, h - 9}, {w - 9, h - 9}}) {
            RitualGlyphs.diamond(g, stud[0], stud[1], 2, RitualGlyphs.GOLD_DIM);
            RitualGlyphs.dot(g, stud[0], stud[1], RitualGlyphs.GOLD_HI);
        }
        RitualGlyphs.recess(g, 6, 20, w - 6, ritualBayBottom(), RitualGlyphs.DEEP);
        RitualGlyphs.recess(g, RitualMenuLayout.INVENTORY_X - 6, top - 4, w - RitualMenuLayout.INVENTORY_X + 6, h - 4, RitualGlyphs.BED);
        RitualGlyphs.groove(g, RitualMenuLayout.INVENTORY_X - 1, top + 61, w - RitualMenuLayout.INVENTORY_X - 1, top + 61);
        for (Slot slot : menu.slots) {
            if (!isPlayerSlot(slot)) continue;
            boolean hotbar = slot.getContainerSlot() < 9;
            int l = slot.x - 1, t = slot.y - 1, r = slot.x + 17, b = slot.y + 17;
            g.fill(l, t, r, b, hotbar ? RitualGlyphs.RIM : RitualGlyphs.RIM_DIM);
            g.fill(l, t, r - 1, b - 1, RitualGlyphs.WELL);
            g.fill(l, t, r, t + 1, RitualGlyphs.LO);
            g.fill(l, t + 1, l + 1, b, RitualGlyphs.LO);
        }
    }

    /** Ritual-style machine art in local coordinates; the slots themselves still sit at {@code Slot.x/y}. */
    protected void drawRitualMachine(GuiGraphics graphics) { }

    private String ritualTitle() { return GuiPrimitives.clip(font, title.getString(), imageWidth - 48); }

    protected void drawMachineBackground(GuiGraphics graphics) { }

    protected boolean accentSlot(int index) { return false; }

    /** Width available to the title before any header widget; screens with a header button override it. */
    protected int titleWidth() { return imageWidth - 20; }

    /** Player inventory slots, whatever order the menu added them in. */
    protected static boolean isPlayerSlot(Slot slot) { return slot.container instanceof Inventory; }

    private void drawSlot(GuiGraphics graphics, int index, int column, int row) {
        boolean output = index == outputSlot;
        boolean accent = accentSlot(index);
        Slot slot = menu.getSlot(index);
        boolean machine = !isPlayerSlot(slot);
        boolean hotbar = !machine && slot.getContainerSlot() < 9;
        int inset = machine ? 2 : 1;
        int edge = output ? 0xFFC6935F : accent ? 0xFFAB786E : hotbar ? 0xFF93674F : machine ? 0xFF916650 : 0xFF67504A;
        int well = output ? 0xFF382422 : accent ? 0xFF2C1E28 : hotbar ? 0xFF282023 : machine ? 0xFF251A1E : 0xFF21191D;
        int gleam = machine || hotbar ? (output ? 0xFFEDC185 : accent ? 0xFFD29B97 : 0xFFB28665) : 0;
        GuiPrimitives.recessedSlot(graphics, leftPos + column, topPos + row, inset, edge, well, 0xFF100C10, gleam);
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        if (ritualStyle()) {
            String shown = ritualTitle();
            graphics.drawString(font, shown, (imageWidth - font.width(shown)) / 2, 6, RitualGlyphs.GOLD, false);
            if (!shown.equals(title.getString())) hint((imageWidth - font.width(shown)) / 2, 5, font.width(shown), 10, title);
            text(graphics, Component.translatable("container.inventory"), RitualMenuLayout.INVENTORY_X - 1,
                    menu.playerSlotsTop() - 12, imageWidth - 2 * RitualMenuLayout.INVENTORY_X, RitualGlyphs.MUTE, false);
        } else {
            text(graphics, title, 10, 9, titleWidth(), GOLD, false);
            label(graphics, "container.inventory", 12, menu.playerSlotsTop() - 13);
        }
        drawMachineLabels(graphics);
    }

    protected abstract void drawMachineLabels(GuiGraphics graphics);

    /** Hover hint over a local rectangle; used for clipped text and for wordless glyphs such as sockets. */
    protected final void hint(int left, int top, int width, int height, Component full) {
        hints.add(new Hint(left, top, width, height, full));
    }

    /** Draws at native size inside {@code maxWidth}; overflow ends in an ellipsis and keeps a hover tooltip. */
    protected final void text(GuiGraphics graphics, Component component, int column, int row, int maxWidth,
                              int color, boolean shadow) {
        String full = component.getString();
        String shown = GuiPrimitives.clip(font, full, Math.max(0, maxWidth));
        if (!shown.isEmpty()) graphics.drawString(font, shown, column, row, color, shadow);
        if (!shown.equals(full)) hint(column, row - 1, Math.max(0, maxWidth), 10, component);
    }

    protected final void label(GuiGraphics graphics, String key, int column, int row, Object... arguments) {
        boundedLabel(graphics, key, column, row, imageWidth - column - 10, arguments);
    }

    protected final void boundedLabel(GuiGraphics graphics, String key, int column, int row, int maxWidth,
                                      Object... arguments) {
        text(graphics, Component.translatable(key, arguments), column, row, maxWidth, TEXT, false);
    }

    protected final void slotLabel(GuiGraphics graphics, String key, int index) {
        var slot = menu.getSlot(index);
        Component label = Component.translatable(key);
        String full = label.getString();
        String shown = GuiPrimitives.clip(font, full, imageWidth - 20);
        int width = font.width(shown);
        int center = Mth.clamp(slot.x + 8, 10 + width / 2, imageWidth - 10 - width / 2);
        int left = center - width / 2;
        if (ritualStyle()) graphics.drawString(font, shown, left, slot.y - 13, RitualGlyphs.MUTE, false);
        else graphics.drawString(font, shown, left, slot.y - 13, TEXT);
        if (!shown.equals(full)) hint(left, slot.y - 14, width, 10, label);
    }

    protected final void progress(GuiGraphics graphics, int percent, int row) {
        box(graphics, 11, row, imageWidth - 11, row + 6, EDGE);
        int track = imageWidth - 24;
        int filled = Math.round(track * percent / 100f);
        GuiPrimitives.progressBar(graphics, leftPos + 12, topPos + row + 1, track, 4,
                0, filled, 0xFF150F14, 0xFFCA9059);
        if (filled > 0) {
            box(graphics, 12, row + 1, 12 + filled, row + 2, 0xFFF4C285);
        }
        // Quarter notches read progress at a glance; drawn over the fill so they stay visible.
        for (int quarter = 1; quarter < 4; quarter++) {
            int x = 12 + track * quarter / 4;
            box(graphics, x, row + 1, x + 1, row + 5, x < 12 + filled ? 0xFF9E6C43 : 0xFF2C2126);
        }
    }

    protected static int percent(int progress, int duration, boolean ready) {
        return ready ? 100 : duration <= 0 ? 0 : Mth.clamp(Math.round(progress * 100f / duration), 0, 100);
    }

    protected final void status(GuiGraphics graphics, String key, String phase, int percent, int row) {
        boundedStatus(graphics, key, phase, percent, row, imageWidth - 12);
    }

    /** Status line ending at {@code right}; a coloured pip repeats the state so it is not carried by text colour alone. */
    protected final void boundedStatus(GuiGraphics graphics, String key, String phase, int percent, int row, int right) {
        int color = switch (phase) {
            case "ready" -> GOLD;
            case "energy", "biomass", "invalid", "blocked", "owner_only" -> WARNING;
            default -> TEXT;
        };
        boolean warning = color == WARNING;
        int ink = color, numberInk = TEXT;
        // renderLabels already runs in container-local coordinates: fill directly, never through box().
        int cx = 14, cy = row + 3;
        if (ritualStyle()) {
            ink = color == GOLD ? RitualGlyphs.GOLD : warning ? RitualGlyphs.CORAL : RitualGlyphs.BONE;
            numberInk = RitualGlyphs.MUTE;
            RitualGlyphs.diamond(graphics, cx, cy, 2, ink);
            if (warning) RitualGlyphs.dot(graphics, cx, cy, RitualGlyphs.DEEP);
        } else {
            int pip = color == GOLD ? GOLD : warning ? 0xFFE0866A : 0xFF9C7F6A;
            graphics.fill(cx - 1, cy - 2, cx + 1, cy + 3, pip);
            graphics.fill(cx - 2, cy - 1, cx + 2, cy + 2, pip);
            if (warning) graphics.fill(cx - 1, cy, cx + 1, cy + 1, 0xFF34272B);
        }
        int textRight = right;
        if (percent >= 0) {
            Component number = Component.translatable("gui.forbidden_hex.rubedo_machine.percent", percent);
            int numberWidth = font.width(number);
            graphics.drawString(font, number, right - numberWidth, row, numberInk, false);
            textRight -= numberWidth + 6;
        }
        text(graphics, Component.translatable(key), 19, row, textRight - 19, ink, false);
    }

    /** Status kinds for {@link #ritualStatus}. */
    protected static final int RITUAL_CALM = 0, RITUAL_READY = 1, RITUAL_WARN = 2;

    /** Ritual-style status centred in the bay: a diamond repeats the state; an optional percent follows in muted ink. */
    protected final void ritualStatus(GuiGraphics graphics, Component status, int kind, int percent, int row) {
        int color = kind == RITUAL_READY ? RitualGlyphs.GOLD : kind == RITUAL_WARN ? RitualGlyphs.CORAL : RitualGlyphs.BONE;
        String suffix = percent < 0 ? ""
                : "  " + Component.translatable("gui.forbidden_hex.rubedo_machine.percent", percent).getString();
        int suffixWidth = font.width(suffix);
        int textWidth = Math.min(font.width(status), imageWidth - 30 - suffixWidth);
        int left = (imageWidth - (textWidth + suffixWidth + 7)) / 2;
        RitualGlyphs.diamond(graphics, left + 2, row + 3, 2, color);
        if (kind == RITUAL_WARN) RitualGlyphs.dot(graphics, left + 2, row + 3, RitualGlyphs.DEEP);
        text(graphics, status, left + 7, row, textWidth, color, false);
        if (!suffix.isEmpty()) graphics.drawString(font, suffix, left + 7 + textWidth, row, RitualGlyphs.MUTE, false);
    }

    /** Left edges for a row of chips of the given widths, centred on the panel with 4 px gaps. */
    protected final int[] centredRow(int... widths) {
        int total = 4 * Math.max(0, widths.length - 1);
        for (int width : widths) total += width;
        int[] lefts = new int[widths.length];
        int x = (imageWidth - total) / 2;
        for (int i = 0; i < widths.length; i++) {
            lefts[i] = x;
            x += widths[i] + 4;
        }
        return lefts;
    }

    protected final Button action(Component text, int column, int row, int width, int action) {
        return addRenderableWidget(Button.builder(text, button -> {
            if (minecraft != null && minecraft.screen == this && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
            }
        }).bounds(leftPos + column, topPos + row, width, 17).build(MachineButton::new));
    }

    /** Marks a button as the current choice of a toggle group; styled apart from hover and from disabled. */
    protected static void select(Button button, boolean selected) {
        if (button instanceof MachineScreen<?>.MachineButton machine) machine.selected = selected;
    }

    /** In the ritual style, draws a toggle-group button as a side tab instead of a plaque. */
    protected static void asTab(Button button) {
        if (button instanceof MachineScreen<?>.MachineButton machine) machine.tab = true;
    }

    protected final void box(GuiGraphics graphics, int left, int top, int right, int bottom, int color) {
        graphics.fill(leftPos + left, topPos + top, leftPos + right, topPos + bottom, color);
    }

    private final class MachineButton extends Button {
        private boolean selected;
        private boolean tab;

        private MachineButton(Button.Builder builder) { super(builder); }

        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (ritualStyle()) { renderRitual(graphics); return; }
            int left = getX(), top = getY(), right = left + getWidth(), bottom = top + getHeight();
            boolean hot = active && isHoveredOrFocused();
            int edge = selected ? 0xFFD9AE6E : hot ? 0xFFB18759 : active ? EDGE : 0xFF574240;
            int face = selected ? 0xFF2A1D20 : !active ? 0xFF312627 : hot ? 0xFF5D4036 : 0xFF4E3531;
            graphics.fill(left, top, right, bottom, edge);
            graphics.fill(left + 1, top + 1, right - 1, bottom - 1, face);
            if (selected) {
                // Pressed-in well with a gold underline: "this mode is active".
                graphics.fill(left + 1, top + 1, right - 1, top + 2, 0xFF150F12);
                graphics.fill(left + 4, bottom - 3, right - 4, bottom - 2, GOLD);
            } else if (active) {
                graphics.fill(left + 1, top + 1, right - 1, top + 2, hot ? 0xFF7A5646 : 0xFF684838);
            }
            int color = selected ? GOLD : active ? TEXT : MUTED;
            String shown = GuiPrimitives.clip(font, getMessage().getString(), getWidth() - 6);
            int textY = top + (selected ? 4 : 5) - 1;
            graphics.drawString(font, shown, left + (getWidth() - font.width(shown)) / 2, textY, color, !selected && active);
        }

        private void renderRitual(GuiGraphics g) {
            int l = getX(), t = getY(), w = getWidth(), h = getHeight(), r = l + w, b = t + h;
            int textY = t + (h - 8) / 2;
            boolean hot = active && isHoveredOrFocused();
            if (tab && selected) {
                // The live mode: sunk into the bay with a molten edge.
                g.fill(l, t, r, b, RitualGlyphs.GOLD_DIM);
                g.fill(l + 1, t + 1, r - 1, b - 1, 0xFF100D14);
                g.fill(l + 1, t + 1, l + 3, b - 1, RitualGlyphs.GOLD);
                String shown = GuiPrimitives.clip(font, getMessage().getString(), w - 10);
                g.drawString(font, shown, l + 3 + (w - 3 - font.width(shown)) / 2, textY, RitualGlyphs.GOLD, false);
            } else if (tab) {
                // Another mode: a raised key, plainly clickable.
                g.fill(l, t, r, b, hot ? RitualGlyphs.GOLD_DIM : RitualGlyphs.RIM);
                g.fill(l + 1, t + 1, r - 1, b - 1, hot ? 0xFF352D40 : 0xFF2A2433);
                g.fill(l + 1, t + 1, r - 1, t + 2, 0xFF3D3548);
                g.fill(l + 1, b - 2, r - 1, b - 1, 0xFF16121B);
                String shown = GuiPrimitives.clip(font, getMessage().getString(), w - 6);
                g.drawString(font, shown, l + (w - font.width(shown)) / 2, textY, active ? RitualGlyphs.BONE : RitualGlyphs.MUTE, active);
            } else {
                int edge = !active ? RitualGlyphs.RIM_DIM : hot ? RitualGlyphs.GOLD : RitualGlyphs.GOLD_DIM;
                RitualGlyphs.hexPlaque(g, l, t, w, h, edge, hot ? 0xFF3A2E40 : 0xFF2E2433);
                String shown = GuiPrimitives.clip(font, getMessage().getString(), w - 10);
                g.drawString(font, shown, l + (w - font.width(shown)) / 2, textY, active ? RitualGlyphs.BONE : RitualGlyphs.MUTE, active);
            }
        }
    }
}
