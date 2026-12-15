package com.example.akaishi.forbidden.brewing.client;

import com.example.akaishi.forbidden.brewing.CrucibleBlockEntity;
import com.example.akaishi.forbidden.brewing.CrucibleInventory;
import com.example.akaishi.forbidden.brewing.CrucibleMenu;
import com.example.akaishi.forbidden.forge.gui.MachineScreen;
import com.example.akaishi.forbidden.forge.gui.RitualGlyphs;
import com.example.akaishi.forbidden.visual.api.client.gui.GuiPrimitives;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/** Native crucible chamber, preview shelf and water readout, all in container-local GUI units. */
public final class CrucibleScreen extends MachineScreen<CrucibleMenu> {
    private static final String LANG = "gui.forbidden_hex.crucible.";
    private static final int COPPER = 0xFF815A43;
    private static final int COPPER_SHADE = 0xFF4B3635;
    private static final int STATUS_Y = 141;
    private static final int WATER_Y = 154;
    private Button brewTab;
    private Button craftTab;
    private Button brew;
    private Button recover;

    public CrucibleScreen(CrucibleMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, -1);
    }

    @Override protected boolean ritualStyle() { return true; }

    @Override protected void init() {
        super.init();
        brewTab = action(text("brew_mode"), 14, 24, 99, 0);
        craftTab = action(text("craft_mode"), 119, 24, 101, 1);
        asTab(brewTab);
        asTab(craftTab);
        brew = action(text("start"), 174, 112, 46, 2);
        brew.setTooltip(Tooltip.create(text("delivery")));
        recover = action(text("recover"), 14, 24, 206, 3);
        recover.setTooltip(Tooltip.create(text("status.7")));
        updateButtons();
    }

    private static Component text(String key, Object... args) {
        return Component.translatable(LANG + key, args);
    }

    private void updateButtons() {
        boolean craft = menu.mode() == 1;
        boolean legacy = menu.status() == CrucibleInventory.LEGACY;
        brewTab.visible = !legacy;
        craftTab.visible = !legacy;
        brewTab.active = !legacy && craft && menu.canSwitch();
        craftTab.active = !legacy && !craft && menu.canSwitch();
        select(brewTab, !craft);
        select(craftTab, craft);
        brew.setMessage(text(craft ? "start_craft" : "start"));
        brew.active = menu.status() == CrucibleInventory.READY || legacy;
        recover.visible = legacy;
        recover.active = legacy && menu.canRecover();
    }

    @Override protected void containerTick() {
        super.containerTick();
        updateButtons();
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (hoveredSlot != null && hoveredSlot.index >= CrucibleMenu.PREVIEW_START
                && hoveredSlot.index < CrucibleMenu.PLAYER_START) {
            if (!hoveredSlot.hasItem()) graphics.renderTooltip(font, text("preview_only"), mouseX, mouseY);
        } else if (hoveredSlot != null && hoveredSlot.index < CrucibleMenu.PREVIEW_START
                && !menu.getCarried().isEmpty() && menu.editable() && !hoveredSlot.mayPlace(menu.getCarried())) {
            graphics.renderTooltip(font, text("rejected"), mouseX, mouseY);
        }
    }

    private boolean warning() {
        return switch (menu.status()) {
            case CrucibleInventory.WATER, CrucibleInventory.HEAT, CrucibleInventory.BOTTLES,
                    CrucibleInventory.INVALID, CrucibleInventory.AMBIGUOUS -> true;
            default -> false;
        };
    }

    private int heat() {
        return percent(menu.progress(), CrucibleBlockEntity.HEATING_TICKS, false);
    }

    @Override protected void drawRitualMachine(GuiGraphics graphics) {
        boolean working = menu.status() == CrucibleInventory.BUSY;
        int copper = working ? RitualGlyphs.GOLD_DIM : COPPER;

        // The rim and two handles frame the full 5x5 cavity, including its corner slots.
        RitualGlyphs.octagon(graphics, 8, 67, 14, 31, 4, COPPER_SHADE);
        RitualGlyphs.octagon(graphics, 10, 70, 10, 25, 3, RitualGlyphs.DEEP);
        RitualGlyphs.octagon(graphics, 112, 67, 14, 31, 4, COPPER_SHADE);
        RitualGlyphs.octagon(graphics, 114, 70, 10, 25, 3, RitualGlyphs.DEEP);
        RitualGlyphs.octagon(graphics, 14, 43, 106, 96, 8, copper);
        RitualGlyphs.octagon(graphics, 16, 45, 102, 92, 7, RitualGlyphs.WELL);
        graphics.fill(27, 44, 107, 45, working ? RitualGlyphs.GOLD : 0xFFA17A59);
        graphics.fill(35, 138, 99, 140, COPPER_SHADE);

        if (menu.mode() == 1) {
            RitualGlyphs.ring(graphics, 67, 91, 39, COPPER_SHADE);
            RitualGlyphs.diamond(graphics, 67, 91, 36, COPPER);
        }
        for (int i = 0; i < CrucibleInventory.BOTTLE; i++) {
            Slot slot = menu.getSlot(i);
            if (!slot.isActive()) continue;
            int edge = working ? RitualGlyphs.FAINT : slot.hasItem() ? RitualGlyphs.GOLD_DIM : RitualGlyphs.RIM;
            GuiPrimitives.recessedSlot(graphics, slot.x, slot.y, 1, edge,
                    working ? 0xFF110E15 : RitualGlyphs.WELL, RitualGlyphs.LO, 0);
        }

        RitualGlyphs.octagon(graphics, 137, 43, 86, 94, 6, COPPER_SHADE);
        RitualGlyphs.octagon(graphics, 138, 44, 84, 92, 5, 0xFF201923);
        for (int i = CrucibleMenu.PREVIEW_START; i < CrucibleMenu.PLAYER_START; i++) {
            Slot slot = menu.getSlot(i);
            RitualGlyphs.smallSocket(graphics, slot.x, slot.y,
                    slot.hasItem() ? RitualGlyphs.GLOW : RitualGlyphs.EMPTY);
        }
        Slot bottle = menu.getSlot(CrucibleInventory.BOTTLE);
        int bottleState = menu.status() == CrucibleInventory.BOTTLES ? RitualGlyphs.WARN
                : bottle.hasItem() ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY;
        RitualGlyphs.socket(graphics, bottle.x, bottle.y, bottleState);
        if (!bottle.hasItem()) RitualGlyphs.ghost(graphics, "bottle", bottle.x, bottle.y);

        graphics.fill(146, 101, 215, 107, COPPER_SHADE);
        GuiPrimitives.progressBar(graphics, 147, 102, 67, 4, 0,
                Math.round(67 * heat() / 100f), RitualGlyphs.WELL, RitualGlyphs.GOLD);

        RitualGlyphs.waterMark(graphics, 102, WATER_Y - 6);
        graphics.fill(173, WATER_Y, 221, WATER_Y + 7,
                menu.status() == CrucibleInventory.WATER ? RitualGlyphs.CORAL_DIM : RitualGlyphs.RIM);
        int filled = Math.round(46 * Mth.clamp(menu.water(), 0, CrucibleBlockEntity.WATER_CAPACITY)
                / (float) CrucibleBlockEntity.WATER_CAPACITY);
        GuiPrimitives.progressBar(graphics, 174, WATER_Y + 1, 46, 5, 0,
                filled, RitualGlyphs.WELL, RitualGlyphs.WATER_DIM);
        if (filled > 0) graphics.fill(174, WATER_Y + 1, 174 + filled, WATER_Y + 2, RitualGlyphs.WATER_BLUE);
    }

    @Override protected void drawMachineLabels(GuiGraphics graphics) {
        Component preview = text("preview");
        text(graphics, preview, 180 - font.width(preview) / 2, 46, 76, RitualGlyphs.BONE, false);
        Slot bottle = menu.getSlot(CrucibleInventory.BOTTLE);
        hint(bottle.x - 3, bottle.y - 3, 22, 22, text("bottles"));
        hint(146, 100, 69, 8, text("heating", menu.progress(), CrucibleBlockEntity.HEATING_TICKS));

        int color = menu.status() == CrucibleInventory.READY ? RitualGlyphs.GOLD
                : warning() ? RitualGlyphs.CORAL : RitualGlyphs.MUTE;
        int right = 220;
        if (menu.status() == CrucibleInventory.BUSY) {
            String percentage = heat() + "%";
            right -= font.width(percentage);
            graphics.drawString(font, percentage, right, STATUS_Y, RitualGlyphs.GOLD, false);
            right -= 4;
        }
        RitualGlyphs.diamond(graphics, 15, STATUS_Y + 3, 2, color);
        text(graphics, text("short_status." + menu.status()), 22, STATUS_Y, right - 22, color, false);
        hint(12, STATUS_Y - 1, 210, 10, text("status." + menu.status()));
        text(graphics, text("water_short", menu.water()), 116, WATER_Y, 54,
                menu.status() == CrucibleInventory.WATER ? RitualGlyphs.CORAL : RitualGlyphs.WATER_BLUE, false);
        hint(104, WATER_Y - 3, 117, 12, text("water", menu.water()));
    }
}
