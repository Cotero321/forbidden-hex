package com.example.akaishi.forbidden.visual.api.client.pipeline;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;

/**
 * Conservative world-space frustum culling helpers for visual effects, spheres, and long beams.
 *
 * <p>Guarantees zero false negatives for finite volumes: a {@code null} frustum (such as legacy
 * post-composite callbacks) or any non-finite coordinate conservatively returns {@code true}, and
 * long beam capsules are tested across subdivided segment bounds so cross-screen beams whose
 * endpoints lie outside the frustum are never culled.</p>
 */
public final class VisualCulling {
    /** Default world-space padding (in blocks) to preserve soft glow, bloom halos, and refraction skirts. */
    public static final double DEFAULT_GLOW_MARGIN = 2.0;
    private static final double SEGMENT_LENGTH = 16.0;
    private static final int MAX_CAPSULE_SEGMENTS = 8;

    private VisualCulling() { }

    public static boolean isSphereVisible(VisualPipelineFrame frame,
                                          double x, double y, double z, double radius) {
        return isSphereVisible(frame == null ? null : frame.frustum(), x, y, z, radius, DEFAULT_GLOW_MARGIN);
    }

    public static boolean isSphereVisible(Frustum frustum,
                                          double x, double y, double z, double radius) {
        return isSphereVisible(frustum, x, y, z, radius, DEFAULT_GLOW_MARGIN);
    }

    public static boolean isSphereVisible(Frustum frustum,
                                          double x, double y, double z,
                                          double radius, double glowMargin) {
        if (frustum == null) return true;
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Double.isFinite(radius) || !Double.isFinite(glowMargin)) {
            return true;
        }
        double pad = Math.max(0.0, radius) + Math.max(0.0, glowMargin);
        return frustum.isVisible(new AABB(x - pad, y - pad, z - pad, x + pad, y + pad, z + pad));
    }

    public static boolean isBoxVisible(Frustum frustum,
                                       double minX, double minY, double minZ,
                                       double maxX, double maxY, double maxZ,
                                       double glowMargin) {
        if (frustum == null) return true;
        if (!Double.isFinite(minX) || !Double.isFinite(minY) || !Double.isFinite(minZ)
                || !Double.isFinite(maxX) || !Double.isFinite(maxY) || !Double.isFinite(maxZ)
                || !Double.isFinite(glowMargin)) {
            return true;
        }
        double pad = Math.max(0.0, glowMargin);
        double x0 = Math.min(minX, maxX) - pad;
        double y0 = Math.min(minY, maxY) - pad;
        double z0 = Math.min(minZ, maxZ) - pad;
        double x1 = Math.max(minX, maxX) + pad;
        double y1 = Math.max(minY, maxY) + pad;
        double z1 = Math.max(minZ, maxZ) + pad;
        return frustum.isVisible(new AABB(x0, y0, z0, x1, y1, z1));
    }

    public static boolean isCapsuleVisible(VisualPipelineFrame frame,
                                           double ax, double ay, double az,
                                           double bx, double by, double bz,
                                           double radius) {
        return isCapsuleVisible(frame == null ? null : frame.frustum(),
                ax, ay, az, bx, by, bz, radius, DEFAULT_GLOW_MARGIN);
    }

    public static boolean isCapsuleVisible(Frustum frustum,
                                           double ax, double ay, double az,
                                           double bx, double by, double bz,
                                           double radius) {
        return isCapsuleVisible(frustum, ax, ay, az, bx, by, bz, radius, DEFAULT_GLOW_MARGIN);
    }

    public static boolean isCapsuleVisible(Frustum frustum,
                                           double ax, double ay, double az,
                                           double bx, double by, double bz,
                                           double radius, double glowMargin) {
        if (frustum == null) return true;
        if (!Double.isFinite(ax) || !Double.isFinite(ay) || !Double.isFinite(az)
                || !Double.isFinite(bx) || !Double.isFinite(by) || !Double.isFinite(bz)
                || !Double.isFinite(radius) || !Double.isFinite(glowMargin)) {
            return true;
        }
        double pad = Math.max(0.0, radius) + Math.max(0.0, glowMargin);
        double minX = Math.min(ax, bx) - pad;
        double minY = Math.min(ay, by) - pad;
        double minZ = Math.min(az, bz) - pad;
        double maxX = Math.max(ax, bx) + pad;
        double maxY = Math.max(ay, by) + pad;
        double maxZ = Math.max(az, bz) + pad;
        if (!frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ))) {
            return false;
        }

        double dx = bx - ax;
        double dy = by - ay;
        double dz = bz - az;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length <= SEGMENT_LENGTH) {
            return true;
        }

        int segments = Math.min(MAX_CAPSULE_SEGMENTS, Math.max(2, (int) Math.ceil(length / SEGMENT_LENGTH)));
        for (int i = 0; i < segments; i++) {
            double t0 = (double) i / segments;
            double t1 = (double) (i + 1) / segments;
            double x0 = ax + dx * t0;
            double y0 = ay + dy * t0;
            double z0 = az + dz * t0;
            double x1 = ax + dx * t1;
            double y1 = ay + dy * t1;
            double z1 = az + dz * t1;
            AABB segBox = new AABB(
                    Math.min(x0, x1) - pad, Math.min(y0, y1) - pad, Math.min(z0, z1) - pad,
                    Math.max(x0, x1) + pad, Math.max(y0, y1) + pad, Math.max(z0, z1) + pad);
            if (frustum.isVisible(segBox)) {
                return true;
            }
        }
        return false;
    }
}
