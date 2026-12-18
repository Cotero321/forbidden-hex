package com.example.akaishi.forbidden.visual.api.client.geometry;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Closed crescent blade with a diamond cross-section, a wake surface streaming from its spine, and
 * camera-facing sparkles.
 *
 * <p>The caller samples the arc into stations and supplies each station's frame and colours; this class only
 * connects them. Every quad is emitted once, so draw with a render type that has back-face culling disabled,
 * such as {@link EnergyGeometry#energyType()}. Points are in the pose's space (usually camera-relative).</p>
 */
public final class CrescentGeometry {
    /** Colour (0xRRGGBB) and opacity of one vertex. */
    public record Tint(int rgb, float alpha) { }

    /**
     * One station across the arc.
     *
     * @param edge          cutting-edge point
     * @param back          unit vector from the edge toward the spine, in the blade plane
     * @param normal        unit vector off the blade plane
     * @param width         edge-to-spine distance
     * @param halfThickness half thickness at the shoulder
     * @param shoulder      fraction of {@code width} at which the section is thickest, 0 to 1
     */
    public record Station(Vec3 edge, Vec3 back, Vec3 normal, double width, double halfThickness,
                          double shoulder, Tint edgeTint, Tint shoulderTint, Tint spineTint) {
        public Vec3 spine() {
            return edge.add(back.scale(width));
        }

        public Vec3 shoulderPoint(double side) {
            return edge.add(back.scale(width * shoulder)).add(normal.scale(side * halfThickness));
        }
    }

    /** Describes the wake that leaves each station's spine and streams along its {@code back} vector. */
    public interface Wake {
        /** Wake length at station {@code index}. */
        double length(int index);

        /** Colour at station {@code index}; {@code along} runs from 0 at the spine to 1 at the tip. */
        Tint tint(int index, double along);

        /**
         * Colour of one band's corner. Bands are emitted as separate quads, so returning the same value for both
         * rows of a band gives stepped (flat) colour bands instead of a smooth gradient. Defaults to {@link #tint}.
         */
        default Tint bandTint(int index, int band, int bands, double along) {
            return tint(index, along);
        }

        /** Half thickness at the root; the wake narrows to zero at the tip. Zero draws a single sheet. */
        default double halfThickness(int index) {
            return 0d;
        }

        /** Extra displacement of a wake point, e.g. for heat shimmer. */
        default Vec3 warp(int index, double along) {
            return Vec3.ZERO;
        }
    }

    private CrescentGeometry() { }

    /** Emits the closed blade: edge to shoulder and shoulder to spine on both sides of the blade plane. */
    public static void blade(VertexConsumer buffer, Matrix4f pose, Station[] stations) {
        blade(EnergyGeometry.host(buffer), pose, stations);
    }

    public static void blade(EnergyGeometry.Sink buffer, Matrix4f pose, Station[] stations) {
        if (stations == null || stations.length < 2) return;
        float last = stations.length - 1;
        for (int i = 0; i + 1 < stations.length; i++) {
            Station a = stations[i], b = stations[i + 1];
            if (a == null || b == null) continue;
            float u0 = i / last, u1 = (i + 1) / last;
            for (int side = -1; side <= 1; side += 2) {
                quad(buffer, pose, a.edge(), a.edgeTint(), b.edge(), b.edgeTint(),
                        b.shoulderPoint(side), b.shoulderTint(), a.shoulderPoint(side), a.shoulderTint(),
                        u0, u1, 0f, .5f);
                quad(buffer, pose, a.shoulderPoint(side), a.shoulderTint(), b.shoulderPoint(side), b.shoulderTint(),
                        b.spine(), b.spineTint(), a.spine(), a.spineTint(), u0, u1, .5f, 1f);
            }
        }
    }

    /** Emits the wake in {@code rows} bands along its length (1 to 32). */
    public static void wake(VertexConsumer buffer, Matrix4f pose, Station[] stations, int rows, Wake wake) {
        wake(EnergyGeometry.host(buffer), pose, stations, rows, wake);
    }

    public static void wake(EnergyGeometry.Sink buffer, Matrix4f pose, Station[] stations, int rows, Wake wake) {
        if (stations == null || stations.length < 2 || wake == null || rows < 1 || rows > 32) return;
        float last = stations.length - 1;
        for (int i = 0; i + 1 < stations.length; i++) {
            Station a = stations[i], b = stations[i + 1];
            if (a == null || b == null) continue;
            double la = wake.length(i), lb = wake.length(i + 1);
            double ta = wake.halfThickness(i), tb = wake.halfThickness(i + 1);
            boolean thick = ta > 0d || tb > 0d;
            float u0 = i / last, u1 = (i + 1) / last;
            for (int r = 0; r < rows; r++) {
                double s0 = (double) r / rows, s1 = (double) (r + 1) / rows;
                for (int side = thick ? -1 : 0; side <= (thick ? 1 : 0); side += 2) {
                    quad(buffer, pose,
                            wakePoint(a, i, s0, la, ta, side, wake), wake.bandTint(i, r, rows, s0),
                            wakePoint(b, i + 1, s0, lb, tb, side, wake), wake.bandTint(i + 1, r, rows, s0),
                            wakePoint(b, i + 1, s1, lb, tb, side, wake), wake.bandTint(i + 1, r, rows, s1),
                            wakePoint(a, i, s1, la, ta, side, wake), wake.bandTint(i, r, rows, s1),
                            u0, u1, (float) s0, (float) s1);
                    if (!thick) break;
                }
            }
        }
    }

    /** A small camera-facing diamond; pass the camera's left and up vectors. */
    public static void sparkle(VertexConsumer buffer, Matrix4f pose, Vec3 center, Vector3f cameraLeft,
                               Vector3f cameraUp, float size, Tint tint) {
        if (center == null || tint == null || !(size > 0f) || tint.alpha() <= 0f) return;
        Vec3 l = new Vec3(cameraLeft.x() * size, cameraLeft.y() * size, cameraLeft.z() * size);
        Vec3 u = new Vec3(cameraUp.x() * size, cameraUp.y() * size, cameraUp.z() * size);
        vertex(buffer, pose, center.add(l), tint, .25f, .25f);
        vertex(buffer, pose, center.add(u), tint, .5f, .25f);
        vertex(buffer, pose, center.subtract(l), tint, .5f, .5f);
        vertex(buffer, pose, center.subtract(u), tint, .25f, .5f);
    }

    private static Vec3 wakePoint(Station station, int index, double along, double length, double thickness,
                                  int side, Wake wake) {
        Vec3 point = station.spine().add(station.back().scale(along * length));
        if (side != 0) point = point.add(station.normal().scale(side * thickness * (1d - along)));
        Vec3 warp = wake.warp(index, along);
        return warp == null ? point : point.add(warp);
    }

    private static void quad(VertexConsumer buffer, Matrix4f pose,
                             Vec3 p0, Tint t0, Vec3 p1, Tint t1, Vec3 p2, Tint t2, Vec3 p3, Tint t3,
                             float u0, float u1, float v0, float v1) {
        quad(EnergyGeometry.host(buffer), pose, p0, t0, p1, t1, p2, t2, p3, t3, u0, u1, v0, v1);
    }

    private static void quad(EnergyGeometry.Sink buffer, Matrix4f pose,
                             Vec3 p0, Tint t0, Vec3 p1, Tint t1, Vec3 p2, Tint t2, Vec3 p3, Tint t3,
                             float u0, float u1, float v0, float v1) {
        vertex(buffer, pose, p0, t0, u0, v0);
        vertex(buffer, pose, p1, t1, u1, v0);
        vertex(buffer, pose, p2, t2, u1, v1);
        vertex(buffer, pose, p3, t3, u0, v1);
    }

    private static void vertex(VertexConsumer buffer, Matrix4f pose, Vec3 point, Tint tint, float u, float v) {
        vertex(EnergyGeometry.host(buffer), pose, point, tint, u, v);
    }

    private static void vertex(EnergyGeometry.Sink buffer, Matrix4f pose, Vec3 point, Tint tint, float u, float v) {
        int rgb = tint == null ? 0 : tint.rgb();
        float alpha = tint == null || !Float.isFinite(tint.alpha()) ? 0f : Math.max(0f, Math.min(1f, tint.alpha()));
        EnergyGeometry.vertex(buffer, pose, (float) point.x, (float) point.y, (float) point.z, u, v,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }
}
