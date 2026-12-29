package com.example.akaishi.forbidden.forge.client.projection;

import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Mirror;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Projection panel at the left edge: title and variant, progress, layer and transform, missing materials against
 * the inventory, then the keys that currently do something. Hidden with F1 and while the debug screen is open.
 */
public final class ProjectionHud implements IGuiOverlay {
    public static final ProjectionHud INSTANCE = new ProjectionHud();
    private static final String KEY = "projection.forbidden_hex.hud.";
    private static final int MAX_NEEDS = 6;
    private static final int PAD = 4;
    private static final int ROW = 10;
    private static final int ICON_ROW = 13;
    /** Name of the codex projection key; set by the codex so the HUD can name it without depending on it. */
    private static Supplier<Component> projectionKey = Component::empty;

    private ProjectionHud() {
    }

    public static void setProjectionKey(Supplier<Component> name) {
        projectionKey = name;
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
        Minecraft minecraft = Minecraft.getInstance();
        ProjectionClient.Status status = ProjectionClient.status();
        if (status.mode() == ProjectionClient.Mode.NONE || !ProjectionClient.showingHere() || minecraft.options.hideGui
                || minecraft.options.renderDebug) {
            return;
        }
        Font font = minecraft.font;
        List<Component> lines = new ArrayList<>();
        MutableComponent title = status.title().copy().withStyle(ChatFormatting.GOLD);
        if (!status.variant().getString().isEmpty()) title.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                .append(status.variant().copy().withStyle(ChatFormatting.YELLOW));
        lines.add(title);
        if (!status.stage().getString().isEmpty()) {
            lines.add(Component.translatable(KEY + "stage", status.stage()).withStyle(ChatFormatting.GRAY));
        }
        if (status.mode() == ProjectionClient.Mode.SELECTING) {
            lines.add(Component.translatable(status.ghost() ? KEY + "selecting" : KEY + "aim").withStyle(ChatFormatting.AQUA));
        } else if (status.total() > 0) {
            MutableComponent progress = Component.translatable(KEY + "progress", status.matched(), status.total());
            progress.withStyle(status.complete() ? ChatFormatting.GREEN : ChatFormatting.WHITE);
            if (status.complete()) progress.append(" ").append(Component.translatable(KEY + "complete").withStyle(ChatFormatting.GREEN));
            lines.add(progress);
        }
        MutableComponent detail = Component.empty();
        if (status.layers() > 1) {
            detail.append(status.layer() < 0 ? Component.translatable(KEY + "layer_all")
                    : Component.translatable(KEY + "layer", status.layer() + 1, status.layers()));
        }
        if (status.rotatable()) {
            separator(detail).append(Component.translatable(KEY + "rotation", ProjectionClient.degrees(status.rotation())));
        }
        if (status.mirror() != Mirror.NONE) separator(detail).append(Component.translatable(KEY + "mirrored"));
        if (status.locked()) separator(detail).append(Component.translatable(KEY + "locked").withStyle(ChatFormatting.LIGHT_PURPLE));
        if (!detail.getSiblings().isEmpty()) lines.add(detail.withStyle(ChatFormatting.GRAY));
        if (status.obstructed() > 0) {
            lines.add(Component.translatable(KEY + "obstructed", status.obstructed()).withStyle(ChatFormatting.RED));
        }

        List<ProjectionClient.Need> needs = status.mode() == ProjectionClient.Mode.ACTIVE ? status.needs() : List.of();
        List<Component> hints = hints(status);

        int textWidth = 0;
        for (Component line : lines) textWidth = Math.max(textWidth, font.width(line));
        List<Component> needLines = new ArrayList<>();
        for (int i = 0; i < Math.min(MAX_NEEDS, needs.size()); i++) {
            ProjectionClient.Need need = needs.get(i);
            Component line = need.manual()
                    ? Component.translatable("projection.forbidden_hex.build.manual", need.name(), need.count())
                            .withStyle(ChatFormatting.RED)
                    : need.missing() > 0
                            ? Component.translatable(KEY + "short", need.name(), need.count(), need.missing())
                                    .withStyle(ChatFormatting.RED)
                            : Component.translatable(KEY + "need", need.name(), need.count(), need.have())
                                    .withStyle(ChatFormatting.GREEN);
            needLines.add(line);
            textWidth = Math.max(textWidth, 18 + font.width(line));
        }
        Component more = needs.size() > MAX_NEEDS
                ? Component.translatable(KEY + "more", needs.size() - MAX_NEEDS).withStyle(ChatFormatting.DARK_GRAY) : null;
        if (more != null) textWidth = Math.max(textWidth, font.width(more));
        for (Component hint : hints) textWidth = Math.max(textWidth, font.width(hint));
        textWidth = Math.min(textWidth, Math.max(120, width / 3));

        int boxHeight = PAD * 2 + lines.size() * ROW + needLines.size() * ICON_ROW + (more == null ? 0 : ROW)
                + (hints.isEmpty() ? 0 : 3 + hints.size() * ROW);
        int x = 6;
        int y = Math.max(6, height / 2 - boxHeight / 2 - 20);
        graphics.fill(x, y, x + textWidth + PAD * 2, y + boxHeight, 0xA0101018);
        graphics.fill(x, y, x + 1, y + boxHeight, 0xC05CD1FF);
        int cursor = y + PAD;
        for (Component line : lines) {
            graphics.drawString(font, line, x + PAD, cursor, 0xFFFFFFFF, true);
            cursor += ROW;
        }
        for (int i = 0; i < needLines.size(); i++) {
            graphics.renderItem(new ItemStack(needs.get(i).item()), x + PAD - 1, cursor - 2);
            graphics.drawString(font, needLines.get(i), x + PAD + 18, cursor + 2, 0xFFFFFFFF, true);
            cursor += ICON_ROW;
        }
        if (more != null) {
            graphics.drawString(font, more, x + PAD, cursor, 0xFFFFFFFF, true);
            cursor += ROW;
        }
        if (!hints.isEmpty()) {
            cursor += 3;
            for (Component hint : hints) {
                graphics.drawString(font, hint, x + PAD, cursor, 0xFFA0A0A8, false);
                cursor += ROW;
            }
        }
    }

    private static List<Component> hints(ProjectionClient.Status status) {
        List<Component> parts = new ArrayList<>();
        Component sneak = Minecraft.getInstance().options.keyShift.getTranslatedKeyMessage();
        if (status.rotatable()) parts.add(hint("rotate", key(ProjectionKeys.ROTATE)));
        if (status.mirrorable()) parts.add(hint("mirror", sneak, key(ProjectionKeys.ROTATE)));
        if (status.variants()) parts.add(hint("variant", sneak, projectionKey.get()));
        if (status.layers() > 1) parts.add(hint("layer", key(ProjectionKeys.LAYER)));
        if (status.stages()) parts.add(hint("stage", sneak, key(ProjectionKeys.LAYER)));
        if (status.mode() == ProjectionClient.Mode.ACTIVE) {
            if (status.buildable() && !status.complete()) parts.add(hint("build", key(ProjectionKeys.BUILD)));
            parts.add(hint(status.locked() ? "unlock" : "lock", key(ProjectionKeys.LOCK)));
        }
        if (!projectionKey.get().getString().isEmpty()) parts.add(hint("cancel", projectionKey.get()));
        // Two hints per row keeps the panel narrow.
        List<Component> rows = new ArrayList<>();
        for (int i = 0; i < parts.size(); i += 2) {
            MutableComponent row = parts.get(i).copy();
            if (i + 1 < parts.size()) row.append("   ").append(parts.get(i + 1));
            rows.add(row);
        }
        return rows;
    }

    private static Component hint(String name, Object... keys) {
        return Component.translatable(KEY + "hint." + name, keys);
    }

    private static Component key(KeyMapping mapping) {
        return mapping.getTranslatedKeyMessage();
    }

    private static MutableComponent separator(MutableComponent detail) {
        if (!detail.getSiblings().isEmpty()) detail.append("  ");
        return detail;
    }
}
