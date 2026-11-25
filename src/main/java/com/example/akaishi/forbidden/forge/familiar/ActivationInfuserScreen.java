package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.gui.MachineScreen;
import com.example.akaishi.forbidden.forge.gui.RitualGlyphs;
import com.example.akaishi.forbidden.familiar.activation.ActivationInfuserMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static com.example.akaishi.forbidden.familiar.activation.ActivationInfuserBlockEntity.*;

/**
 * Ritual-style infuser: the material and biomass sockets feed a channel that fills toward the output socket as the
 * job runs; the diamond heart on the channel is the status lamp. Slots stay at {@code Slot.x/y}.
 */
public final class ActivationInfuserScreen extends MachineScreen<ActivationInfuserMenu> {
    private static final String LANG = "gui.forbidden_hex.activation_infuser.";
    private static final String ENERGY_KEY = "gui.forbidden_hex.source_transmutation_furnace.energy";
    private static final ResourceLocation BIOMASS_ID = new ResourceLocation(AkaishiMod.MOD_ID, "biomass");
    private static final String ENERGY = Long.toString(SOURCE_ENERGY_HALF_UNITS / 2L);
    private static final int STATUS_ROW = 68, CHIP_TOP = 80;

    public ActivationInfuserScreen(ActivationInfuserMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, OUTPUT);
    }

    @Override protected boolean ritualStyle() { return true; }

    private boolean has(int slot) { return menu.getSlot(slot).hasItem(); }

    private int cx(int slot) { return menu.getSlot(slot).x + 8; }

    private int cy(int slot) { return menu.getSlot(slot).y + 8; }

    private String phase() {
        boolean finished = has(OUTPUT) && !has(MATERIAL) && menu.status() != PROCESSING;
        return finished ? "ready" : switch (menu.status()) {
            case PROCESSING -> "processing";
            case WAITING_ENERGY -> "energy";
            case OUTPUT_BLOCKED -> "blocked";
            case INVALID -> menu.biomassCost() > 0 ? "biomass" : "idle";
            default -> "idle";
        };
    }

    private static boolean warning(String phase) {
        return phase.equals("energy") || phase.equals("biomass") || phase.equals("blocked");
    }

    private int progressPercent(String phase) { return percent(menu.progress(), menu.duration(), phase.equals("ready")); }

    private String cost() { return menu.biomassCost() > 0 ? Integer.toString(menu.biomassCost()) : "\u2014"; }

    /** {biomass left, biomass width, energy left, energy width}: two chips centred under the status line. */
    private int[] chips() {
        int first = 23 + font.width(cost()), second = 23 + font.width(ENERGY);
        int[] left = centredRow(first, second);
        return new int[]{left[0], first, left[1], second};
    }

    private void socket(GuiGraphics g, int index, int state) {
        var slot = menu.getSlot(index);
        RitualGlyphs.socket(g, slot.x, slot.y, state);
    }

    @Override protected void drawRitualMachine(GuiGraphics g) {
        String phase = phase();
        int row = cy(MATERIAL), heart = (cx(BIOMASS) + cx(OUTPUT)) / 2;
        RitualGlyphs.stroke(g, cx(MATERIAL) + 12, row, cx(BIOMASS) - 12, row, has(MATERIAL) && has(BIOMASS), false, false);
        RitualGlyphs.channel(g, cx(BIOMASS) + 12, cx(OUTPUT) - 12, row, progressPercent(phase));
        RitualGlyphs.heart(g, heart, row, phase.equals("ready") ? RitualGlyphs.HEART_DONE
                : warning(phase) ? RitualGlyphs.HEART_WARN
                : phase.equals("processing") ? RitualGlyphs.HEART_PRIMED : RitualGlyphs.HEART_IDLE);
        socket(g, MATERIAL, has(MATERIAL) ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY);
        socket(g, BIOMASS, phase.equals("biomass") ? RitualGlyphs.WARN : has(BIOMASS) ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY);
        socket(g, OUTPUT, phase.equals("blocked") ? RitualGlyphs.WARN : has(OUTPUT) ? RitualGlyphs.GLOW : RitualGlyphs.EMPTY);
        int[] chip = chips();
        RitualGlyphs.chip(g, chip[0], CHIP_TOP, chip[1], phase.equals("biomass"));
        RitualGlyphs.chip(g, chip[2], CHIP_TOP, chip[3], phase.equals("energy"));
        RitualGlyphs.sourceMark(g, chip[2] + 1, CHIP_TOP + 1);
    }

    @Override protected void drawMachineLabels(GuiGraphics g) {
        slotLabel(g, LANG + "material", MATERIAL);
        slotLabel(g, LANG + "fuel", BIOMASS);
        slotLabel(g, LANG + "output", OUTPUT);
        String phase = phase();
        int kind = phase.equals("ready") ? RITUAL_READY : warning(phase) ? RITUAL_WARN : RITUAL_CALM;
        ritualStatus(g, Component.translatable(LANG + "status." + phase), kind,
                phase.equals("processing") ? progressPercent(phase) : -1, STATUS_ROW);
        int[] chip = chips();
        Item biomass = BuiltInRegistries.ITEM.get(BIOMASS_ID);
        if (biomass != Items.AIR) g.renderItem(new ItemStack(biomass), chip[0] + 1, CHIP_TOP + 1);
        g.drawString(font, cost(), chip[0] + 19, CHIP_TOP + 5, phase.equals("biomass") ? RitualGlyphs.CORAL : RitualGlyphs.BONE, false);
        g.drawString(font, ENERGY, chip[2] + 19, CHIP_TOP + 5, phase.equals("energy") ? RitualGlyphs.CORAL : RitualGlyphs.VIOLET, false);
        hint(chip[0], CHIP_TOP, chip[1], 18, Component.translatable(LANG + "cost", cost()));
        hint(chip[2], CHIP_TOP, chip[3], 18, Component.translatable(ENERGY_KEY, ENERGY));
    }
}
