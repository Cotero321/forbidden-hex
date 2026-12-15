package com.example.akaishi.forbidden.forge.armor;

import com.example.akaishi.forbidden.armor.ArmorForgeAssembly;
import com.example.akaishi.forbidden.armor.ArmorForgeBlockEntity;
import com.example.akaishi.forbidden.armor.ArmorForgeMenu;
import com.example.akaishi.forbidden.armor.ForgeFabrication;
import com.example.akaishi.forbidden.armor.ForgeAssembly;
import com.example.akaishi.forbidden.weapon.WeaponForgeAssembly;
import com.example.akaishi.forbidden.weapon.WeaponForgePart;
import com.example.akaishi.forbidden.visual.api.client.gui.GuiPrimitives;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout.*;

public final class ArmorForgeScreen extends AbstractContainerScreen<ArmorForgeMenu> {
    private static final String KEY = "gui.forbidden_hex.armor_forge.";
    private static final ResourceLocation FRAME = new ResourceLocation("forbidden_hex", "textures/gui/armor_forge/frame.png");
    private static final ResourceLocation CHEST_FIGURE = new ResourceLocation("forbidden_hex", "textures/gui/armor_forge/chest.png");
    private static final ResourceLocation HELMET_FIGURE = new ResourceLocation("forbidden_hex", "textures/gui/armor_forge/helmet.png");
    private static final int TEXT = 0xFFF0E2CE;
    private static final int MUTED = 0xFFC3AEAA;
    private static final int ALERT = 0xFFE9AA91;
    private static final String[] LEGACY_SLOTS = {"template", "metal", "leather", "thread", "silk", "result", "secondary_plate"};

    public ArmorForgeScreen(ArmorForgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = WIDTH;
        imageHeight = HEIGHT;
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(new PageButton(LEGACY_PAGE, 99, 15, label("legacy.short")));
        addRenderableWidget(new PageButton(PARTS_PAGE, 117, 32, label("page.1")));
        addRenderableWidget(new PageButton(ASSEMBLY_PAGE, 153, 32, label("page.0")));
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(FRAME, leftPos, topPos, 0, 0, WIDTH, HEIGHT, WIDTH, HEIGHT);
        ForgeAssembly assembly = menu.page() == ASSEMBLY_PAGE ? menu.assembly() : null;
        if (menu.page() == ASSEMBLY_PAGE) {
            panel(graphics, 143, 29, 46, 64, 0xFF694C47, 0xFF382832);
            if (assembly == ArmorForgeAssembly.CHEST) {
                graphics.blit(CHEST_FIGURE, leftPos + 49, topPos + 29, 0, 0, 62, 64, 62, 64);
            } else if (assembly == ArmorForgeAssembly.HELMET) {
                graphics.blit(HELMET_FIGURE, leftPos + 62, topPos + 48, 0, 0, 40, 25, 40, 25);
            } else if (assembly != null) {
                graphics.pose().pushPose();
                graphics.pose().translate(leftPos + 64, topPos + 46, 0);
                graphics.pose().scale(2, 2, 1);
                ItemStack finished = menu.slots.get(ASSEMBLY_RESULT).getItem();
                ItemStack display = assembly.preview();
                graphics.renderFakeItem(finished.is(display.getItem()) ? finished : display, 0, 0);
                graphics.pose().popPose();
            }
        }
        for (int index = 0; index < menu.slots.size(); index++) {
            Slot slot = menu.slots.get(index);
            if (!slot.isActive()) continue;
            int edge = 0xFF85635D;
            int well = 0xFF201720;
            if (index >= MACHINE_SLOTS) {
                edge = 0xFF58434D;
                well = 0xFF17121A;
            } else if (isOutput(index)) {
                edge = 0xFFC29C72;
                well = 0xFF221822;
            } else if (isAssemblyInput(index) && assembly != null && assembly.requirementAt(index) == null) {
                edge = 0xFF614952;
            } else if (missingPart(assembly, index)) {
                edge = 0xFFB48172;
                well = 0xFF2C1A22;
            }
            GuiPrimitives.slotWell(graphics, leftPos + slot.x, topPos + slot.y, edge, well);
        }
        if (menu.page() == PARTS_PAGE) {
            diamond(graphics, 68, 55);
            diamond(graphics, 129, 55);
        }

        if (menu.workingPage() == menu.page() && menu.duration() > 0) {
            int filled = 180 * Math.min(menu.progress(), menu.duration()) / menu.duration();
            GuiPrimitives.progressBar(graphics, leftPos + 7, topPos + 94, 182, 3, 1, filled, 0xFF110D15, 0xFFD6A879);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, GuiPrimitives.clip(font, title.getString(), 69), 29, 9, TEXT, false);
        graphics.drawString(font, Component.translatable("container.inventory"), 18, 98, MUTED, false);
        switch (menu.page()) {
            case ASSEMBLY_PAGE -> drawAssemblyLabels(graphics);
            case PARTS_PAGE -> drawFabricationLabels(graphics);
            default -> drawLegacyLabels(graphics);
        }
    }

    private void drawAssemblyLabels(GuiGraphics graphics) {
        ForgeAssembly assembly = menu.assembly();
        Component name = assembly == null ? label("assembly.prompt") : assembly.preview().getHoverName();
        graphics.drawString(font, GuiPrimitives.clip(font, name.getString(), 129), 10, 30, TEXT, false);
        boolean originalHeavy = assembly == ArmorForgeAssembly.CHEST || assembly == ArmorForgeAssembly.HELMET;
        boolean weapon = assembly instanceof WeaponForgeAssembly;
        centered(graphics, label(assembly == WeaponForgeAssembly.WARHAMMER ? "weapon.hammer_head" : weapon ? "weapon.head" : assembly == ArmorForgeAssembly.HELMET ? "assembly.shell"
                : originalHeavy ? "assembly.main" : "assembly.slot_main"),
                assembly == ArmorForgeAssembly.CHEST ? 28 : 18, 60, 32, MUTED);
        centered(graphics, label(weapon ? "weapon.grip" : assembly == ArmorForgeAssembly.HELMET ? "assembly.guard"
                : originalHeavy ? "secondary_plate" : "assembly.slot_trim"), 30, 86, 48, MUTED);
        centered(graphics, label(weapon ? "weapon.wrap" : originalHeavy ? "assembly.lining" : "assembly.slot_lining"), 128, 60, 28, MUTED);
        centered(graphics, label(weapon ? "weapon.tie" : originalHeavy ? "assembly.thread" : "assembly.slot_thread"), 125, 86, 36, MUTED);
        if (assembly != null && !originalHeavy && assembly.requirementAt(ASSEMBLY_MAIN_TWO) != null) {
            centered(graphics, label(weapon ? "weapon.fastener" : "assembly.slot_extra"), 39, 60, 20, MUTED);
        }
        centered(graphics, label("result"), 168, 32, 42, TEXT);
        centered(graphics, statusText(), 168, 69, 42, statusColor());
        if (assembly != null) {
            centered(graphics, label("assembly.energy_short", assembly.sourceCost()), 166, 83, 44, MUTED);
            for (var required : assembly.requirements()) {
                Slot slot = menu.slots.get(required.slot());
                if (missingPart(assembly, required.slot()) && weapon) {
                    int missing = required.count() - slot.getItem().getCount();
                    if (slot.hasItem()) {
                        graphics.drawString(font, "−" + missing, slot.x, slot.y - 3, ALERT, true);
                    } else {
                        centered(graphics, Component.literal("×" + missing), slot.x + 8, slot.y + 4, 16, ALERT);
                    }
                } else if (missingPart(assembly, required.slot()) && !slot.hasItem()) {
                    if (required.count() == 1) centered(graphics, Component.literal("!"), slot.x + 8, slot.y + 4, 16, ALERT);
                    else centered(graphics, Component.literal("×" + required.count()), slot.x + 8, slot.y + 4, 16, ALERT);
                }
            }
        }
    }

    private boolean missingPart(ForgeAssembly assembly, int slot) {
        if (!isAssemblyInput(slot)) return false;
        var required = assembly == null ? null : assembly.requirementAt(slot);
        return required != null && menu.slots.get(slot).getItem().getCount() < required.count()
                && menu.status() == ArmorForgeBlockEntity.STATUS_INVALID_INPUT
                && !menu.slots.get(ASSEMBLY_RESULT).hasItem();
    }

    private static boolean isAssemblyInput(int slot) {
        return slot >= ASSEMBLY_MAIN && slot <= ASSEMBLY_THREAD;
    }

    private void drawFabricationLabels(GuiGraphics graphics) {
        centered(graphics, label("template"), 37, 33, 56, TEXT);
        centered(graphics, label("fabrication.material"), 98, 33, 56, TEXT);
        centered(graphics, label("fabrication.output"), 159, 33, 56, TEXT);
        ForgeFabrication part = menu.fabrication();
        if (part != null) {
            centered(graphics, Component.translatable(part.item().getDescriptionId()), 98, 65, 178, TEXT);
            if (part instanceof WeaponForgePart && menu.workingPage() < 0) {
                ItemStack input = menu.slots.get(PART_MATERIAL).getItem();
                int supplied = part.acceptsMaterial(input) ? Math.min(input.getCount(), part.inputCount()) : 0;
                centered(graphics, label("weapon.batch", supplied, part.inputCount(), part.outputCount()), 98, 75, 178, MUTED);
            } else {
                centered(graphics, label("fabrication.batch", part.inputCount(), part.outputCount()), 98, 75, 178, MUTED);
            }
        }
        centered(graphics, statusText(), 98, 85, 178, statusColor());
    }

    private void drawLegacyLabels(GuiGraphics graphics) {
        centered(graphics, label("legacy.title"), 98, 32, 178, TEXT);
        for (int index = TEMPLATE; index <= SECONDARY_METAL; index++) {
            Slot slot = menu.slots.get(index);
            centered(graphics, label("legacy.slot." + LEGACY_SLOTS[index]), slot.x + 8, 70, 26, MUTED);
        }
        centered(graphics, statusText(), 50, 84, 80, statusColor());
        if (menu.sourceCost() > 0) {
            centered(graphics, label("spec.energy", menu.sourceCost()), 140, 84, 96, MUTED);
        }
    }

    private Component statusText() {
        int status = menu.status();
        if ((status == ArmorForgeBlockEntity.STATUS_IDLE || status == ArmorForgeBlockEntity.STATUS_INVALID_INPUT)
                && menu.slots.get(outputForPage(menu.page())).hasItem()) {
            return label("status.ready");
        }
        return label(switch (status) {
            case ArmorForgeBlockEntity.STATUS_PROCESSING -> "status.working";
            case ArmorForgeBlockEntity.STATUS_OUTPUT_BLOCKED -> "status.full";
            case ArmorForgeBlockEntity.STATUS_WAITING_ENERGY -> "status.energy";
            default -> "status.missing";
        });
    }

    private int statusColor() {
        return menu.status() == ArmorForgeBlockEntity.STATUS_WAITING_ENERGY ? ALERT : MUTED;
    }

    private void centered(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
        String visible = GuiPrimitives.clip(font, text.getString(), width);
        graphics.drawString(font, visible, x - font.width(visible) / 2, y, color, false);
    }

    private void panel(GuiGraphics graphics, int x, int y, int width, int height, int rim, int fill) {
        int left = leftPos + x, top = topPos + y;
        graphics.fill(left + 2, top, left + width - 2, top + height, rim);
        graphics.fill(left, top + 2, left + width, top + height - 2, rim);
        graphics.fill(left + 2, top + 1, left + width - 2, top + height - 1, fill);
        graphics.fill(left + 1, top + 2, left + width - 1, top + height - 2, fill);
    }

    private void diamond(GuiGraphics graphics, int x, int y) {
        for (int row = -3; row <= 3; row++) {
            int span = 3 - Math.abs(row);
            graphics.fill(leftPos + x - span, topPos + y + row, leftPos + x + span + 1, topPos + y + row + 1, 0xFFA67A57);
        }
        graphics.fill(leftPos + x - 1, topPos + y, leftPos + x + 2, topPos + y + 1, 0xFF4A313A);
    }

    private static Component label(String id, Object... args) {
        return Component.translatable(KEY + id, args);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        if (menu.page() == ASSEMBLY_PAGE && menu.assembly() instanceof WeaponForgeAssembly weapon
                && isHovering(64, 46, 32, 32, mouseX, mouseY)) {
            List<Component> checklist = new ArrayList<>();
            checklist.add(weapon.preview().getHoverName());
            boolean preparing = menu.workingPage() < 0 && !menu.slots.get(ASSEMBLY_RESULT).hasItem();
            for (var required : weapon.requirements()) {
                Component part = Component.translatable(required.part().item().getDescriptionId());
                if (preparing) {
                    int have = Math.min(menu.slots.get(required.slot()).getItem().getCount(), required.count());
                    checklist.add(label("weapon.part_count", part, have, required.count()));
                } else {
                    checklist.add(label("assembly.quantity", part, required.count()));
                }
            }
            graphics.renderComponentTooltip(font, checklist, mouseX, mouseY);
            return;
        }
        renderTooltip(graphics, mouseX, mouseY);
        if (hoveredSlot == null || hoveredSlot.hasItem() || !menu.getCarried().isEmpty()) return;
        int index = hoveredSlot.index;
        if (menu.page() == ASSEMBLY_PAGE && isAssemblyInput(index)) {
            ForgeAssembly assembly = menu.assembly();
            var required = assembly == null ? null : assembly.requirementAt(index);
            Component hint = required != null ? Component.translatable(required.part().item().getDescriptionId())
                    : label(assembly == null ? "assembly.hint" : "assembly.unused");
            if (assembly == ArmorForgeAssembly.CHEST) {
                if (index == ASSEMBLY_MAIN) hint = label("assembly.front_plate");
                if (index == ASSEMBLY_MAIN_TWO) hint = label("assembly.back_plate");
            }
            if (required != null && required.count() > 1) hint = label("assembly.quantity", hint, required.count());
            graphics.renderTooltip(font, hint, mouseX, mouseY);
        } else if (index == PART_MATERIAL) {
            ForgeFabrication part = menu.fabrication();
            Component hint = part == null ? label("fabrication.choose_template")
                    : part.materialHint();
            graphics.renderTooltip(font, hint, mouseX, mouseY);
        } else if (menu.page() == LEGACY_PAGE && index < LEGACY_SLOTS.length) {
            Component hint = label("legacy.slot." + LEGACY_SLOTS[index]);
            int count = menu.legacyCount(index);
            graphics.renderTooltip(font, count > 0 ? label("legacy.require_count", hint, count) : hint, mouseX, mouseY);
        }
    }

    private final class PageButton extends Button {
        private final int page;

        PageButton(int page, int x, int width, Component name) {
            super(leftPos + x, topPos + 7, width, 15, name, button -> {
                if (minecraft != null && minecraft.gameMode != null) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, page);
                }
            }, DEFAULT_NARRATION);
            this.page = page;
            setTooltip(Tooltip.create(page == LEGACY_PAGE ? label("legacy.title") : name));
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean selected = page == menu.page();
            panel(graphics, getX() - leftPos, getY() - topPos, width, height,
                    selected || isHoveredOrFocused() ? 0xFFC69766 : 0xFF765750, selected ? 0xFF6B5145 : 0xFF3A2C34);
            String name = GuiPrimitives.clip(font, getMessage().getString(), width - 3);
            graphics.drawString(font, name, getX() + (width - font.width(name)) / 2,
                    getY() + 4, selected || isHoveredOrFocused() ? TEXT : MUTED, false);
        }
    }
}
