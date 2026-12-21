package com.example.akaishi.forbidden.visual.api.client.pipeline;

import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/** One render-thread stream shared by world passes. The graph executor restores the host VAO/VBO. */
final class GeometryStream implements AutoCloseable {
    /** Multiple of 12 (2, 3, 4) strictly below 0xFFFF to avoid GL_PRIMITIVE_RESTART_FIXED_INDEX on UNSIGNED_SHORT. */
    static final int MAX_VERTICES = 65_532;
    private static final int STRIDE = 28; // position, RGBA8, UV, signed normalized XYZ normal + pad
    private final ByteBuffer data = BufferUtils.createByteBuffer(MAX_VERTICES * STRIDE);
    private final byte[] quad = new byte[4 * STRIDE];
    private int vao;
    private int vertices;
    private int indices;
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
        int count = data.position() / quad.length;
        if (count < 2) return;
        var centers = new Vector3f[count];
        for (int i = 0; i < count; i++) {
            int a = i * quad.length, b = a + 2 * STRIDE;
            centers[i] = new Vector3f((data.getFloat(a) + data.getFloat(b)) * .5f,
                    (data.getFloat(a + 4) + data.getFloat(b + 4)) * .5f,
                    (data.getFloat(a + 8) + data.getFloat(b + 8)) * .5f);
        }
        int[] order = RenderSystem.getVertexSorting().sort(centers);
        // Permute in place. Keep the index buffer immutable and reuse one quad of scratch space.
        for (int i = 0; i < count; i++) {
            if (order[i] == i) continue;
            data.get(i * quad.length, quad);
            int dest = i;
            while (order[dest] != i) {
                int source = order[dest];
                data.put(dest * quad.length, data, source * quad.length, quad.length);
                order[dest] = dest;
                dest = source;
            }
            data.put(dest * quad.length, quad);
            order[dest] = dest;
        }
    }

    private void initialize() {
        vao = GL30.glGenVertexArrays();
        vertices = GL15.glGenBuffers();
        indices = GL15.glGenBuffers();
        try {
            if (vao == 0 || vertices == 0 || indices == 0) throw new IllegalStateException("Geometry allocation failed");
            BufferUploader.invalidate();
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vertices);
            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, indices);
            var quads = BufferUtils.createShortBuffer(MAX_VERTICES / 4 * 6);
            for (int i = 0; i < MAX_VERTICES; i += 4) {
                quads.put((short) i).put((short) (i + 1)).put((short) (i + 2));
                quads.put((short) (i + 2)).put((short) (i + 3)).put((short) i);
            }
            GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, quads.flip(), GL15.GL_STATIC_DRAW);
            GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, STRIDE, 0L);
            GL20.glVertexAttribPointer(1, 4, GL11.GL_UNSIGNED_BYTE, true, STRIDE, 12L);
            GL20.glVertexAttribPointer(2, 2, GL11.GL_FLOAT, false, STRIDE, 16L);
            GL20.glVertexAttribPointer(5, 3, GL11.GL_BYTE, true, STRIDE, 24L);
            for (int i = 0; i < 3; i++) GL20.glEnableVertexAttribArray(i);
            GL20.glEnableVertexAttribArray(5);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    void draw(GeometryPass.Primitive primitive) {
        int count = data.position() / STRIDE;
        if (count == 0) return;
        BufferUploader.invalidate();
        if (vao == 0) initialize();
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vertices);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data.flip(), GL15.GL_STREAM_DRAW);
        switch (primitive) {
            case LINES -> GL11.glDrawArrays(GL11.GL_LINES, 0, count);
            case TRIANGLES -> GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, count);
            case QUADS -> GL11.glDrawElements(GL11.GL_TRIANGLES, count / 4 * 6, GL11.GL_UNSIGNED_SHORT, 0L);
        }
    }

    @Override public void close() {
        if (vao != 0) GL30.glDeleteVertexArrays(vao);
        if (vertices != 0) GL15.glDeleteBuffers(vertices);
        if (indices != 0) GL15.glDeleteBuffers(indices);
        vao = vertices = indices = 0;
    }
}
