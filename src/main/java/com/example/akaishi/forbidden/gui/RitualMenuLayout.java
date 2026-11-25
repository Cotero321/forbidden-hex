package com.example.akaishi.forbidden.gui;

/**
 * Geometry shared by every ritual-style machine menu (2026-11-25 v3.5): a 234-wide panel whose player inventory sits on
 * a 20 px grid starting at {@link #playerSlotsTop()}. Menus keep their own slot order (vanilla menus still add the
 * three storage rows before the hotbar); only the coordinates come from here.
 */
public interface RitualMenuLayout {
    int WIDTH = 234;
    int INVENTORY_X = 29;
    int SLOT_STEP = 20;
    /** Hotbar row offset below {@link #playerSlotsTop()}. */
    int HOTBAR_OFFSET = 64;

    /** Top edge of the first player storage row, in container-local coordinates. */
    int playerSlotsTop();

    static int playerColumnX(int column) { return INVENTORY_X + column * SLOT_STEP; }

    static int playerRowY(int top, int row) { return top + row * SLOT_STEP; }

    static int hotbarY(int top) { return top + HOTBAR_OFFSET; }
}
