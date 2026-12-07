package com.example.akaishi.forbidden.alchemy.client;

import com.example.akaishi.forbidden.alchemy.AlchemyContent;
import com.example.akaishi.forbidden.alchemy.AlchemyMenu;
import com.example.akaishi.forbidden.forge.gui.MachineScreen;
import com.example.akaishi.forbidden.forge.gui.RitualGlyphs;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

import static com.example.akaishi.forbidden.alchemy.AlchemyMachineBlockEntity.*;

/**
 * Ritual-style alchemy machine (2026-11-25 v3.5): input, reagent and bottles on a triangle around the heart; strokes
 * light as inputs arrive and turn molten while working. One channel runs from the heart to the 2x2 outputs and fills
 * with progress. Crushers seal the reagent and bottle sockets. Controls sit under the array: the mode key and the
 * hold-to-grind plaque for crushers, a source or water chip for the rest. Slots stay at {@code Slot.x/y}.
 */
public final class AlchemyScreen extends MachineScreen<AlchemyMenu> {
    private static final String LANG = "gui.forbidden_hex.alchemy.";
    private static final int HX = 59, HY = 63, CONTROL_ROW = 96, STATUS_ROW = 118;
    private static final int HOLD_X = 126, HOLD_W = 96, MODE_W = 80;
    private Button modeButton;
    private boolean grinding;
    private int heartbeat;

    public AlchemyScreen(AlchemyMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, OUTPUT);
    }

    @Override protected boolean ritualStyle() { return true; }

    @Override protected void init() {
        super.init();
        modeButton = action(Component.empty(), 12, CONTROL_ROW, MODE_W, 0);
        updateButton();
    }

    private static Component tr(String key, Object... args) { return Component.translatable(LANG + key, args); }

    private void send(int action) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
    }

    private void updateButton() {
        modeButton.visible = crusher();
        modeButton.active = !menu.hasJob() && !grinding;
        modeButton.setMessage(tr("mode_" + menu.mode()));
    }

    @Override protected void containerTick() {
        super.containerTick();
        updateButton();
        if (grinding) {
            if (minecraft == null || GLFW.glfwGetMouseButton(minecraft.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) stop();
            else if (++heartbeat >= 2) { heartbeat = 0; send(1); }
        }
    }

    private void stop() { if (grinding) { grinding = false; send(2); } }

    private boolean manual() { return menu.kind() == AlchemyContent.Kind.MANUAL_CRUSHER; }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && manual() && isHovering(HOLD_X, CONTROL_ROW, HOLD_W, 17, mouseX, mouseY)) {
            grinding = true; heartbeat = 0; send(1); return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override public boolean mouseReleased(double x, double y, int button) { if (button == 0) stop(); return super.mouseReleased(x, y, button); }

    @Override public void removed() { stop(); super.removed(); }

    private boolean crusher() { return menu.kind().crusher(); }

    @Override protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> tooltip = super.getTooltipFromContainerItem(stack);
        if (crusher() && (stack.is(Items.IRON_SWORD) || stack.is(Items.IRON_PICKAXE))) {
            tooltip = new ArrayList<>(tooltip);
            tooltip.add(Component.translatable(LANG + "salvage").withStyle(ChatFormatting.GOLD));
        }
        return tooltip;
    }

    private boolean has(int slot) { return menu.getSlot(slot).hasItem(); }

    private boolean outputs() {
        for (int i = OUTPUT; i < SLOTS; i++) if (has(i)) return true;
        return false;
    }

    private int cx(int slot) { return menu.getSlot(slot).x + 8; }

    private int cy(int slot) { return menu.getSlot(slot).y + 8; }

    private static boolean warning(int status) {
        return status == HEAT || status == WATER || status == GLASS || status == BLOCKED || status == ENERGY || status == REAGENT_MISSING;
    }

    private boolean done() { return outputs() && menu.status() != WORKING && !warning(menu.status()); }

    private int progressPercent() { return percent(menu.progress(), menu.total(), false); }

    private int outLeft() { return menu.getSlot(OUTPUT).x - 4; }

    private Component chipText() {
        return menu.kind().powered() ? tr("energy", crusher() ? 1 : 2) : tr("water", menu.water());
    }

    /** {left, width} of the source or water chip; crushers keep it under the outputs, beside nothing else. */
    private int[] chip() {
        int width = 23 + font.width(chipText());
        int left = crusher() ? HOLD_X + (HOLD_W - width) / 2 : centredRow(width)[0];
        return new int[]{left, width};
    }

    private boolean showChip() { return !manual(); }

    @Override protected void drawRitualMachine(GuiGraphics g) {
        int status = menu.status();
        boolean working = status == WORKING, warn = warning(status), c = crusher();
        boolean in = has(INPUT), re = has(REAGENT), bo = has(BOTTLES);
        int ix = cx(INPUT), iy = cy(INPUT), rx = cx(REAGENT), ry = cy(REAGENT), bx = cx(BOTTLES), by = cy(BOTTLES);
        // Triangle and spokes: a stroke lights when both ends hold an input; crushers never use reagent or bottles.
        RitualGlyphs.stroke(g, ix, iy, rx, ry, in && re, c, working);
        RitualGlyphs.stroke(g, rx, ry, bx, by, re && bo, c, working);
        RitualGlyphs.stroke(g, bx, by, ix, iy, bo && in, c, working);
        RitualGlyphs.stroke(g, ix, iy, HX, HY, in, false, working);
        RitualGlyphs.stroke(g, rx, ry, HX, HY, re, c, working);
        RitualGlyphs.stroke(g, bx, by, HX, HY, bo, c, working);
        RitualGlyphs.channel(g, HX + 9, outLeft(), HY, done() ? 100 : progressPercent());
        RitualGlyphs.heart(g, HX, HY, done() ? RitualGlyphs.HEART_DONE : warn ? RitualGlyphs.HEART_WARN
                : working || status == HOLD ? RitualGlyphs.HEART_PRIMED : RitualGlyphs.HEART_IDLE);

        socket(g, INPUT, in ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY, "");
        socket(g, REAGENT, c ? RitualGlyphs.SEALED : status == REAGENT_MISSING ? RitualGlyphs.WARN
                : re ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY, "");
        socket(g, BOTTLES, c ? RitualGlyphs.SEALED : status == GLASS ? RitualGlyphs.WARN
                : bo ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY, "bottle");
        for (int i = OUTPUT; i < SLOTS; i++) {
            socket(g, i, has(i) ? RitualGlyphs.GLOW : status == BLOCKED ? RitualGlyphs.WARN : RitualGlyphs.EMPTY,
                    i == OUTPUT ? "result" : "");
        }

        if (manual()) {
            RitualGlyphs.hexPlaque(g, HOLD_X, CONTROL_ROW, HOLD_W, 17, grinding ? RitualGlyphs.GOLD : RitualGlyphs.GOLD_DIM,
                    grinding ? 0xFF4A3A2E : 0xFF2E2433);
        }
        if (showChip()) {
            int[] chip = chip();
            boolean short_ = status == (menu.kind().powered() ? ENERGY : WATER);
            RitualGlyphs.chip(g, chip[0], CONTROL_ROW, chip[1], short_);
            if (menu.kind().powered()) RitualGlyphs.sourceMark(g, chip[0] + 1, CONTROL_ROW + 1);
            else RitualGlyphs.waterMark(g, chip[0] + 1, CONTROL_ROW + 1);
        }
    }

    private void socket(GuiGraphics g, int index, int state, String ghost) {
        Slot slot = menu.getSlot(index);
        RitualGlyphs.socket(g, slot.x, slot.y, state);
        if (state == RitualGlyphs.EMPTY && !ghost.isEmpty()) RitualGlyphs.ghost(g, ghost, slot.x, slot.y);
    }

    @Override protected void drawMachineLabels(GuiGraphics g) {
        slotLabel(g, LANG + "input", INPUT);
        Component outs = tr("outputs");
        int centre = (menu.getSlot(OUTPUT).x - 3 + menu.getSlot(OUTPUT + 1).x + 19) / 2, span = 90;
        int shown = Math.min(font.width(outs), span);
        text(g, outs, centre - shown / 2, menu.getSlot(OUTPUT).y - 14, span, RitualGlyphs.MUTE, false);
        hint(HX + 9, HY - 2, outLeft() - HX - 9, 5, tr("progress", menu.progress(), menu.total()));

        int status = menu.status();
        if (manual()) {
            Component hold = tr("hold");
            int w = Math.min(font.width(hold), HOLD_W - 10);
            text(g, hold, HOLD_X + (HOLD_W - w) / 2, CONTROL_ROW + 5, HOLD_W - 10,
                    grinding ? RitualGlyphs.GOLD_HI : RitualGlyphs.BONE, false);
        }
        if (showChip()) {
            int[] chip = chip();
            boolean powered = menu.kind().powered();
            boolean short_ = status == (powered ? ENERGY : WATER);
            g.drawString(font, chipText(), chip[0] + 19, CONTROL_ROW + 5,
                    short_ ? RitualGlyphs.CORAL : powered ? RitualGlyphs.VIOLET : RitualGlyphs.WATER_BLUE, false);
            if (!powered) hint(chip[0], CONTROL_ROW, chip[1], 18, tr("fill"));
        }
        int kind = done() ? RITUAL_READY : warning(status) ? RITUAL_WARN : RITUAL_CALM;
        ritualStatus(g, tr("status_" + status), kind, status == WORKING ? progressPercent() : -1, STATUS_ROW);
    }
}
