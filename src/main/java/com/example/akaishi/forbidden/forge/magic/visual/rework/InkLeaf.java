package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Solid ink facets in one alpha atlas. U runs left to right, V from the crown to the foot. */
enum InkLeaf {
    DRAPE(0), BREAKER(1), FOAM(2), LUNE(3),
    BRAID(4), SEAL(5), VAULT(6), EDDY(7), RISE(8);

    private static final int TILE = 128;
    private static final int COLUMNS = 4;
    private static final float SIZE = TILE * COLUMNS;
    private static final ResourceLocation ATLAS =
            ResourceLocation.fromNamespaceAndPath("forbidden_hex", "textures/magic/rework/ink_leaves.png");
    private final float left, top;

    InkLeaf(int cell) {
        left = (cell % COLUMNS) * TILE + .5f;
        top = (cell / COLUMNS) * TILE + .5f;
    }

    static VertexConsumer surface(BufferSource buffers) {
        return buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.EMISSIVE, ATLAS));
    }

    @FunctionalInterface
    interface Fold {
        PathRibbon.Edge at(float u, float v);
    }

    /** Advance a single row in place. Adjacent panels share samples even on a moving fold. */
    void mesh(VertexConsumer out, Matrix4f pose, int cols, int rows, Fold shape) {
        var row = new PathRibbon.Edge[cols + 1];
        for (int i = 0; i <= cols; i++) row[i] = shape.at((float)i/cols, 0);
        for (int j = 1; j <= rows; j++) {
            float v = (float)j/rows, topV = (j-1f)/rows;
            var left = shape.at(0, v);
            for (int i = 1; i <= cols; i++) {
                float u = (float)i/cols, leftU = (i-1f)/cols;
                var right = shape.at(u, v);
                vertex(out,pose,row[i-1],leftU,topV);
                vertex(out,pose,left,leftU,v);
                vertex(out,pose,right,u,v);
                vertex(out,pose,row[i],u,topV);
                row[i-1] = left;
                left = right;
            }
            row[cols] = left;
        }
    }

    private void vertex(VertexConsumer out, Matrix4f pose, PathRibbon.Edge edge, float u, float v) {
        vertex(out,pose,edge.point(),u,v,edge.rgb(),edge.alpha());
    }

    /** Emit one sample of a folded surface. Half-texel inset prevents sampling the adjacent motif. */
    private void vertex(VertexConsumer out, Matrix4f pose, Vec3 point, float u, float v, int color, float opacity) {
        EnergyGeometry.vertex(out, pose, (float)point.x, (float)point.y, (float)point.z,
                (left + u * (TILE - 1)) / SIZE, (top + v * (TILE - 1)) / SIZE,
                (color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f,
                Math.min(1,Math.max(0,opacity)));
    }

    void stamp(VertexConsumer out, Matrix4f pose, float width, float height, int topColor, int baseColor, float fade) {
        if (fade <= .003f || width <= 0 || height <= 0) return;
        float x = width * .5f, y = height * .5f;
        vertex(out, pose, new Vec3(-x, -y, 0), 0, 1, baseColor, fade);
        vertex(out, pose, new Vec3(x, -y, 0), 1, 1, baseColor, fade);
        vertex(out, pose, new Vec3(x, y, 0), 1, 0, topColor, fade);
        vertex(out, pose, new Vec3(-x, y, 0), 0, 0, topColor, fade);
    }
}
