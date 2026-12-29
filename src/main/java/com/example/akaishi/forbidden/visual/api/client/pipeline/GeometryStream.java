package com.example.akaishi.forbidden.visual.api.client.pipeline;

import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.ints.IntArrays;
import it.unimi.dsi.fastutil.ints.IntComparator;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/** One render-thread stream shared by world passes. The graph executor restores the host VAO/VBO. */
final class GeometryStream implements AutoCloseable {
    /** Multiple of 12 (2, 3, 4) strictly below 0xFFFF to avoid GL_PRIMITIVE_RESTART_FIXED_INDEX on UNSIGNED_SHORT. */
    static final int MAX_VERTICES = 65_532;
    static final int STRIDE = 28; // position, RGBA8, UV, signed normalized XYZ normal + pad
    private static final int QUAD_STRIDE = 4 * STRIDE; // 112 bytes
    private static final int MAX_QUADS = MAX_VERTICES / 4; // 16,383
    private static final int RING_SLOTS = 3;
    private static final long BUFFER_BYTES = (long) MAX_VERTICES * STRIDE;

    private final ByteBuffer data = BufferUtils.createByteBuffer(MAX_VERTICES * STRIDE);
    private final long dataAddress = MemoryUtil.memAddress(data);
    private final ByteBuffer quadScratch = BufferUtils.createByteBuffer(QUAD_STRIDE);
    private final long quadScratchAddress = MemoryUtil.memAddress(quadScratch);

    // Preallocated primitive arrays for zero-allocation translucent quad sorting
    private final float[] sortDistSq = new float[MAX_QUADS];
    private final int[] sortOrder = new int[MAX_QUADS];
    private final int[] sortScratch = new int[MAX_QUADS];
    private final IntComparator sortComparator = (a, b) -> Float.compare(sortDistSq[b], sortDistSq[a]);

    // 3-slot rotating VAO/VBO ring sharing one immutable UNSIGNED_SHORT element buffer
    private final int[] vaos = new int[RING_SLOTS];
    private final int[] vertexBuffers = new int[RING_SLOTS];
    private int indices;
    private boolean initialized;
    private int ringSlot;
    private int vertexCursor;
    private boolean busy;

    ByteBuffer begin() {
        if (busy) throw new IllegalStateException("Nested geometry submission");
        busy = true;
        return data.clear();
    }

    void end() {
        busy = false;
    }

    /** Match BufferBuilder's first/third vertex midpoint and current view sort, within one batch only. */
    void sortQuads() {
        int count = data.position() / QUAD_STRIDE;
        if (count < 2) return;
        VertexSorting sorting = RenderSystem.getVertexSorting();
        if (sorting == null || sorting == VertexSorting.DISTANCE_TO_ORIGIN) {
            long base = dataAddress;
            for (int i = 0; i < count; i++) {
                long a = base + (long) i * QUAD_STRIDE;
                long b = a + 2L * STRIDE;
                float mx = (MemoryUtil.memGetFloat(a) + MemoryUtil.memGetFloat(b)) * 0.5f;
                float my = (MemoryUtil.memGetFloat(a + 4L) + MemoryUtil.memGetFloat(b + 4L)) * 0.5f;
                float mz = (MemoryUtil.memGetFloat(a + 8L) + MemoryUtil.memGetFloat(b + 8L)) * 0.5f;
                float dx = 0.0f - mx;
                float dy = 0.0f - my;
                float dz = 0.0f - mz;
                // Match JOML Vector3f.distanceSquared right-associative FMA evaluation bit-for-bit
                sortDistSq[i] = org.joml.Math.fma(dx, dx, org.joml.Math.fma(dy, dy, dz * dz));
                sortOrder[i] = i;
                // fastutil mergeSort alternates order/scratch per recursion level; both must start identical
                sortScratch[i] = i;
            }
            IntArrays.mergeSort(sortOrder, 0, count, sortComparator, sortScratch);
            permuteQuadsInPlace(sortOrder, count);
            return;
        }
        // Fallback for non-perspective or custom VertexSorting instances
        var centers = new Vector3f[count];
        long base = dataAddress;
        for (int i = 0; i < count; i++) {
            long a = base + (long) i * QUAD_STRIDE;
            long b = a + 2L * STRIDE;
            centers[i] = new Vector3f(
                    (MemoryUtil.memGetFloat(a) + MemoryUtil.memGetFloat(b)) * 0.5f,
                    (MemoryUtil.memGetFloat(a + 4L) + MemoryUtil.memGetFloat(b + 4L)) * 0.5f,
                    (MemoryUtil.memGetFloat(a + 8L) + MemoryUtil.memGetFloat(b + 8L)) * 0.5f);
        }
        int[] order = sorting.sort(centers);
        permuteQuadsInPlace(order, count);
    }

    /** Permute quads in place using native off-heap memcpy and one 112-byte scratch slot. */
    private void permuteQuadsInPlace(int[] order, int count) {
        long base = dataAddress;
        long scratch = quadScratchAddress;
        for (int i = 0; i < count; i++) {
            if (order[i] == i) continue;
            MemoryUtil.memCopy(base + (long) i * QUAD_STRIDE, scratch, QUAD_STRIDE);
            int dest = i;
            int steps = 0;
            while (order[dest] != i) {
                if (++steps > count) {
                    throw new IllegalStateException("Corrupted quad sort permutation cycle at index " + i);
                }
                int source = order[dest];
                MemoryUtil.memCopy(base + (long) source * QUAD_STRIDE, base + (long) dest * QUAD_STRIDE, QUAD_STRIDE);
                order[dest] = dest;
                dest = source;
            }
            MemoryUtil.memCopy(scratch, base + (long) dest * QUAD_STRIDE, QUAD_STRIDE);
            order[dest] = dest;
        }
    }

    private void initialize() {
        indices = GL15.glGenBuffers();
        try {
            if (indices == 0) throw new IllegalStateException("Geometry index buffer allocation failed");
            BufferUploader.invalidate();
            var quads = BufferUtils.createShortBuffer(MAX_VERTICES / 4 * 6);
            for (int i = 0; i < MAX_VERTICES; i += 4) {
                quads.put((short) i).put((short) (i + 1)).put((short) (i + 2));
                quads.put((short) (i + 2)).put((short) (i + 3)).put((short) i);
            }
            quads.flip();

            for (int slot = 0; slot < RING_SLOTS; slot++) {
                int vao = GL30.glGenVertexArrays();
                int vbo = GL15.glGenBuffers();
                vaos[slot] = vao;
                vertexBuffers[slot] = vbo;
                if (vao == 0 || vbo == 0) {
                    throw new IllegalStateException("Geometry ring slot allocation failed at slot " + slot);
                }
                GL30.glBindVertexArray(vao);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, BUFFER_BYTES, GL15.GL_STREAM_DRAW);
                GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, indices);
                if (slot == 0) {
                    GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, quads, GL15.GL_STATIC_DRAW);
                }
                GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, STRIDE, 0L);
                GL20.glVertexAttribPointer(1, 4, GL11.GL_UNSIGNED_BYTE, true, STRIDE, 12L);
                GL20.glVertexAttribPointer(2, 2, GL11.GL_FLOAT, false, STRIDE, 16L);
                GL20.glVertexAttribPointer(5, 3, GL11.GL_BYTE, true, STRIDE, 24L);
                for (int attrib = 0; attrib < 3; attrib++) GL20.glEnableVertexAttribArray(attrib);
                GL20.glEnableVertexAttribArray(5);
            }
            ringSlot = 0;
            vertexCursor = 0;
            initialized = true;
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    void draw(GeometryPass.Primitive primitive) {
        int count = data.position() / STRIDE;
        if (count == 0) return;
        BufferUploader.invalidate();
        if (!initialized) initialize();

        boolean rotated = false;
        if (vertexCursor + count > MAX_VERTICES) {
            ringSlot = (ringSlot + 1) % RING_SLOTS;
            vertexCursor = 0;
            rotated = true;
        }

        int vao = vaos[ringSlot];
        int vbo = vertexBuffers[ringSlot];
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        if (rotated) {
            // Orphan the rotated ring slot once before sub-allocating into it to avoid driver stalls
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, BUFFER_BYTES, GL15.GL_STREAM_DRAW);
        }
        GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, (long) vertexCursor * STRIDE, data.flip());

        int baseVertex = vertexCursor;
        vertexCursor += count;
        switch (primitive) {
            case LINES -> GL11.glDrawArrays(GL11.GL_LINES, baseVertex, count);
            case TRIANGLES -> GL11.glDrawArrays(GL11.GL_TRIANGLES, baseVertex, count);
            case QUADS -> {
                int indexCount = count / 4 * 6;
                if (baseVertex == 0) {
                    GL11.glDrawElements(GL11.GL_TRIANGLES, indexCount, GL11.GL_UNSIGNED_SHORT, 0L);
                } else {
                    GL32.glDrawElementsBaseVertex(GL11.GL_TRIANGLES, indexCount, GL11.GL_UNSIGNED_SHORT, 0L, baseVertex);
                }
            }
        }
    }

    @Override public void close() {
        for (int slot = 0; slot < RING_SLOTS; slot++) {
            if (vaos[slot] != 0) {
                GL30.glDeleteVertexArrays(vaos[slot]);
                vaos[slot] = 0;
            }
            if (vertexBuffers[slot] != 0) {
                GL15.glDeleteBuffers(vertexBuffers[slot]);
                vertexBuffers[slot] = 0;
            }
        }
        if (indices != 0) {
            GL15.glDeleteBuffers(indices);
            indices = 0;
        }
        initialized = false;
        ringSlot = 0;
        vertexCursor = 0;
    }
}
