package com.example.akaishi.forbidden.brewing.client;

import com.example.akaishi.forbidden.brewing.CrucibleInventory;
import com.example.akaishi.forbidden.brewing.CrucibleMenu;
import com.example.akaishi.forbidden.forge.gui.MachineScreen;
import com.example.akaishi.forbidden.forge.gui.RitualGlyphs;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * Ritual-style crucible (2026-11-25 v3.5): the active 5x5 brewing or 3x3 crafting grid of compact sockets fills the
 * centre; previews and the bottle sit in the right column with the Brew key under them. Mode tabs, the water gauge and
 * legacy recovery share the left column. An engraved channel under the grid fills with heating. Slots stay at
 * {@code Slot.x/y}.
 */
public final class CrucibleScreen extends MachineScreen<CrucibleMenu> {
    private static final String LANG = "gui.forbidden_hex.crucible.";
    private static final int COL_X = 9, COL_W = 52, TAB_1 = 30, TAB_2 = 49, GAUGE_ROW = 76, WATER_ROW = 84,
            RECOVER_ROW = 100, START_ROW = 116, CHANNEL_ROW = 134, STATUS_ROW = 140, WATER_MAX = 1000;
    private Button brewTab, craftTab, brew, recover;

    public CrucibleScreen(CrucibleMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, -1);
    }

    @Override protected boolean ritualStyle() { return true; }

    @Override protected void init() {
        super.init();
        brewTab = action(text("brew_mode"), COL_X, TAB_1, COL_W, 0);
        craftTab = action(text("craft_mode"), COL_X, TAB_2, COL_W, 1);
        asTab(brewTab);
        asTab(craftTab);
        Component start = text("start");
        int width = Math.max(48, font.width(start) + 14);
        int left = Math.min(imageWidth - 8 - width, cx(CrucibleInventory.BOTTLE) - width / 2);
        brew = action(start, left, START_ROW, width, 2);
        brew.setTooltip(Tooltip.create(text("delivery")));
        recover = action(text("recover"), COL_X, RECOVER_ROW, COL_W, 3);
        recover.setTooltip(Tooltip.create(text("recover")));
        updateButtons();
    }

    private static Component text(String key, Object... args) { return Component.translatable(LANG + key, args); }

    private void updateButtons() {
        boolean craft = menu.mode() == 1;
        brewTab.active = craft && menu.canSwitch();
        craftTab.active = !craft && menu.canSwitch();
        select(brewTab, !craft);
        select(craftTab, craft);
        brew.active = menu.status() == CrucibleInventory.READY || menu.status() == CrucibleInventory.LEGACY;
        recover.visible = menu.status() == CrucibleInventory.LEGACY;
        recover.active = recover.visible && menu.canRecover();
    }

    @Override protected void containerTick() { super.containerTick(); updateButtons(); }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (hoveredSlot != null && hoveredSlot.index >= CrucibleMenu.PREVIEW_START && hoveredSlot.index < CrucibleMenu.PLAYER_START) {
            if (!hoveredSlot.hasItem()) graphics.renderTooltip(font, text("preview_only"), mouseX, mouseY);
        } else if (hoveredSlot != null && hoveredSlot.index < CrucibleMenu.PREVIEW_START && !menu.getCarried().isEmpty()
                && menu.editable() && !hoveredSlot.mayPlace(menu.getCarried())) {
            graphics.renderTooltip(font, text("rejected"), mouseX, mouseY);
        }
    }

    private int cx(int slot) { return menu.getSlot(slot).x + 8; }

    private int status() { return menu.status(); }

    private boolean warning() {
        int s = status();
        return s == CrucibleInventory.WATER || s == CrucibleInventory.HEAT || s == CrucibleInventory.BOTTLES
                || s == CrucibleInventory.INVALID || s == CrucibleInventory.AMBIGUOUS;
    }

    /** Heating share: active batches report progress, idle pots their heating ticks; both run to 100. */
    private int heat() { return Mth.clamp(menu.progress(), 0, 100); }

    /** Left and right edge of the active grid's socket frames. */
    private int gridLeft() { return menu.getSlot(0).x - 2; }

    private int gridRight() { return menu.getSlot(4).x + 18; }

    @Override protected void drawRitualMachine(GuiGraphics g) {
        for (int i = 0; i < CrucibleInventory.BOTTLE; i++) {
            Slot slot = menu.getSlot(i);
            if (!slot.isActive()) continue;
            RitualGlyphs.smallSocket(g, slot.x, slot.y, slot.hasItem() ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY);
        }
        for (int i = CrucibleMenu.PREVIEW_START; i < CrucibleMenu.PLAYER_START; i++) {
            Slot slot = menu.getSlot(i);
            RitualGlyphs.smallSocket(g, slot.x, slot.y, slot.hasItem() ? RitualGlyphs.GLOW : RitualGlyphs.EMPTY);
        }
        Slot bottle = menu.getSlot(CrucibleInventory.BOTTLE);
        int bottleState = status() == CrucibleInventory.BOTTLES ? RitualGlyphs.WARN
                : bottle.hasItem() ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY;
        RitualGlyphs.socket(g, bottle.x, bottle.y, bottleState);
        if (!bottle.hasItem()) RitualGlyphs.ghost(g, "bottle", bottle.x, bottle.y);

        // Water gauge: a pale-blue run across the left column, coral rimmed when the pot is short.
        boolean dry = status() == CrucibleInventory.WATER;
        g.fill(COL_X, GAUGE_ROW, COL_X + COL_W, GAUGE_ROW + 5, dry ? RitualGlyphs.CORAL_DIM : RitualGlyphs.GROOVE);
        g.fill(COL_X + 1, GAUGE_ROW + 1, COL_X + COL_W - 1, GAUGE_ROW + 4, RitualGlyphs.WELL);
        int filled = Math.round((COL_W - 2) * Mth.clamp(menu.water(), 0, WATER_MAX) / (float) WATER_MAX);
        if (filled > 0) {
            g.fill(COL_X + 1, GAUGE_ROW + 1, COL_X + 1 + filled, GAUGE_ROW + 4, RitualGlyphs.WATER_DIM);
            g.fill(COL_X + 1, GAUGE_ROW + 1, COL_X + 1 + filled, GAUGE_ROW + 2, RitualGlyphs.WATER_BLUE);
        }

        RitualGlyphs.channel(g, gridLeft() + 2, gridRight() - 2, CHANNEL_ROW, heat());
    }

    @Override protected void drawMachineLabels(GuiGraphics g) {
        Component preview = text("preview");
        int left = menu.getSlot(CrucibleMenu.PREVIEW_START).x - 2, right = menu.getSlot(CrucibleMenu.PREVIEW_START + 1).x + 18;
        int span = right - left + 6, shown = Math.min(font.width(preview), span);
        text(g, preview, (left + right) / 2 - shown / 2, menu.getSlot(CrucibleMenu.PREVIEW_START).y - 13, span,
                RitualGlyphs.MUTE, false);

        Slot bottle = menu.getSlot(CrucibleInventory.BOTTLE);
        if (!bottle.hasItem()) hint(bottle.x - 3, bottle.y - 3, 22, 22, text("bottles"));

        Component water = text("water_short", menu.water());
        text(g, water, COL_X, WATER_ROW, COL_W, status() == CrucibleInventory.WATER ? RitualGlyphs.CORAL : RitualGlyphs.WATER_BLUE, false);
        hint(COL_X, GAUGE_ROW - 1, COL_W, WATER_ROW + 9 - GAUGE_ROW + 1, text("water", menu.water()));

        int kind = status() == CrucibleInventory.READY ? RITUAL_READY : warning() ? RITUAL_WARN : RITUAL_CALM;
        ritualStatus(g, Component.translatable(LANG + "status." + status()), kind,
                status() == CrucibleInventory.BUSY ? heat() : -1, STATUS_ROW);
    }
}
