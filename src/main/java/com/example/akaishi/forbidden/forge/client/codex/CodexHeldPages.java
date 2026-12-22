package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.codex.CodexLineBreak;
import com.example.akaishi.forbidden.forge.CodexMaterials;
import com.example.akaishi.forbidden.magic.ClientMagicData;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldIndex.Entry;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldIndex.State;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldNav.Level;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldNav.View;
import com.example.akaishi.forbidden.visual.api.client.art.VectorArtAsset;
import com.example.akaishi.forbidden.visual.api.client.art.VectorArtAssets;
import com.example.akaishi.forbidden.visual.api.client.text.VectorFont;
import net.minecraft.ChatFormatting;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 手持秘典书页排版：五册、小类、篇目与正文各自的左右页。
 *
 * <ul>
 * <li><b>册目录</b>（{@link Level#VOLUMES}）：左 = 扉页，右 = 五册目录 + 选框；</li>
 * <li><b>篇目录</b>（{@link Level#ENTRIES}）：左 = 册首与导言，右 = 本册篇目 + 选框 + 选中篇的提示 / 线索；</li>
 * <li><b>正文</b>（{@link Level#BODY}）：按页自动分页，跨页 {@code p} 的左页 = 第 {@code 2p} 页、右页 = 第 {@code 2p+1} 页。</li>
 * </ul>
 *
 * <p><b>画布</b>：每页 {@value #W}×{@value #H} 个字体单位（原版字体行高 9），由 {@link CodexHeldBookRenderer} 贴到纸面上；
 * 56×96 → 80×136、正文字号 0.6：书上同样位置的字缩小约 1.43 倍，一页约 200+ 个汉字（用户 2026-11-27：字缩一些）。
 * 全部文字取语言文件；放不下时整段缩小，不截断。
 *
 * <p><b>选框</b>：半透明墨紫色块，画在画布上（与字同一矩阵，锚定在纸面），缓慢呼吸，在行间滑动。
 * 未解锁 / 隐藏篇用 {@link CodexHeldInk} 的未知字迹代替标题。
 */
final class CodexHeldPages {

    static final float W = 80;
    static final float H = 136;

    private static final String KEY = "gui.forbidden_hex.codex.held.";
    /**
     * 书中文字一律黑色加粗（用户 2026-11-27 22:12：没有特殊要求的文字均用黑色加粗）：标题、副标题、计数、提示、页脚、页码
     * 都用 INK，层级只靠字号区分；{@link Page#center} / {@link Page#wrap} / {@link Page#fit} 自动加粗
     */
    static final int INK = 0xFF000000;
    /** 未解锁 / 领悟不足的未知字迹：墨紫灰，透明度由 {@link CodexHeldInk.Depth} 给（特殊要求：与可读文字区分） */
    private static final int BLUR_INK = 0x3F2A4A;
    /** 金色只留给装饰（◆、— ◆ —），不用于文字 */
    private static final int GOLD = 0xFF8A6A2A;
    /** 正文字号（默认 0.6，复核可临时改）与行距（画布单位）；页脚 y；正文下沿 */
    private static float body = 0.6f;
    private static final float STEP = 6.5f;
    static final float FOOT = H - 8;
    private static final float BOTTOM = FOOT - 5;
    private static final float MARGIN = 6;
    /** 正文首页（带篇名）与其余页的起始 y */
    private static final float FIRST_Y = 30;
    private static final float TOP_Y = 8;
    private static final float VECTOR_EM = 8f;

    private enum LineKind { TEXT, GAP, PLATE, INLINE_ART, RESERVED }

    private record BodyKey(ResourceLocation node, int stage, int visibleStages) {}
    private record BodyLine(LineKind kind, FormattedCharSequence text, boolean obscure, boolean story, int stage,
                            int paragraph, ResourceLocation link, ResourceLocation artId, String artCaption,
                            float artHeight) {
        private static final BodyLine GAP = new BodyLine(LineKind.GAP, FormattedCharSequence.EMPTY, false, false, 0, -1,
                null, null, "", 0f);
        private static final BodyLine RESERVED = new BodyLine(LineKind.RESERVED, FormattedCharSequence.EMPTY, false, false,
                0, -1, null, null, "", 0f);

        static BodyLine text(FormattedCharSequence text, boolean obscure, boolean story, int stage, int paragraph,
                             ResourceLocation link) {
            return new BodyLine(LineKind.TEXT, text, obscure, story, stage, paragraph, link, null, "", 0f);
        }

        static BodyLine plate(ResourceLocation artId, String caption, boolean obscure, boolean story, int stage,
                              int paragraph) {
            return new BodyLine(LineKind.PLATE, FormattedCharSequence.EMPTY, obscure, story, stage, paragraph, null,
                    artId, caption == null ? "" : caption, 0f);
        }

        static BodyLine inlineArt(ResourceLocation artId, float height, boolean obscure, boolean story, int stage,
                                  int paragraph) {
            return new BodyLine(LineKind.INLINE_ART, FormattedCharSequence.EMPTY, obscure, story, stage, paragraph, null,
                    artId, "", height);
        }
    }
    private static final Map<BodyKey, List<BodyLine>> LINES = new HashMap<>();
    private static final Map<BodyKey, List<ItemStack>> APPENDICES = new HashMap<>();
    private static int lineMagicLevel;
    private static long lineIdentityRevision;
    private static Language lineLanguage;

    static void clearBodyCache() {
        LINES.clear();
        APPENDICES.clear();
    }

    private CodexHeldPages() {
    }

    /** 正文类文字加粗（原版粗体：字形右移 1 像素重绘，字宽 +1；折行按粗体宽度算） */
    private static Component bold(Component text) {
        return text.copy().withStyle(ChatFormatting.BOLD);
    }

    /** 秘典译文为单一粗体样式，断点按原版字体字宽计算，最后仍交给原版处理视觉顺序。 */
    private static List<FormattedCharSequence> split(Font font, Component text, float width, float scale) {
        String plain = text.getString();
        int lineWidth = (int) (width / scale);
        if (plain.indexOf('§') >= 0) {
            return font.split(text, lineWidth);
        }

        boolean eastAsian = CodexLineBreak.appliesTo(plain);
        Style style = text.getStyle();
        StringSplitter splitter = font.getSplitter();
        float hangingWidth = (width + MARGIN - 1) / scale;
        List<FormattedText> lines = new ArrayList<>();
        for (String paragraph : plain.split("\\n", -1)) {
            if (paragraph.isEmpty()) {
                lines.add(FormattedText.EMPTY);
                continue;
            }
            String remaining = paragraph;
            while (!remaining.isEmpty()) {
                String line = remaining;
                int cut = eastAsian ? splitter.plainIndexAtWidth(line, lineWidth, style)
                        : splitter.findLineBreak(line, lineWidth, style);
                if (cut == 0) cut = line.offsetByCodePoints(0, 1);
                cut = CodexLineBreak.adjustBreak(line, cut, end ->
                        splitter.stringWidth(FormattedText.of(line.substring(0, end), style)) <= hangingWidth);
                lines.add(FormattedText.of(line.substring(0, cut), style));
                remaining = line.substring(CodexLineBreak.skipSpaces(line, cut));
            }
        }
        return Language.getInstance().getVisualOrder(lines);
    }

    /** 只供开发期实机复核：临时改正文字号（同一局里对比 0.60 / 0.55），并清折行缓存 */
    static void reviewBodyScale(float scale) {
        body = scale;
        clearBodyCache();
    }

    /**
     * 一面要画的内容：{@code view} 摊开的位置，{@code left} 左页 / 右页，{@code row} 选框所在行（滑动中可带小数），
     * {@code pulse} 选框呼吸 0–1（翻页纸上的旧内容为 0）
     */
    record Face(View view, boolean left, float row, float pulse) {
    }

    /**
     * 一页的绘制上下文：{@code base} 已把画布原点放到页面左上角、1 单位 = 1 字体像素；{@code vector} 为本帧的矢量字
     * 记录（null = 矢量绘制暂不可用）
     */
    record Page(Font font, MultiBufferSource buffers, Matrix4f base, int light, Matrix4f tip, float foldU,
            boolean tipAbove, boolean innerVisible, boolean tipVisible, CodexHeldVectorText.Frame vector) {

        /** 普通平页：整页一个矩阵 */
        Page(Font font, MultiBufferSource buffers, Matrix4f base, int light, CodexHeldVectorText.Frame vector) {
            this(font, buffers, base, light, null, 0, false, true, false, vector);
        }

        /** 居中写一行（加粗）；放不下时自动缩小 */
        void center(Component text, float y, float scale, int color) {
            Component t = bold(text);
            float s = Math.min(scale, (W - 4) / Math.max(1, font.width(t)));
            line(t.getVisualOrderText(), (W - font.width(t) * s) / 2, y, s, color);
        }

        /**
         * 按宽度折行写到 {@code bottom} 之上，返回下一行的 y；行数放不下时整段按比例缩小字号与行距（最小 0.4）
         */
        float wrap(Component text, float x, float y, float width, float bottom, float scale, float step, int color,
                boolean centered) {
            text = bold(text);
            float s = scale;
            List<FormattedCharSequence> lines = split(font, text, width, s);
            while (s > 0.4f && y + lines.size() * step * (s / scale) > bottom) {
                s -= 0.05f;
                lines = split(font, text, width, s);
            }
            float st = step * (s / scale);
            for (FormattedCharSequence seq : lines) {
                float lx = centered ? (W - font.width(seq) * s) / 2 : x;
                line(seq, lx, y, s, color);
                y += st;
            }
            return y;
        }

        /**
         * 居中写一句短文（副标题等），返回下一行的 y：太宽时先整句缩到 {@code minScale}；仍放不下才折行，
         * 且按总宽均分各行，不会让最后一个字单独掉到下一行
         */
        float fit(Component text, float y, float bottom, float scale, float minScale, float step, int color) {
            text = bold(text);
            float full = Math.max(1, font.width(text));
            float s = Math.min(scale, (W - 4) / full);
            if (s >= minScale) {
                line(text.getVisualOrderText(), (W - full * s) / 2, y, s, color);
                return y + step * (s / scale);
            }
            float room = (W - 8) / minScale;
            int rows = (int) Math.ceil(full / room);
            float target = Math.min(room, full / rows + font.width("字"));
            float st = step * (minScale / scale);
            for (FormattedCharSequence seq : split(font, text, target * minScale, minScale)) {
                if (y + st > bottom + st * 0.5f) {
                    break;
                }
                line(seq, (W - font.width(seq) * minScale) / 2, y, minScale, color);
                y += st;
            }
            return y;
        }

        void line(FormattedCharSequence seq, float x, float y, float scale, int color) {
            if (vector == null) {
                return;
            }
            float[] cursor = {x};
            seq.accept((index, style, codepoint) -> {
                FormattedCharSequence glyph = FormattedCharSequence.codepoint(codepoint, style);
                float w = font.width(glyph) * scale;
                Matrix4f on = segment(cursor[0] + w / 2);
                if (on != null && !Character.isWhitespace(codepoint) && !Character.isSpaceChar(codepoint)
                        && Character.getType(codepoint) != Character.FORMAT) {
                    vector.cell(on, codepoint, cursor[0], y, w, VECTOR_EM * scale, color);
                }
                cursor[0] += w;
                return true;
            });
        }

        float width(Component text, float scale) {
            return font.width(text) * scale;
        }

        /**
         * 记一个变形的矢量字形（未知字迹用）：字格左上 ({@code x}, {@code y})、宽 {@code cell}，绕字形中心转
         * {@code angle} 弧度、横向压到 {@code squeeze}（不镜像），按 {@code blur}（em）模糊。本帧没有矢量字或字体
         * 缺字时返回 false
         */
        boolean glyph(int codepoint, float x, float y, float cell, float scale, float angle, float squeeze,
                int argb, float blur) {
            if (vector == null) {
                return false;
            }
            VectorFont font = vector.font();
            VectorFont.Glyph g = font.glyph(codepoint);
            if (g == null) {
                return false;
            }
            float size = VECTOR_EM * scale;
            float unit = size / font.em();
            float top = y;
            float pen = x + (cell - g.advance() * unit) / 2;
            float cx = pen + (g.minX() + g.maxX()) / 2 * unit;
            float cy = top + (font.ascent() - (g.minY() + g.maxY()) / 2) * unit;
            Matrix4f on = segment(cx);
            if (on == null) {
                return true;
            }
            Matrix4f m = new Matrix4f(on).translate(cx, cy, 0).rotateZ(angle).scale(squeeze, 1, 1)
                    .translate(-cx, -cy, 0);
            return vector.cell(m, codepoint, x, top, cell, size, argb, blur);
        }

        void item(ItemStack stack, float x, float y, float size) {
            if (vector == null || stack.isEmpty()) {
                return;
            }
            float left = x - size / 2, top = y - size / 2;
            float unit = size / CodexPageIcons.SIZE;
            var runs = CodexPageIcons.illustration(stack);
            if (runs.isEmpty()) {
                String name = CodexIdentification.name(stack).getString().strip();
                int cp = name.isEmpty() ? '?' : name.codePointAt(0);
                var on = segment(x);
                if (on != null) vector.cell(on, cp, left, top, size, size, INK);
                return;
            }
            for (var run : runs) {
                float x0 = left + run.x() * unit, x1 = left + run.end() * unit;
                float y0 = top + run.y() * unit;
                colorRun(x0, x1, y0, y0 + unit, unit, run.color());
            }
        }

        private void colorRun(float x0, float x1, float y0, float y1, float unit, int color) {
            if (tip != null && x0 < foldU && x1 > foldU) {
                colorRun(x0, foldU, y0, y1, unit, color);
                x0 = foldU;
            }
            Matrix4f on = segment((x0 + x1) / 2);
            if (on != null) vector.colorRun(on, x0, y0, x1, y1, unit, color);
        }

        void recipeSlot(ItemStack stack, float x, float y, float slotSize, float itemSize) {
            item(stack, x, y, itemSize);
            if (vector != null && tip == null && !stack.isEmpty()) {
                vector.hoverSlot(base, stack, x, y, slotSize / 2);
            }
        }

        private Matrix4f segment(float x) {
            if (tip != null && (x > foldU) == tipAbove) {
                return tipVisible ? tip : null;
            }
            return innerVisible ? base : null;
        }

        /** Clip each side of a slanted mark to its own matrix at the animated paper fold. */
        void stroke(float x0, float y0, float x1, float y1, float width, int color) {
            if (vector == null) return;
            if (tip != null && Math.min(x0, x1) < foldU && Math.max(x0, x1) > foldU) {
                float yFold = y0 + (y1 - y0) * (foldU - x0) / (x1 - x0);
                stroke(x0, y0, foldU, yFold, width, color);
                x0 = foldU;
                y0 = yFold;
            }
            Matrix4f on = segment((x0 + x1) / 2);
            if (on == null) return;
            float dx = x1 - x0, dy = y1 - y0;
            float length = (float) Math.hypot(dx, dy);
            if (length == 0) return;
            Matrix4f along = new Matrix4f(on).translate(x0, y0, 0).rotateZ((float) Math.atan2(dy, dx));
            vector.colorRun(along, 0, -width / 2, length, width / 2, 2f, color);
        }

        /** Selection and slot outlines share the vector layer with their labels. */
        void box(float x0, float y0, float x1, float y1, int argb) {
            if (vector == null) return;
            if (tip != null && x0 < foldU && x1 > foldU) {
                box(x0, y0, foldU, y1, argb);
                x0 = foldU;
            }
            Matrix4f on = segment((x0 + x1) / 2);
            if (on != null) vector.rect(on, x0, y0, x1, y1, argb);
        }

        /** Dedicated vector art placement (aspect-preserving, auto-split across the 3D turning-page fold). */
        void art(ResourceLocation id, float x, float y, float width, float height, int tintArgb, float extraBlur) {
            if (vector == null || id == null || width <= 0 || height <= 0) return;
            VectorArtAsset asset = VectorArtAssets.get(id);
            if (asset == null) return;
            float aspect = asset.aspect();
            float drawW = Math.min(width, height * aspect);
            float drawH = drawW / aspect;
            float left = x + (width - drawW) * 0.5f;
            float top = y + (height - drawH) * 0.5f;
            drawArtMapped(id, left, top, left + drawW, top + drawH,
                    0f, 0f, asset.viewWidth(), asset.viewHeight(), tintArgb, extraBlur);
        }

        private void drawArtMapped(ResourceLocation id, float x0, float y0, float x1, float y1,
                                   float u0, float v0, float u1, float v1, int tintArgb, float extraBlur) {
            if (tip != null && x0 < foldU && x1 > foldU) {
                float t = (foldU - x0) / (x1 - x0);
                float uFold = u0 + (u1 - u0) * t;
                drawArtMapped(id, x0, y0, foldU, y1, u0, v0, uFold, v1, tintArgb, extraBlur);
                x0 = foldU;
                u0 = uFold;
            }
            Matrix4f on = segment((x0 + x1) * 0.5f);
            if (on != null) {
                vector.art(on, id, x0, y0, x1, y1, u0, v0, u1, v1, tintArgb, extraBlur);
            }
        }
    }

    // ===== 分发 =====

    /** 画一面 */
    static void draw(Page p, Face f, String owner) {
        View v = f.view();
        if (p.vector() == null) return;
        CodexPaperArt.draw(p, f);
        if (v.level() == Level.VOLUMES && Minecraft.getInstance().screen instanceof CodexReadingScreen list) {
            list.draw(p, f.left());
            return;
        }
        switch (v.level()) {
            case VOLUMES -> {
                if (f.left()) {
                    title(p, owner);
                } else {
                    volumes(p, f);
                }
            }
            case ENTRIES -> {
                if (f.left()) {
                    volumeHead(p, v);
                } else {
                    entries(p, f);
                }
            }
            case SECTIONS -> {
                if (f.left()) volumeHead(p, v);
                else CodexHeldDirectoryPages.drawSections(p, f, CodexHeldIndex::unread);
            }
            case BODY -> body(p, v, 2 * v.page() + (f.left() ? 0 : 1));
            case SPECIMEN -> specimen(p, CodexIdentification.specimen(v.material()), v, f.left());
        }
        if (!f.left() && (v.level() == Level.BODY || v.level() == Level.SPECIMEN)) {
            CodexReadingScreen.drawBookmark(p, v);
        }
    }

    private static void specimen(Page page, ItemStack stack, View view, boolean left) {
        if (stack.isEmpty()) return;
        String key = "gui.forbidden_hex.codex.identification.";
        var article = CodexIdentification.article(stack);
        boolean known = article != null && CodexIdentification.identified(stack);
        if (left) {
            page.fit(Component.translatable(key + "notes"), 9, 21, 0.85f, 0.60f, 8, INK);
            page.item(stack, W / 2, known ? 40 : 61, 30);
            page.fit(CodexIdentification.name(stack), known ? 59 : 92, known ? 75 : 119, 0.8f, 0.55f, 7, INK);
            if (known) {
                page.center(Component.translatable(key + "story_heading"), 81, 0.6f, INK);
                page.wrap(Component.translatable(article.storyKey()), MARGIN, 93, W - 2 * MARGIN,
                        BOTTOM, body, STEP, INK, false);
            }
            return;
        }
        page.wrap(CodexIdentification.specimenNotes(stack), MARGIN, known ? 15 : 34, W - 2 * MARGIN,
                known ? 99 : BOTTOM, 0.70f, 8, INK, false);
        if (!known) return;
        var producer = CodexHeldReferencePages.producer(stack);
        String label = producer == null ? "sealed_link" : producer.source() ? "source_link" : "recipe_link";
        page.center(Component.translatable(key + label), 114, 0.64f, INK);
        if (producer != null) {
            page.stroke(10, 123, W - 10, 123, 0.55f, INK);
            if (page.tip() == null && page.vector() != null) {
                page.vector().hoverProducer(page.base(), stack, view, MARGIN, 107, W - MARGIN, 126);
            }
        }
    }

    // ===== 册目录 =====

    private static void title(Page p, String owner) {
        p.center(Component.literal("◆"), 8, 0.8f, GOLD);
        p.center(Component.translatable(KEY + "title"), 18, 1.6f, INK);
        float y = p.fit(Component.translatable(KEY + "subtitle"), 38, 58, 0.7f, 0.5f, 8, INK);
        rule(p, Math.max(y + 2, 58));
        p.wrap(Component.translatable(KEY + "warning"), MARGIN, 70, W - 2 * MARGIN, 108, body, STEP, INK, true);
        p.center(Component.translatable(KEY + "owner", owner), 112, 0.6f, INK);
        p.center(Component.translatable(KEY + "nav.volumes"), FOOT, 0.45f, INK);
    }

    private static void volumes(Page p, Face f) {
        CodexHeldDirectoryPages.drawVolumes(p, f, CodexHeldIndex::unread);
    }

    // ===== 篇目录 =====

    private static void volumeHead(Page p, View view) {
        int volume = view.volume();
        String id = CodexHeldIndex.VOLUMES[volume];
        p.center(bold(Component.translatable(KEY + "volume_ordinal", Component.translatable(KEY + "numeral." + (volume + 1)))),
                8, 0.85f, INK);
        p.center(Component.translatable("codex.forbidden_hex.family." + id), 20, 1.6f, INK);
        rule(p, 40);
        p.wrap(Component.translatable(KEY + "volume." + id), MARGIN, 52, W - 2 * MARGIN, 87, body, STEP, INK, false);
        if (view.level() == Level.ENTRIES) {
            p.fit(CodexSections.at(volume, view.entry()).name(), 88, 100, 0.72f, 0.5f, 7, INK);
            p.wrap(CodexHeldIndex.entry(volume, view.entry()).hint(),
                    MARGIN, 103, W - 2 * MARGIN, BOTTOM, 0.5f, 5.5f, INK, true);
        }
        p.center(Component.translatable(KEY + (view.level() == Level.SECTIONS ? "nav.sections" : "nav.entries")), FOOT, 0.45f, INK);
    }

    private static void entries(Page p, Face f) {
        CodexHeldDirectoryPages.drawEntries(p, f, CodexHeldIndex::unread, CodexGuideReferences::visible);
    }

    // ===== 正文 =====

    /** 当前篇正文占几张跨页（导航判断 "读完" 用）；不在正文时为 1 */
    static int bodySpreads(View v) {
        if (v.level() != Level.BODY) {
            return 1;
        }
        Entry entry = CodexHeldIndex.entry(v.volume(), v.entry());
        return textSpreads(entry) + (CodexSourceAltarPage.applies(entry) ? 1 : 0)
                + CodexHeldReferencePages.count(entry);
    }

    static int textSpreads(Entry entry) {
        return proseSpreads(entry) + appendices(entry).size();
    }

    static List<ItemStack> appendices(Entry entry) {
        BodyKey key = new BodyKey(entry.node().id(), entry.progress().stage(), entry.progress().visibleStages());
        var source = CodexHeldIndex.locate(CodexGuideReferences.id(
                com.example.akaishi.forbidden.codex.CodexTopics.source(entry.node().id().getPath())));
        var original = source == null ? entry : CodexHeldIndex.entry(source.volume(), source.entry());
        return APPENDICES.computeIfAbsent(key, ignored -> original.node().pages().stream()
                .filter(section -> section.suffix().startsWith("appendix.") && section.stageIndex() <= original.progress().stage())
                .map(section -> CodexMaterials.appendixItem(section.suffix()))
                .filter(material -> CodexTopicReferences.appendixOwner(original.node().id(), material).equals(entry.node().id()))
                .filter(CodexHeldIndex::knowsMaterial)
                .map(CodexIdentification::specimen)
                .filter(stack -> !stack.isEmpty()).toList());
    }

    static int proseSpreads(Entry entry) {
        int lines = bodyLines(Minecraft.getInstance().font, entry).size();
        int first = firstCapacity();
        int pages = lines <= first ? 1 : 1 + (int) Math.ceil((lines - first) / (double) restCapacity());
        return Math.max(1, (pages + 1) / 2);
    }

    static boolean readableProseSpread(Entry entry, int spread) {
        if (!entry.state().readable() || spread < 0 || spread >= proseSpreads(entry)) return false;
        if (entry.state() == State.KNOWN) return true;
        var lines = bodyLines(Minecraft.getInstance().font, entry);
        int clear = clearLines(entry, lines.size());
        int first = firstCapacity();
        int rest = restCapacity();
        int from = spread == 0 ? 0 : first + (spread * 2 - 1) * rest;
        int to = Math.min(lines.size(), first + (spread * 2 + 1) * rest);
        for (int i = from; i < to; i++) {
            BodyLine line = lines.get(i);
            if ((line.kind() == LineKind.TEXT || line.kind() == LineKind.PLATE || line.kind() == LineKind.INLINE_ART)
                    && !line.obscure() && (i < clear || line.story())) return true;
        }
        return false;
    }

    private static int clearLines(Entry entry, int count) {
        return entry.state() == State.KNOWN || !CodexGuideText.stages(entry.node().id()).isEmpty()
                ? count : (int) Math.floor(count * entry.progress().understood());
    }

    static int spread(Entry entry, int stage, int paragraph) {
        if (!entry.canReadStage(stage)) return -1;
        var lines = bodyLines(Minecraft.getInstance().font, entry);
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            if (line.stage() == stage && (paragraph < 0 || line.paragraph() == paragraph) && !line.obscure()) {
                return i < firstCapacity() ? 0 : (1 + (i - firstCapacity()) / restCapacity()) / 2;
            }
        }
        return -1;
    }

    private static int firstCapacity() {
        return (int) ((BOTTOM - FIRST_Y) / STEP);
    }

    private static int restCapacity() {
        return (int) ((BOTTOM - TOP_Y) / STEP);
    }

    private static List<BodyLine> bodyLines(Font font, Entry e) {
        if (!e.state().readable()) {
            return List.of();
        }
        Language language = Language.getInstance();
        int magicLevel = ClientMagicData.snapshot().level();
        long identityRevision = CodexIdentification.revision();
        if (lineLanguage != language || lineMagicLevel != magicLevel || lineIdentityRevision != identityRevision) {
            lineIdentityRevision = identityRevision;
            clearBodyCache();
            lineLanguage = language;
            lineMagicLevel = magicLevel;
        }
        BodyKey key = new BodyKey(e.node().id(), e.progress().stage(), e.progress().visibleStages());
        return LINES.computeIfAbsent(key, ignored -> layoutBody(font, e));
    }

    private static List<BodyLine> layoutBody(Font font, Entry entry) {
        var stages = CodexGuideText.stages(entry.node().id());
        List<BodyLine> lines = new ArrayList<>();
        if (!stages.isEmpty()) {
            int visible = Math.min(entry.progress().visibleStages(), stages.size());
            for (int stage = 0; stage < Math.max(1, visible); stage++) {
                var paragraphs = stages.get(stage);
                for (int paragraph = 0; paragraph < paragraphs.size(); paragraph++) {
                    var text = paragraphs.get(paragraph);
                    boolean story = stage == 0 && paragraph == 0;
                    ResourceLocation plateArt = text.plateArt();
                    if (visible == 0 && !story && plateArt == null) continue;
                    if (text.condition().equals("link")) continue;
                    var visibility = text.visibility();
                    if (visibility == CodexGuideText.Visibility.HIDDEN) continue;
                    boolean obscure = visibility == CodexGuideText.Visibility.OBSCURED || (visible == 0 && !story);
                    if (plateArt != null) {
                        appendPlate(lines, plateArt, text.text(), obscure, stage == 0 && visible > 0, stage + 1, paragraph);
                    } else if (text.inlineArt() != null) {
                        appendInlineArt(lines, text.inlineArt(), text.inlineArtHeight(), obscure, story, stage + 1, paragraph);
                    } else {
                        appendParagraph(font, lines, text.text(), obscure, story, stage + 1, paragraph, text.link());
                    }
                }
            }
            // Keep related reading after the available instructions, so links do not split consecutive steps.
            for (int stage = 0; stage < visible; stage++) {
                var paragraphs = stages.get(stage);
                for (int paragraph = 0; paragraph < paragraphs.size(); paragraph++) {
                    var text = paragraphs.get(paragraph);
                    if (!text.condition().equals("link")) continue;
                    var visibility = text.visibility();
                    if (visibility == CodexGuideText.Visibility.HIDDEN) continue;
                    appendParagraph(font, lines, text.text(), visibility == CodexGuideText.Visibility.OBSCURED,
                            false, stage + 1, paragraph, text.link());
                }
            }
        }
        for (var section : entry.node().pages()) {
            if (!stages.isEmpty() || section.suffix().startsWith("appendix.")) continue;
            if (section.stageIndex() > entry.progress().stage()) continue;
            String paragraph = Component.translatable(entry.node().pageKey(section)).getString();
            appendParagraph(font, lines, paragraph, false, false, section.stageIndex(), -1, null);
        }
        return List.copyOf(lines);
    }

    private static void appendParagraph(Font font, List<BodyLine> lines, String text, boolean obscure, boolean story,
                                        int stage, int paragraph, ResourceLocation link) {
        if (link != null) {
            var target = com.example.akaishi.forbidden.codex.CodexTable.get(link);
            if (target == null) return;
            text = "→ " + (text.isBlank() ? Component.translatable(target.nameKey()).getString() : text);
        }
        List<FormattedCharSequence> wrapped = split(font, bold(Component.literal(text)), W - 2 * MARGIN, body);
        if (!lines.isEmpty()) {
            int available = remainingLines(lines.size());
            int heading = text.indexOf('\n');
            int opening = heading < 0 ? 1 : split(font, bold(Component.literal(text.substring(0, heading))),
                    W - 2 * MARGIN, body).size() + 1;
            if (text.startsWith("思索") || text.startsWith("A thought")) {
                opening = Math.min(wrapped.size(), restCapacity() - 1);
            }
            if (available <= Math.min(opening, wrapped.size())) {
                for (int i = 0; i < available; i++) lines.add(BodyLine.GAP);
            } else if (available < restCapacity() || lines.size() < firstCapacity()) {
                lines.add(BodyLine.GAP);
            }
        }
        for (var line : wrapped) lines.add(BodyLine.text(line, obscure, story, stage, paragraph, link));
    }

    private static void appendPlate(List<BodyLine> lines, ResourceLocation artId, String caption, boolean obscure,
                                    boolean story, int stage, int paragraph) {
        if (!lines.isEmpty() && !atPageBoundary(lines.size())) {
            int pad = remainingLines(lines.size());
            for (int i = 0; i < pad; i++) lines.add(BodyLine.GAP);
        }
        int capacity = lines.isEmpty() ? firstCapacity() : restCapacity();
        lines.add(BodyLine.plate(artId, caption, obscure, story, stage, paragraph));
        for (int i = 1; i < capacity; i++) lines.add(BodyLine.RESERVED);
    }

    private static void appendInlineArt(List<BodyLine> lines, ResourceLocation artId, float height, boolean obscure,
                                        boolean story, int stage, int paragraph) {
        int rows = Math.max(2, (int) Math.ceil(height / STEP));
        int available = remainingLines(lines.size());
        if (!lines.isEmpty() && !atPageBoundary(lines.size())) {
            if (available < rows) {
                for (int i = 0; i < available; i++) lines.add(BodyLine.GAP);
            } else {
                lines.add(BodyLine.GAP);
                available--;
                if (available < rows) {
                    for (int i = 0; i < available; i++) lines.add(BodyLine.GAP);
                }
            }
        }
        int capacity = lines.size() < firstCapacity() ? firstCapacity() : restCapacity();
        int fitRows = Math.min(rows, capacity);
        lines.add(BodyLine.inlineArt(artId, fitRows * STEP, obscure, story, stage, paragraph));
        for (int i = 1; i < fitRows; i++) lines.add(BodyLine.RESERVED);
    }

    private static boolean atPageBoundary(int position) {
        int first = firstCapacity();
        if (position == 0 || position == first) return true;
        return position > first && (position - first) % restCapacity() == 0;
    }

    private static int remainingLines(int position) {
        int first = firstCapacity();
        int rest = restCapacity();
        return position < first ? first - position : rest - (position - first) % rest;
    }

    /** 正文第 {@code index} 页（0 起）：首页带篇名；PARTIAL 篇超出领悟比例的行换成模糊字迹 */
    private static void body(Page p, View v, int index) {
        Entry e = CodexHeldIndex.entry(v.volume(), v.entry());
        if (!e.state().readable()) {
            return;
        }
        int appendix = index / 2 - proseSpreads(e);
        var materials = appendices(e);
        if (appendix >= 0 && appendix < materials.size()) {
            specimen(p, materials.get(appendix), v, index % 2 == 0);
            return;
        }
        int reference = (appendix - materials.size()) * 2 + index % 2;
        if (reference >= 0) {
            int structureFaces = CodexSourceAltarPage.applies(e) ? 2 : 0;
            if (reference < structureFaces) {
                CodexSourceAltarPage.draw(p, index);
            } else {
                CodexHeldReferencePages.draw(p, e, index, reference - structureFaces);
            }
            return;
        }
        List<BodyLine> lines = bodyLines(p.font(), e);
        int from;
        int count;
        float y;
        if (index == 0) {
            p.center(Component.translatable(e.node().nameKey()), 8, 1.0f, INK);
            var section = CodexSections.at(v.volume(), v.entry());
            Component breadcrumb = Component.literal("← ").append(section.name());
            p.center(breadcrumb, 21, 0.48f, INK);
            if (p.tip() == null) p.vector().hoverLink(p.base(), new View(Level.ENTRIES, v.volume(), v.entry(), 0),
                    section.name(), MARGIN, 20, W - MARGIN, 27);
            from = 0;
            count = firstCapacity();
            y = FIRST_Y;
        } else {
            from = firstCapacity() + (index - 1) * restCapacity();
            count = restCapacity();
            y = TOP_Y;
        }
        var stages = CodexGuideText.stages(e.node().id());
        int clear = clearLines(e, lines.size());
        if (from < lines.size() && lines.get(from).kind() == LineKind.PLATE) {
            drawPlatePage(p, e, lines.get(from), index, from < clear || lines.get(from).story());
            return;
        }
        for (int i = from; i < Math.min(lines.size(), from + count); i++) {
            BodyLine line = lines.get(i);
            if (line.kind() == LineKind.GAP || line.kind() == LineKind.RESERVED) {
                y += STEP;
                continue;
            }
            if (line.kind() == LineKind.INLINE_ART) {
                boolean clearArt = (i < clear || line.story()) && !line.obscure();
                p.art(line.artId(), MARGIN, y + 1f, W - 2 * MARGIN, line.artHeight() - 2f,
                        clearArt ? 0xFFFFFFFF : 0xC8D8C8E0, clearArt ? 0f : 1.6f);
                y += STEP;
                continue;
            }
            FormattedCharSequence seq = line.text();
            if (seq == FormattedCharSequence.EMPTY) {
                y += STEP;
                continue;
            }
            if ((i < clear || line.story()) && !line.obscure()) {
                p.line(seq, MARGIN, y, body, INK);
                if (line.link() != null) {
                    float width = p.font().width(seq) * body;
                    p.stroke(MARGIN, y + STEP - 1.2f, MARGIN + width, y + STEP - 1.2f, 0.2f, INK);
                    if (p.tip() == null) {
                        var destination = CodexHeldIndex.locate(line.link());
                        if (destination != null) p.vector().hoverLink(p.base(), destination,
                                Component.translatable(com.example.akaishi.forbidden.codex.CodexTable.get(line.link()).nameKey()),
                                MARGIN, y - 0.5f, MARGIN + width, y + STEP);
                    }
                }
            } else {
                // 领悟不足：照原行宽写同样长的未知字迹，排版不跳
                float w = Math.max(12, p.font().width(seq) * body);
                CodexHeldInk.line(p, e.node().id().hashCode() * 131L + i, MARGIN, y, w, body, BLUR_INK,
                        CodexHeldInk.Depth.BLUR);
            }
            y += STEP;
        }
        boolean showPartialNote = index == 0 && e.state() == State.PARTIAL;
        if (showPartialNote) {
            Component note;
            if (e.progress().canStudy()) {
                note = Component.translatable(KEY + "nav.study", CodexBookKeys.STUDY.getTranslatedKeyMessage());
            } else if (e.progress().understood() < 1) {
                note = Component.translatable(KEY + "nav.cognition", (int) Math.ceil(e.node().cog()));
            } else {
                note = Component.translatable(e.node().hintKey());
            }
            p.center(note, BOTTOM, 0.45f, INK);
        }
        boolean lastPage = from + count >= lines.size() && (from < lines.size() || index == 0);
        float endScale = 0.55f;
        float endY = Math.min(BOTTOM, y + 3);
        // 正文填满首页时，未读提示优先使用页脚空间。
        if (lastPage && (!showPartialNote || endY + p.font().lineHeight * endScale + 1 <= BOTTOM)) {
            if (e.progress().visibleStages() < stages.size()) {
                p.center(Component.translatable(KEY + "nav.more_progress"), endY, 0.48f, INK);
            } else {
                p.center(Component.literal("— ◆ —"), endY, endScale, GOLD);
            }
        }
        p.center(Component.translatable(KEY + "page", index + 1), FOOT, 0.5f, INK);
    }

    private static void drawPlatePage(Page p, Entry e, BodyLine plate, int index, boolean unlocked) {
        boolean clearArt = unlocked && !plate.obscure();
        int outerGold = 0xD98A6A2A;
        int innerGold = 0x738A6A2A;
        float tOuter = 0.38f;
        float tInner = 0.24f;
        // Double antique-gold etching frame
        p.box(4.2f, 6.2f, 75.8f, 6.2f + tOuter, outerGold);
        p.box(4.2f, 100.8f - tOuter, 75.8f, 100.8f, outerGold);
        p.box(4.2f, 6.2f, 4.2f + tOuter, 100.8f, outerGold);
        p.box(75.8f - tOuter, 6.2f, 75.8f, 100.8f, outerGold);
        p.box(5.6f, 7.6f, 74.4f, 7.6f + tInner, innerGold);
        p.box(5.6f, 99.4f - tInner, 74.4f, 99.4f, innerGold);
        p.box(5.6f, 7.6f, 5.6f + tInner, 99.4f, innerGold);
        p.box(74.4f - tInner, 7.6f, 74.4f, 99.4f, innerGold);
        // Corner gold square clasps
        p.box(3.8f, 5.8f, 5.1f, 7.1f, outerGold);
        p.box(74.9f, 5.8f, 76.2f, 7.1f, outerGold);
        p.box(3.8f, 99.9f, 5.1f, 101.2f, outerGold);
        p.box(74.9f, 99.9f, 76.2f, 101.2f, outerGold);

        p.art(plate.artId(), 7.0f, 10.0f, 66.0f, 88.0f,
                clearArt ? 0xFFFFFFFF : 0xC4D0C2DC, clearArt ? 0f : 1.75f);

        rule(p, 102.0f);
        if (!plate.artCaption().isBlank()) {
            if (clearArt) {
                p.wrap(Component.literal(plate.artCaption()), MARGIN, 109.5f, W - 2 * MARGIN, BOTTOM,
                        0.55f, 6.2f, INK, true);
            } else {
                CodexHeldInk.line(p, e.node().id().hashCode() * 97L + index, 14f, 111.5f, W - 28f,
                        0.55f, BLUR_INK, CodexHeldInk.Depth.BLUR);
            }
        }
        p.center(Component.translatable(KEY + "page", index + 1), FOOT, 0.5f, INK);
    }

    private static void rule(Page p, float y) {
        p.center(Component.literal("— ◆ —"), y, 0.65f, GOLD);
    }
}
