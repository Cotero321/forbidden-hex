package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/** Client-only history checks, invoked by the explicit visual smoke test. */
public final class AgaitolosBladeTrailCheck {
    private AgaitolosBladeTrailCheck() { }

    public static void verify() {
        List<Vec3> edge = List.of(Vec3.ZERO, new Vec3(1, 0, 0));
        AgaitolosBladeTrail trail = new AgaitolosBladeTrail();
        trail.observe("boss_slash", 0, 10, 10, Vec3.ZERO, edge, false);
        require(trail.expired(10), "Idle pose retained a blade trail slot");
        trail.observe("boss_slash", 0, 10, 10, Vec3.ZERO, edge, true);
        require(!trail.expired(14), "Blade trail expired before the four-tick boundary");
        require(trail.expired(14.001), "Blade trail did not release its slot after fading");
        trail.observe("boss_slash", 1, 11, 11, Vec3.ZERO, edge, false);
        require(trail.expired(11), "Restarted slash retained the previous action history");
        trail.observe("boss_slash", 1, 12, 12, Vec3.ZERO, edge, true);
        trail.observe("boss_execution_cleave", 1, 13, 13, Vec3.ZERO, edge, false);
        require(trail.expired(13), "Changed action retained slash history");
        trail.observe("boss_slash", 2, 14, 14, Vec3.ZERO, edge, true);
        trail.observe("boss_slash", 2, 15, 15, Vec3.ZERO, List.of(new Vec3(Double.NaN, 0, 0), Vec3.ZERO), true);
        require(trail.expired(15), "Invalid blade coordinates retained drawable history");
        trail.observe("boss_slash", 2, 16, 16, Vec3.ZERO, edge, true);
        trail.observe("boss_slash", 2, 17, Double.NaN, Vec3.ZERO, edge, true);
        require(trail.expired(17), "Invalid clock retained drawable history");
        trail.observe("boss_slash", 2, 18, 18, Vec3.ZERO, edge, true);
        trail.observe("boss_slash", 2, 19, 19, Vec3.ZERO, List.of(), true);
        require(trail.expired(19), "Missing blade samples retained history");
        trail.observe("boss_slash", 2, 20, 20, Vec3.ZERO, edge, true);
        trail.observe("boss_slash", 2, 21, 21, Vec3.ZERO, List.of(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO), false);
        require(trail.expired(21), "Changed edge topology retained incompatible history");
        trail.observe("boss_slash", 2, 22, 22, Vec3.ZERO, edge, true);
        trail.observe("boss_slash", 2, 21, 21, Vec3.ZERO, edge, false);
        require(trail.expired(21), "Clock rollback retained future samples");
        trail.observe("boss_slash", 2, 23, 23, Vec3.ZERO, edge, true);
        List<Vec3> distant = List.of(new Vec3(10, 0, 0), new Vec3(11, 0, 0));
        trail.observe("boss_slash", 2, 24, 24, Vec3.ZERO, distant, false);
        require(trail.expired(24), "Large position discontinuity retained history");
        require(AgaitolosRenderer.bladeWindow("boss_slash", 12), "Slash hit frame has no blade window");
        require(!AgaitolosRenderer.bladeWindow("boss_idle", 12), "Idle pose emits a blade trail");
        require(!AgaitolosRenderer.bladeWindow("boss_slash", 20), "Slash recovery emits a new blade trail");
        require(AgaitolosRenderer.kickWindow(10), "Kick impact frame has no readability window");
        require(!AgaitolosRenderer.kickWindow(20), "Kick recovery retained its foot readability effect");
        require(AgaitolosRenderer.blinkReadabilityWindow(3), "Blink departure lost its readability pulse");
        require(AgaitolosRenderer.blinkReadabilityWindow(17), "Blink arrival lost its readability pulse");
        require(!AgaitolosRenderer.blinkReadabilityWindow(10), "Blink gap emitted a continuous aura");
        require(AgaitolosRenderer.bladeWindow("q_sweep", 18) && AgaitolosRenderer.bladeWindow("q_chop", 22)
                && AgaitolosRenderer.bladeWindow("q_thrust", 14) && AgaitolosRenderer.bladeWindow("q_hook", 16),
                "Queen scythe release has no blade window");
        require(!AgaitolosRenderer.bladeWindow("q_sweep", 13) && !AgaitolosRenderer.bladeWindow("q_sweep", 31),
                "Queen scythe streak overlaps wind-up or recovery");
        trail.observe("q_hook", 3, 14, 30, Vec3.ZERO, edge, true);
        trail.observe("q_hook", 3, 15, 31, new Vec3(0, 0, 1.3), edge, false);
        require(trail.expired(31), "Teleport left a blade wake behind");
        trail.observe("q_hook", 4, 14, 40, Vec3.ZERO, edge, true);
        trail.observe("q_hook", 4, 17, 43, Vec3.ZERO, edge, false);
        require(trail.expired(43), "Visibility gap bridged stale blade samples");
        var palm = new Matrix4f().translate(2, 3, 4).rotateY(1.4f);
        for (float lean : new float[]{0f, 0.5f, 1f}) {
            var shaft = AgaitolosRenderer.scytheMount(palm, lean)
                    .transformPosition(-0.205f/16f, -AgaitolosRenderer.gripOffsetY(lean)/16f, 0, new Vector3f());
            require(shaft.distance(2, 3, 4) < 1e-5, "Carry tilt shifted the shaft off the palm");
        }
        var twin = new AgaitolosBladeTrail();
        twin.observe("q_chop", 0, 18, 18, Vec3.ZERO,
                List.of(Vec3.ZERO, new Vec3(1, 0, 0), new Vec3(4, 0, 0), new Vec3(5, 0, 0)), 2, true);
        twin.observe("q_chop", 0, 19, 19, Vec3.ZERO,
                List.of(new Vec3(0, 0, .5), new Vec3(1, 0, .5), new Vec3(4, 0, .5), new Vec3(5, 0, .5)), 2, true);
        var separate = new Probe();
        twin.paint(new PoseStack(), new ProbeLayers(separate, separate), Vec3.ZERO, 19, .5f);
        require(separate.vertices == 40 && !separate.joinedGap, "Two blade wakes were connected across their gap");
        Probe slash = paintCore("q_sweep", 0.5f);
        Probe heavy = paintCore("q_chop", 0.5f);
        require(slash.vertices == 20 && heavy.vertices == 20, "Low-detail Boss blade lost its wake or full-bright edge");
        require(0.5 - heavy.minCoreZ > (0.5 - slash.minCoreZ) * 1.3, "Heavy blade lost its width contrast");
    }

    private static Probe paintCore(String clip, float detail) {
        AgaitolosBladeTrail trail = new AgaitolosBladeTrail();
        trail.observe(clip, 0, 10, 10, Vec3.ZERO, List.of(Vec3.ZERO, new Vec3(1, 0, 0)), true);
        trail.observe(clip, 0, 11, 11, Vec3.ZERO, List.of(new Vec3(0, 0, 0.5), new Vec3(1, 0, 0.5)), true);
        Probe core = new Probe(), flow = new Probe();
        trail.paint(new PoseStack(), new ProbeLayers(core, flow), Vec3.ZERO, 11, detail);
        return core;
    }

    // This check runs on a client tick, outside the render pass even when a shader pack is active.
    private record ProbeLayers(Probe core, Probe detail) implements SurfaceLayers.Layers {
        @Override public VertexConsumer getBuffer(ResourceLocation material, ResourceLocation texture) {
            return VisualMaterials.EMISSIVE.equals(material) && EnergyGeometry.WHITE.equals(texture) ? core : detail;
        }

        @Override public VertexConsumer optional(ResourceLocation material, ResourceLocation texture) {
            return detail;
        }
    }

    private static final class Probe implements VertexConsumer {
        private int vertices;
        private boolean joinedGap;
        private double quadMinX, quadMaxX;
        private double minCoreZ = Double.POSITIVE_INFINITY;
        @Override public VertexConsumer vertex(double x, double y, double z) {
            require(Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z), "Invalid blade vertex");
            if (vertices % 4 == 0) quadMinX = quadMaxX = x;
            quadMinX = Math.min(quadMinX, x);
            quadMaxX = Math.max(quadMaxX, x);
            joinedGap |= quadMinX < 2 && quadMaxX > 3;
            if (vertices >= 4) minCoreZ = Math.min(minCoreZ, z);
            return this;
        }
        @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer uv(float u, float v) { return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public void endVertex() { vertices++; }
        @Override public void defaultColor(int r, int g, int b, int a) { }
        @Override public void unsetDefaultColor() { }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
