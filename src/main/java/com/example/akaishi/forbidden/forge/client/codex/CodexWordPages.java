package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.Category;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.Word;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class CodexWordPages {
    private static final int ROWS = 2;
    private static final String KEY = "gui.forbidden_hex.codex.held.";
    private static final List<Face> FACES = faces();

    private record Face(Category category, List<Word> words) {}

    private CodexWordPages() {}

    private static List<Face> faces() {
        List<Face> pages = new ArrayList<>();
        for (Category category : Category.values()) {
            List<Word> words = ReworkWordCatalog.all().stream().filter(word -> word.category() == category).toList();
            for (int i = 0; i < words.size(); i += ROWS) {
                pages.add(new Face(category, words.subList(i, Math.min(i + ROWS, words.size()))));
            }
        }
        return List.copyOf(pages);
    }

    static int count(CodexHeldIndex.Entry entry) {
        return entry.state().readable() && entry.progress().visibleStages() >= 1
                && entry.node().id().getPath().equals("words") ? FACES.size() : 0;
    }

    static boolean readable(int face) {
        return FACES.get(face).words().stream().anyMatch(word -> CodexHeldIndex.knowsWord(word.id()));
    }

    static void draw(CodexHeldPages.Page page, int face) {
        Face group = FACES.get(face);
        boolean recognized = ReworkWordCatalog.all().stream().anyMatch(word ->
                word.category() == group.category && CodexHeldIndex.knowsWord(word.id()));
        if (recognized) {
            Component title = Component.translatable("gui.forbidden_hex.inscription.word_role_"
                    + group.category.name().toLowerCase(Locale.ROOT));
            page.fit(title, 7, 24, 0.8f, 0.60f, 7, CodexHeldPages.INK);
        } else {
            obscure(page, 11, 8, 58, 1, group.category.ordinal());
        }
        boolean english = !Minecraft.getInstance().getLanguageManager().getSelected().startsWith("zh_");
        for (int i = 0; i < group.words.size(); i++) {
            Word word = group.words.get(i);
            int y = 25 + i * 49;
            if (CodexHeldIndex.knowsWord(word.id())) {
                var label = Component.literal(word.label() + (english ? " · " + englishName(word.id()) : "") + "  ")
                        .append(Component.translatable(KEY + "word_tier", word.unlockTier()));
                page.wrap(label, 6, y, 68, y + 12, 0.7f, 7, CodexHeldPages.INK, false);
                Component meaning = english ? Component.translatable(KEY + "word." + wordName(word.id())) : Component.literal(word.explanation());
                page.wrap(meaning, 6, y + 14, 68, y + 47, 0.6f, 6, CodexHeldPages.INK, false);
            } else {
                obscure(page, 6, y, 67, 4, word.id().hashCode());
            }
        }
    }

    private static String englishName(String id) {
        String name = wordName(id);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1).replace('_', ' ');
    }

    private static String wordName(String id) {
        return id.substring("forbidden_hex:word_".length());
    }

    static void obscure(CodexHeldPages.Page page, int x, int y, int width, int lines, long seed) {
        CodexHeldInk.block(page, seed, x, y, width, lines, 0.65f, 7, 0x3F2A4A, CodexHeldInk.Depth.BLUR);
    }
}
