package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.forge.client.codex.CodexHeldNav.Level;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldPages.Face;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldPages.Page;

/** Handling marks on the original parchment. Coordinates are measured inward from the fore-edge. */
final class CodexPaperArt {
    private static final float EDGE = -8.45f;
    private static final float HEAD = -7.05f;
    private static final float FOOT = CodexHeldPages.H - HEAD;

    private CodexPaperArt() {}

    static void draw(Page page, Face face) {
        var view = face.view();
        // Selection can move over a directory without turning its actual paper.
        int chapter = switch (view.level()) {
            case VOLUMES -> 31;
            case ENTRIES, SECTIONS -> 53 + view.volume();
            case SPECIMEN -> view.material().hashCode();
            case BODY -> CodexHeldIndex.entry(view.volume(), view.entry()).node().id().hashCode();
        };
        // The right face and the next spread's left face are opposite sides of the same leaf.
        int leaf = (view.level() == Level.BODY ? view.page() : 0) + (face.left() ? 0 : 1);
        int grain = mix(chapter + 97 * leaf);
        smudge(page, face.left(), grain);

        // One leaf in each group of three has a crease. Vary its slot by group, keeping the gaps at 2–4 leaves.
        int group = leaf / 3;
        if (view.level() == Level.BODY && leaf % 3 == (mix(chapter + group) & 1)) {
            corner(page, face.left(), grain);
        }
    }

    private static int mix(int value) {
        value ^= value >>> 16;
        value *= 0x85ebca6b;
        return value ^ (value >>> 13);
    }

    private static float x(boolean left, float inset) {
        return left ? EDGE + inset : CodexHeldPages.W - EDGE - inset;
    }

    private static void strip(Page page, boolean left, float from, float to, float y0, float y1, int color) {
        float a = x(left, from), b = x(left, to);
        page.box(Math.min(a, b), y0, Math.max(a, b), y1, color);
    }

    private static void smudge(Page page, boolean left, int grain) {
        float y = 56 + ((grain >>> 8) & 31) + (left ? 12 : 0);
        float height = 9 + ((grain >>> 13) & 7);
        float width = 3.1f + ((grain >>> 18) & 3) * 0.52f;
        int density = 22 + ((grain >>> 22) & 7);
        // Overlapping washes taper towards the text and leave the parchment grain showing through.
        for (int i = 0; i < 6; i++) {
            float t = i / 6f;
            float radius = height * (1 - 0.68f * t);
            float center = y + 1.6f * t;
            int alpha = Math.round(density * (1 - 0.70f * t));
            strip(page, left, 0.12f + i * 0.09f, width * (1 - t),
                    center - radius, center + radius * 0.74f, alpha << 24 | 0x65523D);
        }
        if ((grain & 3) == 0) {
            // A few shallow flecks on the handled edge, below the thumb print.
            strip(page, left, 1.8f, 2.25f, y + height + 1.1f, y + height + 1.8f, 0x3867523F);
            strip(page, left, 0.8f, 1.65f, y + height + 2.5f, y + height + 2.83f, 0x2C66513E);
        }
    }

    private static void corner(Page page, boolean left, int grain) {
        boolean top = (grain & 4) == 0;
        float y = top ? HEAD : FOOT;
        float dir = top ? 1 : -1;
        float width = 7.5f + ((grain >>> 4) & 3);
        float depth = 6.8f + ((grain >>> 6) & 3);
        float outer = x(left, 0.18f), inner = x(left, width);

        // Some folds have been pressed flat. The reverse shows the same crease with the light reversed.
        boolean turnedUp = (grain & 2) == 0 && !left;
        if (turnedUp) {
            int slices = 12;
            for (int i = 0; i < slices; i++) {
                float a = y + dir * depth * i / slices;
                float b = y + dir * depth * (i + 1) / slices;
                strip(page, left, 0.18f, width * (1 - (i + 0.5f) / slices), Math.min(a, b), Math.max(a, b),
                        0x58D8C296);
            }
        }
        page.stroke(outer, y + dir * depth, inner, y, turnedUp ? 0.65f : 0.48f, 0x85614C37);
        float seam = dir * (left ? -0.58f : 0.58f);
        page.stroke(x(left, width * 0.12f), y + dir * depth * 0.88f + seam,
                x(left, width * 0.91f), y + dir * depth * 0.09f + seam, 0.37f, 0x88E3CCA0);
    }
}
