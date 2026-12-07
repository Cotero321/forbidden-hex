package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarPartSlot;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.familiar.machine.FamiliarRefit;
import com.example.akaishi.forbidden.familiar.refit.FamiliarRefitterMenu;
import com.example.akaishi.forbidden.forge.gui.MachineScreen;
import com.example.akaishi.forbidden.forge.gui.RitualGlyphs;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.Locale;

/**
 * Ritual-style refitter: the contract socket stands apart behind an engraved rule; each fitted part shows on a shallow
 * plate (displayed, not held) wired down to its replacement socket, and the wire lights once a replacement waits.
 * Slots stay at {@code Slot.x/y}.
 */
public final class FamiliarRefitterScreen extends MachineScreen<FamiliarRefitterMenu> {
    private static final String LANG = "gui.forbidden_hex.familiar_refitter.";
    private Button apply;

    public FamiliarRefitterScreen(FamiliarRefitterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, -1);
    }

    @Override protected boolean ritualStyle() { return true; }

    @Override protected void init() {
        super.init();
        apply = action(Component.translatable(LANG + "apply"), 144, 108, 77, FamiliarRefitterMenu.APPLY);
        updateButton();
    }

    @Override protected void containerTick() {
        super.containerTick();
        updateButton();
    }

    private void updateButton() {
        apply.active = menu.status() == FamiliarRefit.Status.READY;
    }

    @Override protected void drawRitualMachine(GuiGraphics g) {
        FamiliarRefit.Status status = menu.status();
        var contract = menu.getSlot(FamiliarRefit.CONTRACT);
        boolean contractBlocked = status == FamiliarRefit.Status.NOT_OWNER || status == FamiliarRefit.Status.NOT_STORED;
        RitualGlyphs.socket(g, contract.x, contract.y, !contract.hasItem() ? RitualGlyphs.EMPTY
                : contractBlocked ? RitualGlyphs.WARN : RitualGlyphs.FILLED);
        // Column rule between the contract and the material rows; a rule above the status line.
        g.fill(55, 52, 56, 92, RitualGlyphs.GROOVE);
        g.fill(56, 52, 57, 92, RitualGlyphs.GROOVE_LIT);
        RitualGlyphs.groove(g, 12, 94, imageWidth - 13, 94);
        for (int i = 0; i < FamiliarRefit.MATERIALS; i++) {
            int x = FamiliarRefitterMenu.materialX(i), y = FamiliarRefitterMenu.INSTALLED_Y;
            RitualGlyphs.octagon(g, x - 2, y - 2, 20, 20, 3, RitualGlyphs.RIM_DIM);
            RitualGlyphs.octagon(g, x - 1, y - 1, 18, 18, 2, RitualGlyphs.LO);
            g.fill(x, y, x + 16, y + 16, RitualGlyphs.DEEP);
            var replacement = menu.getSlot(i + 1);
            RitualGlyphs.stroke(g, x + 8, y + 19, x + 8, FamiliarRefitterMenu.REPLACEMENT_Y - 5, replacement.hasItem(), false, false);
            RitualGlyphs.socket(g, replacement.x, replacement.y, !replacement.hasItem() ? RitualGlyphs.EMPTY
                    : status == FamiliarRefit.Status.INVALID_MATERIAL ? RitualGlyphs.WARN : RitualGlyphs.FILLED);
        }
    }

    @Override protected void drawMachineLabels(GuiGraphics graphics) {
        label(graphics, LANG + "contract", 10, 42);
        label(graphics, LANG + "installed", 61, 50);
        label(graphics, LANG + "replacement", 61, 79);
        String state = menu.status().name().toLowerCase(Locale.ROOT);
        String color = switch (menu.status()) {
            case READY, DONE -> "ready";
            case MISSING_BIOMASS, NOT_OWNER, NOT_STORED, LEGACY_REMAINS, INVALID_MATERIAL -> "blocked";
            default -> "idle";
        };
        status(graphics, LANG + "status." + state, color, -1, 97);
        boundedLabel(graphics, LANG + "cost", 12, 113, 144 - 4 - 12, menu.biomass() == 0 ? "\u2014" : menu.biomass());
        for (var part : FamiliarPartSlot.ORDER) {
            graphics.drawCenteredString(font, part.label(), FamiliarRefitterMenu.materialX(part.index()) + 8, 32, RitualGlyphs.MUTE);
        }
        FamiliarData data = contractData();
        if (data == null) return;
        for (int i = 0; i < Math.min(data.materials().size(), FamiliarRefit.MATERIALS); i++) {
            var stack = FamiliarMaterialItems.stack(data.materials().get(i));
            int x = FamiliarRefitterMenu.materialX(i), y = FamiliarRefitterMenu.INSTALLED_Y;
            if (stack.isEmpty()) {
                graphics.drawCenteredString(font, "?", x + 8, y + 4, RitualGlyphs.CORAL);
                continue;
            }
            graphics.renderItem(stack, x, y);
            if (data.isMaterialActivated(i)) graphics.fill(x + 13, y + 13, x + 16, y + 16, 0xFFFFCB78);
        }
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (!menu.getCarried().isEmpty()) return;
        FamiliarData data = contractData();
        if (data == null) return;
        for (int i = 0; i < Math.min(data.materials().size(), FamiliarRefit.MATERIALS); i++) {
            if (isHovering(FamiliarRefitterMenu.materialX(i), FamiliarRefitterMenu.INSTALLED_Y, 16, 16, mouseX, mouseY)) {
                String id = data.materials().get(i);
                var stack = FamiliarMaterialItems.stack(id);
                Component text = stack.isEmpty() ? Component.translatable(LANG + "unknown", id)
                        : data.isMaterialActivated(i) ? Component.translatable(LANG + "activated", stack.getHoverName())
                        : stack.getHoverName();
                graphics.renderTooltip(font, text, mouseX, mouseY);
                return;
            }
        }
    }

    private FamiliarData contractData() {
        var stack = menu.getSlot(FamiliarRefit.CONTRACT).getItem();
        return stack.isEmpty() ? null : FamiliarContractItem.readData(stack);
    }
}
