package com.example.akaishi.forbidden.forge.client.hud;

import com.example.akaishi.forbidden.visual.api.client.gui.GuiPrimitives;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/** Integer GUI-pixel strokes; no textures, shaders or gameplay state. */
final class HudGlyphs {
    private HudGlyphs() { }
    static int ink(int rgb, float opacity) { return WandHudPainter.withAlpha(rgb, opacity); }
    static float ease(float value) {
        float t = Mth.clamp(value, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
    static float approach(float from, float target, float elapsedTicks, float responseTicks) {
        return Mth.lerp(1f - (float) Math.exp(-elapsedTicks / responseTicks), from, target);
    }
    static void plate(GuiGraphics graphics, int left, int top, int width, int height, int rgb, float opacity) {
        int right = left + width, bottom = top + height;
        int rim = ink(0x101218, .90f);
        graphics.fill(left + 3, top, right - 3, bottom, rim);
        graphics.fill(left + 1, top + 1, right - 1, bottom - 1, rim);
        graphics.fill(left, top + 3, right, bottom - 3, rim);
        graphics.fill(left + 2, top + 2, right - 2, bottom - 2, ink(0x25242b, .94f));
        graphics.fill(left + 3, top + 1, right - 3, top + 2, ink(rgb, opacity * .60f));
        graphics.fill(left + 3, bottom - 2, right - 3, bottom - 1, ink(0x776353, .68f));
        graphics.fill(left + 3, top + 1, left + 11, top + 2, ink(rgb, opacity));
        graphics.fill(right - 7, top + 1, right - 3, top + 2, ink(rgb, opacity));
    }
    /** Horizontal hexagon emblem (pointed left and right) with a small crest pip above; dark interior. */
    static void hexEmblem(GuiGraphics graphics, int left, int top, int width, int height, int point, int rgb, float opacity) {
        float mid = (height - 1) / 2f;
        int rim = ink(rgb, opacity);
        for (int row = 0; row < height; row++) {
            int inset = Math.round(point * Math.abs(row - mid) / mid);
            graphics.fill(left + inset, top + row, left + width - inset, top + row + 1, rim);
        }
        int fill = ink(0x0e0c12, .92f);
        for (int row = 1; row < height - 1; row++) {
            int inset = Math.round(point * Math.abs(row - mid) / mid) + 1;
            graphics.fill(left + inset, top + row, left + width - inset, top + row + 1, fill);
        }
        graphics.fill(left + width / 2 - 2, top - 1, left + width / 2 + 3, top, rim);
        graphics.fill(left + width / 2, top - 2, left + width / 2 + 1, top - 1, rim);
    }
    /** Dark tag tucked under an emblem; its free end leans like a blade, with a tinted underline. */
    static void tag(GuiGraphics graphics, int left, int right, int top, int height, boolean freeEndLeft, int rgb, float opacity) {
        int fill = ink(0x0e0c12, .80f);
        for (int y = 0; y < height; y++) {
            int slant = (height - 1 - y) / 3;
            int a = freeEndLeft ? left + slant : left, b = freeEndLeft ? right : right - slant;
            graphics.fill(a, top + y, b, top + y + 1, fill);
        }
        graphics.fill(left, top + height - 1, right, top + height, ink(rgb, opacity * .9f));
    }
    static void diamond(GuiGraphics graphics, int centerX, int centerY, int radius, int color) {
        for (int row = -radius; row <= radius; row++) {
            int halfWidth = radius - Math.abs(row);
            graphics.fill(centerX - halfWidth, centerY + row, centerX + halfWidth + 1, centerY + row + 1, color);
        }
    }
    /** Native-size text only: fractional glyph scaling blurs the pixel font, so overflow ends in an ellipsis. */
    static void clippedLabel(GuiGraphics graphics, Font font, String text, int x, int y, int width, int color) {
        String label = GuiPrimitives.clip(font, text, width);
        if (!label.isEmpty()) graphics.drawString(font, label, x, y, color);
    }
    static void line(GuiGraphics graphics, int x0, int y0, int x1, int y1, int color) {
        int dx = Math.abs(x1 - x0), sx = x0 < x1 ? 1 : -1;
        int dy = -Math.abs(y1 - y0), sy = y0 < y1 ? 1 : -1;
        int error = dx + dy;
        while (true) {
            graphics.fill(x0, y0, x0 + 1, y0 + 1, color);
            if (x0 == x1 && y0 == y1) return;
            int twice = error * 2;
            if (twice >= dy) { error += dy; x0 += sx; }
            if (twice <= dx) { error += dx; y0 += sy; }
        }
    }
}
