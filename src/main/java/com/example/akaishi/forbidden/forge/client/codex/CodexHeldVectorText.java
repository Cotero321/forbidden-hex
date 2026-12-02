package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.mojang.blaze3d.systems.RenderSystem;
import com.ssakuracotero.umbralib.api.client.text.VectorFont;
import com.ssakuracotero.umbralib.api.client.text.VectorFonts;
import com.ssakuracotero.umbralib.api.client.text.VectorText;
import net.minecraft.resources.ResourceLocation;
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
        private Matrix4f clip;
        private Vector4f projected;

        private Frame(VectorFont font, Matrix4f projection, Matrix4f modelView) {
            this.font = font;
            this.projection = projection;
            this.modelView = modelView;
        }

        VectorFont font() {
            return font;
        }

        /**
         * 记一个字：字格左缘 {@code x}、行顶 {@code y}、宽 {@code cell}，每 em {@code size} 个画布单位，坐标在
         * {@code pose} 里。字体缺这个字时返回 false，调用方改用原版字形
         */
        boolean cell(Matrix4f pose, int codepoint, float x, float y, float cell, float size, int argb) {
            return cell(pose, codepoint, x, y, cell, size, argb, 0f);
        }

        /** 同上，另按 {@code blur}（em）模糊；0 为清晰 */
        boolean cell(Matrix4f pose, int codepoint, float x, float y, float cell, float size, int argb, float blur) {
            if (!font.has(codepoint)) {
                return false;
            }
            if (!covered(pose, x + cell * 0.5f, y + size * 0.5f)) {
                items.add(new Cell(pose, codepoint, x, y, cell, size, argb, blur));
            }
            return true;
        }

        /** 记一块纯色矩形（选框），边缘抗锯齿；先记的压在后记的字下面 */
        void rect(Matrix4f pose, float x0, float y0, float x1, float y1, int argb) {
            if (paper.isEmpty() && arm.isEmpty()) {
                items.add(new Rect(pose, x0, y0, x1, y1, argb));
                return;
            }
            int strips = 8;
            float stripWidth = (x1 - x0) / strips;
            for (int i = 0; i < strips; i++) {
                float a = x0 + stripWidth * i;
                if (!covered(pose, a + stripWidth * 0.5f, (y0 + y1) * 0.5f)) {
                    items.add(new Rect(pose, a, y0, a + stripWidth, y1, argb));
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
            Vector4f point = project(pose, x, y, 0);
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
                return point.w > 0 && a.w > 0 && b.w > 0 && c.w > 0 && d.w > 0
                        && (contains(point, a, b, c, depth) || contains(point, a, c, d, depth));
            }

            private static boolean contains(Vector4f point, Vector4f a, Vector4f b, Vector4f c, boolean depth) {
                float bx = b.x - a.x, by = b.y - a.y, cx = c.x - a.x, cy = c.y - a.y;
                float area = bx * cy - by * cx;
                if (Math.abs(area) < 1e-6f) {
                    return false;
                }
                float x = point.x - a.x, y = point.y - a.y;
                float u = (x * cy - y * cx) / area;
                float v = (bx * y - by * x) / area;
                return u >= 0 && v >= 0 && u + v <= 1
                        && (!depth || point.z >= a.z + u * (b.z - a.z) + v * (c.z - a.z));
            }
        }
    }

    private sealed interface Item permits Cell, Rect {
    }

    private record Cell(Matrix4f pose, int codepoint, float x, float y, float cell, float size, int argb,
                        float blur) implements Item {
    }

    private record Rect(Matrix4f pose, float x0, float y0, float x1, float y1, int argb) implements Item {
    }

    /**
     * 挂点里画字前调用：本帧可用时开一份新记录并返回，否则返回 null（书页用原版字体与原版选框）。只在渲染线程调用
     */
    static Frame begin() {
        current = null;
        if (!VectorText.availableAfterWorld()) {
            return null;
        }
        VectorFont font = VectorFonts.get(FONT);
        if (font == null || font.textureId() < 0) {
            return null;
        }
        Frame frame = new Frame(font, new Matrix4f(RenderSystem.getProjectionMatrix()),
                new Matrix4f(RenderSystem.getModelViewMatrix()));
        current = frame;
        return frame;
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            current = null;
            lastDrawn = 0;
        }
    }

    /** HIGH：先于同阶段的其他监听（如复核截图，LOWEST）把字叠上，截到的画面才含矢量字 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        Frame frame = current;
        current = null;
        if (frame == null || frame.items.isEmpty()) {
            return;
        }
        int[] queued = {0};
        boolean drawn = VectorText.draw(frame.font, frame.projection, frame.modelView, sink -> {
            for (Item item : frame.items) {
                if (item instanceof Cell c) {
                    if (sink.cell(c.pose(), c.codepoint(), c.x(), c.y(), c.cell(), c.size(), c.argb(), c.blur())) {
                        queued[0]++;
                    }
                } else if (item instanceof Rect r) {
                    sink.rect(r.pose(), r.x0(), r.y0(), r.x1(), r.y1(), r.argb());
                }
            }
        });
        lastDrawn = drawn ? queued[0] : 0;
    }
}
