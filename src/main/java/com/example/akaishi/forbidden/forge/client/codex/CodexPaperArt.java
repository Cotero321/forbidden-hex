package com.example.akaishi.forbidden.forge.client.codex;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/** Marginal drawings, in folio coordinates. The fore-edge is on the left in the drawings;
 * a facing page reflects them, so stamps, rules and needle holes follow their own leaf. */
final class CodexPaperArt {
    private static final float WIDTH = CodexHeldPages.W;

    private record Stroke(float x0, float y0, float x1, float y1, float width, int color) {}

    private record Print(Stroke[] design, Stroke[] patina, Stroke[] damage, Stroke[] abrasion) {}

    private static final EnumMap<CodexPaper, Print[]> PRINTS = new EnumMap<>(CodexPaper.class);

    static {
        for (CodexPaper stock : CodexPaper.values()) {
            PRINTS.put(stock, new Print[]{plate(stock, true), plate(stock, false)});
        }
    }

    private CodexPaperArt() {}

    static void draw(CodexHeldPages.Page p, CodexHeldPages.Face f, CodexPaper style, int wear) {
        if (p.vector() == null) return;
        Print print = PRINTS.get(style)[f.left() ? 0 : 1];
        // Weathering lies in the sheet; ink and sewn repairs remain visible on top.
        if (wear >= 1) draw(p, print.patina());
        if (wear >= 2) draw(p, print.damage());
        draw(p, print.design());
        if (wear >= 2) draw(p, print.abrasion());
    }

    private static void draw(CodexHeldPages.Page page, Stroke[] strokes) {
        for (Stroke s : strokes) page.stroke(s.x0, s.y0, s.x1, s.y1, s.width, s.color);
    }

    /** The drawings are laid out once. Frame rendering only supplies the animated paper transforms. */
    private static final class Plate {
        final boolean left;
        final List<Stroke> strokes = new ArrayList<>();
        final int ink, accent, paper;

        Plate(CodexPaper stock, boolean left) {
            this.left = left;
            ink = stock.ink;
            accent = stock.accent;
            paper = stock.paper | 0xFF000000;
        }

        void line(int color, float width, float x0, float y0, float x1, float y1) {
            strokes.add(new Stroke(left ? x0 : WIDTH - x0, y0, left ? x1 : WIDTH - x1, y1, width, color));
        }

        void path(int color, float width, float... xy) {
            for (int i = 2; i < xy.length; i += 2) {
                line(color, width, xy[i - 2], xy[i - 1], xy[i], xy[i + 1]);
            }
        }

        void arc(int color, float width, float x, float y, float rx, float ry, int start, int end, int steps) {
            float px = x + rx * (float) Math.cos(Math.toRadians(start));
            float py = y + ry * (float) Math.sin(Math.toRadians(start));
            for (int i = 1; i <= steps; i++) {
                double a = Math.toRadians(start + (end - start) * i / (double) steps);
                float nx = x + rx * (float) Math.cos(a);
                float ny = y + ry * (float) Math.sin(a);
                line(color, width, px, py, nx, ny);
                px = nx;
                py = ny;
            }
        }

        void lozenge(int color, float w, float x, float y, float rx, float ry) {
            path(color, w, x - rx, y, x, y - ry, x + rx, y, x, y + ry, x - rx, y);
        }

        Stroke[] take() {
            Stroke[] result = strokes.toArray(Stroke[]::new);
            strokes.clear();
            return result;
        }
    }

    private static Print plate(CodexPaper stock, boolean left) {
        Plate p = new Plate(stock, left);
        switch (stock) {
            case ARCHIVE -> archive(p);
            case WORKSHOP -> workshop(p);
            case RITUAL -> ritual(p);
            case HERBARIUM -> herbarium(p);
            case RUBBING -> rubbing(p);
            case LEDGER -> ledger(p);
            case ALMANAC -> almanac(p);
            case FIELD -> field(p);
            case CHARTER -> charter(p);
            case MENDED -> mended(p);
            case WOODCUT -> woodcut(p);
            case VIGIL -> vigil(p);
        }
        Stroke[] design = p.take();
        int thumb = (left ? 96 : 77) + (stock.ordinal() * 3 % 13) - 6;
        wornEdge(p, stock, thumb);
        Stroke[] patina = p.take();
        damagedCorner(p, stock);
        Stroke[] damage = p.take();
        abrade(p, stock);
        return new Print(design, patina, damage, p.take());
    }

    // The actual fore-edge of the 7.15 x 11.1 model face is x=-8.78 on the 80 x 136 canvas.
    // The worn crescent touches that edge. Towards the writing, both its density and extent taper away.
    private static void wornEdge(Plate p, CodexPaper stock, int thumb) {
        int tone = stock.dark ? 0xB6A88D : 0x6D503B;
        float length = p.left ? 19 : 13;
        for (int band = 0; band < 8; band++) {
            float t = band / 8f;
            float x = -8.42f + band * 0.52f;
            float radius = length * (float) Math.sqrt(1 - t * t);
            float start = thumb - radius + t * 4.2f;
            float end = thumb + radius - t * 1.7f;
            int alpha = Math.round((stock.dark ? 58 : 82) * (1 - t) * (1 - t));
            // VectorText treats alpha 0..3 as opaque for compatibility with Minecraft's font colours.
            if (alpha / 3 >= 4) p.line((alpha / 3 << 24) | tone, 0.56f, x, start, x, end);
            if (alpha / 2 >= 4) {
                p.line((alpha / 2 << 24) | tone, 0.56f, x, start + radius * 0.26f, x, end - radius * 0.20f);
            }
        }
    }

    // A lifted corner appears at one end of the spread; the opposite leaf has only its tip bruised.
    private static void damagedCorner(Plate p, CodexPaper stock) {
        boolean head = p.left == (stock.ordinal() % 3 == 1);
        float outer = -8.4f;
        float edgeY = head ? -7.3f : 143.2f;
        float direction = head ? 1 : -1;
        float width = head ? 9.5f : 5.2f;
        float depth = head ? 10 : 6.5f;
        int crease = stock.dark ? 0x4C998A76 : 0x51614736;
        int fiber = stock.dark ? 0x55BCAC90 : 0x64D4BB93;
        int turnover = stock.dark ? 0x2B9B8B79 : 0x427C5B40;
        int strips = head ? 12 : 8;
        float step = depth / strips;
        for (int i = 0; i < strips; i++) {
            float t = (i + 0.5f) / strips;
            float y = edgeY + direction * (i + 0.5f) * step;
            p.line(turnover, step, outer, y, outer + width * (1 - t), y);
        }
        p.line(crease, 0.42f, outer + 0.1f, edgeY + direction * depth, outer + width, edgeY);
        p.line(fiber, 0.3f, outer + width * 0.21f, edgeY + direction * depth * 0.74f,
                outer + width * 0.76f, edgeY + direction * depth * 0.19f);
        p.line(fiber, 0.33f, outer + 0.2f, edgeY + direction * 1.6f, outer + 1.6f, edgeY + direction * 2);
    }

    /** Material-specific wear on the printing or attachment. These marks sit above the printed plate. */
    private static void abrade(Plate p, CodexPaper stock) {
        int exposed = (p.paper & 0x00FFFFFF) | 0xC0000000;
        switch (stock) {
            case ARCHIVE -> p.path(exposed, 1.7f, 4, -3, 5, -1.6f, 8, -0.5f);
            case WORKSHOP -> p.line(exposed, 2.2f, -4.4f, 16, -1.5f, 19);
            case RITUAL -> {
                p.line(exposed, 1.7f, 77, 59, 81, 60.5f);
                p.line(exposed, 1.3f, 79, 74, 84, 72.7f);
            }
            case HERBARIUM -> p.path(p.accent, 0.9f, -2, p.left ? 48 : 51, -3.4f, p.left ? 50 : 53,
                    -4.3f, p.left ? 47 : 50);
            case RUBBING -> {
                float seam = p.left ? 27 : 65;
                p.line(exposed, 1, -4.3f, seam + 11, 1.8f, seam + 8.5f);
                p.line(exposed, 1.3f, -3.7f, seam + 12.5f, 1, seam + 10.3f);
            }
            case LEDGER -> p.path(exposed, 1.55f, -3, 76, -0.7f, 79, 2.5f, 81);
            case ALMANAC -> p.line(exposed, 0.9f, 47, -1.6f, 50.5f, -0.4f);
            case FIELD -> p.path(p.accent, 0.8f, 58.2f, -1.5f, 60.6f, 0, 61.2f, 2);
            case CHARTER -> p.path(p.left ? exposed : 0xFF622F30, 0.75f, -0.8f, 129, 1.1f, 130.4f, 0, 132, 2.6f, 134);
            case MENDED -> {
                float y = p.left ? 34 : 87;
                p.path(p.accent, 1.15f, 1.8f, y, 2.6f, y + 2.6f, 0.7f, y + 4.1f);
            }
            case WOODCUT -> {
                p.line(exposed, 1.3f, 16, -2, 20, -0.7f);
                p.line(exposed, 1, 21, -1.1f, 25, -0.4f);
            }
            case VIGIL -> {
                p.line(exposed, 2.2f, -4.2f, 42, -1.8f, 45);
                p.line(exposed, 1.6f, -4, 88, -2, 90);
                p.line(exposed, 1.5f, 44, 136.5f, 47, 137.5f);
            }
        }
    }

    // Bookbinder's blind tooling: paired hairlines turning into a fan in the corner.
    private static void archive(Plate p) {
        p.path(p.ink, 0.9f, 31, -2, 3, -2, -2, 3, -2, 32);
        p.path(p.accent, 0.65f, 24, 0.4f, 5, 0.4f, 0.5f, 5, 0.5f, 25);
        p.path(p.ink, 1.05f, 1, 14, 3, 10, 2, 7, 7, 3, 11, 4, 15, 2);
        p.lozenge(p.accent, 1.1f, 8, 0.7f, 4.4f, 2.8f);
        p.path(p.ink, 0.8f, -2, 113, -2, 133, 3, 138, 29, 138);
        p.line(p.accent, 2, 5, 136.2f, 13, 136.2f);
        p.lozenge(p.ink, 0.7f, 41, 138, 3, 1.6f);
    }

    // Blue drafting rule and the red cut line of a workshop pattern.
    private static void workshop(Plate p) {
        p.path(p.ink, 1.35f, 46, -2, -3, -2, -3, 61);
        for (int x = 1; x <= 41; x += 4) {
            int length = (x - 1) % 12 == 0 ? 4 : 2;
            p.line(p.ink, 0.8f, x, -2, x, -2 + length);
        }
        for (int y = 5; y <= 56; y += 5) {
            p.line(p.ink, 0.85f, -3, y, y % 15 == 0 ? 1.2f : -0.7f, y);
        }
        p.path(p.accent, 1.25f, 1, 20, 1, 3, 17, 3);
        p.line(p.accent, 1.05f, -2, 8, 6, 0);
        p.line(p.accent, 1.05f, -2, 1, 5, 8);
        p.line(p.ink, 0.7f, 10, 137, 37, 137);
        for (int x : new int[]{10, 37}) p.line(p.ink, 1, x - 1.3f, 138.5f, x + 1.3f, 135.5f);
    }

    // A red talisman printed across the two facing gutter edges, with a second broken seal on the head.
    private static void ritual(Plate p) {
        p.line(p.ink, 2.1f, -2, -2, 27, -2);
        p.path(p.accent, 1.05f, -2, 15, -2, 0.8f, 14, 0.8f);
        p.path(p.ink, 1.2f, 1, 11, 1, 4, 5, 4, 5, 1);
        p.line(p.ink, 1.7f, -3, 120, -3, 134);
        p.path(p.ink, 1.5f, -2, 136, 6, 136, 6, 138, 14, 138);
        p.path(p.ink, 1.65f, 85, 49, 80, 52, 77.8f, 58, 77.8f, 71, 80, 77, 85, 80);
        p.path(p.accent, 0.8f, 85, 53, 81.5f, 55, 80, 60, 80, 70, 82, 74, 85, 76);
        p.path(p.ink, 1.2f, 85, 58, 82.4f, 58, 82.4f, 66, 85, 64, 85, 71);
    }

    // A pressed twig is held with narrow linen tape. The facing leaf carries a shorter contact print.
    private static void herbarium(Plate p) {
        int base = p.left ? 53 : 56;
        p.path(p.ink, 1.1f, -2, base, 0.8f, base - 12, -0.5f, base - 21, 1, base - 31, 0, base - 40);
        for (int i = 0; i < (p.left ? 5 : 4); i++) {
            float y = base - 9 - i * 6;
            float x = i % 2 == 0 ? 0 : -0.6f;
            float d = i % 2 == 0 ? 1 : -1;
            p.path(p.ink, 1.05f, x, y, x + 2.3f * d, y - 1.7f, x + 3.6f * d, y - 5.6f, x + 1.3f * d, y - 4, x, y);
        }
        p.line(p.accent, 3, -4, base - 5, 2.4f, base - 4.1f);
        p.line(0xFFD8B67E, 1.3f, -4, base - 5.5f, 2.4f, base - 4.6f);
        p.path(p.accent, 0.85f, 3, 139, 3, 136, 22, 136, 22, 139, 3, 139);
        p.line(p.ink, 0.65f, 5.5f, 137.5f, 13.5f, 137.5f);
    }

    // A trapezoidal charcoal rubbing with a pale face on the quartz seam.
    private static void rubbing(Plate p) {
        int y = p.left ? 27 : 65;
        p.path(p.ink, 3.6f, -2.8f, y - 15, -1.8f, y - 6, -2.7f, y + 3, -0.4f, y + 14, -2, y + 25);
        p.path(p.accent, 1.0f, -3.6f, y - 18, 0, y - 8, -1.5f, y + 1, 2, y + 10, 0.5f, y + 17);
        p.path(p.paper, 0.9f, -3.4f, y - 9, -1, y - 3, -3.1f, y + 4, 0.1f, y + 11);
        p.path(p.ink, 1.55f, -4, 134, 1, 136, 6, 132, 13, 136, 21, 133, 26, 137, 36, 136);
        p.path(p.accent, 0.8f, -4, 137, 2, 139, 6, 135, 14, 139, 20, 136, 25, 139, 34, 138);
        p.path(p.ink, 0.85f, 7, 131.8f, 10, 132, 15, 134);
    }

    // Bookkeeping columns continue into the head and tail, clear of the actual recipe grid.
    private static void ledger(Plate p) {
        p.path(p.ink, 0.85f, -2, 124, -2, -2, 79, -2);
        p.line(p.accent, 1.15f, 1, -3, 1, 128);
        p.line(p.ink, 0.65f, -3.5f, 2.5f, 79, 2.5f);
        for (int x : new int[]{13, 23, 54, 68}) p.line(p.ink, 0.8f, x, -3, x, 3.5f);
        for (int y = 12; y <= 122; y += 10) p.line(p.ink, 0.65f, -4.3f, y, 1.5f, y);
        p.line(p.ink, 0.8f, -2, 136, 74, 136);
        p.line(p.accent, 1, -2, 138, 74, 138);
    }

    // Moon phases are reserved against an indigo headband. Connecting the stars gives the night charts scale.
    private static void almanac(Plate p) {
        p.path(p.ink, 0.7f, -2, 39, 0, 27, -2, 18, 3, 9, 2, 0, 12, -2);
        for (int[] star : new int[][]{{-2,39},{0,27},{-2,18},{3,9},{12,-2}}) {
            p.lozenge(p.accent, 1, star[0], star[1], 1.1f, 1.7f);
        }
        int phase = p.left ? 1 : -1;
        for (int i = 0; i < 3; i++) {
            int x = 27 + i * 11;
            p.arc(p.accent, 1.1f, x, 0, 2.5f, 2.65f, -90, 270, 12);
            if (i != 1) p.arc(p.accent, 1, x, 0, 1.2f, 2.5f, -90, i == 0 ? 90 : -270, 5);
            else p.line(p.accent, 1.8f, x + phase * 0.65f, -1.8f, x + phase * 0.65f, 1.8f);
        }
        p.path(p.ink, 0.7f, 7, 137, 17, 135, 23, 138, 35, 136, 42, 139);
        p.lozenge(p.accent, 1.1f, 17, 135, 1.5f, 2.3f);
        p.lozenge(p.accent, 0.9f, 35, 136, 1, 1.7f);
    }

    // Stacked contour lines and the bicolour needle of a field compass.
    private static void field(Plate p) {
        int y = p.left ? 68 : 40;
        p.path(p.ink, 0.95f, -4.8f, y - 16, -1.5f, y - 14, 1.5f, y - 7, 2.8f, y + 3, 1, y + 10, -5, y + 15);
        p.path(p.ink, 0.85f, -5, y - 11, -2.5f, y - 9, -0.6f, y - 3, 0.3f, y + 2, -1.2f, y + 8, -5, y + 11);
        p.path(p.ink, 0.85f, -5, y - 7, -3.8f, y - 6, -2.2f, y, -2.8f, y + 4, -5, y + 6);
        p.arc(p.ink, 0.8f, 3, 0, 4.7f, 4.7f, 0, 360, 12);
        p.path(p.accent, 1.5f, 0, 4.5f, 2, -0.2f, 6, -3.8f);
        p.path(p.ink, 0.8f, 6, -3.8f, 4, 1.5f, 0, 4.5f);
        p.path(p.accent, 0.85f, 9, 138, 16, 135.4f, 19, 136.1f);
        p.path(p.accent, 0.85f, 21, 136.8f, 25, 138.5f, 30, 138);
        p.line(p.accent, 1.05f, 32, 136, 36, 139.4f);
        p.line(p.accent, 1.05f, 32, 139.4f, 36, 136);
        p.line(p.ink, 0.7f, 58, -4, 58.5f, 4);
        p.line(p.ink, 0.7f, 58.5f, 134, 59, 140);
    }

    // Strips of vellum pass through the slits; the right hand strip carries the author's wax impression.
    private static void charter(Plate p) {
        p.path(p.ink, 0.95f, 5, -2, 23, -2, 26, 0, 36, 0);
        p.path(p.accent, 0.8f, 5, 0.4f, 22, 0.4f, 25, 2.2f, 34, 2.2f);
        p.line(p.ink, 1.4f, -4.5f, 116, 2.9f, 116);
        p.line(p.accent, 2.3f, -1.8f, 116, 1, 132.4f);
        p.line(p.accent, 1.45f, 1.2f, 116, -1, 132);
        if (!p.left) {
            p.line(0xFF78342D, 6, -1.6f, 131, 2.4f, 133.2f);
            p.line(p.accent, 6.3f, -1.3f, 130.3f, 2.4f, 131.9f);
            p.arc(0xFFE5AB78, 0.85f, 0.4f, 131.4f, 2.9f, 2.4f, -165, 85, 8);
            p.lozenge(0xFF783329, 0.85f, 0.4f, 131.5f, 1.4f, 1.8f);
        } else {
            p.path(p.accent, 1.5f, -0.5f, 131, -3, 136, -1.5f, 135.5f);
            p.path(p.accent, 1.4f, 1, 131, 3.6f, 135, 2.1f, 134.8f);
        }
    }

    // A pasted repair slip with contrasting thread passing alternately through a torn fore-edge.
    private static void mended(Plate p) {
        int y = p.left ? 30 : 83;
        p.line(0xFFCCB78F, 5.6f, -1.8f, y - 9, -1.8f, y + 19);
        p.path(p.ink, 0.85f, -4.5f, y - 8, -2, y - 10, 0.5f, y - 9, 1.2f, y + 18, -3.7f, y + 20);
        p.path(p.ink, 0.75f, -1.5f, y - 7, -2.3f, y - 2, -0.7f, y + 4, -2, y + 11, -1, y + 16);
        for (int i = 0; i < 5; i++) {
            int row = y - 6 + 5 * i;
            p.line(p.accent, 1.55f, -4, row + 2, 1.8f, row);
            p.line(0xFF41595A, 0.9f, 1.4f, row + 0.55f, 2.3f, row - 0.6f);
        }
        p.line(0xFFCCB78F, 3.2f, 9, -1, 26, -1.6f);
        for (int x = 11; x <= 23; x += 4) p.line(p.accent, 1.1f, x, -3.4f, x + 1.2f, 0.6f);
    }

    // Repeating carved chevrons, negative cuts and a heavy end block identify the block-printed plates.
    private static void woodcut(Plate p) {
        p.line(p.ink, 4.6f, -2.4f, 0, 70, 0);
        for (int x = 1; x < 67; x += 7) {
            p.path(p.paper, 1.15f, x, -1.7f, x + 2.5f, 1, x + 5, -1.7f);
        }
        p.line(p.accent, 0.95f, 0, 4, 62, 4);
        p.line(p.ink, 3.8f, -2.7f, -2, -2.7f, 27);
        for (int y = 4; y < 25; y += 5) p.line(p.paper, 1, -4.5f, y + 2, -1, y);
        p.line(p.ink, 4.6f, 0, 137, 40, 137);
        for (int x = 2; x < 37; x += 6) p.line(p.paper, 1.2f, x, 139, x + 3, 135.2f);
        p.lozenge(p.accent, 1.25f, 44, 137, 2.3f, 1.8f);
    }

    // An illuminated lancet window above a long, intentionally broken rule of gold leaf.
    private static void vigil(Plate p) {
        p.path(p.ink, 1.05f, -3.2f, 26, -3.2f, 7, -1.9f, 2, 0.4f, -3.3f, 2.9f, 2, 4, 7, 4, 14);
        p.path(p.accent, 0.65f, -1.4f, 23, -1.4f, 8, -0.7f, 4, 0.5f, 1, 1.8f, 5, 2, 12);
        p.line(p.ink, 0.85f, -3, 30, -3, 60);
        p.line(p.ink, 0.75f, -3, 70, -3, 100);
        p.lozenge(p.ink, 1.05f, -3, 65, 1.8f, 3.2f);
        p.line(p.ink, 1.1f, 9, 137, 27, 137);
        p.line(p.ink, 1.1f, 38, 137, 57, 137);
        p.lozenge(p.ink, 0.85f, 32.5f, 137, 2.2f, 3.1f);
        p.line(p.accent, 0.8f, 32.5f, 133.5f, 32.5f, 140);
    }
}
