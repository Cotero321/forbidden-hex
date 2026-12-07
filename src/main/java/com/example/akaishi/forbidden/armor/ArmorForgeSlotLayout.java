package com.example.akaishi.forbidden.armor;

public final class ArmorForgeSlotLayout {
    public static final int TEMPLATE = 0, METAL = 1, LEATHER = 2, THREAD = 3, SILK = 4, RESULT = 5,
            SECONDARY_METAL = 6;
    public static final int ASSEMBLY_MAIN = 7, ASSEMBLY_MAIN_TWO = 8, ASSEMBLY_SECONDARY = 9,
            ASSEMBLY_LINING = 10, ASSEMBLY_THREAD = 11, ASSEMBLY_RESULT = 12,
            PART_TEMPLATE = 13, PART_MATERIAL = 14, PART_RESULT = 15, MACHINE_SLOTS = 16;

    public static final int ASSEMBLY_PAGE = 0, PARTS_PAGE = 1, LEGACY_PAGE = 2, PAGE_COUNT = 3;
    public static final int WIDTH = 196, HEIGHT = 184;

    private static final int[] XS = {15, 42, 96, 123, 150, 171, 69,
            10, 31, 22, 120, 120, 160, 29, 90, 151};
    private static final int[] YS = {52, 52, 52, 52, 52, 52, 52,
            42, 42, 69, 42, 69, 44, 47, 47, 47};
    private ArmorForgeSlotLayout() { }

    public static int x(int slot) { return XS[slot]; }
    public static int y(int slot) { return YS[slot]; }
    public static int page(int slot) {
        if (slot < ASSEMBLY_MAIN) return LEGACY_PAGE;
        return slot < PART_TEMPLATE ? ASSEMBLY_PAGE : PARTS_PAGE;
    }
    public static boolean isOutput(int slot) {
        return slot == RESULT || slot == ASSEMBLY_RESULT || slot == PART_RESULT;
    }
    static boolean isRawMaterial(int slot) {
        return slot == METAL || slot == SECONDARY_METAL || slot == LEATHER || slot == THREAD
                || slot == SILK || slot == PART_MATERIAL;
    }
    public static int outputForPage(int page) {
        return switch (page) {
            case PARTS_PAGE -> PART_RESULT;
            case LEGACY_PAGE -> RESULT;
            default -> ASSEMBLY_RESULT;
        };
    }
}
