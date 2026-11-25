package com.example.akaishi.forbidden.forge.transmutation;

import com.example.akaishi.forbidden.forge.gui.MachineScreen;
import com.example.akaishi.forbidden.forge.gui.RitualGlyphs;
import com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import static com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterBlockEntity.*;

/**
 * Ritual-style converter: one channel from the input socket to the output socket fills as nine biomass compress into
 * one; the heart between them is the status lamp and carries the 9 : 1 ratio. Slots stay at {@code Slot.x/y}.
 */
public final class BiomassConverterScreen extends MachineScreen<BiomassConverterMenu> {
    private static final String LANG = "gui.forbidden_hex.biomass_converter.";
    private static final String ENERGY = Long.toString(SOURCE_ENERGY_HALF_UNITS / 2L);
    private static final int RATIO_ROW = 62, STATUS_ROW = 71, CHIP_TOP = 82;

    public BiomassConverterScreen(BiomassConverterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, OUTPUT);
    }

    @Override protected boolean ritualStyle() { return true; }

    private boolean has(int slot) { return menu.getSlot(slot).hasItem(); }

    private int cx(int slot) { return menu.getSlot(slot).x + 8; }

    private int cy(int slot) { return menu.getSlot(slot).y + 8; }

    private String phase() {
        boolean outputAvailable = has(OUTPUT);
        return switch (menu.status()) {
            case STATUS_PROCESSING -> "processing";
            case STATUS_WAITING_ENERGY -> "energy";
            case STATUS_OUTPUT_BLOCKED -> "blocked";
            case STATUS_INVALID_INPUT -> outputAvailable ? "ready" : "biomass";
            default -> outputAvailable ? "ready" : "idle";
        };
    }

    private static boolean warning(String phase) {
        return phase.equals("energy") || phase.equals("biomass") || phase.equals("blocked");
    }

    private int progressPercent(String phase) { return percent(menu.progress(), menu.duration(), phase.equals("ready")); }

    private int chipWidth() { return 23 + font.width(ENERGY); }

    private int chipLeft() { return centredRow(chipWidth())[0]; }

    private void socket(GuiGraphics g, int index, int state) {
        var slot = menu.getSlot(index);
        RitualGlyphs.socket(g, slot.x, slot.y, state);
    }

    @Override protected void drawRitualMachine(GuiGraphics g) {
        String phase = phase();
        int row = cy(INPUT), heart = (cx(INPUT) + cx(OUTPUT)) / 2;
        RitualGlyphs.channel(g, cx(INPUT) + 12, cx(OUTPUT) - 12, row, progressPercent(phase));
        RitualGlyphs.heart(g, heart, row, phase.equals("ready") ? RitualGlyphs.HEART_DONE
                : warning(phase) ? RitualGlyphs.HEART_WARN
                : phase.equals("processing") ? RitualGlyphs.HEART_PRIMED : RitualGlyphs.HEART_IDLE);
        socket(g, INPUT, phase.equals("biomass") ? RitualGlyphs.WARN : has(INPUT) ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY);
        socket(g, OUTPUT, phase.equals("blocked") ? RitualGlyphs.WARN : has(OUTPUT) ? RitualGlyphs.GLOW : RitualGlyphs.EMPTY);
        int left = chipLeft();
        RitualGlyphs.chip(g, left, CHIP_TOP, chipWidth(), phase.equals("energy"));
        RitualGlyphs.sourceMark(g, left + 1, CHIP_TOP + 1);
    }

    @Override protected void drawMachineLabels(GuiGraphics g) {
        slotLabel(g, LANG + "input", INPUT);
        slotLabel(g, LANG + "output", OUTPUT);
        String ratio = "9 : 1";
        g.drawString(font, ratio, (cx(INPUT) + cx(OUTPUT)) / 2 - font.width(ratio) / 2, RATIO_ROW, RitualGlyphs.GOLD_DIM, false);
        String phase = phase();
        int kind = phase.equals("ready") ? RITUAL_READY : warning(phase) ? RITUAL_WARN : RITUAL_CALM;
        ritualStatus(g, Component.translatable(LANG + "status." + phase), kind,
                phase.equals("processing") ? progressPercent(phase) : -1, STATUS_ROW);
        int left = chipLeft();
        g.drawString(font, ENERGY, left + 19, CHIP_TOP + 5, phase.equals("energy") ? RitualGlyphs.CORAL : RitualGlyphs.VIOLET, false);
        hint(left, CHIP_TOP, chipWidth(), 18, Component.translatable(LANG + "cost"));
    }
}
