package com.example.akaishi.forbidden.visual.api.client.pipeline;

import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.material.VisualMaterial;
import com.example.akaishi.forbidden.visual.internal.client.RenderTrace;
import com.example.akaishi.forbidden.visual.internal.client.VisualPipelineShaders;
import net.minecraft.client.renderer.texture.AbstractTexture;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;

import java.nio.ByteBuffer;
import java.util.Map;
import java.util.Objects;
import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
import java.util.function.Consumer;

/** World geometry on a pipeline-owned stream. Only call inside the graph executor's state scope. */
public final class GeometryPass {
    public enum Primitive {
        LINES(2), TRIANGLES(3), QUADS(4);

        private final int groupSize;

        Primitive(int groupSize) {
            this.groupSize = groupSize;
        }
    }

    public enum BlendMode { OPAQUE, ALPHA, ADDITIVE }

    private static GeometryStream stream;
    private static final Matrix4f IDENTITY = new Matrix4f();

    private GeometryPass() { }

    static void release() {
        if (stream != null) {
            stream.close();
            stream = null;
        }
    }

    /** Emits camera-relative positions. The captured camera rotation is applied once. */
    public static void draw(ShaderInstance shader, VisualRenderGraph.PassContext<VisualPipelineFrame> pass,
                            Primitive primitive, BlendMode blendMode, Consumer<Writer> emit) {
        if (shader == null || shader != VisualPipelineShaders.geometry()) {
            throw new IllegalStateException("Pipeline geometry program unavailable for this view");
        }
        submit(shader, pass, primitive, blendMode, null, emit);
    }

    /** Only the additive energy program has the position, color, UV and ordering contract used here. */
    public static boolean supportsEnergy(ResourceLocation id) {
        var material = VisualMaterials.get(id);
        return material.pipeline() == VisualMaterial.Pipeline.ENERGY_ADDITIVE
                && material.shader().equals(ClientVisualShaders.ENERGY) && supportsMaterial(id);
    }

    public static boolean supportsMaterial(ResourceLocation id) {
        var material = VisualMaterials.get(id);
        return !VisualLibrary.settings().forceVanillaRendering()
                && material.pipeline() != VisualMaterial.Pipeline.EMISSIVE_ALPHA
                && ClientVisualShaders.streamAvailable(material.shader());
    }

    public static void drawEnergy(VisualRenderGraph.PassContext<VisualPipelineFrame> pass,
                                  ResourceLocation id, ResourceLocation texture, Consumer<Writer> emit) {
        RenderSystem.assertOnRenderThread();
        if (!supportsEnergy(id)) throw new IllegalStateException("Incompatible energy material " + id);
        var material = VisualMaterials.get(id);
        drawMaterial(pass, id, material, texture, false, emit);
    }

    /** False means no vertices were requested. Once emission starts, failure must never replay the batch. */
    public static boolean tryEffect(VisualRenderGraph.PassContext<VisualPipelineFrame> pass,
                                    ResourceLocation id, ResourceLocation texture, Map<String, Float> overrides,
                                    boolean smooth, Consumer<Writer> emit) {
        RenderSystem.assertOnRenderThread();
        var base = VisualMaterials.get(id);
        if (VisualLibrary.settings().forceVanillaRendering()
                || base.pipeline() == VisualMaterial.Pipeline.EMISSIVE_ALPHA
                || !ClientVisualShaders.streamAvailable(base.shader())) return false;
        drawMaterial(pass, id, VisualRenderTypes.effectMaterial(base, overrides), texture, smooth, emit);
        return true;
    }

    private static void drawMaterial(VisualRenderGraph.PassContext<VisualPipelineFrame> pass, ResourceLocation id,
                                     VisualMaterial material, ResourceLocation texture, boolean smooth,
                                     Consumer<Writer> emit) {
        if (RenderTrace.active()) RenderTrace.material(id, material.shader(), ClientVisualShaders.reason(material));
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        var image = Minecraft.getInstance().getTextureManager().getTexture(Objects.requireNonNull(texture));
        if (pass.resource(output(pass)).textureId() == image.getId()) {
            throw new IllegalStateException("Geometry feedback loop");
        }
        image.setBlurMipmap(smooth, false);
        try {
            var shader = ClientVisualShaders.bind(material);
            if (material.shader().equals(ClientVisualShaders.ASTRAL_FLOW)
                    || ClientVisualShaders.supportsSoftIntersection(material.shader())) {
                shader.setSampler("Sampler1", RenderSystem.getShaderTexture(1));
            }
            var blend = material.pipeline() == VisualMaterial.Pipeline.ENERGY_ADDITIVE
                    ? BlendMode.ADDITIVE : BlendMode.ALPHA;
            submit(shader, pass, Primitive.QUADS, blend, image, emit);
        } finally {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            image.restoreLastBlurMipmap();
        }
    }

    private static String output(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        if (pass.writes(VisualRenderGraph.HOST_OUTPUT)) return VisualRenderGraph.HOST_OUTPUT;
        if (pass.writes(VisualRenderGraph.HOST_SURFACE)) return VisualRenderGraph.HOST_SURFACE;
        throw new IllegalArgumentException("World geometry requires the depth-tested host output");
    }

    private static void submit(ShaderInstance shader, VisualRenderGraph.PassContext<VisualPipelineFrame> pass,
                               Primitive primitive, BlendMode blendMode, AbstractTexture texture, Consumer<Writer> emit) {
        RenderSystem.assertOnRenderThread();
        Objects.requireNonNull(shader, "shader");
        Objects.requireNonNull(primitive, "primitive");
        Objects.requireNonNull(blendMode, "blend mode");
        output(pass);
        var frame = pass.frame();
        if (stream == null) stream = new GeometryStream();
        var batch = stream;
        var writer = new Writer(frame.poseStack().last().pose(), batch.begin());
        try {
            emit.accept(writer);
            if (writer.vertices == 0) return;
            if (writer.vertices % primitive.groupSize != 0) {
                throw new IllegalStateException("Incomplete " + primitive + " geometry");
            }
            if (primitive == Primitive.QUADS && blendMode == BlendMode.ALPHA) batch.sortQuads();
            shader.PROJECTION_MATRIX.set(frame.projection());
            if (texture != null) {
                GlStateManager._activeTexture(GL13.GL_TEXTURE0);
                shader.setSampler("Sampler0", texture);
                shader.MODEL_VIEW_MATRIX.set(RenderSystem.getModelViewMatrix());
                shader.COLOR_MODULATOR.set(RenderSystem.getShaderColor());
                shader.FOG_START.set(RenderSystem.getShaderFogStart());
                shader.FOG_END.set(RenderSystem.getShaderFogEnd());
                shader.FOG_SHAPE.set(RenderSystem.getShaderFogShape().getIndex());
            }
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);
            try {
                shader.apply();
                RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
                // Textured MaterialShader.apply has already installed the material's exact blend factors.
                if (texture == null || blendMode == BlendMode.ADDITIVE) configureBlend(blendMode);
                batch.draw(primitive);
            } finally {
                shader.clear();
            }
        } finally {
            writer.finished = true;
            batch.end();
        }
    }

    private static void configureBlend(BlendMode blendMode) {
        switch (blendMode) {
            case OPAQUE -> RenderSystem.disableBlend();
            case ALPHA -> {
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                        GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            }
            case ADDITIVE -> {
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE,
                        GL11.GL_ONE, GL11.GL_ONE);
            }
        }
    }

    /** Colors are ARGB. Explicit poses already include the frame view. */
    public static final class Writer implements com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink {
        private final Matrix4f defaultPose;
        private final ByteBuffer data;
        private final Vector3f point = new Vector3f();
        private int vertices;
        private boolean finished;

        Writer(Matrix4f defaultPose, ByteBuffer data) {
            this.defaultPose = defaultPose;
            this.data = data;
        }

        @Override
        public void vertex(Matrix4f pose, float x, float y, float z, float u, float v,
                           float r, float g, float b, float a) {
            // VertexConsumer.color(float, ...) truncates the four channels to bytes.
            int argb = ((int) (a * 255) << 24) | (((int) (r * 255) & 255) << 16)
                    | (((int) (g * 255) & 255) << 8) | ((int) (b * 255) & 255);
            vertex(pose, x, y, z, u, v, argb);
        }

        public void vertex(float x, float y, float z, int argb) {
            vertex(defaultPose, x, y, z, 0, 0, argb);
        }

        /** Adds already camera-transformed, unprojected pass coordinates with UVs. */
        public void vertex(float x, float y, float z, float u, float v, int argb) {
            vertex(IDENTITY, x, y, z, u, v, argb);
        }

        public void vertex(Matrix4f pose, float x, float y, float z, float u, float v, int argb) {
            if (finished) throw new IllegalStateException("Geometry writer is already finished");
            if (vertices >= GeometryStream.MAX_VERTICES) throw new IllegalStateException("Geometry vertex limit exceeded");
            pose.transformPosition(x, y, z, point);
            if (!point.isFinite() || !Float.isFinite(u) || !Float.isFinite(v)) {
                throw new IllegalArgumentException("Geometry vertex must be finite");
            }
            data.putFloat(point.x).putFloat(point.y).putFloat(point.z);
            data.put((byte) (argb >>> 16)).put((byte) (argb >>> 8)).put((byte) argb).put((byte) (argb >>> 24));
            data.putFloat(u).putFloat(v);
            // EnergyGeometry supplies a fixed +Y normal to flat effect layers, including astral flow.
            data.put((byte) 0).put((byte) 127).put((byte) 0).put((byte) 0);
            vertices++;
        }

        public void quad(Matrix4f pose, float halfSize, int argb) {
            vertex(pose, -halfSize, -halfSize, 0, 0, 1, argb);
            vertex(pose, halfSize, -halfSize, 0, 1, 1, argb);
            vertex(pose, halfSize, halfSize, 0, 1, 0, argb);
            vertex(pose, -halfSize, halfSize, 0, 0, 0, argb);
        }
    }
}
