package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Solid ink facets in three alpha atlases. U runs left to right, V from the crown to the foot. */
enum InkLeaf {
    DRAPE(0), BREAKER(1), FOAM(2), LUNE(3),
    BRAID(4), SEAL(5), VAULT(6), EDDY(7), RISE(8),
    DROP(9), PLUNGE(10), SPLASH(11), BREAKER_LIP(12), SHEAR(13, 128, 3),

    PLUME(0, 256), SURGE(1, 256), DUST(2, 256), LANCE(3, 256),
    FLARE(4, 256), RUPTURE(5, 256), HAZE(6, 256), SPRAY(7, 256),
    JET(8, 256), CLASP(9, 256), LINK(10, 256), TALON(11, 256),
    PETAL(12, 256), PINION(13, 256), MANTLE(14, 256), NOTCH(15, 256),

    WEIGHT(0, 256), GRIP(1, 256), CREST(2, 256), PLATE(3, 256),
    LOCK(4, 256), SCAR(5, 256), BLOOM(6, 256), WISP(7, 256),
    GUARD(8, 256), RECOIL(9, 256), KNOT(10, 256), BEACON(11, 256),
    CINDER(12, 256), VEIL(13, 256), CLEAVE(14, 256), SIPHON(15, 256);

    private static final int COLUMNS = 4;
    static final ResourceLocation ATLAS_TEX =
            ResourceLocation.fromNamespaceAndPath("forbidden_hex", "textures/magic/rework/ink_leaves.png");
    static final ResourceLocation MOTION_TEX =
            ResourceLocation.fromNamespaceAndPath("forbidden_hex", "textures/magic/rework/ink_motion.png");
    static final ResourceLocation RELIEF_TEX =
            ResourceLocation.fromNamespaceAndPath("forbidden_hex", "textures/magic/rework/ink_relief.png");
    private final float left, top, width, height;

    InkLeaf(int cell) {
        this(cell, 128);
    }

    InkLeaf(int cell, int tile) {
        this(cell,tile,1);
    }

    InkLeaf(int cell, int tile, int columns) {
        float size = tile * COLUMNS;
        left = ((cell % COLUMNS) * tile + .5f) / size;
        top = ((cell / COLUMNS) * tile + .5f) / size;
        width = (tile * columns - 1) / size;
        height = (tile - 1) / size;
    }

    static com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink relief(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers) {
        return buffers instanceof InkBatches batches ? batches.relief() : buffers;
    }

    static com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink motion(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers) {
        return buffers instanceof InkBatches batches ? batches.motion() : buffers;
    }

    static com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink surface(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers) {
        return buffers instanceof InkBatches batches ? batches.surface() : buffers;
    }

    @FunctionalInterface
    interface Fold {
        PathRibbon.Edge at(float u, float v);
    }

    /** Advance a single row in place. Adjacent panels share samples even on a moving fold. */
    void mesh(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, int cols, int rows, Fold shape) {
        strip(out,pose,cols,rows,0,1,shape);
    }

    /** Crop a single moving motif to consecutive confirmed spans. Never repeat it at a tick boundary. */
    void strip(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, int cols, int rows, float fromU, float toU, Fold shape) {
        var row = new PathRibbon.Edge[cols + 1];
        for (int i = 0; i <= cols; i++) row[i] = shape.at((float)i/cols, 0);
        for (int j = 1; j <= rows; j++) {
            float v = (float)j/rows, topV = (j-1f)/rows;
            var left = shape.at(0, v);
            for (int i = 1; i <= cols; i++) {
                float u = (float)i/cols;
                float leftU = fromU + (toU-fromU) * ((i-1f)/cols);
                float rightU = fromU + (toU-fromU) * u;
                var right = shape.at(u, v);
                // A missing sample opens a gap. Do not bridge a blocked or unloaded cell.
                if (row[i-1] != null && row[i] != null && left != null && right != null) {
                    vertex(out,pose,row[i-1],leftU,topV);
                    vertex(out,pose,left,leftU,v);
                    vertex(out,pose,right,rightU,v);
                    vertex(out,pose,row[i],rightU,topV);
                }
                row[i-1] = left;
                left = right;
            }
            row[cols] = left;
        }
    }

    private void vertex(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, PathRibbon.Edge edge, float u, float v) {
        vertex(out,pose,edge.point(),u,v,edge.rgb(),edge.alpha());
    }

    /** Emit one sample of a folded surface. Half-texel inset prevents sampling the adjacent motif. */
    private void vertex(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, Vec3 point, float u, float v, int color, float opacity) {
        EnergyGeometry.vertex(out, pose, (float)point.x, (float)point.y, (float)point.z,
                left + u * width, top + v * height,
                (color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f,
                Math.min(1,Math.max(0,opacity)));
    }

    void stamp(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f pose, float width, float height, int topColor, int baseColor, float fade) {
        if (fade <= .003f || width <= 0 || height <= 0) return;
        float x = width * .5f, y = height * .5f;
        vertex(out, pose, new Vec3(-x, -y, 0), 0, 1, baseColor, fade);
        vertex(out, pose, new Vec3(x, -y, 0), 1, 1, baseColor, fade);
        vertex(out, pose, new Vec3(x, y, 0), 1, 0, topColor, fade);
        vertex(out, pose, new Vec3(-x, y, 0), 0, 0, topColor, fade);
    }
}
