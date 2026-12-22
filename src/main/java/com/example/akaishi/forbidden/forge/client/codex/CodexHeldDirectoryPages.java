package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldIndex.Entry;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldIndex.State;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldPages.Face;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldPages.Page;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** The right-hand contents pages of the held codex. State comes from the reader's research snapshot. */
final class CodexHeldDirectoryPages {
    private static final String KEY = "gui.forbidden_hex.codex.held.";
    private static final int INK = CodexHeldPages.INK;
    private static final int GOLD = 0xFF8A6A2A;
    private static final int NEW_INK = 0xFF812D47;
    private static final int BLUR_INK = 0x3F2A4A;
    private static final int FAINT_INK = 0x9A8A9E;
    private static final int SELECTION_RGB = 0x55229A;

    private static final float LEFT = 6;
    private static final float RIGHT = CodexHeldPages.W - LEFT;
    private static final float VOLUME_FIRST = 37;
    private static final float VOLUME_PITCH = 12;
    private static final float ENTRY_FIRST = 29.5f;
    private static final float ENTRY_PITCH = 12.5f;
    private static final float ROW_HALF_HEIGHT = 5.75f;
    static final int ENTRY_ROWS = 1 + (int) ((CodexHeldPages.FOOT - 5 - ENTRY_FIRST - ROW_HALF_HEIGHT) / ENTRY_PITCH);

    private static final float ICON_X = 12;
    private static final float ICON_SIZE = 10;
    private static final float TITLE_X = 18;
    private static final float TITLE_SCALE = 0.75f;
    private static final float MARK_SCALE = 0.6f;
    private static final float COUNT_SCALE = 0.55f;
    private static final float COLUMN_GAP = 3;
    private static final float LINE_HEIGHT = 8;

    // Keyed by the chapter ID, so a change in directory order never shifts its icon to another chapter.
    private static final Map<String, ResourceLocation> ICONS = Map.ofEntries(
            // World
            icon("forbidden_codex", "forbidden_hex_forbidden_codex"),
            icon("sanity", "minecraft:glow_ink_sac"),
            icon("shadows", "minecraft:torch"),
            icon("unnameable", "forbidden_hex_sanity_tonic"),
            icon("ember_nether", "forbidden_hex_duskroot_log"),
            icon("ember_gate", "crimson_obsidian"),
            icon("ember_realm", "ember_ward"),
            icon("ember_omens", "forbidden_hex_ash_star_flower"),
            icon("ember_depths", "red_fire_essence"),
            icon("ember_craft", "mine_hoist"),
            icon("ember_wildlife", "magic_stone_cluster"),
            icon("ember_predators", "molten_nodule"),
            icon("ember_harbor", "harbor_pattern"),
            icon("nether_ores", "forbidden_hex_cinnabar_ore"),
            icon("withered_beasts", "minecraft:milk_bucket"),
            icon("ash_fauna", "forbidden_hex_ashen_turf"),
            icon("withered_remnant", "forbidden_hex_ember_gem"),
            icon("incineration", "incineration_cinder"),
            icon("ember_court", "agaitolos_crown_fragment"),
            icon("agaitolos", "agaitolos_crown_fragment"),
            // Spellcraft
            icon("words", "knowledge_fragment"),
            icon("inscription", "forbidden_hex_inscription_table"),
            icon("wand", "forbidden_hex_wand"),
            icon("inks", "forbidden_hex_ink_bottle"),
            icon("magic_cores", "forbidden_hex_magic_core_blank"),
            icon("wand_parts", "forbidden_hex_wand_handle_wood"),
            icon("wand_refined", "forbidden_hex_wand_tip_star_mithril"),
            icon("ancient_spells", "ancient_spell_core"),
            // Source
            icon("source_energy", "forbidden_hex_source_altar"),
            icon("candles", "forbidden_hex_candelabrum"),
            icon("altar_implements", "forbidden_hex_chalice"),
            icon("black_goat_mother", "forbidden_hex_mother_altar"),
            icon("soul_crystal", "soul_fragment"),
            // Alchemy
            icon("crushing", "forbidden_hex_manual_crusher"),
            icon("distilling", "forbidden_hex_distiller"),
            icon("source_machines", "forbidden_hex_source_distiller"),
            icon("transmutation", "source_transmutation_furnace"),
            icon("life_fusion", "life_furnace"),
            icon("armor_forge", "armor_forge"),
            icon("familiar", "familiar_workbench"),
            icon("chimera", "chimera_furnace"),
            // Witchcraft
            icon("crucible", "forbidden_hex_crucible"),
            icon("oven", "forbidden_hex_witch_oven"),
            icon("herbs", "forbidden_hex_mandrake_root"),
            icon("fume", "forbidden_hex_fume"),
            icon("brewing", "minecraft:glass_bottle"),
            icon("ritual", "forbidden_hex_ritual_core"),
            icon("white_skip_night", "minecraft:bell"),
            icon("red_summon_lightning", "minecraft:lightning_rod"),
            icon("ender_return_to_respawn", "minecraft:ender_eye"),
            icon("summon_chimera", "minecraft:nether_star"),
            icon("ender_recall_bound", "forbidden_hex_life_pact"),
            icon("ender_follow_bond", "minecraft:chorus_flower"),
            icon("ender_swap", "minecraft:ender_pearl"),
            icon("ender_mutation_feather", "minecraft:phantom_membrane"),
            icon("red_drain_life", "minecraft:ghast_tear"),
            icon("red_infernal_empower", "minecraft:blaze_powder"),
            icon("red_bound_equal_wound", "forbidden_hex_life_pact"),
            icon("red_withering_curse", "minecraft:wither_rose"),
            icon("red_life_to_source", "minecraft:golden_apple"));

    private CodexHeldDirectoryPages() {}

    static void drawVolumes(Page page, Face face, Predicate<ResourceLocation> unread) {
        heading(page, Component.translatable(KEY + "contents"), 1.2f, 22);
        selection(page, VOLUME_FIRST + face.row() * VOLUME_PITCH, face.pulse());

        Component mark = newMark();
        float countWidth = 0;
        for (int volume = 0; volume < CodexHeldIndex.volumes(); volume++) {
            int total = CodexHeldIndex.size(volume);
            countWidth = Math.max(countWidth, page.width(bold(Component.translatable(KEY + "read_count", total, total)),
                    COUNT_SCALE));
        }
        float markRight = RIGHT - countWidth - COLUMN_GAP;
        float titleWidth = markRight - page.width(mark, MARK_SCALE) - COLUMN_GAP - LEFT;
        for (int volume = 0; volume < CodexHeldIndex.volumes(); volume++) {
            float y = VOLUME_FIRST + volume * VOLUME_PITCH;
            Component title = bold(Component.translatable(KEY + "toc_entry",
                    Component.translatable(KEY + "numeral." + (volume + 1)), volumeName(volume)));
            Component count = bold(Component.translatable(KEY + "read_count", CodexHeldIndex.learned(volume),
                    CodexHeldIndex.size(volume)));
            drawTitle(page, title, LEFT, y, titleWidth);
            directoryLink(page, face, new CodexHeldNav.View(CodexHeldNav.Level.SECTIONS, volume, 0, 0),
                    volumeName(volume), y);
            rightAligned(page, count, RIGHT, y, COUNT_SCALE, INK);
            if (volumeHasUnread(volume, unread)) {
                rightAligned(page, mark, markRight, y, MARK_SCALE, NEW_INK);
            }
        }
        float firstTool = VOLUME_FIRST + CodexHeldIndex.volumes() * VOLUME_PITCH;
        drawTitle(page, bold(CodexReadingScreen.text("index")), LEFT, firstTool, RIGHT - LEFT);
        drawTitle(page, bold(CodexReadingScreen.text("bookmarks")), LEFT, firstTool + VOLUME_PITCH, RIGHT - LEFT);
    }

    /** iconVisible is the same item visibility check used by the body and its reference pages. */
    static void drawEntries(Page page, Face face, Predicate<ResourceLocation> unread, Predicate<ItemStack> iconVisible) {
        int volume = face.view().volume();
        var section = CodexSections.at(volume, face.view().entry());
        heading(page, section.name(), 1, 19);
        int total = section.entries().size();
        if (total == 0) {
            return;
        }

        int selected = section.entries().indexOf(face.view().entry());
        int first = selected / ENTRY_ROWS * ENTRY_ROWS;
        int rows = Math.min(ENTRY_ROWS, total - first);
        float row = Mth.clamp(face.row() - first, 0, rows - 1);
        selection(page, ENTRY_FIRST + row * ENTRY_PITCH, face.pulse());

        Component mark = newMark();
        float titleWidth = RIGHT - page.width(mark, MARK_SCALE) - COLUMN_GAP - TITLE_X;
        for (int rowIndex = 0; rowIndex < rows; rowIndex++) {
            int chapter = section.entries().get(first + rowIndex);
            Entry entry = CodexHeldIndex.entry(volume, chapter);
            float y = ENTRY_FIRST + rowIndex * ENTRY_PITCH;
            switch (entry.state()) {
                case KNOWN, PARTIAL -> {
                    drawIcon(page, entry, y, iconVisible);
                    drawTitle(page, bold(Component.translatable(entry.node().nameKey())), TITLE_X, y, titleWidth);
                    directoryLink(page, face, new CodexHeldNav.View(CodexHeldNav.Level.BODY, volume, chapter, 0),
                            Component.translatable(entry.node().nameKey()), y);
                    if (entry.state() == State.PARTIAL) {
                        line(page, bold(Component.literal("◐")).getVisualOrderText(), 3, y, 0.5f, INK);
                    }
                    if (unread.test(entry.node().id())) {
                        rightAligned(page, mark, RIGHT, y, MARK_SCALE, NEW_INK);
                    }
                }
                case LOCKED -> CodexHeldInk.line(page, entry.node().id().hashCode(), TITLE_X, y - 3,
                        titleWidth * 0.85f, TITLE_SCALE, BLUR_INK, CodexHeldInk.Depth.BLUR);
                case HIDDEN -> CodexHeldInk.line(page, entry.node().id().hashCode(), TITLE_X, y - 3,
                        titleWidth * 0.55f, TITLE_SCALE, FAINT_INK, CodexHeldInk.Depth.FAINT);
            }
        }
        if (total > ENTRY_ROWS) {
            int pageCount = (total + ENTRY_ROWS - 1) / ENTRY_ROWS;
            Component position = Component.translatable(KEY + "read_count", first / ENTRY_ROWS + 1, pageCount);
            page.center(Component.translatable(KEY + "page", position), CodexHeldPages.FOOT, 0.5f, INK);
        }
    }

    static void drawSections(Page page, Face face, Predicate<ResourceLocation> unread) {
        int volume = face.view().volume();
        heading(page, volumeName(volume), 1, 19);
        var sections = CodexSections.all(volume);
        int selected = CodexSections.index(volume, face.view().entry());
        int first = selected / ENTRY_ROWS * ENTRY_ROWS;
        int rows = Math.min(ENTRY_ROWS, sections.size() - first);
        selection(page, ENTRY_FIRST + Mth.clamp(face.row() - first, 0, rows - 1) * ENTRY_PITCH, face.pulse());
        Component mark = newMark();
        float titleWidth = RIGHT - page.width(mark, MARK_SCALE) - COLUMN_GAP - LEFT;
        for (int i = first; i < first + rows; i++) {
            var section = sections.get(i);
            float y = ENTRY_FIRST + (i - first) * ENTRY_PITCH;
            drawTitle(page, bold(section.name()), LEFT, y, titleWidth);
            if (section.entries().stream().map(entry -> CodexHeldIndex.entry(volume, entry))
                    .anyMatch(entry -> entry.state().readable() && unread.test(entry.node().id()))) {
                rightAligned(page, mark, RIGHT, y, MARK_SCALE, NEW_INK);
            }
            directoryLink(page, face, new CodexHeldNav.View(CodexHeldNav.Level.ENTRIES, volume, section.first(), 0), section.name(), y);
        }
        if (sections.size() > ENTRY_ROWS) {
            page.center(Component.translatable(KEY + "page", Component.translatable(KEY + "read_count",
                    first / ENTRY_ROWS + 1, (sections.size() + ENTRY_ROWS - 1) / ENTRY_ROWS)), CodexHeldPages.FOOT, 0.5f, INK);
        }
    }

    private static void directoryLink(Page page, Face face, CodexHeldNav.View destination, Component label, float y) {
        if (page.tip() == null) page.vector().hoverLink(page.base(), destination, label,
                LEFT, y - ROW_HALF_HEIGHT, RIGHT, y + ROW_HALF_HEIGHT);
    }

    private static void heading(Page page, Component title, float scale, float ruleY) {
        page.center(title, 8, scale, INK);
        page.center(Component.literal("— ◆ —"), ruleY, 0.65f, GOLD);
    }

    private static void selection(Page page, float centerY, float pulse) {
        int alpha = 0x38 + Math.round((pulse * 2 - 1) * 0x14);
        page.box(3, centerY - ROW_HALF_HEIGHT, CodexHeldPages.W - 3, centerY + ROW_HALF_HEIGHT,
                (alpha << 24) | SELECTION_RGB);
    }

    private static boolean volumeHasUnread(int volume, Predicate<ResourceLocation> unread) {
        for (int i = 0; i < CodexHeldIndex.size(volume); i++) {
            Entry entry = CodexHeldIndex.entry(volume, i);
            if (entry.state().readable() && unread.test(entry.node().id())) {
                return true;
            }
        }
        return false;
    }

    private static void drawIcon(Page page, Entry entry, float y, Predicate<ItemStack> iconVisible) {
        ResourceLocation id = ICONS.get(com.example.akaishi.forbidden.codex.CodexTopics.source(entry.node().id().getPath()));
        if (id == null) {
            return;
        }
        ItemStack stack = BuiltInRegistries.ITEM.get(id).getDefaultInstance();
        if (!stack.isEmpty() && iconVisible.test(stack)) {
            page.item(stack, ICON_X, y, ICON_SIZE);
        }
    }

    private static void drawTitle(Page page, Component title, float x, float centerY, float width) {
        float fitted = Math.min(TITLE_SCALE, width / Math.max(1, page.width(title, 1)));
        if (fitted >= 0.62f) {
            line(page, title.getVisualOrderText(), x, centerY, fitted, INK);
            return;
        }
        for (int attempt = 0; attempt <= 4; attempt++) {
            float scale = 0.6f - attempt * 0.05f;
            List<FormattedCharSequence> lines = page.font().split(title, (int) (width / scale));
            if (lines.size() <= 2) {
                float step = 9 * scale;
                float y = centerY - step * (lines.size() - 1) / 2;
                for (FormattedCharSequence text : lines) {
                    line(page, text, x, y, scale, INK);
                    y += step;
                }
                return;
            }
        }
        // A long translated title must not collapse into an unreadably small single line.
        float scale = 0.4f;
        List<FormattedCharSequence> lines = page.font().split(title, (int) (width / scale));
        float step = Math.min(9 * scale, ROW_HALF_HEIGHT * 2 / Math.max(1, lines.size()));
        for (int i = 0; i < lines.size(); i++) {
            line(page, lines.get(i), x, centerY + (i - (lines.size() - 1) / 2f) * step, scale, INK);
        }
    }

    private static void rightAligned(Page page, Component text, float right, float centerY, float scale, int color) {
        line(page, text.getVisualOrderText(), right - page.width(text, scale), centerY, scale, color);
    }

    private static void line(Page page, FormattedCharSequence text, float x, float centerY, float scale, int color) {
        page.line(text, x, centerY - LINE_HEIGHT * scale / 2, scale, color);
    }

    private static Component volumeName(int volume) {
        return Component.translatable("codex.forbidden_hex.family." + CodexHeldIndex.VOLUMES[volume]);
    }

    private static Component newMark() {
        return bold(Component.translatableWithFallback(KEY + "new", "NEW"));
    }

    private static Component bold(Component text) {
        return text.copy().withStyle(ChatFormatting.BOLD);
    }

    private static Map.Entry<String, ResourceLocation> icon(String chapter, String item) {
        ResourceLocation id = item.contains(":") ? new ResourceLocation(item) : new ResourceLocation(AkaishiMod.MOD_ID, item);
        return Map.entry(chapter, id);
    }
}
