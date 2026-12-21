package com.example.akaishi.forbidden.menu;

import com.example.akaishi.forbidden.block.entity.AkaishiInscriptionTableBlockEntity;
import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.magic.rework.ReworkInscription;
import com.example.akaishi.forbidden.magic.rework.ReworkPartCatalog;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.magic.table.MagicGlyphs;
import com.example.akaishi.forbidden.magic.table.MagicInkDef;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.visual.api.client.gui.GuiPrimitives;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.example.akaishi.forbidden.menu.InscriptionTableLayout.*;

/** Approved dark-iron dial and vellum index. All inventory actions remain native. */
public final class AkaishiInscriptionTableScreen extends AbstractContainerScreen<AkaishiInscriptionTableMenu> {
    private static final ResourceLocation BACKGROUND = new ResourceLocation("forbidden_hex", "textures/gui/inscription_table.png");
    private static final ReworkWordCatalog.Category[] CATEGORIES = Arrays.stream(ReworkWordCatalog.Category.values())
            .filter(c -> c != ReworkWordCatalog.Category.TARGET).toArray(ReworkWordCatalog.Category[]::new);
    private static final List<String> TARGET_NAMES = List.of("default", "self", "you", "other");
    private static final int PALE = 0xFFE9DFC9, MUTED = 0xFFB1A499, GOLD = 0xFFE8B868, PAPER_TEXT = 0xFF372B2B;
    private int inkPage, wordPage, wordCategory;
    private List<String> inks = List.of(), words = List.of(), categoryWords = List.of();
    private List<String> draftWords = List.of(), draftInks = List.of();
    private ReworkInscription.Engraving engraving;
    private List<String> checkedTokens, checkedInks;
    private final java.util.Map<List<String>, Component> draftIssues = new java.util.HashMap<>();
    private Component issue;
    private List<Component> hoverLines = List.of();
    private Viewport viewport = new Viewport(0, 0, 1);
    private final InscriptionFeedbackVisual feedbackVisual = new InscriptionFeedbackVisual();

    public AkaishiInscriptionTableScreen(AkaishiInscriptionTableMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = WIDTH;
        imageHeight = HEIGHT;
    }

    @Override protected void init() {
        super.init();
        // Vanilla slots and rendering both work in the approved local coordinates.
        // Only this screen's outer transform maps them to the actual GUI viewport.
        leftPos = topPos = 0;
        viewport = fit(width, height);
        menu.onFeedback(this::receiveFeedback);
    }

    @Override public void removed() {
        menu.onFeedback(null);
        super.removed();
    }

    private void receiveFeedback(AkaishiInscriptionTableMenu.Feedback action, int wordMask) {
        if (minecraft == null || minecraft.screen != this) return;
        feedbackVisual.begin(action, wordMask, Util.getMillis(), i -> {
            String ink = menu.selectedWordInk(i);
            return inkColor(ink.isEmpty() ? menu.selectedInk() : ink);
        });
        var sound = switch (action) {
            case WRITE -> AkaishiForbiddenSounds.INSCRIPTION_WRITE;
            case ERASE -> AkaishiForbiddenSounds.INSCRIPTION_ERASE;
            case CLEAR -> AkaishiForbiddenSounds.INSCRIPTION_CLEAR;
            case ENGRAVE -> AkaishiForbiddenSounds.INSCRIPTION_ENGRAVE;
            case REOPEN -> AkaishiForbiddenSounds.INSCRIPTION_REOPEN;
            case REJECT -> AkaishiForbiddenSounds.WORD_UI_REJECT;
        };
        com.example.akaishi.forbidden.forge.magic.sound.SpellSoundHandler.INSTANCE.playPlan(
                com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.ui(
                        sound.get(), action == AkaishiInscriptionTableMenu.Feedback.REJECT));
    }

    private void refresh() {
        inks = new ArrayList<>(menu.unlockedInks());
        words = new ArrayList<>(menu.unlockedWords());
        categoryWords = words.stream().filter(id -> {
            var w = ReworkWordCatalog.byId(id);
            return w != null && w.category() == CATEGORIES[wordCategory];
        }).toList();
        inkPage = Math.min(inkPage, pages(inks.size(), INKS_PER_PAGE) - 1);
        wordPage = Math.min(wordPage, pages(categoryWords.size(), WORDS_PER_PAGE) - 1);
        draftWords = java.util.stream.IntStream.range(0, 8).mapToObj(menu::selectedWord).toList();
        draftInks = java.util.stream.IntStream.range(0, 8).mapToObj(i -> draftWords.get(i).isEmpty() ? ""
                : menu.selectedWordInk(i).isEmpty() ? menu.selectedInk() : menu.selectedWordInk(i)).toList();
        var tokens = ReworkInscription.withTarget(draftWords, menu.targetWord());
        if (!tokens.equals(checkedTokens) || !draftInks.equals(checkedInks)) {
            draftIssues.clear();
            engraving = ReworkInscription.engraving(tokens, draftInks);
            checkedTokens = tokens;
            checkedInks = draftInks;
        }
        issue = engravingIssue();
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        refresh();
        hoverLines = List.of();
        renderBackground(g);
        int localX = (int) Math.floor(viewport.localX(mouseX));
        int localY = (int) Math.floor(viewport.localY(mouseY));
        g.flush();
        GuiGraphics containerGraphics = new NativeTextGraphics(minecraft, g, viewport.scale());
        containerGraphics.pose().pushPose();
        try {
            containerGraphics.pose().translate(viewport.x(), viewport.y(), 0);
            containerGraphics.pose().scale(viewport.scale(), viewport.scale(), 1);
            // Includes Slot items, hover, carried stack, quick crafting and snapback animation.
            // Geometry keeps its fit; every drawString overload (also native stack counts)
            // reaches NativeTextGraphics and retains whole, pixel-aligned font texels.
            super.render(containerGraphics, localX, localY, partialTick);
            containerGraphics.flush();
        } finally {
            containerGraphics.pose().popPose();
        }
        // Tooltips use the actual viewport and native font size, including on narrow screens.
        if (menu.getCarried().isEmpty() && !hoverLines.isEmpty()) {
            List<FormattedCharSequence> lines = new ArrayList<>();
            int wrap = Math.max(24, Math.min(300, width - 24));
            for (Component line : hoverLines) lines.addAll(font.split(line, wrap));
            g.renderTooltip(font, lines, mouseX, mouseY);
        } else {
            renderTooltip(g, mouseX, mouseY);
        }
    }

    @Override protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.blit(BACKGROUND, 0, 0, 0, 0, WIDTH, HEIGHT, WIDTH, HEIGHT);
        for (Slot slot : menu.slots) {
            int edge = slot.index == AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT ? 0xFF927451 : 0xFF39313F;
            GuiPrimitives.recessedSlot(g, slot.x, slot.y, 1, edge, 0xFF121019, 0xFF100D16, 0xFF55505A);
        }
        for (int i = 0; i < 8; i++) {
            int cx = ringX(i), cy = ringY(i);
            Rect r = ring(i);
            boolean open = i < menu.openSlotCount();
            boolean active = i == menu.tableSlot();
            if (active) {
                g.fill(r.x(), r.y(), r.x() + 6, r.y() + 1, GOLD);
                g.fill(r.x(), r.y(), r.x() + 1, r.y() + 6, GOLD);
                g.fill(r.x() + 15, r.y() + 20, r.x() + 21, r.y() + 21, GOLD);
                g.fill(r.x() + 20, r.y() + 15, r.x() + 21, r.y() + 21, GOLD);
            }
            if (!open) {
                g.fill(cx - 4, cy - 1, cx + 5, cy + 5, 0xFF66586A);
                g.renderOutline(cx - 3, cy - 5, 7, 7, 0xFF88748B);
            } else if (!draftWords.get(i).isEmpty()) {
                Component rune = MagicGlyphs.component(draftWords.get(i));
                g.drawString(font, rune.getVisualOrderText(), cx - font.width(rune) / (2f * viewport.scale()),
                        cy - 4f / viewport.scale(), inkColor(draftInks.get(i)), false);
            }
            if (r.contains(mouseX, mouseY)) {
                if (!draftWords.get(i).isEmpty()) {
                    List<Component> lines = new ArrayList<>(wordTooltip(draftWords.get(i), draftInks.get(i),
                            open ? null : key("ui.slot_locked", requiredSlotLevel(i))));
                    lines.add(key("ui.remove_hint").withStyle(ChatFormatting.GRAY));
                    hoverLines = lines;
                }
                else if (!open) hoverLines = List.of(key("ui.slot_locked", requiredSlotLevel(i)));
                else hoverLines = List.of(key("ui.slot_empty", i + 1));
            }
        }
        feedbackVisual.render(g, Util.getMillis());
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        text(g, key("ui.title"), 38, 15, 67, PALE);
        Component source = !(menu.inputCore().getItem() instanceof MagicCoreItem) ? key("ui.source_empty")
                : key("ui.source_" + MagicCoreItem.source(menu.inputCore()).id());
        text(g, source, 299, 16, 32, PALE);
        text(g, key("ui.tier", draftLevel()), 334, 16, 31, MUTED);
        if (new Rect(285, 10, 80, 20).contains(mouseX, mouseY))
            hoverLines = List.of(key("ui.source", source), key("ui.tier", draftLevel()));
        centered(g, key("brush_slot"), 34, 49, 32, MUTED);
        centered(g, key("ui.using_ink"), 34, 92, 32, MUTED);
        centered(g, inkName(menu.selectedInk()), 34, 105, 34, PALE);
        centered(g, key("ui.runes"), 178, 49, 40, MUTED);
        centered(g, Component.literal(draftWords.stream().filter(s -> !s.isEmpty()).count() + " / " + menu.openSlotCount()),
                178, 63, 43, PALE);
        for (int i = 0; i < 8; i++) g.fill(158 + i * 5, 78, 162 + i * 5, 80,
                i < draftWords.stream().filter(s -> !s.isEmpty()).count() ? 0xFFA97B5A : 0xFF473947);
        panel(g, CLEAR, 0xFF312731, 0xFF66536D);
        centered(g, key("ui.clear"), CLEAR.centerX(), CLEAR.y() + 4, CLEAR.width() - 4, PALE);
        if (CLEAR.contains(mouseX, mouseY)) hoverLines = List.of(key("ui.clear_hint"));
        drawTargets(g, mouseX, mouseY);
        drawBook(g, mouseX, mouseY);
        text(g, key("inventory"), 17, 151, 162, PALE);
        drawInks(g, mouseX, mouseY);
        drawOutput(g, mouseX, mouseY);
        feedbackVisual.renderButton(g, Util.getMillis());
        emptySlotHint(mouseX, mouseY, CORE_X, CORE_Y, 0, key("ui.core_hint"));
        emptySlotHint(mouseX, mouseY, BRUSH_X, BRUSH_Y, 1, key("brush_slot"));
        for (int i = 0; i < 4; i++) emptySlotHint(mouseX, mouseY, INK_X + i * INK_PITCH, INK_Y,
                AkaishiInscriptionTableBlockEntity.MAIN_INK_SLOT + i, key("ui.ink_input"));
        emptySlotHint(mouseX, mouseY, PRODUCT_X, PRODUCT_Y, AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT, key("ui.output_hint"));
    }

    private void drawTargets(GuiGraphics g, int mx, int my) {
        text(g, key("ui.aim"), 24, 129, 25, PALE);
        for (int i = 0; i < TARGET_NAMES.size(); i++) {
            Rect r = target(i);
            String id = AkaishiInscriptionTableMenu.TARGET_WORDS.get(i);
            Component reason = targetIssue(id);
            boolean selected = id.equals(menu.targetWord());
            panel(g, r, selected ? 0xFF66536D : 0xFF312731, selected ? 0xFFBB9EC8 : 0xFF463745);
            centered(g, key("ui.target_" + TARGET_NAMES.get(i)), r.centerX(), r.y() + 3, r.width() - 2,
                    reason == null ? PALE : MUTED);
            if (r.contains(mx, my)) {
                List<Component> lines = new ArrayList<>(List.of(key("target_" + TARGET_NAMES.get(i) + "_tip"), key("ui.target_free")));
                if (reason != null) lines.add(reason.copy().withStyle(ChatFormatting.RED));
                hoverLines = lines;
            }
        }
        text(g, key("ui.ninth"), 161, 129, 32, 0xFFE0C6E6);
    }

    private void drawBook(GuiGraphics g, int mx, int my) {
        text(g, key("ui.index"), 227, 43, 77, PAPER_TEXT);
        drawPager(g, WORD_PREVIOUS, WORD_NEXT, wordPage, pages(categoryWords.size(), WORDS_PER_PAGE), 0xFF654739);
        for (int i = 0; i < CATEGORIES.length; i++) {
            Rect r = category(i);
            String suffix = CATEGORIES[i].name().toLowerCase(Locale.ROOT);
            panel(g, r, i == wordCategory ? 0xFF785A4F : 0xFFBE9F7C, 0xFFA58267);
            centered(g, key("ui.cat_" + suffix), r.centerX(), r.y() + 3, r.width() - 2,
                    i == wordCategory ? 0xFFFFF0D3 : PAPER_TEXT);
            if (r.contains(mx, my)) hoverLines = List.of(key("word_role_" + suffix));
        }
        String described = menu.selectedWord(menu.tableSlot());
        for (int k = 0; k < WORDS_PER_PAGE; k++) {
            int index = wordPage * WORDS_PER_PAGE + k;
            if (index >= categoryWords.size()) break;
            String id = categoryWords.get(index);
            Rect r = word(k);
            Component reason = blockReason(id);
            boolean selected = id.equals(menu.selectedWord(menu.tableSlot()));
            panel(g, r, selected ? 0xFFEBC68E : reason == null ? 0xFFE2C9A8 : 0xFFC3AA90,
                    selected ? 0xFFA96341 : 0xFFA28269);
            Component rune = MagicGlyphs.component(id);
            g.drawString(font, rune, r.x() + 2, r.y() + 3, reason == null ? 0xFFA64D36 : 0xFF867261, false);
            text(g, key("ui.short." + id.substring(id.indexOf(':') + 1)), r.x() + 15, r.y() + 3, 12,
                    reason == null ? PAPER_TEXT : 0xFF614C41);
            if (r.contains(mx, my)) {
                described = id;
                hoverLines = wordTooltip(id, menu.selectedInk(), reason);
            }
        }
        if (categoryWords.isEmpty()) text(g, key("empty_words"), 227, 79, 128, PAPER_TEXT);
        if (!described.isEmpty()) {
            int hoveredRing = -1;
            for (int i = 0; i < 8; i++) if (ring(i).contains(mx, my)) hoveredRing = i;
            if (hoveredRing >= 0 && !draftWords.get(hoveredRing).isEmpty()) described = draftWords.get(hoveredRing);
            Component explanation = wordDescription(described);
            List<FormattedCharSequence> lines = font.split(explanation, textWidth(DESCRIPTION.width()));
            int lineCount = Math.min(2, (int) (DESCRIPTION.height() * viewport.scale()) / (font.lineHeight + 1));
            for (int i = 0; i < Math.min(lineCount, lines.size()); i++)
                g.drawString(font, lines.get(i), DESCRIPTION.x(),
                        DESCRIPTION.y() + i * (font.lineHeight + 1f) / viewport.scale(), PAPER_TEXT, false);
            if (DESCRIPTION.contains(mx, my)) hoverLines = wordTooltip(described, menu.selectedInk(), null);
        }
    }

    private void drawInks(GuiGraphics g, int mx, int my) {
        text(g, key("ui.inks"), 191, 153, 49, PALE);
        drawPager(g, INK_PREVIOUS, INK_NEXT, inkPage, pages(inks.size(), INKS_PER_PAGE), MUTED);
        for (int i = 0; i < INKS_PER_PAGE; i++) {
            int index = inkPage * INKS_PER_PAGE + i;
            if (index >= inks.size()) break;
            String id = inks.get(index);
            Rect r = ink(i);
            boolean selected = id.equals(menu.selectedInk());
            panel(g, r, selected ? 0xFF513444 : 0xFF302634, selected ? 0xFFB48764 : 0xFF403441);
            g.fill(r.x() + 1, r.y() + 2, r.x() + 2, r.y() + 11, inkColor(id));
            // Library icons are decorative 12px previews; the four material inputs stay native 16px slots.
            g.pose().pushPose();
            try {
                g.pose().translate(r.x() + 4, r.y(), 0);
                g.pose().scale(.75f, .75f, 1);
                g.renderItem(inkStack(id), 0, 0);
            } finally { g.pose().popPose(); }
            int stock = menu.inkStock(id);
            Component amount = shortStock(stock);
            // text() accepts fitted layout units; font.width() returns native font units.
            int amountWidth = (int) Math.ceil(Math.min(29, font.width(amount)) / viewport.scale());
            text(g, inkName(id), r.x() + 18, r.y() + 2, 70 - amountWidth - 3, PALE);
            text(g, amount, r.x() + r.width() - 4 - amountWidth, r.y() + 2, amountWidth, PALE);
            if (r.contains(mx, my)) {
                List<Component> lines = new ArrayList<>();
                lines.add(inkName(id));
                lines.add(key("ui.stock_exact", stock));
                lines.add(key("ui.ink_selection_hint").withStyle(ChatFormatting.GRAY));
                var ink = ReworkPartCatalog.requireInk(id);
                lines.add(key("ink_word_cost", decimal(ink.cost())));
                lines.add(key("ink_word_cooldown", decimal(ink.cooldown())));
                if ("xing".equals(ink.id()))
                    lines.add(Component.translatable("item.forbidden_hex.magic_core.plan_error.star_requires_san")
                            .withStyle(ChatFormatting.GOLD));
                hoverLines = lines;
            }
        }
        if (inks.isEmpty()) text(g, key("empty_inks"), 193, 169, 88, MUTED);
    }

    private void drawOutput(GuiGraphics g, int mx, int my) {
        text(g, key("ui.output"), 302, 153, 62, PALE);
        boolean editing = canContinueEditing();
        text(g, key(editing ? "ui.no_payment" : effectiveInks().isEmpty() ? "ui.cost_blank" : "ui.cost"),
                COST.x(), COST.y() + 2, COST.width(), PALE);
        panel(g, ENGRAVE, editing || issue == null ? GOLD : 0xFF866B50, 0xFFF6D38F);
        centered(g, key(editing ? "ui.continue" : "engrave"), ENGRAVE.centerX(), ENGRAVE.y() + 6, ENGRAVE.width() - 6, PAPER_TEXT);
        if (COST.contains(mx, my) || ENGRAVE.contains(mx, my)) {
            if (editing) {
                hoverLines = List.of(key("ui.continue_hint"));
                return;
            }
            List<Component> lines = new ArrayList<>();
            if (issue != null) lines.add(issue.copy().withStyle(ChatFormatting.RED));
            else lines.add(key("rework_ready"));
            if (engraving.issue() == null) {
                for (String id : effectiveInks()) lines.add(key("ui.ink_payment", inkName(id)));
                lines.add(key("ui.brush_payment"));
            }
            lines.add(key("ui.target_free").withStyle(ChatFormatting.GRAY));
            hoverLines = lines;
        }
    }

    private boolean canContinueEditing() {
        return menu.inputCore().isEmpty() && !menu.productCore().isEmpty()
                && AkaishiInscriptionTableBlockEntity.coreIssue(menu.productCore()) == null;
    }

    private Component blockReason(String id) {
        int slot = menu.tableSlot();
        if (slot < 0 || slot >= menu.openSlotCount()) return key("ui.slot_locked", requiredSlotLevel(slot));
        if (!ReworkInscription.known(id)) return key("fail.words");
        if (MagicInkTable.get(menu.selectedInk()) == null) return key("block_no_ink");
        if (!menu.unlockedInks().contains(menu.selectedInk())) return key("fail.ink_locked", inkName(menu.selectedInk()));
        if (!menu.inputCore().isEmpty()) {
            Component coreIssue = AkaishiInscriptionTableBlockEntity.coreIssue(menu.inputCore());
            if (coreIssue != null) return coreIssue;
        }
        List<String> candidate = new ArrayList<>(draftWords);
        candidate.set(slot, id);
        return draftIssue(ReworkInscription.withTarget(candidate, menu.targetWord()));
    }

    private Component draftIssue(List<String> tokens) {
        // A null result is a valid, cacheable draft. Inventory and player checks stay live.
        if (!draftIssues.containsKey(tokens)) draftIssues.put(List.copyOf(tokens), ReworkInscription.draftIssue(tokens));
        return draftIssues.get(tokens);
    }

    private Component targetIssue(String id) {
        // Clearing the override is always allowed by selectTargetWord, even for an invalid draft.
        if (id.isEmpty()) return null;
        if (!id.isEmpty() && !words.contains(id)) return key("fail.words");
        if (menu.inputCore().getItem() instanceof MagicCoreItem) {
            Component coreIssue = AkaishiInscriptionTableBlockEntity.coreIssue(menu.inputCore());
            if (coreIssue != null) return coreIssue;
        }
        return draftIssue(ReworkInscription.withTarget(draftWords, id));
    }

    private Component engravingIssue() {
        if (!menu.productCore().isEmpty()) return key("fail.product");
        Component coreIssue = AkaishiInscriptionTableBlockEntity.coreIssue(menu.inputCore());
        if (coreIssue != null) return coreIssue;
        ItemStack brush = menu.slots.get(AkaishiInscriptionTableBlockEntity.BRUSH_SLOT).getItem();
        if (!brush.is(AkaishiMagicItems.magicBrush.get())) return key("fail.brush");
        if (brush.getDamageValue() >= brush.getMaxDamage()) return key("fail.brush_broken");
        if (engraving.issue() != null) return engraving.issue();
        if (draftWords.stream().anyMatch(word -> !word.isEmpty() && !words.contains(word))) return key("fail.words");
        for (int i = menu.openSlotCount(); i < 8; i++) if (!draftWords.get(i).isEmpty()) return key("fail.level", draftLevel());
        for (String id : effectiveInks()) {
            if (!menu.unlockedInks().contains(id)) return key("fail.ink_locked", inkName(id));
            if (!ReworkPartCatalog.requireInk(id).supportsSource(MagicCoreItem.source(menu.inputCore()).id()))
                return Component.translatable("item.forbidden_hex.magic_core.plan_error.star_requires_san");
            if (menu.inkStock(id) < 1) return key("fail.ink_empty", inkName(id));
        }
        return null;
    }

    private Set<String> effectiveInks() {
        Set<String> result = new LinkedHashSet<>();
        for (String ink : engraving.slotInks()) if (!ink.isEmpty()) result.add(ink);
        return result;
    }

    private int draftLevel() {
        int count = (int) draftWords.stream().filter(w -> !w.isEmpty()).count();
        for (int level = 1; level <= 6; level++) if (CoreLayout.openSlotCount(level) >= count) return count == 0 ? 0 : level;
        return 6;
    }

    private static int requiredSlotLevel(int slot) {
        for (int level = 1; level <= 6; level++) if (CoreLayout.openSlotCount(level) > slot) return level;
        return 6;
    }

    private List<Component> wordTooltip(String id, String ink, Component reason) {
        var word = ReworkWordCatalog.byId(id);
        if (word == null) return List.of(key("fail.words"));
        List<Component> lines = new ArrayList<>();
        lines.add(MagicGlyphs.leading(id, wordName(id)));
        lines.add(key("word_role_" + word.category().name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.GRAY));
        lines.add(wordDescription(id));
        if (!ink.isEmpty()) lines.add(key("ring_ink", inkName(ink)).withStyle(ChatFormatting.GRAY));
        if (reason != null) lines.add(reason.copy().withStyle(ChatFormatting.RED));
        return lines;
    }

    private void emptySlotHint(int mx, int my, int x, int y, int index, Component hint) {
        if (menu.slots.get(index).getItem().isEmpty() && new Rect(x, y, 16, 16).contains(mx, my)) hoverLines = List.of(hint);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        refresh();
        double lx = viewport.localX(x), ly = viewport.localY(y);
        if (button == 1 && menu.getCarried().isEmpty()) {
            for (int i = 0; i < 8; i++) if (ring(i).contains(lx, ly)) {
                if (!draftWords.get(i).isEmpty()) click(AkaishiInscriptionTableMenu.BUTTON_REMOVE_BASE + i);
                return true;
            }
        }
        if (button == 0 && menu.getCarried().isEmpty()) {
            if (CLEAR.contains(lx, ly)) {
                click(AkaishiInscriptionTableMenu.BUTTON_CLEAR);
                return true;
            }
            for (int i = 0; i < 8; i++) if (ring(i).contains(lx, ly)) {
                if (i < menu.openSlotCount() && i != menu.tableSlot()) click(AkaishiInscriptionTableMenu.BUTTON_SLOT_BASE + i);
                return true;
            }
            for (int i = 0; i < TARGET_NAMES.size(); i++) if (target(i).contains(lx, ly)) {
                String id = AkaishiInscriptionTableMenu.TARGET_WORDS.get(i);
                if (targetIssue(id) == null && !id.equals(menu.targetWord())) click(AkaishiInscriptionTableMenu.BUTTON_TARGET_BASE + i);
                return true;
            }
            for (int i = 0; i < CATEGORIES.length; i++) if (category(i).contains(lx, ly)) {
                if (wordCategory != i || wordPage != 0) { wordCategory = i; wordPage = 0; playClick(); }
                return true;
            }
            if (WORD_PREVIOUS.contains(lx, ly)) { changeWordPage(-1); return true; }
            if (WORD_NEXT.contains(lx, ly)) { changeWordPage(1); return true; }
            if (INK_PREVIOUS.contains(lx, ly)) { changeInkPage(-1); return true; }
            if (INK_NEXT.contains(lx, ly)) { changeInkPage(1); return true; }
            for (int k = 0; k < WORDS_PER_PAGE; k++) if (word(k).contains(lx, ly)) {
                int index = wordPage * WORDS_PER_PAGE + k;
                if (index < categoryWords.size()) {
                    String id = categoryWords.get(index);
                    int slot = menu.tableSlot();
                    if (blockReason(id) != null) {
                        // Disabled choices already show their reason in the tooltip.
                        receiveFeedback(AkaishiInscriptionTableMenu.Feedback.REJECT, 1 << slot);
                    } else if (!id.equals(menu.selectedWord(slot)) || !menu.selectedInk().equals(menu.selectedWordInk(slot))) {
                        click(AkaishiInscriptionTableMenu.BUTTON_WORD_BASE + words.indexOf(id));
                    }
                }
                return true;
            }
            for (int i = 0; i < INKS_PER_PAGE; i++) if (ink(i).contains(lx, ly)) {
                int index = inkPage * INKS_PER_PAGE + i;
                if (index < inks.size() && !inks.get(index).equals(menu.selectedInk())) click(AkaishiInscriptionTableMenu.BUTTON_INK_BASE + index);
                return true;
            }
            if (ENGRAVE.contains(lx, ly)) {
                // Service revalidates research, inventory and costs, and reports the authoritative refusal.
                if (canContinueEditing()) click(AkaishiInscriptionTableMenu.BUTTON_CONTINUE);
                else if (menu.productCore().isEmpty()) click(AkaishiInscriptionTableMenu.BUTTON_ENGRAVE);
                return true;
            }
        }
        return super.mouseClicked(lx, ly, button);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        return super.mouseReleased(viewport.localX(x), viewport.localY(y), button);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return super.mouseDragged(viewport.localX(x), viewport.localY(y), button, dx / viewport.scale(), dy / viewport.scale());
    }

    @Override public boolean mouseScrolled(double x, double y, double delta) {
        refresh();
        double lx = viewport.localX(x), ly = viewport.localY(y);
        if (delta != 0 && BOOK.contains(lx, ly)) { changeWordPage(delta < 0 ? 1 : -1); return true; }
        if (delta != 0 && INK_LIBRARY.contains(lx, ly)) { changeInkPage(delta < 0 ? 1 : -1); return true; }
        return super.mouseScrolled(lx, ly, delta);
    }

    private void changeWordPage(int direction) {
        int next = Math.max(0, Math.min(pages(categoryWords.size(), WORDS_PER_PAGE) - 1, wordPage + direction));
        if (next != wordPage) { wordPage = next; playClick(); }
    }
    private void changeInkPage(int direction) {
        int next = Math.max(0, Math.min(pages(inks.size(), INKS_PER_PAGE) - 1, inkPage + direction));
        if (next != inkPage) { inkPage = next; playClick(); }
    }
    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        if (id >= AkaishiInscriptionTableMenu.BUTTON_SLOT_BASE || id >= AkaishiInscriptionTableMenu.BUTTON_INK_BASE
                && id < AkaishiInscriptionTableMenu.BUTTON_INK_BASE + 16) playClick();
    }
    private void playClick() {
        if (minecraft != null) {
            com.example.akaishi.forbidden.forge.magic.sound.SpellSoundHandler.INSTANCE.playPlan(
                    com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.ui(
                            SoundEvents.UI_BUTTON_CLICK.value(), 0.25f, false));
        }
    }

    private void text(GuiGraphics g, Component text, int x, int y, int maxWidth, int color) {
        g.drawString(font, GuiPrimitives.clip(font, text.getString(), textWidth(maxWidth)), x, y, color, false);
    }
    private void centered(GuiGraphics g, Component text, int cx, int y, int maxWidth, int color) {
        String clipped = GuiPrimitives.clip(font, text.getString(), textWidth(maxWidth));
        g.drawString(font, clipped, cx - font.width(clipped) / (2f * viewport.scale()), y, color, false);
    }
    private int textWidth(int localWidth) {
        return Math.max(0, (int) Math.floor(localWidth * viewport.scale()));
    }
    private void drawPager(GuiGraphics g, Rect previous, Rect next, int page, int pages, int color) {
        centered(g, Component.literal("<"), previous.centerX(), previous.y() + 1, previous.width(), page > 0 ? color : 0xFF897981);
        centered(g, Component.literal(">"), next.centerX(), next.y() + 1, next.width(), page + 1 < pages ? color : 0xFF897981);
        Component pageLabel = Component.literal(key("ui.page", page + 1, pages).getString().replace(" ", ""));
        centered(g, pageLabel, (previous.x() + previous.width() + next.x()) / 2,
                previous.y() + 1, next.x() - previous.x() - previous.width(), color);
    }
    private static void panel(GuiGraphics g, Rect r, int fill, int border) {
        g.fill(r.x(), r.y(), r.x() + r.width(), r.y() + r.height(), fill);
        g.renderOutline(r.x(), r.y(), r.width(), r.height(), border);
    }
    private static int pages(int count, int perPage) { return Math.max(1, (count + perPage - 1) / perPage); }
    private static int inkColor(String id) {
        MagicInkDef ink = MagicInkTable.get(id);
        return 0xFF000000 | (ink == null ? 0xC0A278 : ink.rgb());
    }
    private static ItemStack inkStack(String id) {
        var item = AkaishiMagicItems.ink(id);
        return item == null ? ItemStack.EMPTY : new ItemStack(item.get());
    }
    private static Component inkName(String id) { return id.isEmpty() ? key("ui.none") : key("ui.ink." + id); }
    private static Component wordName(String id) { return key("ui.word." + id.substring(id.indexOf(':') + 1)); }
    private static Component wordDescription(String id) { return key("ui.description." + id.substring(id.indexOf(':') + 1)); }
    private static Component shortStock(int amount) {
        if (amount >= 1_000_000) return key("ui.stock_m", String.format(Locale.ROOT, "%.1f", amount / 1_000_000d));
        if (amount >= 1_000) return key("ui.stock_k", String.format(Locale.ROOT, "%.1f", amount / 1_000d));
        return Component.literal(Integer.toString(amount));
    }
    private static String decimal(com.example.akaishi.forbidden.magic.rework.ExactValue value) {
        return String.format(Locale.ROOT, "%.2f", value.numerator().doubleValue()/value.denominator().doubleValue());
    }

    /** Screen-local graphics: geometry fits the window, glyphs stay at the native GUI font size.
     * Vanilla's String/Component/int-coordinate overloads delegate to these two float overloads;
     * this includes renderItemDecorations for slots, carried stacks and quick-craft counts.
     * Tooltips deliberately use the original GuiGraphics outside this fitted container.
     */
    private static final class NativeTextGraphics extends GuiGraphics {
        private final float fitScale;
        private final double pixelScale;

        NativeTextGraphics(Minecraft minecraft, GuiGraphics parent, float fitScale) {
            super(minecraft, parent.bufferSource());
            this.fitScale = fitScale;
            pixelScale = minecraft.getWindow().getGuiScale();
            pose().last().pose().set(parent.pose().last().pose());
            pose().last().normal().set(parent.pose().last().normal());
        }

        private void beginText(float x, float y) {
            pose().pushPose();
            pose().translate(x, y, 0);
            pose().scale(1f / fitScale, 1f / fitScale, 1);
            var matrix = pose().last().pose();
            matrix.m30((float) (Math.round(matrix.m30() * pixelScale) / pixelScale));
            matrix.m31((float) (Math.round(matrix.m31() * pixelScale) / pixelScale));
        }

        @Override public int drawString(Font font, String text, float x, float y, int color, boolean shadow) {
            if (text == null) return 0;
            beginText(x, y);
            try {
                return Math.round(x + super.drawString(font, text, 0f, 0f, color, shadow) / fitScale);
            } finally { pose().popPose(); }
        }

        @Override public int drawString(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
            beginText(x, y);
            try {
                return Math.round(x + super.drawString(font, text, 0f, 0f, color, shadow) / fitScale);
            } finally { pose().popPose(); }
        }
    }

    private static net.minecraft.network.chat.MutableComponent key(String suffix, Object... args) {
        return Component.translatable("gui.forbidden_hex.inscription." + suffix, args);
    }
}
