package com.example.akaishi.forbidden.menu;

import com.example.akaishi.forbidden.altar.SourceAltarRules;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;

public final class SourceAltarScreen extends AbstractContainerScreen<SourceAltarMenu> {
    private static final ResourceLocation BACKGROUND = new ResourceLocation("forbidden_hex", "textures/gui/source_altar_panel.png");
    private static final int TEXT = 0xffe9e7da;
    private static final int MUTED = 0xffbecbc5;
    private static final int GREEN = 0xffa0e7c9;
    private static final int AMBER = 0xfff1c282;

    private enum Offering {
        EMPTY(0, "empty"), VALID(12, "valid"), DUPLICATE(24, "duplicate"), PENDING(36, "not_selected");

        final int textureX;
        final String label;

        Offering(int textureX, String label) {
            this.textureX = textureX;
            this.label = label;
        }
    }

    public SourceAltarScreen(SourceAltarMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 236;
        imageHeight = 194;
    }

    private static Component text(String name, Object... args) {
        return Component.translatable("source_altar.forbidden_hex." + name, args);
    }

    private boolean ready() {
        return menu.value(20) != 0;
    }

    private int scanPercent() {
        return Math.max(0, Math.min(100, menu.value(19)));
    }

    private Offering offering(int index) {
        if (!menu.getSlot(index).hasItem()) {
            return Offering.EMPTY;
        }
        int mask = 1 << index;
        if ((menu.value(16) & mask) != 0) {
            return Offering.DUPLICATE;
        }
        return (menu.value(15) & mask) != 0 ? Offering.VALID : Offering.PENDING;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(BACKGROUND, leftPos, topPos, 0, 0, imageWidth, imageHeight);
        long capacity = menu.units(4);
        long current = menu.units(0);
        int fill = capacity > 0 ? (int) (192 * Math.max(0, Math.min(1, (double) current / capacity))) : 0;
        if (fill > 0) {
            graphics.blit(BACKGROUND, leftPos + 22, topPos + 61, 0, 220, fill, 9);
        }
        int scan = 83 * scanPercent() / 100;
        if (scan > 0) {
            graphics.blit(BACKGROUND, leftPos + 129, topPos + 113, 0, ready() ? 236 : 232, scan, 2);
        }
        int color = ready() ? 0xff233c37 : 0xff403228;
        graphics.fill(leftPos + 151, topPos + 11, leftPos + 219, topPos + 19, color);
        graphics.fill(leftPos + 154, topPos + 8, leftPos + 216, topPos + 22, color);
        graphics.blit(BACKGROUND, leftPos + 156, topPos + 13, ready() ? 48 : 60, 208, 7, 5);
        for (int index = 0; index < menu.slots.size(); index++) {
            var slot = menu.getSlot(index);
            graphics.blit(BACKGROUND, leftPos + slot.x + 5, topPos + slot.y + 18,
                    offering(index).textureX, 208, 7, 5);
        }
        graphics.blit(BACKGROUND, leftPos + 164, topPos + 136, Offering.EMPTY.textureX, 208, 7, 5);
        graphics.blit(BACKGROUND, leftPos + 164, topPos + 146, Offering.VALID.textureX, 208, 7, 5);
        graphics.blit(BACKGROUND, leftPos + 164, topPos + 156, Offering.DUPLICATE.textureX, 208, 7, 5);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        fit(graphics, title, 17, 11, 134, 1, TEXT);
        int scan = scanPercent();
        Component status = text(ready() ? "ready" : scan > 0 && scan < 100 ? "scanning" : "panel.waiting");
        fit(graphics, status, 166, 11, 50, 1, ready() ? GREEN : AMBER);
        fit(graphics, text("panel.energy"), 22, 35, 192, 1, MUTED);
        Component energy = Component.literal(SourceAltarRules.format(menu.units(0)) + " / "
                + SourceAltarRules.format(menu.units(4)));
        float energyScale = font.width(energy) * 1.25f <= 192 ? 1.25f : 1;
        fit(graphics, energy, 22, 47, 192, energyScale, 0xfffff2d4);

        metric(graphics, "capacity", Component.literal("×" + SourceAltarRules.format((long) menu.value(12) * menu.value(13))),
                23, 85, TEXT);
        metric(graphics, "recovery", text("panel.recovery_value", SourceAltarRules.format(menu.units(8))), 127, 85, GREEN);
        metric(graphics, "range", Component.literal(SourceAltarRules.RADIUS + " / ±" + menu.value(18)), 23, 104, TEXT);
        metric(graphics, "scan", Component.literal(scan + "%"), 127, 102, ready() ? GREEN : AMBER);

        fit(graphics, text("offerings"), 17, 120, 202, 1, TEXT);
        fit(graphics, text("panel.empty"), 173, 135, 46, 1, MUTED);
        fit(graphics, text("panel.valid"), 173, 145, 46, 1, GREEN);
        fit(graphics, text("panel.duplicate"), 173, 155, 46, 1, AMBER);
        fit(graphics, text("panel.place_help"), 17, 167, 202, 1, MUTED);
        fit(graphics, text("panel.take_help"), 17, 177, 202, 1, MUTED);
    }

    private void metric(GuiGraphics graphics, String key, Component value, int x, int y, int color) {
        Component label = text("panel." + key);
        float scale = Math.min(1f, 82f / Math.max(1, font.width(label) + font.width(value)));
        float valueWidth = font.width(value) * scale;
        fit(graphics, label, x, y, 86, scale, MUTED);
        fit(graphics, value, x + 86 - valueWidth, y, 86, scale, color);
    }

    private void fit(GuiGraphics graphics, Component value, float x, int y, int maxWidth, float preferred, int color) {
        float scale = Math.min(preferred, (float) maxWidth / Math.max(1, font.width(value)));
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, 1);
        graphics.drawString(font, value, 0, 0, color, false);
        pose.popPose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        List<Component> tooltip = tooltip(mouseX - leftPos, mouseY - topPos);
        if (!tooltip.isEmpty()) {
            graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
        }
    }

    private List<Component> tooltip(int x, int y) {
        if (inside(x, y, 17, 81, 98, 17)) {
            return List.of(text("head").copy().append(" ×" + menu.value(12)),
                    text("implement").copy().append(" ×" + SourceAltarRules.format(menu.value(13))));
        }
        if (inside(x, y, 121, 81, 98, 17)) {
            return List.of(text("light").copy().append(" ×" + menu.value(14)));
        }
        for (int index = 0; index < menu.slots.size(); index++) {
            var slot = menu.getSlot(index);
            if (!inside(x, y, slot.x, slot.y, 16, 16)) {
                continue;
            }
            Offering state = offering(index);
            if (state == Offering.EMPTY) {
                return List.of(text("panel.empty"));
            }
            var stack = slot.getItem();
            List<Component> lines = new ArrayList<>(getTooltipFromItem(minecraft, stack));
            lines.add(switch (state) {
                case VALID -> text("panel.valid").copy().append(" ×" + SourceAltarRules.format(SourceAltarRules.offeringHalves(stack)));
                case DUPLICATE, PENDING -> text(state.label);
                case EMPTY -> throw new IllegalStateException("Empty offering already handled");
            });
            return lines;
        }
        return List.of();
    }

    private static boolean inside(int x, int y, int left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }
}
