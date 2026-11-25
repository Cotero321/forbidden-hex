package com.example.akaishi.forbidden.forge.transmutation;

import com.example.akaishi.forbidden.forge.gui.MachineScreen;
import com.example.akaishi.forbidden.forge.gui.RitualGlyphs;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceMenu;
import com.example.akaishi.forbidden.transmutation.TransmutationEnergyTiers;
import net.minecraft.client.gui.components.Button;
import net.minecraft.util.Mth;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import static com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceBlockEntity.*;

/**
 * Ritual-style source workbench: a 3x3 socket grid feeds one channel that fills toward the output socket; the heart on
 * the channel is the status lamp. The tier key sits under the output, beside its energy chip, so the centred title
 * plaque never meets it. Slots stay at {@code Slot.x/y}.
 */
public final class SourceTransmutationFurnaceScreen extends MachineScreen<SourceTransmutationFurnaceMenu> {
    private static final String LANG = "gui.forbidden_hex.source_transmutation_furnace.";
    private static final TransmutationEnergyTiers[] TIERS = TransmutationEnergyTiers.values();
    private static final int TIER_ROW = 94, TIER_WIDTH = 66, STATUS_ROW = 117;
    private Button tierButton;

    public SourceTransmutationFurnaceScreen(SourceTransmutationFurnaceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, Component.translatable(LANG + "title"), OUTPUT);
    }

    @Override protected boolean ritualStyle() { return true; }

    @Override protected void init() {
        super.init();
        tierButton = action(Component.empty(), cx(OUTPUT) - TIER_WIDTH / 2, TIER_ROW, TIER_WIDTH, SourceTransmutationFurnaceMenu.CYCLE_TIER);
        refreshTier();
    }

    @Override protected void containerTick() {
        super.containerTick();
        refreshTier();
    }

    private int tier() { return Mth.clamp(menu.tier(), 0, TIERS.length - 1); }

    private void refreshTier() {
        tierButton.setMessage(Component.translatable(LANG + "tier", tier() + 1));
        tierButton.active = menu.status() != STATUS_PROCESSING;
    }

    private boolean has(int slot) { return menu.getSlot(slot).hasItem(); }

    private int cx(int slot) { return menu.getSlot(slot).x + 8; }

    private int cy(int slot) { return menu.getSlot(slot).y + 8; }

    private String phase() {
        return switch (menu.status()) {
            case STATUS_PROCESSING -> "processing";
            case STATUS_WAITING_ENERGY -> "energy";
            case STATUS_OUTPUT_BLOCKED -> "blocked";
            case STATUS_IDLE, STATUS_INVALID_INPUT -> has(OUTPUT) ? "ready"
                    : menu.status() == STATUS_IDLE ? "idle" : "invalid";
            default -> "idle";
        };
    }

    private static boolean warning(String phase) {
        return phase.equals("energy") || phase.equals("invalid") || phase.equals("blocked");
    }

    private int progressPercent(String phase) { return percent(menu.progress(), menu.duration(), phase.equals("ready")); }

    private String energy() { return Integer.toString(TIERS[tier()].energy()); }

    /** {left, width}: the energy chip ends 4 px before the tier key. */
    private int[] chip() {
        int width = 23 + font.width(energy());
        return new int[]{cx(OUTPUT) - TIER_WIDTH / 2 - 4 - width, width};
    }

    /** Right edge of the input grid's socket frames (top-right input + frame). */
    private int gridRight() { return menu.getSlot(INPUT + 2).x + 19; }

    private int gridCentre() { return (menu.getSlot(INPUT).x - 3 + gridRight()) / 2; }

    private void socket(GuiGraphics g, int index, int state) {
        var slot = menu.getSlot(index);
        RitualGlyphs.socket(g, slot.x, slot.y, state);
    }

    @Override protected void drawRitualMachine(GuiGraphics g) {
        String phase = phase();
        boolean invalid = phase.equals("invalid");
        int row = cy(OUTPUT), outLeft = menu.getSlot(OUTPUT).x - 3;
        RitualGlyphs.channel(g, gridRight() + 2, outLeft - 1, row, progressPercent(phase));
        RitualGlyphs.heart(g, (gridRight() + outLeft) / 2, row, phase.equals("ready") ? RitualGlyphs.HEART_DONE
                : warning(phase) ? RitualGlyphs.HEART_WARN
                : phase.equals("processing") ? RitualGlyphs.HEART_PRIMED : RitualGlyphs.HEART_IDLE);
        for (int i = INPUT; i < INPUT + INPUT_COUNT; i++)
            socket(g, i, has(i) ? (invalid ? RitualGlyphs.WARN : RitualGlyphs.FILLED) : RitualGlyphs.EMPTY);
        socket(g, OUTPUT, phase.equals("blocked") ? RitualGlyphs.WARN : has(OUTPUT) ? RitualGlyphs.GLOW : RitualGlyphs.EMPTY);
        int[] chip = chip();
        RitualGlyphs.chip(g, chip[0], TIER_ROW, chip[1], phase.equals("energy"));
        RitualGlyphs.sourceMark(g, chip[0] + 1, TIER_ROW + 1);
    }

    @Override protected void drawMachineLabels(GuiGraphics g) {
        Component inputs = Component.translatable(LANG + "inputs");
        int span = gridRight() - (menu.getSlot(INPUT).x - 3);
        int shown = Math.min(font.width(inputs), span);
        text(g, inputs, gridCentre() - shown / 2, menu.getSlot(INPUT).y - 14, span, RitualGlyphs.MUTE, false);
        slotLabel(g, LANG + "output", OUTPUT);
        String phase = phase();
        int kind = phase.equals("ready") ? RITUAL_READY : warning(phase) ? RITUAL_WARN : RITUAL_CALM;
        ritualStatus(g, Component.translatable(LANG + "status." + (phase.equals("ready") ? phase : menu.status())), kind,
                phase.equals("processing") ? progressPercent(phase) : -1, STATUS_ROW);
        int[] chip = chip();
        g.drawString(font, energy(), chip[0] + 19, TIER_ROW + 5, phase.equals("energy") ? RitualGlyphs.CORAL : RitualGlyphs.VIOLET, false);
        hint(chip[0], TIER_ROW, chip[1], 18, Component.translatable(LANG + "energy", energy()));
    }
}
