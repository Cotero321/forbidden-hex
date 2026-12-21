package com.example.akaishi.forbidden.visual.api.client.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.post.AfterWorldOverlay;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.internal.client.TintVertexConsumer;
import com.example.akaishi.forbidden.visual.internal.client.VisualPipelineShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** World-space preview of the blocks a caller wants a player to place. */
public final class StructureProjectionRenderer {
    private static final MultiBufferSource.BufferSource BUFFERS =
            MultiBufferSource.immediate(new BufferBuilder(4096));
    private static final double OUTLINE_INSET = 0.008;

    private StructureProjectionRenderer() {
    }

    public record Cell(BlockPos position, BlockState previewState, boolean obstructed) {
    }

    /** Colors use ARGB, including model opacity. */
    public record Style(int modelTint, int emptyOutline, int obstructionOutline) {
    }

    public record Context(PoseStack poses, Vec3 cameraPosition, Frustum frustum, List<Cell> cells, Style style) {
    }

    /** World graph path. Block models retain Minecraft's model/material renderer, while outlines use graph geometry. */
    public static void render(Context context,
            VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        boolean composited = PostComposite.inScope();
        boolean renderModels = ClientShaderCompatibility.allowsCustomPrograms()
                || (composited && !VisualLibrary.settings().forceVanillaRendering());
        renderModels(context, Minecraft.getInstance().getBlockRenderer(), renderModels, composited);
        var shader = VisualPipelineShaders.geometry();
        if (shader == null) return;
        GeometryPass.draw(shader, pass, GeometryPass.Primitive.LINES, GeometryPass.BlendMode.ALPHA,
                out -> renderOutlines(context, renderModels, out));
    }

    /**
     * Renders a miniature in caller-local coordinates. Apply the desired placement, size and rotation to the
     * pose first. Use this from a client render pass with depth; this method owns its draw batches.
     */
    public static void renderMiniature(PoseStack poses, List<Cell> cells, Style style) {
        Context context = new Context(poses, Vec3.ZERO, null, cells, style);
        boolean composited = PostComposite.inScope();
        boolean renderModels = AfterWorldOverlay.drawingScene() || ClientShaderCompatibility.allowsCustomPrograms()
                || (composited && !VisualLibrary.settings().forceVanillaRendering());
        renderModelsAndOutlines(context, Minecraft.getInstance().getBlockRenderer(), renderModels, composited);
    }

    private static void renderModelsAndOutlines(Context context, BlockRenderDispatcher blocks,
            boolean renderModels, boolean composited) {
        renderModels(context, blocks, renderModels, composited);
        renderOutlinesVanilla(context, renderModels);
    }

    private static void renderModels(Context context, BlockRenderDispatcher blocks,
            boolean renderModels, boolean composited) {
        RenderType translucent = composited ? CompositedTypes.BLOCKS : Sheets.translucentCullBlockSheet();
        if (renderModels) {
            VertexConsumer vertices = new TintVertexConsumer(BUFFERS.getBuffer(translucent), context.style().modelTint());
            try {
                for (Cell cell : context.cells()) {
                    if (isModel(cell) && visible(context.frustum(), new AABB(cell.position()))) {
                        renderModel(context, blocks, vertices, cell);
                    }
                }
            } finally {
                BUFFERS.endBatch(translucent);
            }
        }
    }

    private static void renderOutlinesVanilla(Context context, boolean renderModels) {
        RenderType lines = outlineLines();
        VertexConsumer outlines = BUFFERS.getBuffer(lines);
        try {
            for (Cell cell : context.cells()) {
                if (renderModels && isModel(cell)) {
                    continue;
                }
                AABB bounds = new AABB(cell.position());
                if (visible(context.frustum(), bounds)) {
                    Vec3 camera = context.cameraPosition();
                    AABB outline = cell.obstructed() ? bounds.inflate(OUTLINE_INSET) : bounds.deflate(OUTLINE_INSET);
                    int color = cell.obstructed() ? context.style().obstructionOutline() : context.style().emptyOutline();
                    LevelRenderer.renderLineBox(context.poses(), outlines, outline.move(-camera.x, -camera.y, -camera.z),
                            component(color, 16), component(color, 8), component(color, 0), component(color, 24));
                }
            }
        } finally {
            BUFFERS.endBatch(lines);
        }
    }

    private static void renderOutlines(Context context, boolean renderModels, EnergyGeometry.Sink out) {
        Vec3 camera = context.cameraPosition();
        var matrix = context.poses().last().pose();
        for (Cell cell : context.cells()) {
            if (renderModels && isModel(cell)) continue;
            AABB bounds = new AABB(cell.position());
            if (!visible(context.frustum(), bounds)) continue;
            AABB outline = cell.obstructed() ? bounds.inflate(OUTLINE_INSET) : bounds.deflate(OUTLINE_INSET);
            int color = cell.obstructed() ? context.style().obstructionOutline() : context.style().emptyOutline();
            Vec3[] corners = new Vec3[8];
            for (int i = 0; i < corners.length; i++) {
                corners[i] = new Vec3((i & 1) == 0 ? outline.minX : outline.maxX,
                        (i & 2) == 0 ? outline.minY : outline.maxY,
                        (i & 4) == 0 ? outline.minZ : outline.maxZ).subtract(camera);
            }
            float red = component(color, 16), green = component(color, 8);
            float blue = component(color, 0), alpha = component(color, 24);
            for (int i = 0; i < 8; i++) {
                for (int bit : new int[]{1, 2, 4}) {
                    if ((i & bit) != 0) continue;
                    Vec3 a = corners[i], b = corners[i | bit];
                    EnergyGeometry.vertex(out, matrix, (float) a.x, (float) a.y, (float) a.z,
                            0, 0, red, green, blue, alpha);
                    EnergyGeometry.vertex(out, matrix, (float) b.x, (float) b.y, (float) b.z,
                            0, 0, red, green, blue, alpha);
                }
            }
        }
    }

    public static RenderType outlineLines() {
        return PostComposite.inScope() ? CompositedTypes.LINES : RenderType.lines();
    }

    private static final class CompositedTypes extends RenderType {
        private static final RenderType BLOCKS = create("forbidden_hex_composited_projection_blocks", DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS, 4096, false, true, CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_CULL_SHADER)
                        .setTextureState(new TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, true))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .setOutputState(MAIN_TARGET)
                        .createCompositeState(false));

        private static final RenderType LINES = create("forbidden_hex_composited_projection_lines", DefaultVertexFormat.POSITION_COLOR_NORMAL,
                VertexFormat.Mode.LINES, 1024, false, false, CompositeState.builder()
                        .setShaderState(RENDERTYPE_LINES_SHADER)
                        .setLineState(DEFAULT_LINE)
                        .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .setOutputState(MAIN_TARGET)
                        .createCompositeState(false));

        private CompositedTypes() {
            super("forbidden_hex_composited_projection", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                    256, false, false, () -> {}, () -> {});
        }
    }

    private static boolean visible(Frustum frustum, AABB bounds) {
        return frustum == null || frustum.isVisible(bounds);
    }

    private static boolean isModel(Cell cell) {
        return !cell.obstructed() && cell.previewState().getRenderShape() == RenderShape.MODEL;
    }

    private static void renderModel(Context context, BlockRenderDispatcher blocks, VertexConsumer vertices, Cell cell) {
        BlockPos pos = cell.position();
        BlockState state = cell.previewState();
        PoseStack poses = context.poses();
        Vec3 camera = context.cameraPosition();
        poses.pushPose();
        try {
            poses.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
            blocks.getModelRenderer().renderModel(poses.last(), vertices, state, blocks.getBlockModel(state),
                    1.0f, 1.0f, 1.0f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        } finally {
            poses.popPose();
        }
    }

    private static float component(int argb, int shift) {
        return ((argb >>> shift) & 0xFF) / 255.0f;
    }

}
