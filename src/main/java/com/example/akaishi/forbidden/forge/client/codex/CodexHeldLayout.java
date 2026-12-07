package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.mixin.CodexChatAccess;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** The usable GUI viewport for the projected first-person paper and its slot hints. */
final class CodexHeldLayout {
    private static final int MARGIN = 4;
    private static final int CHAT_BOTTOM = 40;
    private static final int HUD_BOTTOM = 42;

    record Area(float left, float top, float right, float bottom) {
        float fit(float width, float height) {
            return Math.min(1f, Math.min((right - left) / width, (bottom - top) / height));
        }

        boolean contains(float x, float y) {
            return left <= x && x < right && top <= y && y < bottom;
        }
    }

    static final class Paper {
        private final int width;
        private final int height;
        private final Matrix4f clip;
        private final Vector4f point = new Vector4f();
        private float left = Float.POSITIVE_INFINITY;
        private float top = Float.POSITIVE_INFINITY;
        private float right = Float.NEGATIVE_INFINITY;
        private float bottom = Float.NEGATIVE_INFINITY;
        private boolean behindCamera;

        Paper(Minecraft client) {
            width = client.getWindow().getGuiScaledWidth();
            height = client.getWindow().getGuiScaledHeight();
            clip = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
        }

        void include(Matrix4f page) {
            include(page, 0, 0);
            include(page, CodexHeldPages.W, 0);
            include(page, 0, CodexHeldPages.H);
            include(page, CodexHeldPages.W, CodexHeldPages.H);
        }

        private void include(Matrix4f page, float x, float y) {
            point.set(x, y, 0, 1).mul(page).mul(clip);
            if (point.w <= 0 || !point.isFinite()) {
                behindCamera = true;
                return;
            }
            float screenX = (point.x / point.w + 1) * width / 2;
            float screenY = (1 - point.y / point.w) * height / 2;
            left = Math.min(left, screenX);
            right = Math.max(right, screenX);
            top = Math.min(top, screenY);
            bottom = Math.max(bottom, screenY);
        }

        Matrix4f correction(Minecraft client, float amount) {
            float paperWidth = right - left;
            float paperHeight = bottom - top;
            if (behindCamera || paperWidth <= 0 || paperHeight <= 0) {
                return null;
            }
            Area area = readingArea(client, width, height, paperWidth, paperHeight);
            float fit = area.fit(paperWidth, paperHeight);
            float x = Mth.clamp(left + (1 - fit) * paperWidth / 2, area.left(), area.right() - fit * paperWidth);
            float y = Mth.clamp(top + (1 - fit) * paperHeight / 2, area.top(), area.bottom() - fit * paperHeight);
            if (fit == 1 && x == left && y == top) {
                return null;
            }
            // Shift and scale in projected screen space, then bring that transform back into
            // the hand pose. The book, arms, item models and vector ink all keep one projection.
            float scale = Mth.lerp(amount, 1, fit);
            float dx = amount * (2 * (x - fit * left) / width + fit - 1);
            float dy = amount * (1 - fit - 2 * (y - fit * top) / height);
            return new Matrix4f(clip).invert()
                    .translate(dx, dy, 0).scale(scale, scale, 1).mul(clip);
        }
    }

    private CodexHeldLayout() {
    }

    private static Area readingArea(Minecraft client, int width, int height, float paperWidth, float paperHeight) {
        float hudTop = height - hudHeight(client);
        float chatTop = chatTop(client, height);
        Area above = new Area(MARGIN, MARGIN, width - MARGIN, Math.max(MARGIN + 1, Math.min(hudTop, chatTop)));
        float chatRight = chatRight(client);
        if (chatTop >= hudTop || chatRight >= width - 2 * MARGIN) {
            return above;
        }
        Area beside = new Area(chatRight + MARGIN, MARGIN, width - MARGIN, hudTop);
        return beside.fit(paperWidth, paperHeight) > above.fit(paperWidth, paperHeight) ? beside : above;
    }

    static Area hoverArea(Minecraft client, float mouseY, int width, int height) {
        float hudTop = height - hudHeight(client);
        float chatTop = chatTop(client, height);
        if (mouseY >= chatTop) {
            return new Area(chatRight(client) + MARGIN, MARGIN, width - MARGIN, hudTop);
        }
        return new Area(MARGIN, MARGIN, width - MARGIN, Math.min(hudTop, chatTop));
    }

    private static int hudHeight(Minecraft client) {
        if (client.gameMode == null || !client.gameMode.canHurtPlayer() || client.player == null) {
            return HUD_BOTTOM;
        }
        float health = Math.max(client.player.getMaxHealth(), client.player.getHealth())
                + client.player.getAbsorptionAmount();
        int rows = Math.max(1, Mth.ceil(health / 20));
        int rowHeight = Math.max(10 - (rows - 2), 3);
        int left = (rows - 1) * rowHeight + (client.player.getArmorValue() > 0 ? 10 : 0);
        int right = client.player.getVehicle() instanceof LivingEntity mount
                ? (Mth.ceil(Math.min(60, mount.getMaxHealth()) / 20) - 1) * 10 : 0;
        if (client.player.getAirSupply() < client.player.getMaxAirSupply()) {
            right += 10;
        }
        return HUD_BOTTOM + Math.max(left, right);
    }

    private static float chatRight(Minecraft client) {
        ChatComponent chat = client.gui.getChat();
        // Vanilla offsets the scaled content by four and draws past the nominal line width.
        return chat.getWidth() + 12 * (float) chat.getScale();
    }

    private static float chatTop(Minecraft client, int height) {
        if (client.options.chatVisibility().get() == ChatVisiblity.HIDDEN) {
            return height;
        }
        ChatComponent chat = client.gui.getChat();
        CodexChatAccess state = (CodexChatAccess) chat;
        var lines = state.forbiddenHex$chatLines();
        int scroll = state.forbiddenHex$chatScroll();
        int now = client.gui.getGuiTicks();
        boolean focused = client.screen instanceof ChatScreen;
        int visible = 0;
        for (int row = 0; row < chat.getLinesPerPage() && scroll + row < lines.size(); row++) {
            if (focused || now - lines.get(scroll + row).addedTime() < 200) {
                visible = row + 1;
            }
        }
        if (visible == 0) {
            return height;
        }
        float scale = (float) chat.getScale();
        return (Mth.floor((height - CHAT_BOTTOM) / scale) - visible * state.forbiddenHex$chatLineHeight()) * scale - MARGIN;
    }
}
