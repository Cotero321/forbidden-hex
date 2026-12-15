package com.example.akaishi.forbidden.forge.transmutation;

import com.example.akaishi.forbidden.forge.gui.MachineScreen;
import com.example.akaishi.forbidden.forge.gui.RitualGlyphs;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceMenu;
import com.example.akaishi.forbidden.visual.api.client.gui.GuiPrimitives;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import static com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceBlockEntity.*;

public final class SourceTransmutationFurnaceScreen extends MachineScreen<SourceTransmutationFurnaceMenu> {
    private static final String LANG = "gui.forbidden_hex.source_transmutation_furnace.";
    private static final int CHAMBER_LEFT = 117;
    private static final int CHAMBER_RIGHT = 225;
    private static final int READOUT_LEFT = 125;
    private static final int READOUT_RIGHT = 217;
    private static final int TRACK_Y = 79;
    private static final int STATUS_Y = 92;
    private static final int COST_LEFT = 91;
    private static final int READOUT_DIVIDER = 155;
    private static final int TIME_LEFT = 160;
    private static final int COPPER = 0xFF815A43;
    private static final int COPPER_SHADE = 0xFF4B3635;
    private static final int CHAMBER = 0xFF201923;
    private static final String DASH = "—";
    private static final int[][] STAR = {
            {0, -21}, {6, -13}, {15, -15}, {13, -6}, {21, 0}, {13, 6}, {15, 15}, {6, 13},
            {0, 21}, {-6, 13}, {-15, 15}, {-13, 6}, {-21, 0}, {-13, -6}, {-15, -15}, {-6, -13}
    };

    public SourceTransmutationFurnaceScreen(SourceTransmutationFurnaceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, Component.translatable(LANG + "title"), OUTPUT);
    }

    @Override protected boolean ritualStyle() { return true; }

    private boolean ready() {
        int status = menu.status();
        return (status == STATUS_IDLE || status == STATUS_INVALID_INPUT) && menu.getSlot(OUTPUT).hasItem();
    }

    private boolean warning() {
        return switch (menu.status()) {
            case STATUS_WAITING_ENERGY, STATUS_INVALID_INPUT, STATUS_OUTPUT_BLOCKED -> true;
            default -> false;
        };
    }

    @Override protected void drawRitualMachine(GuiGraphics graphics) {
        Slot center = menu.getSlot(INPUT);
        Slot output = menu.getSlot(OUTPUT);
        int x = center.x + 8;
        int y = center.y + 8;
        int outputX = output.x + 8;
        int outputY = output.y + 8;
        boolean working = menu.status() == STATUS_PROCESSING;
        boolean ready = ready();

        drawArray(graphics, x, y, working);
        RitualGlyphs.octagon(graphics, CHAMBER_LEFT, 25, CHAMBER_RIGHT - CHAMBER_LEFT, 90, 6, COPPER_SHADE);
        RitualGlyphs.octagon(graphics, CHAMBER_LEFT + 1, 26, CHAMBER_RIGHT - CHAMBER_LEFT - 2, 88, 5, CHAMBER);
        int feed = working || ready ? RitualGlyphs.VIOLET_DIM : COPPER_SHADE;
        RitualGlyphs.groove(graphics, x + 45, y, CHAMBER_LEFT + 22, y);
        RitualGlyphs.groove(graphics, CHAMBER_LEFT + 22, y, outputX - 23, outputY);
        RitualGlyphs.line(graphics, x + 45, y, CHAMBER_LEFT + 22, y, feed);
        RitualGlyphs.line(graphics, CHAMBER_LEFT + 22, y, outputX - 23, outputY, feed);

        RitualGlyphs.octagon(graphics, outputX - 23, outputY - 13, 46, 26, 5, COPPER);
        RitualGlyphs.octagon(graphics, outputX - 22, outputY - 12, 44, 24, 4, RitualGlyphs.DEEP);
        RitualGlyphs.diamond(graphics, outputX - 17, outputY, 2, COPPER);
        RitualGlyphs.diamond(graphics, outputX + 17, outputY, 2, COPPER);
        int outputStyle = menu.status() == STATUS_OUTPUT_BLOCKED ? RitualGlyphs.WARN
                : output.hasItem() ? RitualGlyphs.GLOW : RitualGlyphs.EMPTY;
        RitualGlyphs.socket(graphics, output.x, output.y, outputStyle);
        if (!output.hasItem()) RitualGlyphs.ghost(graphics, "result", output.x, output.y);

        int progress = percent(menu.progress(), menu.duration(), ready);
        int fill = ready ? RitualGlyphs.GOLD : RitualGlyphs.VIOLET;
        graphics.fill(READOUT_LEFT - 1, TRACK_Y - 1, READOUT_RIGHT + 1, TRACK_Y + 6, COPPER_SHADE);
        GuiPrimitives.progressBar(graphics, READOUT_LEFT, TRACK_Y, READOUT_RIGHT - READOUT_LEFT, 5,
                0, Math.round((READOUT_RIGHT - READOUT_LEFT) * progress / 100f), RitualGlyphs.WELL, fill);
        RitualGlyphs.sourceMark(graphics, COST_LEFT - 16, menu.playerSlotsTop() - 16);
        RitualGlyphs.groove(graphics, READOUT_DIVIDER, menu.playerSlotsTop() - 12,
                READOUT_DIVIDER, menu.playerSlotsTop() - 5);
    }

    private void drawArray(GuiGraphics graphics, int x, int y, boolean working) {
        RitualGlyphs.ring(graphics, x, y, 47, COPPER_SHADE);
        RitualGlyphs.ring(graphics, x, y, 43, RitualGlyphs.RING_IN);
        RitualGlyphs.ticks(graphics, x, y, 47, false);

        int engraving = working ? RitualGlyphs.VIOLET : COPPER;
        for (int i = 0; i < STAR.length; i++) {
            int[] from = STAR[i];
            int[] to = STAR[(i + 1) % STAR.length];
            RitualGlyphs.groove(graphics, x + from[0], y + from[1], x + to[0], y + to[1]);
            RitualGlyphs.line(graphics, x + from[0], y + from[1], x + to[0], y + to[1], engraving);
        }
        for (int i = INPUT; i < INPUT + INPUT_COUNT; i++) {
            Slot slot = menu.getSlot(i);
            int style = slot.hasItem() ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY;
            RitualGlyphs.socket(graphics, slot.x, slot.y, style);
            if (!slot.hasItem()) {
                RitualGlyphs.diamond(graphics, slot.x + 8, slot.y + 8, i == INPUT ? 4 : 1,
                        i == INPUT ? COPPER : RitualGlyphs.RIM);
                if (i == INPUT) RitualGlyphs.diamond(graphics, x, y, 2, RitualGlyphs.WELL);
            }
        }
    }

    @Override protected void drawMachineLabels(GuiGraphics graphics) {
        Slot output = menu.getSlot(OUTPUT);
        Component outputLabel = Component.translatable(LANG + "output");
        int outputLabelX = output.x + 8 - font.width(outputLabel) / 2;
        text(graphics, outputLabel, outputLabelX, 28, READOUT_RIGHT - outputLabelX, RitualGlyphs.BONE, false);

        boolean ready = ready();
        boolean working = menu.status() == STATUS_PROCESSING;
        int color = ready ? RitualGlyphs.GOLD : warning() ? RitualGlyphs.CORAL : RitualGlyphs.BONE;
        int statusRight = READOUT_RIGHT;
        if (working) {
            String percent = percent(menu.progress(), menu.duration(), false) + "%";
            int percentX = READOUT_RIGHT - font.width(percent);
            graphics.drawString(font, percent, percentX, STATUS_Y, RitualGlyphs.VIOLET, false);
            statusRight = percentX - 3;
        }
        RitualGlyphs.diamond(graphics, READOUT_LEFT + 2, STATUS_Y + 3, 2, color);
        Component status = Component.translatable(LANG + "status." + (ready ? "ready" : menu.status()));
        text(graphics, status, READOUT_LEFT + 7, STATUS_Y, statusRight - READOUT_LEFT - 7, color, false);
        hint(READOUT_LEFT, TRACK_Y - 1, READOUT_RIGHT - READOUT_LEFT, 7, menu.duration() > 0
                ? Component.translatable(LANG + "progress", menu.progress(), menu.duration()) : status);

        int row = menu.playerSlotsTop() - 12;
        int halfUnits = menu.costHalfUnits();
        int duration = menu.duration();
        String energy = duration == 0 ? DASH : halfUnits / 2 + (halfUnits % 2 == 0 ? "" : ".5");
        int energyColor = menu.status() == STATUS_WAITING_ENERGY ? RitualGlyphs.CORAL : RitualGlyphs.VIOLET;
        text(graphics, Component.translatable(LANG + "cost", energy), COST_LEFT, row,
                READOUT_DIVIDER - COST_LEFT - 2, energyColor, false);
        hint(COST_LEFT - 12, row - 2, READOUT_DIVIDER - COST_LEFT + 10, 12,
                Component.translatable(LANG + "energy", energy));
        Component time = duration > 0 ? Component.translatable(LANG + "time", duration) : Component.literal(DASH);
        text(graphics, Component.translatable(LANG + "duration", time), TIME_LEFT, row,
                CHAMBER_RIGHT - TIME_LEFT, RitualGlyphs.BONE, false);
    }
}
