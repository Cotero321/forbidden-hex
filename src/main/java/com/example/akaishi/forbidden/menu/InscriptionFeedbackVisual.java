package com.example.akaishi.forbidden.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.function.IntUnaryOperator;

import static com.example.akaishi.forbidden.menu.InscriptionTableLayout.*;

/** Short, screen-local strokes. All highlights stay inside the dial, slot or button frames. */
final class InscriptionFeedbackVisual {
    private static final int GOLD = 0xffcb83;
    private static final int COPPER = 0xeaa16c;
    private static final int SILVER = 0xbad5c9;
    private static final int RED = 0xf09283;

    private record Pulse(AkaishiInscriptionTableMenu.Feedback action, long start, int rgb, int duration) {
        float progress(long now) { return (now - start) / (float) duration; }
    }

    private final Pulse[] runes = new Pulse[8];
    private Pulse transfer;
    private Pulse button;
    private long activeUntil;

    void begin(AkaishiInscriptionTableMenu.Feedback action, int wordMask, long now, IntUnaryOperator inkColor) {
        switch (action) {
            case CLEAR -> button = pulse(action, now, COPPER, 380);
            case REJECT -> {
                if (wordMask == 0) button = pulse(action, now, RED, 310);
            }
            case ENGRAVE -> transfer = pulse(action, now, GOLD, 570);
            case REOPEN -> transfer = pulse(action, now, SILVER, 550);
            default -> { }
        }

        int delay = switch (action) {
            case WRITE, ERASE -> 0;
            case CLEAR, ENGRAVE -> 27;
            case REOPEN -> 24;
            default -> 0;
        };
        int offset = action == AkaishiInscriptionTableMenu.Feedback.REOPEN ? 130 : 0;
        for (int slot = 0; slot < runes.length; slot++) {
            if ((wordMask & (1 << slot)) == 0) continue;
            int ink = action == AkaishiInscriptionTableMenu.Feedback.WRITE ? inkColor.applyAsInt(slot) : 0;
            int rgb = switch (action) {
                case WRITE -> Mth.lerpInt(.40f, ink >> 16 & 255, 255) << 16
                        | Mth.lerpInt(.40f, ink >> 8 & 255, 224) << 8
                        | Mth.lerpInt(.40f, ink & 255, 182);
                case ENGRAVE -> GOLD;
                case REOPEN -> SILVER;
                case REJECT -> RED;
                default -> COPPER;
            };
            runes[slot] = pulse(action, now + offset, rgb, 290);
            offset += delay;
        }
    }

    private Pulse pulse(AkaishiInscriptionTableMenu.Feedback action, long start, int rgb, int duration) {
        activeUntil = Math.max(activeUntil, start + duration);
        return new Pulse(action, start, rgb, duration);
    }

    void render(GuiGraphics g, long now) {
        if (now >= activeUntil) return;
        g.drawManaged(() -> {
            for (int slot = 0; slot < runes.length; slot++) {
                Pulse pulse = runes[slot];
                if (pulse == null) continue;
                float t = pulse.progress(now);
                if (t >= 0 && t < 1) drawRune(g, slot, pulse, t);
            }
            if (transfer != null) drawTransfer(g, transfer, now);
        });
    }

    void renderButton(GuiGraphics g, long now) {
        if (button == null) return;
        float t = button.progress(now);
        if (t < 0 || t >= 1) return;
        Rect bounds = button.action == AkaishiInscriptionTableMenu.Feedback.CLEAR ? CLEAR : ENGRAVE;
        int length = 4 + Math.round(5 * (1 - t));
        int color = alpha(button.rgb, 0.92f * (1 - t));
        brackets(g, bounds.x(), bounds.y(), bounds.x() + bounds.width() - 1,
                bounds.y() + bounds.height() - 1, length, color);
    }

    private static void drawRune(GuiGraphics g, int slot, Pulse pulse, float t) {
        int x = ringX(slot), y = ringY(slot);
        int color = alpha(pulse.rgb, (1 - t) * .92f);
        switch (pulse.action) {
            case ERASE, CLEAR -> {
                // A short diagonal scrape breaks into two flecks along the edge of the well.
                int lead = Math.round(9 * t);
                for (int step = 0; step < 5; step++) {
                    int dx = lead + step - 7;
                    if (dx <= 8) point(g, x + dx, y + 4 - dx / 2, color);
                }
                if (t > .14f) {
                    point(g, x + 3 + Math.round(5 * t), y - 2 - Math.round(5 * t), color);
                    point(g, x - 2 - Math.round(6 * t), y + 2 + Math.round(5 * t), color);
                }
            }
            case WRITE -> {
                int end = x - 6 + Math.round(12 * Math.min(1, t * 3));
                g.hLine(x - 6, end, y + 6, color);
                if (t < .6f) point(g, end, y + 4, color);
                brackets(g, x - 9, y - 9, x + 9, y + 9, 2, color);
            }
            case REJECT -> {
                brackets(g, x - 9, y - 9, x + 9, y + 9, 4, color);
                g.hLine(x - 2, x + 2, y + 9, color);
            }
            case ENGRAVE, REOPEN -> {
                int inset = pulse.action == AkaishiInscriptionTableMenu.Feedback.ENGRAVE
                        ? 9 - Math.round(3 * t) : 6 + Math.round(3 * t);
                brackets(g, x - inset, y - inset, x + inset, y + inset, 3, color);
            }
        }
    }

    private static void drawTransfer(GuiGraphics g, Pulse pulse, long now) {
        float t = pulse.progress(now);
        if (t < 0 || t >= 1) return;
        boolean engrave = pulse.action == AkaishiInscriptionTableMenu.Feedback.ENGRAVE;
        int fromX = engrave ? CORE_X : PRODUCT_X;
        int fromY = engrave ? CORE_Y : PRODUCT_Y;
        int toX = engrave ? PRODUCT_X : CORE_X;
        int toY = engrave ? PRODUCT_Y : CORE_Y;
        if (t < .32f) {
            brackets(g, fromX - 1, fromY - 1, fromX + 16, fromY + 16, 5,
                    alpha(pulse.rgb, .78f * (1 - t / .32f)));
        }
        if (t < .14f) return;
        float arrive = (t - .14f) / .86f;
        int inset = 3 - Math.round(2 * Math.min(1, arrive * 4));
        int color = alpha(pulse.rgb, 0.98f * (1 - arrive * arrive));
        brackets(g, toX - inset, toY - inset, toX + 15 + inset, toY + 15 + inset,
                4 + Math.round(4 * Math.min(1, arrive * 4)), color);
        if (arrive < .38f) {
            point(g, toX + 7, toY - inset - 1, color);
            point(g, toX + 8, toY + 16 + inset, color);
        }
    }

    private static void brackets(GuiGraphics g, int left, int top, int right, int bottom, int length, int color) {
        g.hLine(left, left + length, top, color);
        g.hLine(right - length, right, top, color);
        g.hLine(left, left + length, bottom, color);
        g.hLine(right - length, right, bottom, color);
        g.vLine(left, top, top + length, color);
        g.vLine(right, top, top + length, color);
        g.vLine(left, bottom - length, bottom, color);
        g.vLine(right, bottom - length, bottom, color);
    }

    private static void point(GuiGraphics g, int x, int y, int color) {
        g.fill(x, y, x + 1, y + 1, color);
    }

    private static int alpha(int rgb, float strength) {
        return (Math.round(255 * strength) << 24) | rgb;
    }
}
