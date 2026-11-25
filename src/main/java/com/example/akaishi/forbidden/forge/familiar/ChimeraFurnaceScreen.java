package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.gui.MachineScreen;
import com.example.akaishi.forbidden.forge.gui.RitualGlyphs;
import com.example.akaishi.forbidden.familiar.chimera.ChimeraFurnaceBlockEntity;
import com.example.akaishi.forbidden.familiar.chimera.ChimeraFurnaceMenu;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static com.example.akaishi.forbidden.familiar.chimera.ChimeraFurnaceBlockEntity.*;

/**
 * Ritual-array furnace: pact, core and soul on the vertices of a triangle around a diamond heart; strokes light as
 * inputs arrive, the triangle closes when the current mode has everything, and the outer ring turns molten once a
 * pact is ready. Slots stay at {@code Slot.x/y}; every glyph is placed from those positions.
 */
public final class ChimeraFurnaceScreen extends MachineScreen<ChimeraFurnaceMenu> {
    private static final String LANG = "gui.forbidden_hex.chimera_furnace.";
    private static final ResourceLocation BIOMASS_ID = new ResourceLocation(AkaishiMod.MOD_ID, "biomass");
    private static final String ENERGY = Long.toString(SOURCE_ENERGY_HALF_UNITS / 2L);
    private static final int CX = 117, CY = 62, R = 34, CHIP_TOP = 100, STATUS_ROW = 121;

    private Button reroll;
    private Button directed;

    public ChimeraFurnaceScreen(ChimeraFurnaceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, RESULT);
    }

    @Override protected boolean ritualStyle() { return true; }

    @Override protected void init() {
        super.init();
        // Tabs centred on the array's height (28-95) instead of hugging the title, balancing the left column.
        reroll = action(tr("reroll"), 10, 38, 52, REROLL);
        directed = action(tr("directed"), 10, 57, 52, DIRECTED);
        asTab(reroll);
        asTab(directed);
        Component start = tr("start");
        int width = Math.max(52, font.width(start) + 14);
        Slot result = menu.getSlot(RESULT);
        action(start, Math.min(imageWidth - 8 - width, result.x + 8 - width / 2), 82, width, ChimeraFurnaceMenu.PROCESS);
        refreshMode();
    }

    @Override protected void containerTick() {
        super.containerTick();
        refreshMode();
    }

    private void refreshMode() {
        boolean isDirected = directedMode();
        reroll.active = isDirected;
        directed.active = !isDirected;
        select(reroll, !isDirected);
        select(directed, isDirected);
    }

    private static Component tr(String key) { return Component.translatable(LANG + key); }

    private boolean directedMode() { return menu.page() == DIRECTED; }

    private boolean has(int slot) { return menu.getSlot(slot).hasItem(); }

    private int biomassCost() { return directedMode() ? DIRECTED_BIOMASS : REROLL_BIOMASS; }

    /** Same count the server checks: biomass anywhere in the player's inventory. */
    private int biomassHeld() {
        if (minecraft == null || minecraft.player == null) return 0;
        Item biomass = BuiltInRegistries.ITEM.get(BIOMASS_ID);
        if (biomass == Items.AIR) return 0;
        Inventory inventory = minecraft.player.getInventory();
        int total = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(biomass)) total += stack.getCount();
        }
        return total;
    }

    private String phase() {
        ItemStack result = menu.getSlot(RESULT).getItem();
        if (!result.isEmpty() && minecraft != null && minecraft.player != null)
            return FamiliarContractItem.canUse(result, minecraft.player) ? "ready" : "owner_only";
        // Empty sockets: any stored fail code is stale (it can survive in saves written before inputs cleared it).
        if (!has(CONTRACT) && !has(CORE) && !has(CRYSTAL)) return "0";
        int status = menu.status();
        if (status != 0) return Integer.toString(status);
        // No fresh server verdict: read the sockets, so a complete set is announced before Start is pressed.
        boolean dir = directedMode();
        boolean complete = has(CONTRACT) && has(CORE) && (dir ? has(CRYSTAL) : !has(CRYSTAL));
        if (!complete) return "0";
        return biomassHeld() < biomassCost() ? "4" : "primed";
    }

    /** Numeric phases are the server's fail codes 1-5; 0 is the resting prompt and primed a complete set. */
    private static boolean warning(String phase) {
        return !phase.equals("ready") && !phase.equals("0") && !phase.equals("primed");
    }

    private int cx(int slot) { return menu.getSlot(slot).x + 8; }

    private int cy(int slot) { return menu.getSlot(slot).y + 8; }

    /** {biomass x, biomass width, energy x, energy width}: two chips centred under the array. */
    private int[] chips() {
        int first = 23 + font.width(Integer.toString(biomassCost()));
        int second = 23 + font.width(ENERGY);
        int left = (imageWidth - (first + 4 + second)) / 2;
        return new int[]{left, first, left + first + 4, second};
    }

    private boolean biomassShort(String phase) { return biomassHeld() < biomassCost() || phase.equals("4"); }

    @Override protected void drawRitualMachine(GuiGraphics g) {
        boolean dir = directedMode();
        boolean pact = has(CONTRACT), core = has(CORE), soul = has(CRYSTAL), result = has(RESULT);
        boolean closed = pact && core && (!dir || soul);
        String phase = phase();
        boolean warn = warning(phase);

        // Double ring with graduations; molten once a pact waits in the result socket.
        RitualGlyphs.ring(g, CX, CY + 1, R, RitualGlyphs.GROOVE);
        RitualGlyphs.ring(g, CX, CY, R, result ? RitualGlyphs.GOLD : RitualGlyphs.RING);
        RitualGlyphs.ring(g, CX, CY + 1, R - 5, RitualGlyphs.GROOVE);
        RitualGlyphs.ring(g, CX, CY, R - 5, result ? RitualGlyphs.GOLD_DIM : RitualGlyphs.RING_IN);
        RitualGlyphs.ticks(g, CX, CY, R, result);
        // The inverted triangle completes the hexagram behind the live one.
        int[][] inverted = {{CX, CY + 26}, {CX + 22, CY - 13}, {CX - 22, CY - 13}};
        for (int i = 0; i < 3; i++) {
            int[] a = inverted[i], b = inverted[(i + 1) % 3];
            RitualGlyphs.line(g, a[0], a[1], b[0], b[1], result ? RitualGlyphs.GOLD_LO : RitualGlyphs.RIM_DIM);
        }
        // Live triangle and spokes: a stroke lights when both of its ends hold an input; soul strokes are dashed in reroll.
        int px = cx(CONTRACT), py = cy(CONTRACT), kx = cx(CORE), ky = cy(CORE), sx = cx(CRYSTAL), sy = cy(CRYSTAL);
        RitualGlyphs.stroke(g, px, py, kx, ky, pact && core, false, closed);
        RitualGlyphs.stroke(g, kx, ky, sx, sy, core && soul, !dir, closed);
        RitualGlyphs.stroke(g, sx, sy, px, py, soul && pact, !dir, closed);
        RitualGlyphs.stroke(g, px, py, CX, CY, pact, false, closed);
        RitualGlyphs.stroke(g, kx, ky, CX, CY, core, false, closed);
        RitualGlyphs.stroke(g, sx, sy, CX, CY, soul, !dir, closed);
        // Outflow channel from the ring to the result socket.
        Slot out = menu.getSlot(RESULT);
        int from = CX + R + 1, to = out.x - 3, row = cy(RESULT);
        g.fill(from, row - 2, to, row - 1, RitualGlyphs.GROOVE);
        g.fill(from, row - 1, to, row + 2, result ? RitualGlyphs.GOLD : RitualGlyphs.WELL);
        if (result) g.fill(from, row - 1, to, row, RitualGlyphs.GOLD_HI);
        g.fill(from, row + 2, to, row + 3, RitualGlyphs.GROOVE_LIT);

        socket(g, CONTRACT, pact ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY, "pact");
        socket(g, CORE, core ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY, "core");
        // Reroll never uses a soul: the socket is sealed, and a crystal left in it blocks processing (fail 1).
        int soulState = dir ? (soul ? RitualGlyphs.FILLED : RitualGlyphs.EMPTY) : soul ? RitualGlyphs.WARN : RitualGlyphs.SEALED;
        socket(g, CRYSTAL, soulState, "soul");
        socket(g, RESULT, result ? RitualGlyphs.GLOW : RitualGlyphs.EMPTY, "result");
        RitualGlyphs.heart(g, CX, CY, result ? RitualGlyphs.HEART_DONE : warn ? RitualGlyphs.HEART_WARN
                : closed ? RitualGlyphs.HEART_PRIMED : RitualGlyphs.HEART_IDLE);

        // Cost chips: what leaves the inventory and the altar network.
        int[] chip = chips();
        chipFrame(g, chip[0], chip[1], biomassShort(phase));
        chipFrame(g, chip[2], chip[3], phase.equals("5"));
        RitualGlyphs.sourceMark(g, chip[2] + 1, CHIP_TOP + 1);
    }

    private void socket(GuiGraphics g, int index, int state, String ghost) {
        Slot slot = menu.getSlot(index);
        RitualGlyphs.socket(g, slot.x, slot.y, state);
        if (state == RitualGlyphs.EMPTY) RitualGlyphs.ghost(g, ghost, slot.x, slot.y);
    }

    private static void chipFrame(GuiGraphics g, int left, int width, boolean warn) {
        g.fill(left, CHIP_TOP, left + width, CHIP_TOP + 18, warn ? RitualGlyphs.CORAL_DIM : RitualGlyphs.RIM_DIM);
        g.fill(left + 1, CHIP_TOP + 1, left + width - 1, CHIP_TOP + 17, 0xFF100D14);
    }

    @Override protected void drawMachineLabels(GuiGraphics graphics) {
        String phase = phase();
        // Empty sockets carry no text label; hovering one names what it takes.
        socketHint(CONTRACT, "contract");
        socketHint(CORE, "core");
        socketHint(CRYSTAL, "crystal");
        socketHint(RESULT, "output");

        int[] chip = chips();
        Item biomass = BuiltInRegistries.ITEM.get(BIOMASS_ID);
        if (biomass != Items.AIR) graphics.renderItem(new ItemStack(biomass), chip[0] + 1, CHIP_TOP + 1);
        boolean shortBiomass = biomassShort(phase), shortEnergy = phase.equals("5");
        graphics.drawString(font, Integer.toString(biomassCost()), chip[0] + 19, CHIP_TOP + 5,
                shortBiomass ? RitualGlyphs.CORAL : RitualGlyphs.BONE, false);
        graphics.drawString(font, ENERGY, chip[2] + 19, CHIP_TOP + 5, shortEnergy ? RitualGlyphs.CORAL : RitualGlyphs.VIOLET, false);
        hint(chip[0], CHIP_TOP, chip[1], 18, tr(directedMode() ? "directed_cost" : "reroll_cost"));
        hint(chip[2], CHIP_TOP, chip[3], 18, tr("energy_trial"));

        // Status centred under the costs, with a diamond that repeats the state without relying on colour.
        boolean ready = phase.equals("ready") || phase.equals("primed"), warn = warning(phase);
        int color = ready ? RitualGlyphs.GOLD : warn ? RitualGlyphs.CORAL : RitualGlyphs.BONE;
        Component status = tr("status." + phase);
        int maxWidth = imageWidth - 30;
        int shownWidth = Math.min(font.width(status), maxWidth);
        int left = (imageWidth - (shownWidth + 7)) / 2;
        RitualGlyphs.diamond(graphics, left + 2, STATUS_ROW + 3, 2, color);
        if (warn) RitualGlyphs.dot(graphics, left + 2, STATUS_ROW + 3, RitualGlyphs.DEEP);
        text(graphics, status, left + 7, STATUS_ROW, maxWidth, color, false);
    }

    private void socketHint(int index, String key) {
        Slot slot = menu.getSlot(index);
        if (!slot.hasItem()) hint(slot.x - 3, slot.y - 3, 22, 22, tr(key));
    }
}
