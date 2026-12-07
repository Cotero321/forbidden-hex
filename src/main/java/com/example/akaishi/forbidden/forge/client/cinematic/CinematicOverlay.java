package com.example.akaishi.forbidden.forge.client.cinematic;

import com.example.akaishi.forbidden.cinematic.CinematicDefinition;
import com.example.akaishi.forbidden.cinematic.CinematicResult;
import com.example.akaishi.forbidden.cinematic.net.CinematicEndS2C;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.forge.client.cinematic.CinematicScreenSpace.Rect;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.ssakuracotero.umbralib.api.client.gui.GuiPrimitives;
import com.ssakuracotero.umbralib.api.client.text.VectorFont;
import com.ssakuracotero.umbralib.api.client.text.VectorFonts;
import com.ssakuracotero.umbralib.api.client.text.VectorText;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public final class CinematicOverlay implements CinematicClient.PresentationCallbacks {
    private static final CinematicOverlay INSTANCE = new CinematicOverlay();
    private static final ResourceLocation FONT = new ResourceLocation("forbidden_hex", "codex_kai");
    private static final KeyMapping SKIP = new KeyMapping("key.forbidden_hex.cinematic_skip",
            new IKeyConflictContext() {
                @Override
                public boolean isActive() {
                    return INSTANCE.canReadInput(Minecraft.getInstance(), CinematicClient.frame(0).orElse(null));
                }

                @Override
                public boolean conflicts(IKeyConflictContext other) {
                    return other == this;
                }
            }, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_SPACE, KeyMapping.CATEGORY_MISC);
    private static final int INK = 0xF0120D0A;
    private static final int PAPER = 0xFFF2E6CF;
    private static final int BOARD = 0xD016110E;
    private static final int TRACK = 0xFF4A3930;
    private static final int FILL = 0xFFB76350;
    private static final int WAIT_TICKS = 20;

    private UUID session;
    private InputConstants.Key binding;
    private CinematicResult result;
    private int held;
    private int waiting;
    private boolean releaseRequired = true;
    private boolean showHint;
    private Rect bannerSlot;
    private int bannerWidth;
    private int bannerHeight;
    private long nextTextDiagnostic;

    private CinematicOverlay() {}

    public static void register() {
        CinematicClient.setPresentationCallbacks(INSTANCE);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(CinematicOverlay.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(CinematicCueDispatcher.class);
        CinematicCueDispatcher.register();
    }

    public static void registerKeyMapping(RegisterKeyMappingsEvent event) {
        event.register(SKIP);
    }

    @Override
    public void onStart(CinematicClient.Frame frame) {
        onClear();
        session = frame.start().sessionId();
    }

    @Override
    public void onEnd(CinematicEndS2C packet) {
        if (packet.sessionId().equals(session)) {
            result = packet.result();
            resetHold();
        }
    }

    @Override
    public void onClear() {
        session = null;
        bannerSlot = null;
        binding = null;
        result = null;
        resetHold();
    }

    private void resetHold() {
        held = 0;
        waiting = 0;
        releaseRequired = true;
        showHint = false;
    }

    @SubscribeEvent
    public static void onHud(RenderGuiOverlayEvent.Pre event) {
        if (INSTANCE.hides(CinematicDefinition.Hidden.HUD, event.getPartialTick())
                && !event.getOverlay().id().equals(VanillaGuiOverlay.CHAT_PANEL.id())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHand(RenderHandEvent event) {
        if (hidesHand(event.getPartialTick())) event.setCanceled(true);
    }

    public static boolean hidesHand(float partialTick) {
        return INSTANCE.hides(CinematicDefinition.Hidden.HAND, partialTick);
    }

    @SubscribeEvent
    public static void onNameTag(RenderNameTagEvent event) {
        if (INSTANCE.hides(CinematicDefinition.Hidden.NAMEPLATES, event.getPartialTick())) event.setResult(Event.Result.DENY);
    }

    private boolean hides(CinematicDefinition.Hidden part, float partialTick) {
        return result != CinematicResult.ABORTED && ForbiddenVisualConfig.CINEMATICS_ENABLED.get()
                && CinematicClient.frame(partialTick).filter(frame -> frame.clipTick() >= 0
                        && frame.ready() && (!CinematicCueDispatcher.isIntro(frame) || frame.clipTick() < 439)
                        && frame.start().sessionId().equals(session) && frame.definition().hide().contains(part)
                        && (!frame.ending() || frame.blendOutProgress() < 0.2)).isPresent();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            INSTANCE.tick();
        }
    }

    private void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        var frame = CinematicClient.frame(0).orElse(null);
        if (!canReadInput(minecraft, frame)) {
            resetHold();
            return;
        }
        showHint = true;
        if (!Objects.equals(binding, SKIP.getKey())) {
            binding = SKIP.getKey();
            held = 0;
            waiting = 0;
            releaseRequired = true;
        }
        if (SKIP.isUnbound()) return;
        if (waiting > 0 && --waiting == 0) {
            held = 0;
            releaseRequired = true;
        }
        boolean pressed = SKIP.isDown();
        if (waiting > 0) return;
        if (!pressed) {
            held = 0;
            releaseRequired = false;
        } else if (!releaseRequired && ++held >= frame.start().holdTicks()) {
            releaseRequired = true;
            waiting = WAIT_TICKS;
            CinematicClient.requestSkip();
        }
    }

    private boolean canReadInput(Minecraft minecraft, CinematicClient.Frame frame) {
        return frame != null && frame.start().sessionId().equals(session) && frame.start().canSkip()
                && !frame.ending() && frame.ready() && frame.clipTick() >= 0
                && frame.clipTick() < (CinematicCueDispatcher.isIntro(frame) ? 430 : frame.start().durationTicks())
                && minecraft.screen == null && minecraft.isWindowActive() && !minecraft.isPaused()
                && ForbiddenVisualConfig.CINEMATICS_ENABLED.get();
    }

    @Override
    public void renderOverlay(GuiGraphics graphics, CinematicClient.Frame frame) {
        if (!ForbiddenVisualConfig.CINEMATICS_ENABLED.get() || result == CinematicResult.ABORTED
                || !frame.ready() || frame.clipTick() < 0 || !frame.start().sessionId().equals(session)) return;
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int bar = ForbiddenVisualConfig.CINEMATICS_LETTERBOX.get()
                ? frame.definition().letterbox().map(box -> barHeight(width, height, frame, box)).orElse(0) : 0;
        if (bar > 0) {
            graphics.fill(0, 0, width, bar, 0xFF000000);
            graphics.fill(0, height - bar, width, height, 0xFF000000);
        }
        if (!frame.ending()) {
            int margin = Mth.clamp((int) Math.ceil(width * 0.035), 10, 36);
            var occupied = new ArrayList<>(CinematicScreenSpace.exclusions(frame, width, height).stream()
                    .filter(rect -> rect.top() < height - bar && rect.bottom() > bar)
                    .map(rect -> new Rect(rect.left(), Math.max(rect.top(), bar),
                            rect.right(), Math.min(rect.bottom(), height - bar))).toList());
            if (ForbiddenVisualConfig.CINEMATICS_SUBTITLES.get()) {
                drawSubtitles(graphics, frame, bar, margin, occupied);
            }
            drawBanner(graphics, frame, bar, margin, occupied);
            if (showHint && canReadInput(Minecraft.getInstance(), frame)) {
                drawHint(graphics, frame, bar, margin, occupied);
            }
        }
        int dark = (int) Math.round(255 * blackout(frame));
        if (dark > 0) graphics.fill(0, 0, width, height, dark << 24);
    }

    private static int barHeight(int width, int height, CinematicClient.Frame frame, CinematicDefinition.Letterbox box) {
        double cap = CinematicCueDispatcher.isIntro(frame) ? (width / (double) height >= 1.65 ? .135 : .11) : .18;
        double target = Math.min(Math.floor(height * cap), Math.round(Math.max(0, (height - width / box.ratio()) / 2)));
        double opening = box.inTicks() > 0 ? smooth(frame.clipTick() / box.inTicks()) : 1;
        double closing = CinematicCueDispatcher.isIntro(frame) && !frame.ending()
                ? 1 - smooth((frame.clipTick() - 434) / 5) : 1;
        if (frame.ending()) {
            double elapsed = frame.blendOutProgress() * frame.definition().blendOutTicks();
            closing = box.outTicks() > 0 ? 1 - smooth(elapsed / box.outTicks()) : 0;
        }
        return (int) Math.round(target * opening * closing);
    }

    private static double blackout(CinematicClient.Frame frame) {
        if (CinematicCueDispatcher.isIntro(frame) && !frame.ending()) {
            double tick = frame.clipTick();
            return Math.min(smooth((tick - 430) / 4), 1 - smooth((tick - 434) / 5));
        }
        if (frame.ending()) {
            int duration = frame.definition().blendOutTicks();
            double hold = Math.min(2, duration * 0.2);
            return duration > 0 ? 1 - smooth((duration * frame.blendOutProgress() - hold) / (duration - hold)) : 0;
        }
        return Math.max(1 - smooth(frame.clipTick() / 8), smooth(1 - (frame.start().durationTicks() - frame.clipTick()) / 6));
    }

    private static double smooth(double value) {
        double u = Mth.clamp(value, 0, 1);
        return u * u * (3 - 2 * u);
    }

    private void drawSubtitles(GuiGraphics graphics, CinematicClient.Frame frame, int bar, int margin,
                               List<Rect> occupied) {
        int width = graphics.guiWidth();
        int limit = Math.min(460, width - 2 * margin - 12);
        if (limit < 16) return;
        frame.definition().subtitles().stream()
                .filter(cue -> frame.clipTick() >= cue.tick() && frame.clipTick() < cue.until() && I18n.exists(cue.key()))
                .findFirst().ifPresent(cue -> {
                    String caption = Component.translatable(cue.key()).getString();
                    if (CinematicCueDispatcher.isIntro(frame) && Minecraft.getInstance().getLanguageManager()
                            .getSelected().equals("en_us")) {
                        double aspect = width / (double) graphics.guiHeight();
                        caption = englishBreak(caption, cue.key(), aspect);
                    }
                    TextBlock text = layout(caption, width < 360 ? 11 : 13, limit);
                    if (text.truncated()) text = layout(caption, 11, limit);
                    if (text.truncated() && System.currentTimeMillis() >= nextTextDiagnostic) {
                        nextTextDiagnostic = System.currentTimeMillis() + 30_000;
                        LogUtils.getLogger().warn("Cinematic subtitle exceeds two lines: {}", cue.key());
                    }
                    int height = graphics.guiHeight();
                    int lineHeight = text.size() + 3;
                    int boxHeight = text.lines().size() * lineHeight + 6;
                    int boxWidth = (int) Math.ceil(text.width()) + 14;
                    Rect box = subtitlePlace(width, height, bar, margin, boxWidth, boxHeight, occupied);
                    if (box == null && text.size() > 11) {
                        text = layout(caption, 11, limit);
                        lineHeight = 14;
                        box = subtitlePlace(width, height, bar, margin, (int) Math.ceil(text.width()) + 14,
                                text.lines().size() * lineHeight + 6, occupied);
                    }
                    if (box == null) {
                        boxHeight = text.lines().size() * lineHeight + 6;
                        boxWidth = (int) Math.ceil(text.width()) + 14;
                        box = edgePlace(width, height, bar, boxWidth, boxHeight, false);
                    }
                    if (box.top() < height - bar) graphics.fill(box.left(), box.top(), box.right(), box.bottom(), BOARD);
                    drawText(graphics, text, (box.left() + box.right()) / 2, box.top() + 3, lineHeight, true, 1);
                    occupied.add(box);
                });
    }

    private static String englishBreak(String text, String key, double aspect) {
        if (key.endsWith(".line1")) return text.replace("; the Court", ";\nthe Court");
        if (key.endsWith(".line2")) return text.replace(" before the Netherworld", "\nbefore the Netherworld");
        if (key.endsWith(".line3") && aspect < 1.65) {
            return text.replace("—Sovereign", "—\nSovereign");
        }
        return text;
    }

    private void drawBanner(GuiGraphics graphics, CinematicClient.Frame frame, int bar, int margin,
                                   List<Rect> occupied) {
        double alpha = CinematicCueDispatcher.bannerOpacity(frame);
        if (alpha < 0.02) return;
        int width = graphics.guiWidth();
        int textWidth = width - 2 * margin;
        if (textWidth < 16) return;
        int height = graphics.guiHeight();
        boolean narrow = width / (double) height < 1.65;
        int limit = Math.min(textWidth, Math.round(width * (narrow ? 186F / 320 : 294F / 480))) - 12;
        if (limit < 16) return;
        String nameText = I18n.get("boss.forbidden_hex.agaitolos.intro_name");
        String titleText = I18n.get("boss.forbidden_hex.agaitolos.intro_epithet");
        if (narrow && Minecraft.getInstance().getLanguageManager().getSelected().equals("en_us")) {
            nameText = nameText.replace(", Queen", ",\nQueen");
        }
        TextBlock name = layout(nameText, width < 320 ? 11 : width < 420 ? 12 : 14, limit);
        TextBlock title = layout(titleText, width < 360 ? 9 : 10, limit);
        if (name.truncated()) name = layout(nameText, 11, limit);
        if (title.truncated()) title = layout(titleText, 9, limit);
        if (name.truncated() || title.truncated()) {
            limit = textWidth - 12;
            name = layout(nameText, 11, limit);
            title = layout(titleText, 9, limit);
        }
        Rect box = bannerPlace(width, height, bar, margin, name, title, occupied);
        boolean backed = false;
        if (box == null) {
            name = layout(nameText, 11, limit);
            title = layout(titleText, 9, limit);
            box = bannerPlace(width, height, bar, margin, name, title, occupied);
            if (box == null) {
                box = edgePlace(width, height, bar, bannerBoxWidth(name, title), bannerBoxHeight(name, title), true);
                backed = box.bottom() > bar;
            }
        }
        bannerSlot = backed ? null : box;
        bannerWidth = width;
        bannerHeight = height;
        if (backed) graphics.fill(box.left(), box.top(), box.right(), box.bottom(), opacity(BOARD, alpha));
        int x = (box.left() + box.right()) / 2;
        int nameHeight = name.lines().size() * (name.size() + 3);
        int divider = (int) (Math.min(name.width(), title.width()) * .36F);
        drawText(graphics, name, x, box.top() + 2, name.size() + 3, true, alpha);
        graphics.fill(x - divider, box.top() + 3 + nameHeight, x + divider,
                box.top() + 4 + nameHeight, opacity(0xFFC89B54, alpha));
        drawText(graphics, title, x, box.top() + 6 + nameHeight, title.size() + 3, true, alpha, 0xFFE2C48A);
        occupied.add(box);
    }

    private Rect bannerPlace(int width, int height, int bar, int margin, TextBlock name, TextBlock title,
                             List<Rect> occupied) {
        int boxWidth = bannerBoxWidth(name, title);
        int boxHeight = bannerBoxHeight(name, title);
        if (bannerSlot != null && bannerWidth == width && bannerHeight == height
                && boxWidth == bannerSlot.right() - bannerSlot.left() && boxHeight == bannerSlot.bottom() - bannerSlot.top()
                && occupied.stream().noneMatch(bannerSlot::overlaps)) return bannerSlot;
        return place(width, height, bar, margin, boxWidth, boxHeight, true, occupied);
    }

    private static int bannerBoxWidth(TextBlock name, TextBlock title) {
        return (int) Math.ceil(Math.max(name.width(), title.width())) + 12;
    }

    private static int bannerBoxHeight(TextBlock name, TextBlock title) {
        return name.lines().size() * (name.size() + 3) + title.lines().size() * (title.size() + 3) + 9;
    }

    private static Rect edgePlace(int width, int height, int bar, int boxWidth, int boxHeight, boolean upper) {
        int inset = bar >= boxHeight + 4 ? (bar - boxHeight) / 2 : 4;
        int y = upper ? inset : Math.max(0, height - boxHeight - inset);
        int x = (width - boxWidth) / 2;
        return new Rect(x, y, x + boxWidth, y + boxHeight);
    }

    private static Rect subtitlePlace(int width, int height, int bar, int margin, int boxWidth, int boxHeight,
                                      List<Rect> occupied) {
        if (bar >= boxHeight + 6) {
            int left = (width - boxWidth) / 2;
            int top = height - bar + (bar - boxHeight) / 2;
            return new Rect(left, top, left + boxWidth, top + boxHeight);
        }
        return place(width, height, bar, margin, boxWidth, boxHeight, false, occupied);
    }

    private static Rect place(int width, int height, int bar, int margin, int boxWidth, int boxHeight,
                              boolean upper, List<Rect> occupied) {
        int edge = bar == 0 ? Math.max(8, (int) (height * .03)) : bar;
        int top = edge + 10;
        int bottom = height - edge - 10 - boxHeight;
        int preferred = upper ? top : bottom;
        int alternate = upper ? bottom : top;
        int[] columns = {(width - boxWidth) / 2, margin, width - margin - boxWidth};
        for (int y : new int[]{preferred, preferred + (upper ? 1 : -1) * (boxHeight + 6), alternate}) {
            if (y < top || y > bottom) continue;
            for (int left : columns) {
                if (left < margin || left + boxWidth > width - margin) continue;
                Rect box = new Rect(left, y, left + boxWidth, y + boxHeight);
                if (occupied.stream().noneMatch(box::overlaps)) return box;
            }
        }
        // A black bar is already opaque and can carry text without covering any additional world pixels.
        if (bar >= boxHeight + 4) {
            int y = (upper ? 0 : height - bar) + (bar - boxHeight) / 2;
            for (int left : columns) {
                Rect box = new Rect(left, y, left + boxWidth, y + boxHeight);
                if (left >= margin && box.right() <= width - margin
                        && occupied.stream().noneMatch(box::overlaps)) return box;
            }
        }
        return null;
    }

    private void drawHint(GuiGraphics graphics, CinematicClient.Frame frame, int bar, int margin,
                          List<Rect> occupied) {
        int maxWidth = Math.min(240, graphics.guiWidth() - 2 * margin);
        if (maxWidth < 28) return;
        boolean unbound = SKIP.isUnbound();
        String label = (unbound ? Component.translatableWithFallback("cinematic.forbidden_hex.skip.unbound", "Skip key unbound")
                : waiting > 0 ? Component.translatableWithFallback("cinematic.forbidden_hex.skip.waiting", "Waiting…")
                : Component.translatableWithFallback("cinematic.forbidden_hex.skip.hold", "Hold [%s] to skip",
                        SKIP.getTranslatedKeyMessage())).getString();
        TextBlock text = layout(label, 10, maxWidth - 12);
        int width = Math.min(maxWidth, Math.max(100, (int) Math.ceil(text.width()) + 12));
        int right = graphics.guiWidth() - margin;
        int left = right - width;
        int top = bar + 10;
        int textHeight = text.lines().size() * 13;
        int boxHeight = textHeight + (unbound ? 8 : 15);
        Rect box = new Rect(left, top, right, top + boxHeight);
        if (occupied.stream().anyMatch(box::overlaps)) {
            box = place(graphics.guiWidth(), graphics.guiHeight(), bar, margin, width, boxHeight, true, occupied);
            if (box == null) return;
            left = box.left();
            right = box.right();
            top = box.top();
        }
        graphics.fill(left, top, right, top + textHeight + (unbound ? 8 : 15), BOARD);
        drawText(graphics, text, left + 6, top + 4, 13, false, 1);
        if (!unbound) {
            int trackWidth = width - 12;
            double progress = Mth.clamp(held / (double) Math.max(1, frame.start().holdTicks()), 0, 1);
            GuiPrimitives.progressBar(graphics, left + 6, top + textHeight + 7, trackWidth, 4,
                    1, (int) ((trackWidth - 2) * progress), TRACK, FILL);
        }
    }

    private static TextBlock layout(String text, int size, int width) {
        VectorFont vector = !com.ssakuracotero.umbralib.api.client.VisualLibrary.settings().forceVanillaRendering()
                && VectorText.availableAfterWorld() ? VectorFonts.get(FONT) : null;
        if (vector != null && (vector.textureId() < 0 || !vector.has(0x2026)
                || !covers(vector, text))) vector = null;
        return wrap(text, size, width, vector);
    }

    private static boolean covers(VectorFont font, String text) {
        return text.codePoints().allMatch(cp -> Character.isWhitespace(cp) || font.has(cp));
    }

    private static TextBlock wrap(String text, int size, int width, VectorFont vector) {
        List<String> lines = new ArrayList<>(2);
        String rest = text.strip();
        BreakIterator breaks = BreakIterator.getLineInstance(Locale.ROOT);
        while (!rest.isEmpty() && lines.size() < 2) {
            int newline = rest.indexOf('\n');
            String paragraph = newline < 0 ? rest : rest.substring(0, newline);
            String line = paragraph;
            if (measure(line, size, vector) > width) {
                breaks.setText(paragraph);
                int end = breaks.first();
                for (int next = breaks.next(); next != BreakIterator.DONE; next = breaks.next()) {
                    if (measure(paragraph.substring(0, next).stripTrailing(), size, vector) > width) break;
                    end = next;
                }
                for (int dash = paragraph.indexOf('—'); dash >= 0; dash = paragraph.indexOf('—', dash + 1)) {
                    if (dash + 1 > end && measure(paragraph.substring(0, dash + 1), size, vector) <= width) {
                        end = dash + 1;
                    }
                }
                line = end == 0 ? clip(paragraph, size, width, vector) : paragraph.substring(0, end);
            }
            if (line.isEmpty() && !paragraph.isEmpty()) break;
            lines.add(line.stripTrailing());
            rest = rest.substring(line.length()).stripLeading();
        }
        boolean truncated = !rest.isEmpty();
        if (truncated && !lines.isEmpty()) {
            int last = lines.size() - 1;
            lines.set(last, clip(lines.get(last), size, width - measure("…", size, vector), vector).stripTrailing() + "…");
        }
        float widest = 0;
        for (String line : lines) widest = Math.max(widest, measure(line, size, vector));
        return new TextBlock(text, lines, size, width, widest, vector, truncated);
    }

    private static String clip(String line, int size, float width, VectorFont vector) {
        BreakIterator glyphs = BreakIterator.getCharacterInstance(Locale.ROOT);
        glyphs.setText(line);
        int end = glyphs.first();
        for (int next = glyphs.next(); next != BreakIterator.DONE; next = glyphs.next()) {
            if (measure(line.substring(0, next), size, vector) > width) break;
            end = next;
        }
        return line.substring(0, end);
    }

    private static float measure(String text, int size, VectorFont vector) {
        if (vector == null) return Minecraft.getInstance().font.width(text) * size / 9F;
        return (float) text.codePoints().mapToDouble(cp -> advance(vector, cp)).sum() * size;
    }

    private static float advance(VectorFont vector, int codepoint) {
        return Character.isWhitespace(codepoint) ? .33F : vector.advance(codepoint);
    }

    private static void drawText(GuiGraphics graphics, TextBlock text, int x, int y, int lineHeight,
                                 boolean centered, double alpha) {
        drawText(graphics, text, x, y, lineHeight, centered, alpha, PAPER);
    }

    private static void drawText(GuiGraphics graphics, TextBlock text, int x, int y, int lineHeight,
                                 boolean centered, double alpha, int color) {
        int ink = opacity(INK, alpha);
        int paper = opacity(color, alpha);
        if (text.vector() != null) {
            graphics.flush();
            Matrix4f pose = graphics.pose().last().pose();
            TextBlock block = text;
            boolean drawn = VectorText.draw(block.vector(), RenderSystem.getProjectionMatrix(), RenderSystem.getModelViewMatrix(),
                    sink -> {
                        for (int i = 0; i < block.lines().size(); i++) {
                            String line = block.lines().get(i);
                            float left = centered ? x - measure(line, block.size(), block.vector()) / 2 : x;
                            float top = y + i * lineHeight;
                            for (int dy = -1; dy <= 1; dy++) {
                                for (int dx = -1; dx <= 1; dx++) {
                                    if (dx != 0 || dy != 0) vectorLine(sink, block, line, pose, left + dx, top + dy, ink);
                                }
                            }
                            vectorLine(sink, block, line, pose, left, top, paper);
                        }
                    });
            if (drawn) return;
            text = wrap(text.source(), text.size(), text.limit(), null);
        }
        var font = Minecraft.getInstance().font;
        float scale = text.size() / 9F;
        for (int i = 0; i < text.lines().size(); i++) {
            String line = text.lines().get(i);
            float left = centered ? x - font.width(line) * scale / 2 : x;
            graphics.pose().pushPose();
            try {
                graphics.pose().translate(left, y + i * lineHeight + (lineHeight - text.size()) / 2F, 0);
                graphics.pose().scale(scale, scale, 1);
                graphics.drawString(font, Component.literal(line), 0, 0, paper, true);
            } finally {
                graphics.pose().popPose();
            }
        }
    }

    private static void vectorLine(VectorText.Sink sink, TextBlock text, String line, Matrix4f pose,
                                   float x, float y, int color) {
        for (int offset = 0; offset < line.length();) {
            int cp = line.codePointAt(offset);
            float width = advance(text.vector(), cp) * text.size();
            if (!Character.isWhitespace(cp)) sink.cell(pose, cp, x, y, width, text.size(), color);
            x += width;
            offset += Character.charCount(cp);
        }
    }

    private static int opacity(int argb, double alpha) {
        return (argb & 0xFFFFFF) | ((int) ((argb >>> 24) * alpha) << 24);
    }

    private record TextBlock(String source, List<String> lines, int size, int limit, float width, VectorFont vector,
                             boolean truncated) {}
}
