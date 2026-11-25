package com.example.akaishi.forbidden.forge.gui;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Integer-pixel strokes for the ritual-array machine style (direction A, 2026-11-25).
 * Coordinates are in the caller's current pose; no textures, shaders or gameplay state.
 */
public final class RitualGlyphs {
    private RitualGlyphs() { }

    // Ink violet-black ground, bone text, one molten-gold accent, cold violet for source energy, coral for warnings.
    public static final int INK = 0xFF1E1A24, DEEP = 0xFF141118, HI = 0xFF2E2837, LO = 0xFF0E0C12, BED = 0xFF1D1924;
    public static final int RIM = 0xFF4A4058, RIM_DIM = 0xFF3A3346, WELL = 0xFF18141D;
    public static final int BONE = 0xFFE9DFC9, MUTE = 0xFF8A8092;
    public static final int GOLD = 0xFFE8B868, GOLD_HI = 0xFFFFE2A0, GOLD_DIM = 0xFFB88A4A, GOLD_LO = 0xFF6E5130;
    public static final int VIOLET = 0xFFB49CF0, VIOLET_DIM = 0xFF5E4C8C;
    public static final int CORAL = 0xFFF0A08A, CORAL_DIM = 0xFFC0604E;
    public static final int WATER_BLUE = 0xFF7FB4E0, WATER_DIM = 0xFF3C5E86;
    public static final int GROOVE = 0xFF0B090E, GROOVE_LIT = 0xFF443B52, FAINT = 0xFF332C3E;
    public static final int RING = 0xFF5A4F6E, RING_IN = 0xFF433A52, TICK = 0xFF6A5E80;
    // Soul ghost raised 0x66 -> 0x99 (2026-11-25 v3.5): users found the directed-mode soul socket too dim to read.
    private static final int GHOST = 0x38E9DFC9, GHOST_SOUL = 0x99E9DFC9, GLOW_HALO = 0x4DE8B868;

    /** Socket states. */
    public static final int EMPTY = 0, FILLED = 1, SEALED = 2, GLOW = 3, WARN = 4;
    /** Heart states. */
    public static final int HEART_IDLE = 0, HEART_WARN = 1, HEART_PRIMED = 2, HEART_DONE = 3;

    public static void dot(GuiGraphics g, int x, int y, int color) { g.fill(x, y, x + 1, y + 1, color); }

    /** Inclusive Bresenham line; axis-aligned runs collapse to one fill. */
    public static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        if (y0 == y1) { g.fill(Math.min(x0, x1), y0, Math.max(x0, x1) + 1, y0 + 1, color); return; }
        if (x0 == x1) { g.fill(x0, Math.min(y0, y1), x0 + 1, Math.max(y0, y1) + 1, color); return; }
        int dx = Math.abs(x1 - x0), sx = x0 < x1 ? 1 : -1, dy = -Math.abs(y1 - y0), sy = y0 < y1 ? 1 : -1, err = dx + dy;
        while (true) {
            dot(g, x0, y0, color);
            if (x0 == x1 && y0 == y1) return;
            int twice = err * 2;
            if (twice >= dy) { err += dy; x0 += sx; }
            if (twice <= dx) { err += dx; y0 += sy; }
        }
    }

    /** One-pixel midpoint circle. */
    public static void ring(GuiGraphics g, int cx, int cy, int r, int color) {
        int x = r, y = 0, err = 1 - r;
        while (x >= y) {
            dot(g, cx + x, cy + y, color); dot(g, cx + y, cy + x, color); dot(g, cx - y, cy + x, color); dot(g, cx - x, cy + y, color);
            dot(g, cx - x, cy - y, color); dot(g, cx - y, cy - x, color); dot(g, cx + y, cy - x, color); dot(g, cx + x, cy - y, color);
            y++;
            if (err < 0) err += 2 * y + 1; else { x--; err += 2 * (y - x) + 1; }
        }
    }

    /** 24 graduation ticks just inside a ring; every fourth is long. */
    public static void ticks(GuiGraphics g, int cx, int cy, int r, boolean lit) {
        for (int k = 0; k < 24; k++) {
            double angle = Math.toRadians(k * 15 - 90);
            boolean major = k % 4 == 2;
            int r0 = major ? r - 4 : r - 3, r1 = major ? r - 1 : r - 2;
            int color = lit ? (major ? GOLD_HI : GOLD_DIM) : (major ? TICK : RING_IN);
            line(g, cx + (int) Math.round(Math.cos(angle) * r0), cy + (int) Math.round(Math.sin(angle) * r0),
                    cx + (int) Math.round(Math.cos(angle) * r1), cy + (int) Math.round(Math.sin(angle) * r1), color);
        }
    }

    public static void diamond(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int row = -r; row <= r; row++) {
            int half = r - Math.abs(row);
            g.fill(cx - half, cy + row, cx + half + 1, cy + row + 1, color);
        }
    }

    /** Filled rectangle with 45-degree chamfered corners. */
    public static void octagon(GuiGraphics g, int left, int top, int width, int height, int cut, int color) {
        for (int row = 0; row < height; row++) {
            int inset = Math.max(0, Math.max(cut - row, cut - (height - 1 - row)));
            g.fill(left + inset, top + row, left + width - inset, top + row + 1, color);
        }
    }

    /** Plaque with pointed left and right ends. */
    public static void hexPlaque(GuiGraphics g, int left, int top, int width, int height, int edge, int fill) {
        float mid = (height - 1) / 2f;
        for (int row = 0; row < height; row++) {
            int inset = Math.round(4f * Math.abs(row - mid) / mid);
            g.fill(left + inset, top + row, left + width - inset, top + row + 1, edge);
        }
        for (int row = 1; row < height - 1; row++) {
            int inset = Math.round(4f * Math.abs(row - mid) / mid) + 1;
            g.fill(left + inset, top + row, left + width - inset, top + row + 1, fill);
        }
    }

    /** Sunken bay: shadow on the top/left inner edge, a faint lip on the bottom/right. */
    public static void recess(GuiGraphics g, int left, int top, int right, int bottom, int fill) {
        g.fill(left, top, right, bottom, RIM_DIM);
        g.fill(left + 1, top + 1, right - 1, bottom - 1, fill);
        g.fill(left + 1, top + 1, right - 1, top + 2, LO);
        g.fill(left + 1, top + 2, left + 2, bottom - 1, LO);
        g.fill(left + 2, bottom - 2, right - 1, bottom - 1, 0xFF221D2A);
        g.fill(right - 2, top + 2, right - 1, bottom - 2, 0xFF221D2A);
    }

    /** Engraved stroke: dark bed with a lit lower lip. */
    public static void groove(GuiGraphics g, int x0, int y0, int x1, int y1) {
        line(g, x0, y0 + 1, x1, y1 + 1, GROOVE_LIT);
        line(g, x0, y0, x1, y1, GROOVE);
    }

    /** Molten stroke; {@code hot} once the whole figure is closed. */
    public static void lit(GuiGraphics g, int x0, int y0, int x1, int y1, boolean hot) {
        line(g, x0, y0 + 1, x1, y1 + 1, GOLD_LO);
        line(g, x0, y0, x1, y1, hot ? GOLD_HI : GOLD_DIM);
    }

    /** Two-on, two-off dashes: a stroke the current mode does not use. */
    public static void dashed(GuiGraphics g, int x0, int y0, int x1, int y1) {
        int n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        if (n == 0) { dot(g, x0, y0, FAINT); return; }
        for (int i = 0; i <= n; i++) {
            if ((i / 2) % 2 == 1) continue;
            dot(g, x0 + Math.round((x1 - x0) * (float) i / n), y0 + Math.round((y1 - y0) * (float) i / n), FAINT);
        }
    }

    public static void stroke(GuiGraphics g, int x0, int y0, int x1, int y1, boolean on, boolean unused, boolean hot) {
        if (unused) dashed(g, x0, y0, x1, y1);
        else if (on) lit(g, x0, y0, x1, y1, hot);
        else groove(g, x0, y0, x1, y1);
    }

    /** Octagonal socket around a 16x16 icon at (x, y). */
    public static void socket(GuiGraphics g, int x, int y, int state) {
        int frame = switch (state) {
            case FILLED -> GOLD_DIM;
            case GLOW -> GOLD;
            case SEALED -> FAINT;
            case WARN -> CORAL_DIM;
            default -> RIM;
        };
        if (state == GLOW) octagon(g, x - 5, y - 5, 26, 26, 6, GLOW_HALO);
        octagon(g, x - 3, y - 3, 22, 22, 4, frame);
        octagon(g, x - 2, y - 2, 20, 20, 3, LO);
        g.fill(x, y, x + 16, y + 16, state == SEALED ? 0xFF110E15 : WELL);
        g.fill(x, y, x + 16, y + 1, LO);
        g.fill(x, y + 1, x + 1, y + 16, LO);
        if (state == SEALED) {
            line(g, x + 3, y + 3, x + 12, y + 12, FAINT);
            line(g, x + 12, y + 3, x + 3, y + 12, FAINT);
        }
    }

    /** Compact socket for dense grids on a 20 px step: neighbouring frames abut without overlapping. */
    public static void smallSocket(GuiGraphics g, int x, int y, int state) {
        int frame = switch (state) {
            case FILLED -> GOLD_DIM;
            case GLOW -> GOLD;
            case SEALED -> FAINT;
            case WARN -> CORAL_DIM;
            default -> RIM;
        };
        octagon(g, x - 2, y - 2, 20, 20, 3, frame);
        octagon(g, x - 1, y - 1, 18, 18, 2, LO);
        g.fill(x, y, x + 16, y + 16, state == SEALED ? 0xFF110E15 : WELL);
        g.fill(x, y, x + 16, y + 1, LO);
        g.fill(x, y + 1, x + 1, y + 16, LO);
        if (state == SEALED) {
            line(g, x + 4, y + 4, x + 11, y + 11, FAINT);
            line(g, x + 11, y + 4, x + 4, y + 11, FAINT);
        }
    }

    /** Faint silhouette naming what an empty socket takes, in place of a text label. */
    public static void ghost(GuiGraphics g, String kind, int x, int y) {
        // The soul glyph is the thinnest outline, so it needs more ink to read as clearly as the others.
        int c = kind.equals("soul") ? GHOST_SOUL : GHOST;
        switch (kind) {
            case "pact" -> {
                line(g, x + 4, y + 2, x + 10, y + 2, c); line(g, x + 10, y + 2, x + 12, y + 4, c); line(g, x + 12, y + 4, x + 12, y + 13, c);
                line(g, x + 12, y + 13, x + 4, y + 13, c); line(g, x + 4, y + 13, x + 4, y + 3, c);
                line(g, x + 6, y + 6, x + 10, y + 6, c); line(g, x + 6, y + 8, x + 10, y + 8, c); line(g, x + 6, y + 10, x + 9, y + 10, c);
            }
            case "core" -> {
                line(g, x + 8, y + 2, x + 13, y + 8, c); line(g, x + 12, y + 9, x + 8, y + 14, c);
                line(g, x + 7, y + 13, x + 3, y + 8, c); line(g, x + 4, y + 7, x + 7, y + 3, c); line(g, x + 8, y + 5, x + 8, y + 11, c);
            }
            case "soul" -> { ring(g, x + 8, y + 10, 3, c); line(g, x + 5, y + 8, x + 8, y + 2, c); line(g, x + 11, y + 8, x + 9, y + 3, c); }
            case "bottle" -> {
                line(g, x + 6, y + 2, x + 10, y + 2, c);
                line(g, x + 7, y + 3, x + 7, y + 6, c); line(g, x + 9, y + 3, x + 9, y + 6, c);
                line(g, x + 6, y + 7, x + 4, y + 9, c); line(g, x + 10, y + 7, x + 12, y + 9, c);
                line(g, x + 4, y + 10, x + 4, y + 13, c); line(g, x + 12, y + 10, x + 12, y + 13, c);
                line(g, x + 4, y + 14, x + 12, y + 14, c);
            }
            case "flame" -> {
                line(g, x + 8, y + 2, x + 12, y + 8, c); line(g, x + 12, y + 9, x + 11, y + 12, c);
                line(g, x + 10, y + 13, x + 6, y + 13, c); line(g, x + 5, y + 12, x + 4, y + 9, c);
                line(g, x + 4, y + 8, x + 7, y + 3, c); line(g, x + 8, y + 8, x + 8, y + 11, c);
            }
            case "result" -> {
                line(g, x + 8, y + 2, x + 8, y + 14, c); line(g, x + 2, y + 8, x + 14, y + 8, c);
                dot(g, x + 5, y + 5, c); dot(g, x + 11, y + 5, c); dot(g, x + 5, y + 11, c); dot(g, x + 11, y + 11, c);
            }
            default -> { }
        }
    }

    /** Diamond heart of an array; doubles as its status lamp. */
    public static void heart(GuiGraphics g, int cx, int cy, int state) {
        diamond(g, cx, cy, 8, GROOVE_LIT);
        diamond(g, cx, cy, 7, GROOVE);
        switch (state) {
            case HEART_WARN -> { diamond(g, cx, cy, 5, CORAL); diamond(g, cx, cy, 4, LO); diamond(g, cx, cy, 1, CORAL); }
            case HEART_PRIMED -> { diamond(g, cx, cy, 5, GOLD_DIM); diamond(g, cx, cy, 3, GOLD); dot(g, cx, cy, GOLD_HI); }
            case HEART_DONE -> { diamond(g, cx, cy, 6, GOLD); diamond(g, cx, cy, 4, GOLD_HI); diamond(g, cx, cy, 2, 0xFFFFF6DC); }
            default -> { diamond(g, cx, cy, 5, 0xFF221D2A); dot(g, cx, cy, RIM); }
        }
    }

    /** Source-energy mark: a violet diamond with a pale core, the size of an item icon. */
    public static void sourceMark(GuiGraphics g, int x, int y) {
        diamond(g, x + 8, y + 8, 5, 0xFF2A2040);
        diamond(g, x + 8, y + 8, 4, VIOLET);
        diamond(g, x + 8, y + 8, 2, VIOLET_DIM);
        dot(g, x + 8, y + 8, 0xFFF0E6FF);
    }

    /** Water mark: a pale-blue drop the size of an item icon, for water-fed machines. */
    public static void waterMark(GuiGraphics g, int x, int y) {
        diamond(g, x + 8, y + 10, 4, WATER_DIM);
        diamond(g, x + 8, y + 10, 3, WATER_BLUE);
        line(g, x + 8, y + 3, x + 8, y + 6, WATER_BLUE);
        dot(g, x + 7, y + 9, 0xFFE6F2FF);
    }

    /** Cost chip frame, 18 high; the caller draws the icon and number on top. */
    public static void chip(GuiGraphics g, int left, int top, int width, boolean warn) {
        g.fill(left, top, left + width, top + 18, warn ? CORAL_DIM : RIM_DIM);
        g.fill(left + 1, top + 1, left + width - 1, top + 17, 0xFF100D14);
    }

    /** Engraved channel along {@code row}, molten from {@code x0} for {@code percent} of its length; quarter studs on the lip. */
    public static void channel(GuiGraphics g, int x0, int x1, int row, int percent) {
        if (x1 <= x0) return;
        int filled = x0 + Math.round((x1 - x0) * Math.max(0, Math.min(100, percent)) / 100f);
        g.fill(x0, row - 2, x1, row - 1, GROOVE);
        g.fill(x0, row - 1, x1, row + 2, WELL);
        if (filled > x0) {
            g.fill(x0, row - 1, filled, row + 2, GOLD_DIM);
            g.fill(x0, row - 1, filled, row, GOLD_HI);
        }
        g.fill(x0, row + 2, x1, row + 3, GROOVE_LIT);
        for (int quarter = 1; quarter < 4; quarter++) {
            int x = x0 + (x1 - x0) * quarter / 4;
            dot(g, x, row - 2, x < filled ? GOLD : TICK);
        }
    }
}
