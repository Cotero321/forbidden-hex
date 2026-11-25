package com.example.akaishi.forbidden.forge.armor;

import com.example.akaishi.forbidden.armor.ArmorForgeMenu;
import com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout;
import com.example.akaishi.forbidden.forge.client.visual.GuiPrimitives;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.client.gui.components.Button;

/** Two-page forge surface: inputs on page one and a server-synced specification preview on page two. */
public final class ArmorForgeScreen extends AbstractContainerScreen<ArmorForgeMenu> {
    private Button previous, next;
    public ArmorForgeScreen(ArmorForgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 216;
        imageHeight = 190;
        inventoryLabelY = imageHeight - 94;
    }
    @Override protected void init() {
        super.init();
        previous = addRenderableWidget(Button.builder(Component.translatable("gui.forbidden_hex.armor_forge.page.0"), button -> sendPage(0))
                .bounds(leftPos + 8, topPos + 16, 98, 16).build());
        next = addRenderableWidget(Button.builder(Component.translatable("gui.forbidden_hex.armor_forge.page.1"), button -> sendPage(1))
                .bounds(leftPos + 110, topPos + 16, 98, 16).build());
        refreshTabs();
    }
    private void sendPage(int page) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, page);
    }
    @Override protected void containerTick() {
        super.containerTick();
        refreshTabs();
    }
    private void refreshTabs() {
        boolean inputs = menu.page() == 0;
        previous.active = !inputs;
        next.active = inputs;
    }
    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xFF1D2026);
        graphics.renderOutline(x, y, imageWidth, imageHeight, 0xFF927650);
        graphics.fill(x + 8, y + 8, x + imageWidth - 8, y + 82, 0xFF303942);
        if (menu.page() == 0) for (int index = 0; index < ArmorForgeSlotLayout.MACHINE_SLOTS; index++) {
            var slot = menu.slots.get(index);
            GuiPrimitives.slotWell(graphics, x + slot.x, y + slot.y, 0xFF0B0D10,
                    index == 5 ? 0xFFB18A55 : 0xFF7B8792);
        }
        else {
            graphics.fill(x + 8, y + 30, x + imageWidth - 8, y + 82, 0xFF303942);
            graphics.fill(x + 14, y + 39, x + imageWidth - 14, y + 73, 0xFF242B32);
        }
        for (int index = ArmorForgeSlotLayout.MACHINE_SLOTS; index < menu.slots.size(); index++) {
            var slot = menu.slots.get(index);
            GuiPrimitives.slotWell(graphics, x + slot.x, y + slot.y, 0xFF5A6570, 0xFF15181D);
        }
        int barWidth = imageWidth - 16;
        int filled = menu.duration() > 0 ? Math.min(barWidth - 2, (barWidth - 2) * menu.progress() / menu.duration()) : 0;
        GuiPrimitives.progressBar(graphics, x + 8, y + 88, barWidth, 6, 1, filled, 0xFF0B0D10, 0xFFD6A85E);
    }
    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, 8, 6, 0xFFE8DCC8, false);
        if (menu.page() == 0) {
            String[] labels = {"template", "metal", "leather", "thread", "silk", "result"};
            for (int i = 0; i < 6; i++) {
                var slot = menu.slots.get(i);
                Component label = Component.translatable("gui.forbidden_hex.armor_forge." + labels[i]);
                int column = Math.max(5, slot.x + 8 - font.width(label) / 2);
                graphics.drawString(font, label, column, 35 + (i % 2) * 8, 0xFFE8DCC8, false);
            }
            graphics.drawString(font, Component.translatable("gui.forbidden_hex.armor_forge.status." + menu.status()), 8, 77, 0xFFC9B8A0, false);
        } else {
            graphics.drawString(font, Component.translatable("gui.forbidden_hex.armor_forge.spec.style",
                    Component.translatable("gui.forbidden_hex.armor_forge.style." + menu.styleId())), 16, 35, 0xFFE8DCC8, false);
            graphics.drawString(font, Component.translatable("gui.forbidden_hex.armor_forge.spec.part",
                    Component.translatable("gui.forbidden_hex.armor_forge.part." + menu.partId())), 16, 47, 0xFFE8DCC8, false);
            graphics.drawString(font, Component.translatable("gui.forbidden_hex.armor_forge.spec.materials",
                    menu.requiredMetals(), menu.requiredLeathers(), menu.requiredThreads(), menu.requiredSilks()), 16, 59, 0xFFC9B8A0, false);
            graphics.drawString(font, Component.translatable("gui.forbidden_hex.armor_forge.spec.energy", menu.sourceCost()), 16, 71, 0xFFC9B8A0, false);
        }
        graphics.drawString(font, Component.translatable("container.inventory"), inventoryLabelX, inventoryLabelY, 0xFFE8DCC8, false);
    }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics); super.render(graphics, mouseX, mouseY, partialTick); renderTooltip(graphics, mouseX, mouseY);
    }
}
