package com.example.akaishi.forbidden.visual.api.client.pipeline;

import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.material.VisualMaterial;
import com.example.akaishi.forbidden.visual.internal.client.RenderTrace;
import com.example.akaishi.forbidden.visual.internal.client.VisualPipelineShaders;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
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

    /** Maximum vertices accepted per single stream draw batch. */
    public static final int MAX_VERTICES = GeometryStream.MAX_VERTICES;

    private static GeometryStream stream;
    private static BufferBuilder vanillaBuffer;
    private static final Matrix4f IDENTITY = new Matrix4f();

    private GeometryPass() { }

    static void release() {
        if (stream != null) {
            stream.close();
            stream = null;
        }
        if (vanillaBuffer != null && vanillaBuffer.building()) {
            // Abort active draw state while retaining the native off-heap allocation for reuse.
            vanillaBuffer.end().release();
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
                && ClientVisualShaders.streamAvailable(material.shader());
    }

    /** True when {@link #tryEffect} can draw this (material, texture) pair via either shader or vanilla fallback. */
    public static boolean canDrawEffect(ResourceLocation id, ResourceLocation texture) {
        var base = VisualMaterials.get(id);
        if (VisualLibrary.settings().forceVanillaRendering()
                || !ClientVisualShaders.streamAvailable(base.shader())) {
            return canDrawVanilla(base, texture);
        }
        return true;
    }

    public static void drawEnergy(VisualRenderGraph.PassContext<VisualPipelineFrame> pass,
                                  ResourceLocation id, ResourceLocation texture, Consumer<Writer> emit) {
        RenderSystem.assertOnRenderThread();
        var material = VisualMaterials.get(id);
        if (material.pipeline() != VisualMaterial.Pipeline.ENERGY_ADDITIVE
                || !material.shader().equals(ClientVisualShaders.ENERGY)) {
            throw new IllegalStateException("Incompatible energy material " + id);
        }
        tryEffect(pass, id, texture, Map.of(), false, emit);
    }

    /** False means no vertices were requested or a procedural shader is unavailable without a texture fallback. */
    public static boolean tryEffect(VisualRenderGraph.PassContext<VisualPipelineFrame> pass,
                                    ResourceLocation id, ResourceLocation texture, Map<String, Float> overrides,
                                    boolean smooth, Consumer<Writer> emit) {
        RenderSystem.assertOnRenderThread();
        var base = VisualMaterials.get(id);
        if (VisualLibrary.settings().forceVanillaRendering()
                || !ClientVisualShaders.streamAvailable(base.shader())) {
            if (!canDrawVanilla(base, texture)) return false;
            return drawVanilla(pass, id, base, texture, smooth, emit);
        }
        return drawMaterial(pass, id, VisualRenderTypes.effectMaterial(base, overrides), texture, smooth, emit);
    }

    private static boolean canDrawVanilla(VisualMaterial base, ResourceLocation texture) {
        return !EnergyGeometry.WHITE.equals(texture)
                || base.shader().equals(ClientVisualShaders.ENERGY)
                || base.shader().equals(ClientVisualShaders.ASTRAL_FLOW)
                || base.shader().equals(ClientVisualShaders.SIGIL_WEAVE);
    }

    private static boolean drawVanilla(VisualRenderGraph.PassContext<VisualPipelineFrame> pass, ResourceLocation id,
                                       VisualMaterial material, ResourceLocation texture, boolean smooth,
                                       Consumer<Writer> emit) {
        if (RenderTrace.active()) RenderTrace.material(id, material.shader(), ClientVisualShaders.reason(material));
        output(pass);
        Objects.requireNonNull(texture, "texture");
        var frame = pass.frame();
        if (vanillaBuffer == null) vanillaBuffer = new BufferBuilder(4096);
        else if (vanillaBuffer.building()) vanillaBuffer.end().release();
        var type = VisualRenderTypes.vanillaEffect(texture,
                material.pipeline() == VisualMaterial.Pipeline.ENERGY_ADDITIVE, smooth);
        vanillaBuffer.begin(type.mode(), type.format());
        var writer = new Writer(frame.poseStack().last().pose(), vanillaBuffer);
        boolean ready = false;
        try {
            emit.accept(writer);
            if (writer.vertices == 0) return false;
            if (writer.vertices % Primitive.QUADS.groupSize != 0) {
                throw new IllegalStateException("Incomplete QUADS geometry");
            }
            ready = true;
        } finally {
            writer.finished = true;
            if (!ready && vanillaBuffer.building()) vanillaBuffer.end().release();
        }
        var prevProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        var prevSort = RenderSystem.getVertexSorting();
        boolean restoreProj = !prevProj.equals(frame.projection(), 1e-6f);
        if (restoreProj) RenderSystem.setProjectionMatrix(frame.projection(), prevSort);
        try {
            type.end(vanillaBuffer, prevSort);
        } finally {
            if (restoreProj) RenderSystem.setProjectionMatrix(prevProj, prevSort);
        }
        return true;
    }

    private static boolean drawMaterial(VisualRenderGraph.PassContext<VisualPipelineFrame> pass, ResourceLocation id,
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
                int sampler1 = RenderSystem.getShaderTexture(1);
                if (sampler1 > 0) {
                    shader.setSampler("Sampler1", sampler1);
                } else {
                    shader.setSampler("Sampler1",
                            Minecraft.getInstance().getTextureManager().getTexture(EnergyGeometry.WHITE));
                }
            }
            var blend = material.pipeline() == VisualMaterial.Pipeline.ENERGY_ADDITIVE
                    ? BlendMode.ADDITIVE : BlendMode.ALPHA;
            return submit(shader, pass, Primitive.QUADS, blend, image, emit);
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

    private static boolean submit(ShaderInstance shader, VisualRenderGraph.PassContext<VisualPipelineFrame> pass,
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
            if (writer.vertices == 0) return false;
            if (writer.vertices % primitive.groupSize != 0) {
                throw new IllegalStateException("Incomplete " + primitive + " geometry");
            }
            if (primitive == Primitive.QUADS && blendMode == BlendMode.ALPHA) batch.sortQuads();
            shader.PROJECTION_MATRIX.set(frame.projection());
            if (texture != null) {
                GlStateManager._activeTexture(GL13.GL_TEXTURE0);
                if (ClientVisualShaders.hasSampler0(shader))
                    shader.setSampler("Sampler0", texture);
                shader.MODEL_VIEW_MATRIX.set(IDENTITY);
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
                // Material descriptors describe assets. The graph owns the exact factors for both color and alpha paths.
                configureBlend(blendMode);
                batch.draw(primitive);
            } finally {
                shader.clear();
            }
            return true;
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
                        GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            }
        }
    }

    /** Colors are ARGB. Explicit poses already include the frame view. */
    public static final class Writer implements com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink {
        private final Matrix4f defaultPose;
        private final ByteBuffer data;
        private final VertexConsumer consumer;
        private final Vector3f point = new Vector3f();
        private final Vector3f normal = new Vector3f();
        private int vertices;
        private boolean finished;

        Writer(Matrix4f defaultPose, ByteBuffer data) {
            this.defaultPose = defaultPose;
            this.data = data;
            this.consumer = null;
        }

        Writer(Matrix4f defaultPose, VertexConsumer consumer) {
            this.defaultPose = defaultPose;
            this.data = null;
            this.consumer = consumer;
        }

        @Override
        public void vertex(Matrix4f pose, float x, float y, float z, float u, float v,
                           float r, float g, float b, float a) {
            // Vertex colors retain their byte precision in the pipeline stream.
            int argb = (clampByte(a) << 24) | (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b);
            vertex(pose, x, y, z, u, v, argb);
        }

        private static int clampByte(float channel) {
            if (!Float.isFinite(channel) || channel <= 0f) return 0;
            if (channel >= 1f) return 255;
            return (int) (channel * 255f + 0.5f);
        }

        private static byte clampSignedByte(float channel) {
            if (!Float.isFinite(channel)) return 0;
            if (channel <= -1f) return -127;
            if (channel >= 1f) return 127;
            return (byte) Math.round(channel * 127f);
        }

        public void vertex(float x, float y, float z, int argb) {
            vertex(defaultPose, x, y, z, 0, 0, argb);
        }

        /** Adds already camera-transformed, unprojected pass coordinates with UVs. */
        public void vertex(float x, float y, float z, float u, float v, int argb) {
            vertex(IDENTITY, x, y, z, u, v, argb);
        }

        public void vertex(Matrix4f pose, float x, float y, float z, float u, float v, int argb) {
            // EnergyGeometry authors planar parts in local XY facing +Z; transform into eye space alongside Position.
            vertex(pose, x, y, z, u, v, argb, 0f, 0f, 1f);
        }

        public void vertex(Matrix4f pose, float x, float y, float z, float u, float v, int argb,
                           float nx, float ny, float nz) {
            if (finished) throw new IllegalStateException("Geometry writer is already finished");
            if (vertices >= GeometryStream.MAX_VERTICES) throw new IllegalStateException("Geometry vertex limit exceeded");
            pose.transformPosition(x, y, z, point);
            if (!point.isFinite() || !Float.isFinite(u) || !Float.isFinite(v)) {
                throw new IllegalArgumentException("Geometry vertex must be finite");
            }
            pose.transformDirection(nx, ny, nz, normal);
            float normalLenSq = normal.lengthSquared();
            if (Float.isFinite(normalLenSq) && normalLenSq > 1.0e-12f) {
                normal.mul((float) (1.0 / Math.sqrt(normalLenSq)));
            } else {
                normal.set(0f, 0f, 1f);
            }
            if (consumer != null) {
                consumer.vertex(point.x, point.y, point.z)
                        .color((argb >>> 16) & 255, (argb >>> 8) & 255, argb & 255, (argb >>> 24) & 255)
                        .uv(u, v)
                        .overlayCoords(OverlayTexture.NO_OVERLAY)
                        .uv2(LightTexture.FULL_BRIGHT)
                        .normal(normal.x, normal.y, normal.z)
                        .endVertex();
            } else {
                data.putFloat(point.x).putFloat(point.y).putFloat(point.z);
                data.put((byte) (argb >>> 16)).put((byte) (argb >>> 8)).put((byte) argb).put((byte) (argb >>> 24));
                data.putFloat(u).putFloat(v);
                data.put(clampSignedByte(normal.x))
                        .put(clampSignedByte(normal.y))
                        .put(clampSignedByte(normal.z))
                        .put((byte) 0);
            }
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
