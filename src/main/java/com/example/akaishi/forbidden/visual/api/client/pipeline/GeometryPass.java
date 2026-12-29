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
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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
        private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

        private final Matrix4f defaultPose;
        private final ByteBuffer data;
        private final long dataAddress;
        private final VertexConsumer consumer;
        private final Vector3f point = new Vector3f();
        private final Vector3f normal = new Vector3f();
        private int vertices;
        private boolean finished;

        Writer(Matrix4f defaultPose, ByteBuffer data) {
            this.defaultPose = defaultPose;
            this.data = data;
            this.dataAddress = data != null ? MemoryUtil.memAddress(data) : 0L;
            this.consumer = null;
        }

        Writer(Matrix4f defaultPose, VertexConsumer consumer) {
            this.defaultPose = defaultPose;
            this.data = null;
            this.dataAddress = 0L;
            this.consumer = consumer;
        }

        @Override
        public void vertex(Matrix4f pose, float x, float y, float z, float u, float v,
                           float r, float g, float b, float a) {
            // Vertex colors retain their byte precision in the pipeline stream.
            vertex(pose, x, y, z, u, v, packArgb(r, g, b, a));
        }

        public static int packArgb(float r, float g, float b, float a) {
            return (clampByte(a) << 24) | (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b);
        }

        public int remainingVertices() {
            return finished ? 0 : (GeometryStream.MAX_VERTICES - vertices);
        }

        static int clampByte(float channel) {
            if (!Float.isFinite(channel) || channel <= 0f) return 0;
            if (channel >= 1f) return 255;
            return (int) (channel * 255f + 0.5f);
        }

        static byte clampSignedByte(float channel) {
            if (!Float.isFinite(channel)) return 0;
            if (channel <= -1f) return -127;
            if (channel >= 1f) return 127;
            return (byte) Math.round(channel * 127f);
        }

        static int packRgbaNativeOrder(int argb) {
            int r = (argb >>> 16) & 0xFF;
            int g = (argb >>> 8) & 0xFF;
            int b = argb & 0xFF;
            int a = (argb >>> 24) & 0xFF;
            return LITTLE_ENDIAN
                    ? (r | (g << 8) | (b << 16) | (a << 24))
                    : ((r << 24) | (g << 16) | (b << 8) | a);
        }

        static int packNormalNativeOrder(byte nx, byte ny, byte nz) {
            int ux = nx & 0xFF;
            int uy = ny & 0xFF;
            int uz = nz & 0xFF;
            return LITTLE_ENDIAN
                    ? (ux | (uy << 8) | (uz << 16))
                    : ((ux << 24) | (uy << 16) | (uz << 8));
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
            writeEyeVertexUnchecked(point.x, point.y, point.z, u, v, argb, normal.x, normal.y, normal.z);
        }

        /**
         * Fast path for callers that already hold eye-space positions and unit eye-space normals,
         * avoiding redundant matrix multiplication and square-root normalization.
         */
        public void vertexEyeSpace(float px, float py, float pz, float u, float v, int argb,
                                   float enx, float eny, float enz) {
            if (finished) throw new IllegalStateException("Geometry writer is already finished");
            if (vertices >= GeometryStream.MAX_VERTICES) throw new IllegalStateException("Geometry vertex limit exceeded");
            if (!Float.isFinite(px) || !Float.isFinite(py) || !Float.isFinite(pz)
                    || !Float.isFinite(u) || !Float.isFinite(v)) {
                throw new IllegalArgumentException("Geometry vertex must be finite");
            }
            writeEyeVertexUnchecked(px, py, pz, u, v, argb, enx, eny, enz);
        }

        private void writeEyeVertexUnchecked(float px, float py, float pz, float u, float v, int argb,
                                             float enx, float eny, float enz) {
            if (consumer != null) {
                consumer.vertex(px, py, pz)
                        .color((argb >>> 16) & 255, (argb >>> 8) & 255, argb & 255, (argb >>> 24) & 255)
                        .uv(u, v)
                        .overlayCoords(OverlayTexture.NO_OVERLAY)
                        .uv2(LightTexture.FULL_BRIGHT)
                        .normal(enx, eny, enz)
                        .endVertex();
            } else {
                int byteOffset = data.position();
                int nextByteOffset = byteOffset + GeometryStream.STRIDE;
                if (nextByteOffset > data.limit()) {
                    throw new java.nio.BufferOverflowException();
                }
                long addr = dataAddress + byteOffset;
                MemoryUtil.memPutFloat(addr, px);
                MemoryUtil.memPutFloat(addr + 4L, py);
                MemoryUtil.memPutFloat(addr + 8L, pz);
                MemoryUtil.memPutInt(addr + 12L, packRgbaNativeOrder(argb));
                MemoryUtil.memPutFloat(addr + 16L, u);
                MemoryUtil.memPutFloat(addr + 20L, v);
                MemoryUtil.memPutInt(addr + 24L, packNormalNativeOrder(
                        clampSignedByte(enx), clampSignedByte(eny), clampSignedByte(enz)));
                data.position(nextByteOffset);
            }
            vertices++;
        }

        /** Bulk-copies pre-packed 28-byte off-heap vertices directly into the stream (or unpacks to vanilla). */
        void writePackedVertices(long srcAddress, int vertexCount) {
            if (vertexCount <= 0) return;
            if (finished) throw new IllegalStateException("Geometry writer is already finished");
            if (vertices + vertexCount > GeometryStream.MAX_VERTICES) {
                throw new IllegalStateException("Geometry vertex limit exceeded");
            }
            if (consumer != null) {
                for (int i = 0; i < vertexCount; i++) {
                    long addr = srcAddress + (long) i * GeometryStream.STRIDE;
                    float px = MemoryUtil.memGetFloat(addr);
                    float py = MemoryUtil.memGetFloat(addr + 4L);
                    float pz = MemoryUtil.memGetFloat(addr + 8L);
                    int r = MemoryUtil.memGetByte(addr + 12L) & 0xFF;
                    int g = MemoryUtil.memGetByte(addr + 13L) & 0xFF;
                    int b = MemoryUtil.memGetByte(addr + 14L) & 0xFF;
                    int a = MemoryUtil.memGetByte(addr + 15L) & 0xFF;
                    float u = MemoryUtil.memGetFloat(addr + 16L);
                    float v = MemoryUtil.memGetFloat(addr + 20L);
                    float nx = MemoryUtil.memGetByte(addr + 24L) / 127.0f;
                    float ny = MemoryUtil.memGetByte(addr + 25L) / 127.0f;
                    float nz = MemoryUtil.memGetByte(addr + 26L) / 127.0f;
                    consumer.vertex(px, py, pz)
                            .color(r, g, b, a)
                            .uv(u, v)
                            .overlayCoords(OverlayTexture.NO_OVERLAY)
                            .uv2(LightTexture.FULL_BRIGHT)
                            .normal(nx, ny, nz)
                            .endVertex();
                }
            } else {
                int byteOffset = data.position();
                int copyBytes = vertexCount * GeometryStream.STRIDE;
                int nextByteOffset = byteOffset + copyBytes;
                if (nextByteOffset > data.limit()) {
                    throw new java.nio.BufferOverflowException();
                }
                MemoryUtil.memCopy(srcAddress, dataAddress + byteOffset, copyBytes);
                data.position(nextByteOffset);
            }
            vertices += vertexCount;
        }

        public void quad(Matrix4f pose, float halfSize, int argb) {
            vertex(pose, -halfSize, -halfSize, 0, 0, 1, argb);
            vertex(pose, halfSize, -halfSize, 0, 1, 1, argb);
            vertex(pose, halfSize, halfSize, 0, 1, 0, argb);
            vertex(pose, -halfSize, halfSize, 0, 0, 0, argb);
        }
    }

}
