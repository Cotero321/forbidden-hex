package com.example.akaishi.forbidden.forge.altar;

import com.example.akaishi.forbidden.altar.workbench.SourceWorkbenchMenu;
import com.example.akaishi.forbidden.forge.gui.MachineScreen;
import com.example.akaishi.forbidden.forge.gui.RitualGlyphs;
import com.example.akaishi.forbidden.magic.table.MagicGlyphs;
import com.example.akaishi.forbidden.magic.table.MagicWord;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public final class SourceWorkbenchScreen extends MachineScreen<SourceWorkbenchMenu> {
    private static final String KEY = "gui.forbidden_hex.source_workbench.";
    private static final MagicWord[] RUNES = MagicWord.values();
    private static final String[] STATES = {"missing", "locked", "unpowered", "full", "ready", "done"};
    private Button craft;

    public SourceWorkbenchScreen(SourceWorkbenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, SourceWorkbenchMenu.RESULT);
    }

    @Override protected void init() {
        super.init();
        craft = action(Component.translatable(KEY + "craft"), 132, 106, 85, SourceWorkbenchMenu.CRAFT);
    }

    @Override protected void containerTick() {
        super.containerTick();
        craft.active = menu.status() == SourceWorkbenchMenu.READY;
    }

    @Override protected boolean ritualStyle() { return true; }

    @Override protected void drawRitualMachine(GuiGraphics graphics) {
        int x = SourceWorkbenchMenu.CX, y = SourceWorkbenchMenu.CY;
        int status = menu.status();
        boolean ready = status == SourceWorkbenchMenu.READY;
        boolean finished = status == SourceWorkbenchMenu.DONE;
        RitualGlyphs.ring(graphics, x, y, 34, RitualGlyphs.RING_IN);
        RitualGlyphs.ring(graphics, x, y, 51, RitualGlyphs.RING);
        RitualGlyphs.ticks(graphics, x, y, 50, ready || finished);
        for (int i = 0; i < 8; i++) {
            Slot slot = menu.getSlot(i + 1);
            Slot next = menu.getSlot((i + 1) % 8 + 1);
            RitualGlyphs.stroke(graphics, slot.x + 8, slot.y + 8, x, y, slot.hasItem(), false, ready);
            RitualGlyphs.stroke(graphics, slot.x + 8, slot.y + 8, next.x + 8, next.y + 8,
                    slot.hasItem() && next.hasItem(), false, ready);
            double angle = (i + .5) * Math.PI / 4;
            int runeX = x + (int) Math.round(44 * Math.cos(angle));
            int runeY = y + (int) Math.round(44 * Math.sin(angle));
            var rune = MagicGlyphs.component(RUNES[i].id());
            graphics.drawString(font, rune, runeX - font.width(rune) / 2, runeY - 5,
                    ready || finished ? RitualGlyphs.GOLD : RitualGlyphs.MUTE, false);
        }
        Slot result = menu.getSlot(SourceWorkbenchMenu.RESULT);
        RitualGlyphs.stroke(graphics, x + 51, y, result.x + 8, y, ready || finished, false, finished);
        for (int i = 0; i < SourceWorkbenchMenu.INPUTS; i++) {
            Slot slot = menu.getSlot(i);
            int style = slot.hasItem() ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY;
            if (i == 0 && status == SourceWorkbenchMenu.LOCKED) style = RitualGlyphs.WARN;
            RitualGlyphs.socket(graphics, slot.x, slot.y, style);
            if (!slot.hasItem()) {
                if (i == 0) RitualGlyphs.heart(graphics, x, y, RitualGlyphs.HEART_IDLE);
                else RitualGlyphs.diamond(graphics, slot.x + 8, slot.y + 8, 2, RitualGlyphs.RIM);
            }
        }
        RitualGlyphs.socket(graphics, result.x, result.y, result.hasItem() ? RitualGlyphs.GLOW : RitualGlyphs.EMPTY);
        RitualGlyphs.chip(graphics, 131, 44, 87, status == SourceWorkbenchMenu.UNPOWERED);
    }

    @Override protected void drawMachineLabels(GuiGraphics graphics) {
        int status = menu.status(), cost = menu.cost();
        var recipe = menu.recipe();
        if (recipe != null && recipe.knowledge() != null) {
            String path = recipe.knowledge().getPath();
            Component name = Component.translatable("codex.forbidden_hex.node." + path.substring(path.lastIndexOf('/') + 1) + ".name");
            boundedLabel(graphics, KEY + "knowledge", 131, 93, 89, name);
        }
        String points = cost / 2 + (cost % 2 == 0 ? "" : ".5");
        boundedLabel(graphics, KEY + "cost", 137, 47, 75, cost == 0 ? "—" : points);
        RitualGlyphs.diamond(graphics, 21, 130, 2, status == SourceWorkbenchMenu.LOCKED
                || status == SourceWorkbenchMenu.UNPOWERED ? RitualGlyphs.CORAL : RitualGlyphs.GOLD);
        boundedLabel(graphics, KEY + STATES[status], 28, 126, 185);
    }
}
