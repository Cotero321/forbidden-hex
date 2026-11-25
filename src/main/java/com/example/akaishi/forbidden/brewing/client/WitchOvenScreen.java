package com.example.akaishi.forbidden.brewing.client;

import com.example.akaishi.forbidden.brewing.WitchOvenMenu;
import com.example.akaishi.forbidden.forge.gui.MachineScreen;
import com.example.akaishi.forbidden.forge.gui.RitualGlyphs;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import static com.example.akaishi.forbidden.brewing.WitchOvenBlockEntity.BOTTLE;
import static com.example.akaishi.forbidden.brewing.WitchOvenBlockEntity.FUEL;
import static com.example.akaishi.forbidden.brewing.WitchOvenBlockEntity.FUME;
import static com.example.akaishi.forbidden.brewing.WitchOvenBlockEntity.INPUT;
import static com.example.akaishi.forbidden.brewing.WitchOvenBlockEntity.RESULT;

/**
 * Ritual-style witch oven (2026-11-25 v3.5): one channel from the ingredient to the result fills with baking progress;
 * the heart on it is the status lamp and names queues and fume chance on hover. A flame gauge between ingredient and
 * fuel burns down with the current fuel, and a stroke lights from the bottle to the fume it feeds. Slots stay at
 * {@code Slot.x/y}.
 */
public final class WitchOvenScreen extends MachineScreen<WitchOvenMenu> {
    private static final String LANG = "gui.forbidden_hex.brewing.";
    private static final int STATUS_ROW = 94;

    public WitchOvenScreen(WitchOvenMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, RESULT);
    }

    @Override protected boolean ritualStyle() { return true; }

    private boolean has(int slot) { return menu.getSlot(slot).hasItem(); }

    private int cx(int slot) { return menu.getSlot(slot).x + 8; }

    private int cy(int slot) { return menu.getSlot(slot).y + 8; }

    private int heartX() { return (cx(INPUT) + cx(RESULT)) / 2; }

    /** Flame gauge between the ingredient and fuel sockets: {top, bottom} of its groove. */
    private int gaugeTop() { return menu.getSlot(INPUT).y + 20; }

    private int gaugeBottom() { return menu.getSlot(FUEL).y - 4; }

    private String phase() {
        if (menu.total() > 0 && menu.progress() > 0) return "processing";
        if (has(INPUT) && menu.burn() == 0 && !has(FUEL)) return "fuel";
        if (has(RESULT) || has(FUME)) return "ready";
        return "idle";
    }

    private int progressPercent() { return percent(menu.progress(), menu.total(), false); }

    @Override protected void drawRitualMachine(GuiGraphics g) {
        String phase = phase();
        int row = cy(INPUT);
        RitualGlyphs.channel(g, cx(INPUT) + 12, cx(RESULT) - 12, row, progressPercent());
        RitualGlyphs.heart(g, heartX(), row, phase.equals("ready") ? RitualGlyphs.HEART_DONE
                : phase.equals("fuel") ? RitualGlyphs.HEART_WARN
                : phase.equals("processing") ? RitualGlyphs.HEART_PRIMED : RitualGlyphs.HEART_IDLE);

        // Bottle -> fume feed: lights while bottles wait, molten once fume has been caught.
        Slot fume = menu.getSlot(FUME), bottle = menu.getSlot(BOTTLE);
        RitualGlyphs.stroke(g, cx(FUME), fume.y + 20, cx(FUME), bottle.y - 4, has(BOTTLE), false, has(FUME));

        // Flame gauge: the share of the current fuel item still burning, filled from the bottom.
        int gx = cx(INPUT), top = gaugeTop(), bottom = gaugeBottom();
        g.fill(gx - 2, top, gx + 3, bottom + 1, RitualGlyphs.GROOVE);
        g.fill(gx - 1, top + 1, gx + 2, bottom, RitualGlyphs.WELL);
        int height = bottom - top - 1;
        int lit = menu.burnTotal() <= 0 ? 0
                : Math.round(height * Math.min(1f, menu.burn() / (float) menu.burnTotal()));
        if (lit > 0) {
            g.fill(gx - 1, bottom - lit, gx + 2, bottom, RitualGlyphs.CORAL_DIM);
            g.fill(gx - 1, bottom - lit, gx + 2, bottom - lit + 1, RitualGlyphs.GOLD_HI);
        }

        socket(g, INPUT, has(INPUT) ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY, "");
        socket(g, FUEL, phase.equals("fuel") ? RitualGlyphs.WARN : has(FUEL) ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY, "flame");
        socket(g, RESULT, has(RESULT) ? RitualGlyphs.GLOW : RitualGlyphs.EMPTY, "result");
        socket(g, FUME, has(FUME) ? RitualGlyphs.GLOW : RitualGlyphs.EMPTY, "");
        socket(g, BOTTLE, has(BOTTLE) ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY, "bottle");
    }

    private void socket(GuiGraphics g, int index, int state, String ghost) {
        Slot slot = menu.getSlot(index);
        RitualGlyphs.socket(g, slot.x, slot.y, state);
        if (!slot.hasItem() && !ghost.isEmpty()) RitualGlyphs.ghost(g, ghost, slot.x, slot.y);
    }

    private void socketHint(int index, String key) {
        Slot slot = menu.getSlot(index);
        if (!slot.hasItem()) hint(slot.x - 3, slot.y - 3, 22, 22, Component.translatable(LANG + key));
    }

    @Override protected void drawMachineLabels(GuiGraphics g) {
        slotLabel(g, LANG + "input", INPUT);
        slotLabel(g, LANG + "result", RESULT);
        slotLabel(g, LANG + "fume", FUME);
        socketHint(FUEL, "fuel");
        socketHint(BOTTLE, "bottle");
        hint(cx(INPUT) - 2, gaugeTop(), 5, gaugeBottom() - gaugeTop() + 1, Component.translatable(LANG + "fuel"));
        int hx = heartX(), row = cy(INPUT);
        hint(hx - 8, row - 8, 17, 17, Component.translatable(LANG + "profile", menu.queues(), menu.fumeChancePercent()));
        String phase = phase();
        int kind = phase.equals("ready") ? RITUAL_READY : phase.equals("fuel") ? RITUAL_WARN : RITUAL_CALM;
        ritualStatus(g, Component.translatable(LANG + "status." + phase), kind,
                phase.equals("processing") ? progressPercent() : -1, STATUS_ROW);
    }
}
