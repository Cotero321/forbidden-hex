package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Render-thread only. No per-draw allocations or timer queries when capture is off. */
public final class RenderTrace {
    private static final int MAX_VIEWS = 240;
    // A crowded inventory must never consume the rows reserved for short-lived world effects.
    private static final int MAX_ROWS_PER_GROUP = 40;
    private static final Map<String, Counts> SURFACES = new LinkedHashMap<>();
    private static final Map<String, Counts> WORLD = new LinkedHashMap<>();
    private static boolean recording;
    private static int view;
    private static int dropped;
    private static int meshLayers, meshBatches;
    private static int queues, queuedLayers, peakQueue, peakPages, overflowPages, foreignTargets, failures;
    private static Scope current;

    private RenderTrace() { }

    private static final class Counts {
        int first;
        int last;
        int calls;
        int bindings;
        ResourceLocation program;
        int glProgram;
        int target;
        int composite, depthTest, lequal, depthWrite, offTarget;
        long vertices;
        long nanos;
        long peak;
    }

    record Scope(Scope parent, String name, long start, boolean surface) { }

    public static void beginOptics() { WorldFrameCost.beginLens(); }
    public static void endOptics() { WorldFrameCost.endLens(); }

    static void nextView() {
        if (recording) {
            if (view == MAX_VIEWS) recording = false;
            else view++;
        }
        WorldFrameCost.prepare(recording);
    }

    static Scope begin(ResourceLocation id, String stage, String host) {
        return recording ? begin(id, stage + "/" + host, true) : null;
    }

    static Scope begin(ResourceLocation id, String stage, boolean surface) {
        if (!recording) return null;
        current = new Scope(current, stage + "/" + id, System.nanoTime(), surface);
        return current;
    }

    static void end(Scope scope) {
        if (scope == null || current != scope) return;
        record(scope.surface() ? "surface" : "cpu", 0, System.nanoTime() - scope.start());
        current = scope.parent();
    }

    static void failure(RuntimeException error) {
        if (!recording) return;
        failures++;
        if (active()) record("failed=" + error.getClass().getSimpleName(), 0, 0);
    }

    static void readinessFailure(ResourceLocation id, RuntimeException error) {
        if (!recording) return;
        failures++;
        Counts row = counts(WORLD, "READY/" + id + " failed=" + error.getClass().getSimpleName());
        if (row != null) row.calls++;
    }

    static void invalidSurface(String host, int vertices) {
        if (!recording) return;
        failures++;
        Counts row = counts(SURFACES, "INVALID/" + host + " incomplete-quads");
        if (row != null) {
            row.calls++;
            row.vertices += vertices;
        }
    }

    static void foreignTarget() {
        if (recording) foreignTargets++;
    }

    static void overflowPage() {
        if (recording) overflowPages++;
    }

    static void queue(int size, int pages) {
        if (!recording) return;
        queues++;
        queuedLayers += size;
        peakQueue = Math.max(peakQueue, size);
        peakPages = Math.max(peakPages, pages);
    }

    public static boolean active() { return recording && current != null; }

    public static void material(ResourceLocation id, ResourceLocation shader, String result) {
        if (active() && !current.surface()) record(id + " -> " + shader + " " + result, 0, 0);
    }

    public static void bind(ResourceLocation shader) {
        if (!recording) return;
        // Shared entity buffers flush later. A program bound outside an active scope does not
        // belong to whichever entity happened to request the buffer most recently.
        Counts row = current == null ? counts(SURFACES, "BATCH/" + shader)
                : counts(current.surface() ? "surface" : "bind " + shader);
        if (row == null) return;
        if (current == null || !current.surface()) row.calls++;
        row.bindings++;
        row.program = shader;
        row.glProgram = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL20.GL_CURRENT_PROGRAM);
        row.target = GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        // Count every sampled binding: a valid last batch must not hide an earlier state leak.
        if ((current != null && current.name().startsWith("AFTER_LEVEL/"))
                || shader.equals(com.example.akaishi.forbidden.visual.api.client.post.GravitySceneLensRenderer.SHADER_ID)) {
            row.composite++;
            if (GL11.glIsEnabled(GL11.GL_DEPTH_TEST)) row.depthTest++;
            if (GL11.glGetInteger(GL11.GL_DEPTH_FUNC) == GL11.GL_LEQUAL) row.lequal++;
            if (GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK)) row.depthWrite++;
            if (row.target != Minecraft.getInstance().getMainRenderTarget().frameBufferId) row.offTarget++;
        }
    }

    public static void sample(String phase, int vertices) {
        if (active()) record(phase, vertices, 0);
    }

    static void surface(int vertices, int layers) {
        if (!active()) return;
        meshLayers += layers;
        meshBatches++;
        Counts row = counts("surface");
        if (row != null) row.vertices += vertices;
    }

    private static Counts counts(String action) {
        return counts(current.surface() ? SURFACES : WORLD, current.name() + " " + action);
    }

    private static Counts counts(Map<String, Counts> rows, String key) {
        Counts row = rows.get(key);
        if (row == null) {
            if (rows.size() >= MAX_ROWS_PER_GROUP) {
                dropped++;
                return null;
            }
            row = new Counts();
            row.first = view;
            rows.put(key, row);
        }
        row.last = view;
        return row;
    }

    private static void record(String action, int vertices, long nanos) {
        Counts row = counts(action);
        if (row == null) return;
        row.calls++;
        row.vertices += vertices;
        row.nanos += nanos;
        row.peak = Math.max(row.peak, nanos);
    }

    public static void reset() {
        WorldFrameCost.release();
        com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget.resetWorldCost();
        resetCapture();
    }

    private static void resetCapture() {
        recording = false;
        SURFACES.clear();
        WORLD.clear();
        current = null;
        queues = queuedLayers = peakQueue = peakPages = overflowPages = foreignTargets = failures = 0;
        meshLayers = meshBatches = 0;
        view = dropped = 0;
    }

    public static List<String> report(boolean start) {
        if (FMLEnvironment.production) return List.of();
        if (start) {
            resetCapture();
            WorldFrameCost.beginCapture();
            recording = true;
        }
        List<String> lines = new ArrayList<>();
        lines.add("capture=" + recording + " views=" + view + "/" + MAX_VIEWS + " dropped=" + dropped
                + " pack=" + ClientShaderCompatibility.state() + " " + VisualMaterials.status());

        lines.add("world " + WorldFrameCost.summary());
        lines.add("optics " + WorldFrameCost.lensSummary());
        lines.add("budget " + com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget.worldCost());
        lines.add(com.example.akaishi.forbidden.visual.api.client.post.GravitySceneLensRenderer.diagnostics());
        lines.add("surfaceQueues=" + queues + " queuedLayers=" + queuedLayers + " peakQueue=" + peakQueue
                + " meshLayers=" + meshLayers + " meshBatches=" + meshBatches + " merged=" + (meshLayers - meshBatches)
                + " peakPooledPages=" + peakPages + " overflowPages=" + overflowPages
                + " foreignTargets=" + foreignTargets + " failures=" + failures);
        append(lines, SURFACES);
        append(lines, WORLD);
        return List.copyOf(lines);
    }

    private static void append(List<String> lines, Map<String, Counts> rows) {
        rows.forEach((key, row) -> lines.add(key + " #" + row.first + ".." + row.last + " x" + row.calls
                + (row.program == null ? "" : " bind=" + row.program + " x" + row.bindings
                        + " gl=" + row.glProgram + " fbo=" + row.target)
                + (row.composite == 0 ? "" : " composite=" + row.composite + " depthTest=" + row.depthTest
                        + " lequal=" + row.lequal + " depthWrite=" + row.depthWrite + " offTarget=" + row.offTarget)
                + (row.vertices == 0 ? "" : " vertices=" + row.vertices)
                + (row.nanos == 0 ? "" : " mean/peak(us)=" + row.nanos / row.calls / 1000 + "/" + row.peak / 1000)));
    }
}
