package com.example.akaishi.forbidden.visual.api.client.pipeline;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Generic multi-channel off-heap 28-byte geometry batcher for {@link GeometryPass}.
 *
 * <p>Packs eye-space vertices directly into the native 28-byte {@link GeometryStream} binary layout
 * during collection so flushing into {@link GeometryPass#tryEffect} reduces to a single off-heap
 * {@link MemoryUtil#memCopy} per {@code (material, texture, overrides, smooth)} channel with zero
 * redundant matrix transforms or heap-array copies.</p>
 */
public final class PipelineGeometryBatch implements AutoCloseable {
    private static final int STRIDE = GeometryStream.STRIDE;
    private static final int MAX_QUAD_VERTICES = (GeometryPass.MAX_VERTICES / 4) * 4;
    /** Maximum vertices retained per channel per frame (8 full stream batches = 524,256 vertices). */
    public static final int MAX_CHANNEL_VERTICES = MAX_QUAD_VERTICES * 8;
    private static final int INITIAL_CHANNEL_VERTICES = 256;

    private record ChannelKey(ResourceLocation material, ResourceLocation texture,
                              Map<String, Float> overrides, boolean smooth) { }

    private final Map<ChannelKey, Channel> channels = new LinkedHashMap<>();

    public PipelineGeometryBatch() {
    }

    /** Returns a reusable 28-byte off-heap sink for the given material and texture. */
    public EnergyGeometry.Sink sink(ResourceLocation material, ResourceLocation texture) {
        return sink(material, texture, Map.of(), false);
    }

    /** Returns a reusable 28-byte off-heap sink for the given material, texture, uniform overrides, and filtering. */
    public EnergyGeometry.Sink sink(ResourceLocation material, ResourceLocation texture,
                                    Map<String, Float> overrides, boolean smooth) {
        return channel(material, texture, overrides, smooth);
    }

    /**
     * Collects vertices for one submission into the matching 28-byte off-heap channel, rolling back
     * any trailing incomplete quad ({@code written & 3}) so a partial emitter cannot corrupt later
     * submissions on the same channel.
     *
     * @return {@code true} if at least one complete quad (4 vertices) was added
     */
    public boolean submit(ResourceLocation material, ResourceLocation texture,
                          Consumer<EnergyGeometry.Sink> emitter) {
        return submit(material, texture, Map.of(), false, emitter);
    }

    /**
     * Collects vertices for one submission into the matching 28-byte off-heap channel, rolling back
     * any trailing incomplete quad ({@code written & 3}).
     *
     * @return {@code true} if at least one complete quad (4 vertices) was added
     */
    public boolean submit(ResourceLocation material, ResourceLocation texture,
                          Map<String, Float> overrides, boolean smooth,
                          Consumer<EnergyGeometry.Sink> emitter) {
        Objects.requireNonNull(emitter, "emitter");
        Channel ch = channel(material, texture, overrides, smooth);
        ch.abortPendingQuad();
        int before = ch.committedVertices;
        emitter.accept(ch);
        ch.abortPendingQuad();
        return ch.committedVertices > before;
    }

    private Channel channel(ResourceLocation material, ResourceLocation texture,
                            Map<String, Float> overrides, boolean smooth) {
        Objects.requireNonNull(material, "material");
        Objects.requireNonNull(texture, "texture");
        Map<String, Float> safeOverrides = (overrides == null || overrides.isEmpty())
                ? Map.of()
                : Map.copyOf(overrides);
        ChannelKey key = new ChannelKey(material, texture, safeOverrides, smooth);
        return channels.computeIfAbsent(key, Channel::new);
    }

    /** Resets vertex counts across all channels while keeping direct buffers warm for next frame. */
    public void reset() {
        for (Channel channel : channels.values()) {
            channel.reset();
        }
    }

    /** True when no channel currently holds at least one complete quad (4 vertices). */
    public boolean isEmpty() {
        for (Channel channel : channels.values()) {
            if (channel.quadVertexCount() > 0) return false;
        }
        return true;
    }

    /** Flushes every non-empty channel in insertion order, truncating any trailing incomplete quad. */
    public void flush(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        for (Channel channel : channels.values()) {
            channel.flush(pass);
        }
    }

    /** Releases all channel references. Direct buffers are GC-managed via {@link BufferUtils}. */
    @Override
    public void close() {
        channels.clear();
    }

    /** Exposed package-privately for bit-exact off-heap parity verification. */
    ByteBuffer channelBufferForTest(ResourceLocation material, ResourceLocation texture) {
        Channel channel = channels.get(new ChannelKey(material, texture, Map.of(), false));
        if (channel == null) return null;
        return channel.snapshotSlice();
    }

    private static final class Channel implements EnergyGeometry.Sink {
        private final ChannelKey key;
        private ByteBuffer buffer;
        private long address;
        private int capacityVertices;
        private int committedVertices;
        private int pendingCount;
        private boolean pendingInvalid;
        private final Vector3f point = new Vector3f();
        private final Vector3f normal = new Vector3f();

        Channel(ChannelKey key) {
            this.key = key;
            this.capacityVertices = INITIAL_CHANNEL_VERTICES;
            this.buffer = BufferUtils.createByteBuffer(capacityVertices * STRIDE);
            this.address = MemoryUtil.memAddress(buffer);
        }

        void reset() {
            committedVertices = 0;
            pendingCount = 0;
            pendingInvalid = false;
        }

        void abortPendingQuad() {
            pendingCount = 0;
            pendingInvalid = false;
        }

        int quadVertexCount() {
            return committedVertices;
        }

        ByteBuffer snapshotSlice() {
            int bytes = committedVertices * STRIDE;
            ByteBuffer dup = buffer.duplicate();
            dup.position(0).limit(bytes);
            return dup;
        }

        @Override
        public void vertex(Matrix4f pose, float x, float y, float z, float u, float v,
                           float r, float g, float b, float a) {
            if (committedVertices >= MAX_CHANNEL_VERTICES) return;
            int slot = pendingCount;
            pose.transformPosition(x, y, z, point);
            boolean valid = !pendingInvalid && point.isFinite() && Float.isFinite(u) && Float.isFinite(v);
            if (!valid) {
                if (slot == 3) {
                    pendingCount = 0;
                    pendingInvalid = false;
                } else {
                    pendingInvalid = true;
                    pendingCount = slot + 1;
                }
                return;
            }
            pose.transformDirection(0f, 0f, 1f, normal);
            float normalLenSq = normal.lengthSquared();
            if (Float.isFinite(normalLenSq) && normalLenSq > 1.0e-12f) {
                normal.mul((float) (1.0 / Math.sqrt(normalLenSq)));
            } else {
                normal.set(0f, 0f, 1f);
            }
            if (committedVertices + 4 > capacityVertices) {
                grow();
            }
            int argb = (GeometryPass.Writer.clampByte(a) << 24)
                    | (GeometryPass.Writer.clampByte(r) << 16)
                    | (GeometryPass.Writer.clampByte(g) << 8)
                    | GeometryPass.Writer.clampByte(b);
            long dst = address + (long) (committedVertices + slot) * STRIDE;
            MemoryUtil.memPutFloat(dst, point.x);
            MemoryUtil.memPutFloat(dst + 4L, point.y);
            MemoryUtil.memPutFloat(dst + 8L, point.z);
            MemoryUtil.memPutInt(dst + 12L, GeometryPass.Writer.packRgbaNativeOrder(argb));
            MemoryUtil.memPutFloat(dst + 16L, u);
            MemoryUtil.memPutFloat(dst + 20L, v);
            MemoryUtil.memPutInt(dst + 24L, GeometryPass.Writer.packNormalNativeOrder(
                    GeometryPass.Writer.clampSignedByte(normal.x),
                    GeometryPass.Writer.clampSignedByte(normal.y),
                    GeometryPass.Writer.clampSignedByte(normal.z)));
            if (slot == 3) {
                committedVertices += 4;
                pendingCount = 0;
            } else {
                pendingCount = slot + 1;
            }
        }

        private void grow() {
            int nextCapacity = Math.min(MAX_CHANNEL_VERTICES, capacityVertices * 2);
            ByteBuffer nextBuffer = BufferUtils.createByteBuffer(nextCapacity * STRIDE);
            long nextAddress = MemoryUtil.memAddress(nextBuffer);
            MemoryUtil.memCopy(address, nextAddress, (long) (committedVertices + pendingCount) * STRIDE);
            buffer = nextBuffer;
            address = nextAddress;
            capacityVertices = nextCapacity;
        }

        void flush(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
            abortPendingQuad();
            int total = committedVertices;
            if (total <= 0) return;
            final long baseAddr = address;
            for (int offset = 0; offset < total; offset += MAX_QUAD_VERTICES) {
                final int chunkVertices = Math.min(MAX_QUAD_VERTICES, total - offset);
                final long chunkAddr = baseAddr + (long) offset * STRIDE;
                GeometryPass.tryEffect(pass, key.material, key.texture, key.overrides, key.smooth,
                        writer -> writer.writePackedVertices(chunkAddr, chunkVertices));
            }
        }
    }
}
