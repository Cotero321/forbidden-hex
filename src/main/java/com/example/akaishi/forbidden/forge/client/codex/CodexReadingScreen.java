package com.example.akaishi.forbidden.forge.client.codex;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Objects;

import static com.example.akaishi.forbidden.forge.client.codex.CodexHeldPages.INK;

/** The screen captures text input. The visible field, list and ribbon are drawn on the held pages. */
final class CodexReadingScreen extends Screen {
    record Position(int mode, String query, int selected) {}

    private static final int ROWS = 8;
    private final int mode;
    private String query;
    private int selected;
    private int pointed = -1;
    private long revision = Long.MIN_VALUE;
    private List<CodexReadingCatalog.Row> rows = List.of();
    private EditBox field;

    CodexReadingScreen(int mode) {
        this(new Position(mode, "", 0));
    }

    CodexReadingScreen(Position position) {
        super(text(position.mode() == CodexHeldNav.INDEX_ROW ? "index" : "bookmarks"));
        mode = position.mode();
        query = position.query();
        selected = position.selected();
    }

    static Component text(String key, Object... args) {
        return Component.translatable("gui.forbidden_hex.codex.reading." + key, args);
    }

    private boolean indexing() {
        return mode == CodexHeldNav.INDEX_ROW;
    }

    @Override
    protected void init() {
        if (indexing()) {
            field = new EditBox(font, 0, 0, 150, 12, getTitle());
            field.setMaxLength(64);
            field.setValue(query);
            field.setResponder(value -> {
                query = value;
                selected = 0;
                refresh();
            });
            addWidget(field);
            setInitialFocus(field);
            field.setFocused(true);
        }
        refresh();
    }

    private void refresh() {
        revision = CodexReadingCatalog.revision();
        rows = indexing() ? CodexReadingCatalog.search(query) : CodexBookmarks.list().stream()
                .map(CodexReadingCatalog::describe).filter(Objects::nonNull).toList();
        selected = Mth.clamp(selected, 0, Math.max(0, rows.size() - 1));
        pointed = -1;
    }

    @Override
    public void tick() {
        LocalPlayer player = minecraft.player;
        if (player == null || !player.isAlive() || !CodexHeldBook.isReading(player)) {
            onClose();
            return;
        }
        if (field != null) field.tick();
        if (revision != CodexReadingCatalog.revision()) refresh();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE -> onClose();
            case GLFW.GLFW_KEY_UP -> move(-1);
            case GLFW.GLFW_KEY_DOWN -> move(1);
            case GLFW.GLFW_KEY_PAGE_UP -> move(-ROWS);
            case GLFW.GLFW_KEY_PAGE_DOWN -> move(ROWS);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> openSelected();
            default -> {
                return field != null && field.keyPressed(key, scan, modifiers);
            }
        }
        return true;
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return field != null && field.charTyped(character, modifiers);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (amount != 0) move(amount > 0 ? -1 : 1);
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && pointed >= 0) {
            selected = pointed;
            openSelected();
        }
        return true;
    }

    private void move(int amount) {
        selected = Mth.clamp(selected + amount, 0, Math.max(0, rows.size() - 1));
        pointed = -1;
    }

    private void openSelected() {
        if (selected >= rows.size() || minecraft.player == null) return;
        var target = rows.get(selected).target();
        var destination = CodexReadingCatalog.resolve(target);
        if (destination == null) {
            refresh();
            return;
        }
        Position origin = new Position(mode, query, selected);
        onClose();
        CodexLinks.visit(minecraft.player, destination, origin);
    }

    void draw(CodexHeldPages.Page page, boolean left) {
        if (left) {
            page.center(getTitle(), 13, 1.05f, INK);
            page.stroke(8, 29, 72, 29, 0.45f, 0xFF8A6A2A);
            if (indexing()) {
                page.center(text("query"), 41, 0.72f, INK);
                int cursor = field == null ? query.length() : field.getCursorPosition();
                String value = query.substring(0, cursor) + "|" + query.substring(cursor);
                page.fit(Component.literal(value), 55, 87, 0.8f, 0.55f, 7, INK);
                page.wrap(text("scope"), 7, 92, 66, 118, 0.58f, 7, INK, false);
            } else {
                page.wrap(text("mark_hint", CodexBookKeys.BOOKMARK.getTranslatedKeyMessage()),
                        7, 45, 66, 98, 0.73f, 9, INK, false);
            }
            page.center(text("close"), CodexHeldPages.FOOT, 0.55f, INK);
            return;
        }
        pointed = -1;
        page.center(text(indexing() ? "matches" : "bookmarks"), 9, 0.88f, INK);
        if (rows.isEmpty()) {
            String message = indexing() ? "no_match" : CodexBookmarks.failedToLoad() ? "failed" : "no_marks";
            page.fit(text(message), 48, 86, 0.73f, 0.55f, 8, INK);
            return;
        }
        int first = selected / ROWS * ROWS;
        for (int i = first; i < Math.min(first + ROWS, rows.size()); i++) {
            float y = 24 + (i - first) * 11.4f;
            if (page.vector().hitRegion(page.base(), 3, y - 2, 77, y + 8)) pointed = i;
            if (i == selected || i == pointed) page.box(3, y - 2, 77, y + 8, i == selected ? 0x4455229A : 0x2255229A);
            page.center(rows.get(i).label(), y, 0.73f, INK);
        }
        page.center(text("position", selected + 1, rows.size()), 118, 0.58f, INK);
        page.center(text("open"), CodexHeldPages.FOOT, 0.51f, INK);
    }

    static void toggleBookmark(LocalPlayer player, CodexHeldNav.View view) {
        if (view.level() != CodexHeldNav.Level.BODY && view.level() != CodexHeldNav.Level.SPECIMEN) return;
        var target = CodexReadingCatalog.capture(view);
        String message = target == null ? "unavailable" : switch (CodexBookmarks.toggle(target)) {
            case ADDED -> "added";
            case REMOVED -> "removed";
            case FAILED -> "failed";
        };
        ribbonView = null;
        player.displayClientMessage(text(message), true);
    }

    private static CodexHeldNav.View ribbonView;
    private static long ribbonRevision;
    private static boolean marked;

    static void drawBookmark(CodexHeldPages.Page page, CodexHeldNav.View view) {
        long current = CodexReadingCatalog.revision();
        if (!view.equals(ribbonView) || current != ribbonRevision) {
            var target = CodexReadingCatalog.capture(view);
            marked = target != null && CodexBookmarks.contains(target);
            ribbonView = view;
            ribbonRevision = current;
        }
        if (!marked) return;
        // A short folded cloth tab in the outer gutter, clear of text and recipe diagrams.
        page.box(77.2f, 1.5f, 80, 13, 0xFF783C43);
        page.box(77.2f, 1.5f, 78, 12.7f, 0xFFA65E60);
        page.box(77.2f, 13, 78.1f, 14.6f, 0xFF783C43);
        page.box(79.1f, 13, 80, 14.6f, 0xFF783C43);
    }
}
