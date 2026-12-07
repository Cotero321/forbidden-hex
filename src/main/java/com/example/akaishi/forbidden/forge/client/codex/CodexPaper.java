package com.example.akaishi.forbidden.forge.client.codex;

/** Paper stock and the two printing inks used for its marginal illustrations. */
enum CodexPaper {
    ARCHIVE  (0xF5E3BA, 0xFF774D35, 0xFFAE783B, false),
    WORKSHOP (0xD6E4E2, 0xFF315467, 0xFFB05D39, false),
    RITUAL   (0xEDCBC0, 0xFF9C3433, 0xFF652A30, false),
    HERBARIUM(0xDBE6C7, 0xFF456349, 0xFF9B773E, false),
    RUBBING  (0xCBD3CE, 0xFF4D5663, 0xFF916144, false),
    LEDGER   (0xEBEDD5, 0xFF4D796A, 0xFFAC554A, false),
    ALMANAC  (0x263953, 0xFFC4DAE4, 0xFFEAC985, true),
    FIELD    (0xE2D6AD, 0xFF536B57, 0xFFA45944, false),
    CHARTER  (0xEED8AC, 0xFF745044, 0xFF933C39, false),
    MENDED   (0xF0DFC7, 0xFF85634D, 0xFF597F82, false),
    WOODCUT  (0xE8D0A7, 0xFF5C3931, 0xFFA76241, false),
    VIGIL    (0x35312F, 0xFFE6C47B, 0xFFB4A38C, true);

    final int paper;
    final int ink;
    final int accent;
    final boolean dark;

    CodexPaper(int paper, int ink, int accent, boolean dark) {
        this.paper = paper;
        this.ink = ink;
        this.accent = accent;
        this.dark = dark;
    }
}
