package com.example.akaishi.forbidden.menu;

/** Coordinates of the approved 380 x 240 inscription table, independent of CoreLayout. */
public final class InscriptionTableLayout {
    public static final int WIDTH = 380, HEIGHT = 240;
    public static final int CENTER_X = 111, CENTER_Y = 80;
    public static final int CORE_X = 103, CORE_Y = 72, BRUSH_X = 26, BRUSH_Y = 63;
    public static final int INK_X = 193, INK_Y = 212, INK_PITCH = 23;
    public static final int PRODUCT_X = 325, PRODUCT_Y = 171;
    public static final int PLAYER_X = 17, PLAYER_Y = 162, HOTBAR_Y = 216;
    public static final int WORDS_PER_PAGE = 8, INKS_PER_PAGE = 3;
    private static final int[] RING_X = {111, 135, 145, 135, 111, 87, 77, 87};
    private static final int[] RING_Y = {46, 56, 80, 104, 114, 104, 80, 56};
    public static final Rect BOOK = new Rect(214, 36, 152, 109);
    public static final Rect INK_LIBRARY = new Rect(191, 151, 93, 56);
    public static final Rect WORD_PREVIOUS = new Rect(307, 43, 10, 10);
    public static final Rect WORD_NEXT = new Rect(353, 43, 10, 10);
    public static final Rect INK_PREVIOUS = new Rect(243, 152, 11, 11);
    public static final Rect INK_NEXT = new Rect(273, 152, 11, 11);
    public static final Rect ENGRAVE = new Rect(302, 209, 62, 20);
    public static final Rect COST = new Rect(302, 195, 62, 12);
    public static final Rect CLEAR = new Rect(158, 92, 40, 16);
    public static final Rect DESCRIPTION = new Rect(227, 115, 103, 25);

    private InscriptionTableLayout() {}

    public record Rect(int x, int y, int width, int height) {
        public boolean contains(double px, double py) {
            return px >= x && py >= y && px < x + width && py < y + height;
        }
        public int centerX() { return x + width / 2; }
    }

    public static int ringX(int index) { return RING_X[index]; }
    public static int ringY(int index) { return RING_Y[index]; }
    public static Rect ring(int index) { return new Rect(ringX(index) - 10, ringY(index) - 10, 21, 21); }
    public static Rect target(int index) { return new Rect(51 + index * 25, 127, 23, 13); }
    public static Rect category(int index) { return new Rect(226 + index * 26, 58, 24, 13); }
    public static Rect word(int index) { return new Rect(227 + index % 4 * 32, 75 + index / 4 * 18, 29, 15); }
    public static Rect ink(int index) { return new Rect(191, 165 + index * 14, 93, 13); }

    /** The entire native container, including items, uses this same affine transform. */
    public record Viewport(float x, float y, float scale) {
        public double localX(double screenX) { return (screenX - x) / scale; }
        public double localY(double screenY) { return (screenY - y) / scale; }
    }

    public static Viewport fit(int width, int height) {
        float scale = Math.min(1f, Math.min(Math.max(1, width - 8) / (float) WIDTH,
                Math.max(1, height - 8) / (float) HEIGHT));
        return new Viewport((width - WIDTH * scale) / 2f, (height - HEIGHT * scale) / 2f, scale);
    }
}
