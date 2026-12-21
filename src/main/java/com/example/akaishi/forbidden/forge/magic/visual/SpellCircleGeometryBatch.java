package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded, pose-captured geometry for one spell circle. */
public final class SpellCircleGeometryBatch {
    private static final int MAX_VERTICES_PER_STREAM = GeometryPass.MAX_VERTICES;
    private final Map<Key, VertexStream> streams = new LinkedHashMap<>();
    private boolean overflow;

    public EnergyGeometry.Sink sink(ResourceLocation material, ResourceLocation texture) {
        Key key = new Key(material, texture);
        Vector3f point = new Vector3f();
        return (pose, x, y, z, u, v, r, g, b, a) -> {
            pose.transformPosition(x, y, z, point);
            if (!point.isFinite() || !Float.isFinite(u) || !Float.isFinite(v)) {
                overflow = true;
                return;
            }
            int argb = ((int) (a * 255) << 24) | (((int) (r * 255) & 255) << 16)
                    | (((int) (g * 255) & 255) << 8) | ((int) (b * 255) & 255);
            VertexStream vertices = streams.computeIfAbsent(key, ignored -> new VertexStream());
            if (vertices.size >= MAX_VERTICES_PER_STREAM) {
                overflow = true;
                return;
            }
            vertices.add(point.x, point.y, point.z, u, v, argb);
        };
    }

    public boolean appendTo(SpellCircleGeometryBatch target) {
        if (overflow) return false;
        for (var entry : streams.entrySet()) {
            VertexStream existing = target.streams.get(entry.getKey());
            if ((existing == null ? 0 : existing.size) + entry.getValue().size > MAX_VERTICES_PER_STREAM) {
                return false;
            }
        }
        streams.forEach((key, vertices) ->
                target.streams.computeIfAbsent(key, ignored -> new VertexStream()).append(vertices));
        return true;
    }

    public boolean isEmpty() { return streams.values().stream().allMatch(stream -> stream.size == 0); }

    public void draw(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        streams.forEach((key, vertices) -> {
            if (vertices.size > 0) GeometryPass.tryEffect(pass, key.material, key.texture,
                    Map.of(), false, vertices::draw);
        });
    }

    public void clear() {
        streams.values().forEach(VertexStream::clear);
        overflow = false;
    }

    private record Key(ResourceLocation material, ResourceLocation texture) { }

    private static final class VertexStream {
        private float[] coordinates = new float[5 * 64];
        private int[] colors = new int[64];
        private int size;

        private void add(float x, float y, float z, float u, float v, int argb) {
            ensure(size + 1);
            int offset = size * 5;
            coordinates[offset] = x;
            coordinates[offset + 1] = y;
            coordinates[offset + 2] = z;
            coordinates[offset + 3] = u;
            coordinates[offset + 4] = v;
            colors[size++] = argb;
        }

        private void append(VertexStream source) {
            if (source.size == 0) return;
            ensure(size + source.size);
            System.arraycopy(source.coordinates, 0, coordinates, size * 5, source.size * 5);
            System.arraycopy(source.colors, 0, colors, size, source.size);
            size += source.size;
        }

        private void ensure(int required) {
            if (required <= colors.length) return;
            int capacity = Math.min(MAX_VERTICES_PER_STREAM, Math.max(required, colors.length * 2));
            float[] nextCoordinates = new float[capacity * 5];
            int[] nextColors = new int[capacity];
            System.arraycopy(coordinates, 0, nextCoordinates, 0, size * 5);
            System.arraycopy(colors, 0, nextColors, 0, size);
            coordinates = nextCoordinates;
            colors = nextColors;
        }

        private void draw(GeometryPass.Writer writer) {
            for (int i = 0; i < size; i++) {
                int offset = i * 5;
                writer.vertex(coordinates[offset], coordinates[offset + 1], coordinates[offset + 2],
                        coordinates[offset + 3], coordinates[offset + 4], colors[i]);
            }
        }

        private void clear() { size = 0; }
    }
}
