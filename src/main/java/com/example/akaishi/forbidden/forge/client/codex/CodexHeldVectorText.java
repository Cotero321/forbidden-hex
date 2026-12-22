package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.mojang.blaze3d.systems.RenderSystem;
import com.example.akaishi.forbidden.visual.api.client.art.VectorArtAsset;
import com.example.akaishi.forbidden.visual.api.client.art.VectorArtAssets;
import com.example.akaishi.forbidden.visual.api.client.art.VectorArtPipeline;
import com.example.akaishi.forbidden.visual.api.client.text.VectorFont;
import com.example.akaishi.forbidden.visual.api.client.text.VectorFonts;
import com.example.akaishi.forbidden.visual.api.client.text.VectorText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * 手持秘典的矢量字与选框：挂点只记，界面阶段再画。
 *
 * <p>书画完后 {@link CodexHeldPages} 把每个字（矩阵、字格、颜色、模糊半径）和选框记进本帧的 {@link Frame}（同时记下
 * 当场的 {@code RenderSystem} 投影与模型视图：开光影时那是 Oculus 为手单独设的投影）。{@code RenderGuiEvent.Pre} 时
 * 光影的最终合成已经做完，这里用记下的矩阵把它们按记录顺序叠到最终画面上（选框先记，压在字下面），不进光影的
 * gbuffer，不被重新打光、模糊或调色。
 *
 * <p>帧边界：每帧渲染开始（{@code RenderTickEvent} START）清空；开光影时手在实心 / 半透明两遍各画一次，每遍
 * {@link #begin} 都重开一份，只留最后一遍。F1 隐藏界面时原版与 Oculus 都不画手，本帧没有记录，什么都不画；
 * 暂停菜单画在 GUI 之后，照常盖住字。
 */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
final class CodexHeldVectorText {

    /** 矢量字体 codex_kai：assets/forbidden_hex/vector_fonts/codex_kai.{json,uvg} */
    @SuppressWarnings("removal")
    static final ResourceLocation FONT = new ResourceLocation(AkaishiMod.MOD_ID, "codex_kai");

    private static Frame current;
    /** 本帧界面阶段实际叠上的矢量字数（不含选框；每帧开始清零）；复核截图时记进日志，证明字确实上了屏 */
    private static int lastDrawn;

    private CodexHeldVectorText() {
    }

    /** 本帧已叠上的矢量字数；在本帧 {@code RenderGuiEvent.Pre}（优先级低于 HIGH）里读才是本帧的值 */
    static int lastDrawn() {
        return lastDrawn;
    }

    /** 本帧一页页记下来的字与选框，按记录顺序画 */
    static final class Frame {
        private final VectorFont font;
        private final Matrix4f projection;
        private final Matrix4f modelView;
        private final List<Item> items = new ArrayList<>();
        private final List<PaperFace> paper = new ArrayList<>(4);
        private final List<PaperFace> arm = new ArrayList<>(6);
        private final Pointer pointer;
        private ItemStack hovered = ItemStack.EMPTY;
        private CodexHeldNav.View producerOrigin;
        private CodexHeldNav.View linkTarget;
        private Component linkLabel;
        private Matrix4f clip;
        private Vector4f projected;

        private Frame(VectorFont font, Matrix4f projection, Matrix4f modelView, Pointer pointer) {
            this.font = font;
            this.projection = projection;
            this.modelView = modelView;
            this.pointer = pointer;
        }

        VectorFont font() {
            return font;
        }

        /**
         * 记一个字：字格左缘 {@code x}、行顶 {@code y}、宽 {@code cell}，每 em {@code size} 个画布单位，坐标在
         * {@code pose} 里。缺字在绘制时查原版 Unicode 字库
         */
        boolean cell(Matrix4f pose, int codepoint, float x, float y, float cell, float size, int argb) {
            return cell(pose, codepoint, x, y, cell, size, argb, 0f);
        }

        /** 同上，另按 {@code blur}（em）模糊；0 为清晰 */
        boolean cell(Matrix4f pose, int codepoint, float x, float y, float cell, float size, int argb, float blur) {
            if (!covered(pose, x + cell * 0.5f, y + size * 0.5f)) {
                items.add(new Cell(pose, codepoint, x, y, cell, size, argb, blur));
            }
            return true;
        }

        void colorRun(Matrix4f pose, float x0, float y0, float x1, float y1, float unit, int argb) {
            if (paper.isEmpty() && arm.isEmpty()) {
                items.add(new Rect(pose, x0, y0, x1, y1, argb));
                return;
            }
            // Split at occlusion edges while retaining a single rectangle for each contiguous visible run.
            float start = x0;
            int samples = Math.max(1, (int) Math.ceil((x1 - x0) / unit));
            float x = x0;
            for (int i = 1; i <= samples; i++) {
                float end = i == samples ? x1 : Math.min(x1, x0 + i * unit);
                if (covered(pose, (x + end) / 2, (y0 + y1) / 2)) {
                    if (x > start) items.add(new Rect(pose, start, y0, x, y1, argb));
                    start = end;
                }
                x = end;
            }
            if (start < x1) items.add(new Rect(pose, start, y0, x1, y1, argb));
        }

        /** 记一块纯色矩形（选框），边缘抗锯齿；先记的压在后记的字下面 */
        void rect(Matrix4f pose, float x0, float y0, float x1, float y1, int argb) {
            if (x1 > x0 && y1 > y0) {
                colorRun(pose, x0, y0, x1, y1, (x1 - x0) / 8, argb);
            }
        }

        /** 记一块专用矢量插图区域（走 VectorArtPipeline 管线），支持翻页纸与手臂精细遮挡裁剪 */
        void art(Matrix4f pose, ResourceLocation id, float x0, float y0, float x1, float y1,
                 float u0, float v0, float u1, float v1, int tintArgb, float extraBlur) {
            if (x1 <= x0 || y1 <= y0 || u1 <= u0 || v1 <= v0) {
                return;
            }
            VectorArtAsset asset = VectorArtAssets.get(id);
            if (asset == null) {
                return;
            }
            if (paper.isEmpty() && arm.isEmpty()) {
                items.add(new Art(pose, asset, x0, y0, x1, y1, u0, v0, u1, v1, tintArgb, extraBlur));
                return;
            }
            int cols = 8;
            int rows = 10;
            float dx = (x1 - x0) / cols;
            float dy = (y1 - y0) / rows;
            float du = (u1 - u0) / cols;
            float dv = (v1 - v0) / rows;
            for (int r = 0; r < rows; r++) {
                float ry0 = y0 + r * dy;
                float ry1 = r == rows - 1 ? y1 : ry0 + dy;
                float rv0 = v0 + r * dv;
                float rv1 = r == rows - 1 ? v1 : rv0 + dv;
                float cy = (ry0 + ry1) * 0.5f;
                int runStart = -1;
                for (int c = 0; c <= cols; c++) {
                    boolean visible = c < cols && !covered(pose, x0 + (c + 0.5f) * dx, cy);
                    if (visible && runStart < 0) {
                        runStart = c;
                    } else if (!visible && runStart >= 0) {
                        float rx0 = x0 + runStart * dx;
                        float rx1 = c == cols ? x1 : x0 + c * dx;
                        float ru0 = u0 + runStart * du;
                        float ru1 = c == cols ? u1 : u0 + c * du;
                        items.add(new Art(pose, asset, rx0, ry0, rx1, ry1, ru0, rv0, ru1, rv1, tintArgb, extraBlur));
                        runStart = -1;
                    }
                }
            }
        }

        /** 矢量字晚于手持模型绘制，按同一投影裁去翻页纸覆盖区域的底页墨迹。 */
        void occludeWithPaper(Matrix4f pose, float minX, float maxX, float y, float minZ, float maxZ) {
            paper.add(new PaperFace(point(pose, minX, y, minZ), point(pose, maxX, y, minZ),
                    point(pose, maxX, y, maxZ), point(pose, minX, y, maxZ)));
        }

        void occludeWithArm(Matrix4f pose, float x0, float x1, float y0, float y1, float z0, float z1) {
            Vector4f a = point(pose, x0, y0, z0);
            Vector4f b = point(pose, x1, y0, z0);
            Vector4f c = point(pose, x1, y1, z0);
            Vector4f d = point(pose, x0, y1, z0);
            Vector4f e = point(pose, x0, y0, z1);
            Vector4f f = point(pose, x1, y0, z1);
            Vector4f g = point(pose, x1, y1, z1);
            Vector4f h = point(pose, x0, y1, z1);
            arm.add(new PaperFace(a, b, c, d));
            arm.add(new PaperFace(e, f, g, h));
            arm.add(new PaperFace(a, b, f, e));
            arm.add(new PaperFace(d, c, g, h));
            arm.add(new PaperFace(a, e, h, d));
            arm.add(new PaperFace(b, f, g, c));
        }

        void hoverSlot(Matrix4f pose, ItemStack stack, float x, float y, float r) {
            if (hitRegion(pose, x - r, y - r, x + r, y + r)) {
                hovered = stack;
                producerOrigin = null;
            }
        }

        void hoverProducer(Matrix4f pose, ItemStack stack, CodexHeldNav.View origin,
                           float x0, float y0, float x1, float y1) {
            if (hitRegion(pose, x0, y0, x1, y1)) {
                hovered = stack;
                producerOrigin = origin;
            }
        }

        void hoverLink(Matrix4f pose, CodexHeldNav.View target, Component label,
                       float x0, float y0, float x1, float y1) {
            if (hitRegion(pose, x0, y0, x1, y1)) {
                linkTarget = target;
                linkLabel = label;
            }
        }

        boolean hitRegion(Matrix4f pose, float x0, float y0, float x1, float y1) {
            if (pointer == null || !pointer.area().contains(pointer.x(), pointer.y())) return false;
            PaperFace region = new PaperFace(point(pose, x0, y0, 0), point(pose, x1, y0, 0),
                    point(pose, x1, y1, 0), point(pose, x0, y1, 0));
            Vector4f hit = pointer.ndc();
            hit.z = region.depthAt(hit);
            return Float.isFinite(hit.z) && !covered(hit);
        }

        private Vector4f point(Matrix4f pose, float x, float y, float z) {
            if (clip == null) {
                clip = new Matrix4f(projection).mul(modelView);
                projected = new Vector4f();
            }
            return new Vector4f(project(pose, x, y, z));
        }

        void endPaperMask() {
            paper.clear();
        }

        private boolean covered(Matrix4f pose, float x, float y) {
            if (paper.isEmpty() && arm.isEmpty()) {
                return false;
            }
            return covered(project(pose, x, y, 0));
        }

        private boolean covered(Vector4f point) {
            for (PaperFace face : paper) {
                if (face.covers(point, false)) {
                    return true;
                }
            }
            for (PaperFace face : arm) {
                if (face.covers(point, true)) {
                    return true;
                }
            }
            return false;
        }

        private Vector4f project(Matrix4f pose, float x, float y, float z) {
            projected.set(x, y, z, 1).mul(pose).mul(clip);
            if (projected.w > 0) {
                projected.div(projected.w);
            }
            return projected;
        }

        private record PaperFace(Vector4f a, Vector4f b, Vector4f c, Vector4f d) {
            boolean covers(Vector4f point, boolean depth) {
                float surface = depthAt(point);
                return Float.isFinite(surface) && (!depth || point.z >= surface);
            }

            float depthAt(Vector4f point) {
                if (point.w <= 0 || a.w <= 0 || b.w <= 0 || c.w <= 0 || d.w <= 0) {
                    return Float.NaN;
                }
                float depth = triangleDepth(point, a, b, c);
                return Float.isNaN(depth) ? triangleDepth(point, a, c, d) : depth;
            }

            private static float triangleDepth(Vector4f point, Vector4f a, Vector4f b, Vector4f c) {
                float bx = b.x - a.x, by = b.y - a.y, cx = c.x - a.x, cy = c.y - a.y;
                float area = bx * cy - by * cx;
                if (Math.abs(area) < 1e-6f) {
                    return Float.NaN;
                }
                float x = point.x - a.x, y = point.y - a.y;
                float u = (x * cy - y * cx) / area;
                float v = (bx * y - by * x) / area;
                return u >= 0 && v >= 0 && u + v <= 1
                        ? a.z + u * (b.z - a.z) + v * (c.z - a.z) : Float.NaN;
            }
        }
    }

    private record Pointer(int width, int height, float x, float y, CodexHeldLayout.Area area) {
        static Pointer read(Minecraft client) {
            // Chat releases the existing pointer while leaving the first-person book visible.
            // Other screens own their pointer and continue to cover the hand.
            if (!client.isWindowActive() || client.screen != null && !(client.screen instanceof ChatScreen)
                    && !(client.screen instanceof CodexReadingScreen)) {
                return null;
            }
            var window = client.getWindow();
            int width = window.getGuiScaledWidth();
            int height = window.getGuiScaledHeight();
            float x = client.screen == null ? width / 2f : (float) (client.mouseHandler.xpos() * width / window.getScreenWidth());
            float y = client.screen == null ? height / 2f : (float) (client.mouseHandler.ypos() * height / window.getScreenHeight());
            return new Pointer(width, height, x, y, CodexHeldLayout.hoverArea(client, y, width, height));
        }

        Vector4f ndc() {
            return new Vector4f(2 * x / width - 1, 1 - 2 * y / height, 1, 1);
        }
    }

    private static void drawTooltip(Frame frame) {
        Pointer pointer = frame.pointer;
        if (pointer == null || frame.linkTarget == null && (frame.hovered.isEmpty() || frame.producerOrigin != null)) {
            return;
        }
        CodexHeldLayout.Area area = pointer.area();
        Font metrics = Minecraft.getInstance().font;
        var name = frame.linkTarget != null ? frame.linkLabel.copy().append("  ").append(
                Component.translatable("gui.forbidden_hex.codex.link.open_chapter", CodexBookKeys.RETURN.getTranslatedKeyMessage()))
                : CodexIdentification.name(frame.hovered).copy();
        if (frame.linkTarget == null && CodexLinks.hasLink(frame.hovered)) {
            name.append("  ").append(Component.translatable("gui.forbidden_hex.codex.link.tooltip"));
        }
        float padding = 4;
        float available = area.right() - area.left() - padding * 2;
        if (available < 1) return;
        float scale = Math.min(1f, available / Math.max(1, metrics.width(name)));
        List<FormattedCharSequence> lines = new ArrayList<>();
        lines.add(name.getVisualOrderText());
        if (frame.linkTarget == null && !CodexIdentification.identified(frame.hovered)) {
            lines.addAll(metrics.split(CodexIdentification.description(frame.hovered),
                    Math.max(1, (int) (Math.min(240, available) / scale))));
        }
        float size = 10 * scale;
        float width = lines.stream().mapToInt(metrics::width).max().orElse(0) * scale + 2 * padding;
        float height = size * lines.size() + 2 * padding;
        if (area.bottom() - area.top() < height) return;
        float x = Mth.clamp(pointer.x() + 8, area.left(), area.right() - width);
        // Prefer the space above the slot; the recipe count sits below the result.
        float y = pointer.y() - height - 6;
        if (y < area.top()) {
            y = pointer.y() + 8;
        }
        y = Mth.clamp(y, area.top(), area.bottom() - height);
        float top = y;
        Matrix4f projection = new Matrix4f().setOrtho(0, pointer.width(), pointer.height(), 0, -1, 1);
        Matrix4f identity = new Matrix4f();
        VectorText.draw(frame.font, projection, identity, sink -> {
            sink.rect(identity, x, top, x + width, top + height, 0xF022152A);
            for (int row = 0; row < lines.size(); row++) {
                float lineY = top + padding + row * size;
                float[] pen = {x + padding};
                lines.get(row).accept((index, style, codepoint) -> {
                    float advance = metrics.width(FormattedCharSequence.codepoint(codepoint, style)) * scale;
                    if (!Character.isWhitespace(codepoint) && !Character.isSpaceChar(codepoint)
                            && Character.getType(codepoint) != Character.FORMAT) {
                        drawCell(sink, frame.font, identity, codepoint,
                                pen[0], lineY, advance, size, 0xFFF4E9D7, 0);
                    }
                    pen[0] += advance;
                    return true;
                });
            }
        });
    }

    private static boolean drawCell(VectorText.Sink sink, VectorFont font, Matrix4f pose, int codepoint,
                                    float x, float y, float cell, float size, int argb, float blur) {
        if (!font.has(codepoint)) {
            if (blur == 0 && CodexSupplementalGlyphs.draw(sink, pose, codepoint, x, y, cell, size, argb)) {
                return true;
            }
            codepoint = '?';
        }
        return sink.cell(pose, codepoint, x, y, cell, size, argb, blur);
    }

    private sealed interface Item permits Cell, Rect, Art {
    }

    private record Cell(Matrix4f pose, int codepoint, float x, float y, float cell, float size, int argb,
                        float blur) implements Item {
    }

    private record Rect(Matrix4f pose, float x0, float y0, float x1, float y1, int argb) implements Item {
    }

    private record Art(Matrix4f pose, VectorArtAsset asset, float x0, float y0, float x1, float y1,
                       float u0, float v0, float u1, float v1, int tintArgb, float extraBlur) implements Item {
    }

    /**
     * 挂点里画字前调用：本帧可用时开一份新记录并返回，暂不可用时返回 null。只在渲染线程调用
     */
    static Frame begin(Minecraft client, boolean canHover) {
        current = null;
        if (!VectorText.availableAfterWorld()) {
            return null;
        }
        VectorFont font = VectorFonts.get(FONT);
        if (font == null || font.textureId() < 0) {
            return null;
        }
        Frame frame = new Frame(font, new Matrix4f(RenderSystem.getProjectionMatrix()),
                new Matrix4f(RenderSystem.getModelViewMatrix()), canHover ? Pointer.read(client) : null);
        current = frame;
        return frame;
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            current = null;
            CodexLinks.pointAt(ItemStack.EMPTY);
            lastDrawn = 0;
        }
    }

    /** HIGH：先于同阶段的其他监听（如复核截图，LOWEST）把字叠上，截到的画面才含矢量字 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        Frame frame = current;
        current = null;

        if (frame == null) {
            return;
        }
        int[] queued = {0};
        boolean drawn = false;
        int n = frame.items.size();
        for (int i = 0; i < n;) {
            if (frame.items.get(i) instanceof Art firstArt) {
                VectorArtAsset asset = firstArt.asset();
                int start = i;
                while (i < n && frame.items.get(i) instanceof Art a && a.asset() == asset) {
                    i++;
                }
                int end = i;
                if (VectorArtPipeline.draw(asset, frame.projection, frame.modelView, sink -> {
                    for (int k = start; k < end; k++) {
                        Art a = (Art) frame.items.get(k);
                        sink.region(a.pose(), a.x0(), a.y0(), a.x1(), a.y1(),
                                a.u0(), a.v0(), a.u1(), a.v1(), a.tintArgb(), a.extraBlur());
                    }
                })) {
                    drawn = true;
                }
            } else {
                int start = i;
                while (i < n && !(frame.items.get(i) instanceof Art)) {
                    i++;
                }
                int end = i;
                if (VectorText.draw(frame.font, frame.projection, frame.modelView, sink -> {
                    for (int k = start; k < end; k++) {
                        Item item = frame.items.get(k);
                        if (item instanceof Cell c) {
                            if (drawCell(sink, frame.font, c.pose(), c.codepoint(), c.x(), c.y(), c.cell(), c.size(), c.argb(), c.blur())) {
                                queued[0]++;
                            }
                        } else if (item instanceof Rect r) {
                            sink.rect(r.pose(), r.x0(), r.y0(), r.x1(), r.y1(), r.argb());
                        }
                    }
                })) {
                    drawn = true;
                }
            }
        }
        lastDrawn = drawn ? queued[0] : 0;
        if (drawn) {
            if (frame.producerOrigin == null) CodexLinks.pointAt(frame.hovered);
            else CodexLinks.pointAtProducer(frame.hovered, frame.producerOrigin);
        }
        CodexLinks.pointAtLink(drawn ? frame.linkTarget : null, drawn ? frame.linkLabel : null);
        drawTooltip(frame);
    }
}
