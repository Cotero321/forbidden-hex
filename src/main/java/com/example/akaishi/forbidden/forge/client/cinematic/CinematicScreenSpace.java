package com.example.akaishi.forbidden.forge.client.cinematic;

import net.minecraft.client.Camera;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

import static com.example.akaishi.forbidden.forge.client.cinematic.CinematicStageCamera.Marker.*;

/** GUI exclusions from the same projection, roll and view used to draw the world. */
final class CinematicScreenSpace {
    private static View view;

    private CinematicScreenSpace() {}

    static void capture(RenderLevelStageEvent event) {
        var worldView = new Matrix4f(event.getPoseStack().last().pose());
        view = new View(event.getCamera().getPosition(), worldView, new Matrix4f(event.getProjectionMatrix()).mul(worldView));
    }

    static void clear() {
        view = null;
    }

    static PoseStack withCapturedWorldView(PoseStack fallback) {
        if (view == null) return fallback;
        var pose = new PoseStack();
        pose.mulPoseMatrix(view.rotation());
        return pose;
    }

    static boolean visible(AABB bounds) {
        if (view == null) return true;
        AABB relative = bounds.move(view.position().scale(-1));
        return new FrustumIntersection(view.clipFromCamera()).testAab(
                (float) relative.minX, (float) relative.minY, (float) relative.minZ,
                (float) relative.maxX, (float) relative.maxY, (float) relative.maxZ);
    }

    static List<Rect> exclusions(CinematicClient.Frame frame, int width, int height) {
        if (view == null || !CinematicCueDispatcher.isIntro(frame)) return List.of();
        Vec3 eyes = CinematicClient.marker(frame, EYES);
        Vec3 crown = CinematicClient.marker(frame, CROWN);
        Vec3 grip = CinematicClient.marker(frame, GRIP);
        Vec3 blade = CinematicClient.marker(frame, BLADE);
        Vec3 contact = CinematicClient.marker(frame, CONTACT);
        var level = Minecraft.getInstance().level;
        Integer bossId = frame.start().actorIds().get("boss");
        var boss = level == null || bossId == null ? null : level.getEntity(bossId);
        if (eyes == null && boss != null) {
            eyes = boss.position().add(0, boss.getBbHeight() * 0.82, 0);
            if (crown == null) crown = eyes.add(0, boss.getBbHeight() * 0.22, 0);
        }
        var regions = new ArrayList<Rect>(2);
        double scale = frame.start().stageScale();
        addRegion(regions, eyes, crown, null, 0.35 * scale, width, height);
        addRegion(regions, grip, blade, contact, 0.28 * scale, width, height);
        return regions;
    }

    private static void addRegion(List<Rect> regions, Vec3 a, Vec3 b, Vec3 c, double radius,
                                  int width, int height) {
        Rect region = null;
        for (Vec3 point : new Vec3[]{a, b, c}) {
            if (point == null) continue;
            Rect projected = view.project(point, radius, width, height);
            if (projected != null) region = region == null ? projected : region.union(projected);
        }
        if (region != null) regions.add(region);
    }

    record Rect(int left, int top, int right, int bottom) {
        Rect union(Rect other) {
            return new Rect(Math.min(left, other.left), Math.min(top, other.top),
                    Math.max(right, other.right), Math.max(bottom, other.bottom));
        }

        boolean overlaps(Rect other) {
            return left < other.right && right > other.left && top < other.bottom && bottom > other.top;
        }
    }

    private record View(Vec3 position, Matrix4f rotation, Matrix4f clipFromCamera) {
        Rect project(Vec3 point, double radius, int width, int height) {
            Vec3 delta = point.subtract(position);
            var center = clip(delta.x, delta.y, delta.z);
            if (center.w < -radius * 2) return null;
            double left = Double.POSITIVE_INFINITY;
            double top = Double.POSITIVE_INFINITY;
            double right = Double.NEGATIVE_INFINITY;
            double bottom = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < 8; i++) {
                var corner = clip(delta.x + ((i & 1) == 0 ? -radius : radius),
                        delta.y + ((i & 2) == 0 ? -radius : radius),
                        delta.z + ((i & 4) == 0 ? -radius : radius));
                // Treat a crossing of the near plane conservatively for close-ups.
                if (corner.w <= 1e-4f) return new Rect(0, 0, width, height);
                double x = (0.5 + 0.5 * corner.x / corner.w) * width;
                double y = (0.5 - 0.5 * corner.y / corner.w) * height;
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x);
                bottom = Math.max(bottom, y);
            }
            return new Rect((int) Math.floor(left) - 5, (int) Math.floor(top) - 5,
                    (int) Math.ceil(right) + 5, (int) Math.ceil(bottom) + 5);
        }

        private Vector4f clip(double x, double y, double z) {
            return clipFromCamera.transform(new Vector4f((float) x, (float) y, (float) z, 1));
        }
    }
}
