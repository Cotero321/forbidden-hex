package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.forbidden.visual.api.client.preview.FxPreviewScene;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.util.List;

/** One local clock for every view. Seeking only requests a new sample, never another live event. */
/** Development-only host for local visual scenes. It owns playback, world binding and cleanup. */
public final class FxStudio {
    private static final MultiBufferSource.BufferSource BUFFER = MultiBufferSource.immediate(new BufferBuilder(65536));
    private static ClientLevel world;
    private static int generation;
    private static FxPreviewScene scene;
    private static FxPreviewScene.Editor activeEditor;
    private static boolean open;
    private static float age;
    static float speed = 1;
    private static float sampledSpeed;
    private FxStudio() { }

    static void nextSpeed() {
        speed = speed < .25f ? .25f : speed < .5f ? .5f : speed < 1 ? 1 : speed < 2 ? 2 : .25f;
    }
    static boolean playing, loop;
    static TidePreset preset = TidePreset.DEFAULT;

    static boolean active() { return world != null; }
    static boolean recordingReplay() { return scene instanceof RitualReplay; }
    static String sceneId() { return scene != null ? scene.id() : "idle"; }
    static String sceneDiagnostics() { return scene != null ? scene.diagnostics() : ""; }
    static FxPreviewScene.Editor editor() { return activeEditor; }
    static boolean editable() { return editor() != null; }
    static boolean tideEditable() { return scene instanceof StarTide; }
    static List<FxPreviewScene.Parameter> parameters() {
        FxPreviewScene.Editor value = editor();
        return value == null ? List.of() : value.parameters();
    }
    static int duration() { return scene != null ? scene.duration() : StarTide.TRACK.duration(); }
    static float time() { return age; }

    static boolean start(boolean live, boolean withScreen) {
        Minecraft mc = Minecraft.getInstance();
        if (FMLEnvironment.production || mc.level == null || mc.player == null) return false;
        RitualReplay snapshot = live ? RitualReplay.snapshot(mc.level) : null;
        if (live && snapshot == null) return false;
        FxPreviewScene preview;
        if (live) {
            preview = snapshot;
        } else {
            Vec3 forward = Vec3.directionFromRotation(0, mc.player.getYRot()).normalize();
            preview = new StarTide(mc.player.position().add(forward.scale(6)), forward, preset);
        }
        return openPreview(preview, withScreen);
    }

    /** Start any local preview scene through the same clock, render callback and cleanup path. */
    /**
     * Opens a client-only visual scene in the shared preview host.
     *
     * <p>The scene transfers to the studio only when this method returns {@code true}. On
     * rejection, the caller remains responsible for it. Accepted scenes are cleared once when
     * the preview stops, the client world changes, or visual resources reload.</p>
     */
    public static boolean openPreview(FxPreviewScene preview, boolean withScreen) {
        Minecraft mc = Minecraft.getInstance();
        if (FMLEnvironment.production || !mc.isSameThread() || mc.level == null || mc.player == null || preview == null
                || preview == scene || !validScene(preview)) {
            return false;
        }
        stop();
        world = mc.level;
        generation = VisualMaterials.generation();
        scene = preview;
        activeEditor = preview.editor();
        speed = 1;
        playing = true;
        loop = open = withScreen;
        return true;
    }

    private static boolean validScene(FxPreviewScene preview) {
        int duration = preview.duration();
        String id = preview.id();
        return duration >= 1 && duration <= 72000 && id != null
                && id.matches("[a-z0-9_.-]{1,64}");
    }

    static void show() { open = true; }

    /** Stop the current development preview on the Minecraft client thread. */
    public static void stopPreview() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isSameThread()) stop();
        else mc.execute(FxStudio::stop);
    }

    static void stop() {
        FxPreviewScene previous = scene;
        scene = null;
        activeEditor = null;
        age = sampledSpeed = 0;
        playing = open = loop = false;
        world = null;
        if (previous != null) previous.clear();
    }

    static void logout() {
        stop();
        RitualReplay.reset();
        preset = TidePreset.DEFAULT;
    }

    static void play(boolean enabled) {
        if (enabled && age >= duration()) age = 0;
        playing = enabled;
    }

    static void seek(float tick) {
        if (!Float.isFinite(tick)) return;
        playing = false;
        sampledSpeed = 0;
        age = Math.min(duration(), Math.max(0, tick));
    }

    static void replace(TidePreset next) {
        if (!(scene instanceof StarTide tide) || preset.equals(next)) return;
        tide.replacePreset(next);
    }

    static void beginCurveEdit() {
        // Curve edits are committed through the scene-owned editor.
    }

    static void curveEdit(int key, float value) {
        if (!Float.isFinite(value)) return;
        set(key == 0 ? "crest" : "fall", Math.round(value * 100));
    }

    static void undo() {
        FxPreviewScene.Editor value = editor();
        if (value != null) value.undo();
    }

    static void resetEditor() {
        FxPreviewScene.Editor value = editor();
        if (value != null && value.reset()) return;
        if (scene instanceof StarTide) replace(TidePreset.DEFAULT);
    }

    static void adjust(String id, int direction) {
        FxPreviewScene.Editor value = editor();
        if (value != null) value.adjust(id, direction);
    }

    static void set(String id, int value) {
        FxPreviewScene.Editor editor = editor();
        if (editor == null) return;
        FxPreviewScene.Parameter parameter = parameters().stream()
                .filter(candidate -> candidate.id().equals(id)).findFirst().orElse(null);
        if (parameter != null) editor.set(id, Math.max(parameter.min(), Math.min(parameter.max(), value)));
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        RitualReplay.checkWorld(mc.level);
        if (!active()) return;
        if (mc.level != world || mc.player == null || generation != VisualMaterials.generation()) {
            logout();
            if (mc.screen instanceof FxStudioScreen) mc.setScreen(null);
            return;
        }
        if (open) {
            if (mc.screen == null || mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen) {
                open = false;
                mc.setScreen(new FxStudioScreen());
                PostComposite.diagnostics(true);
            }
        } else if (!mc.isPaused() && playing) {
            age += speed;
            if (age >= duration()) {
                if (loop) age %= duration();
                else if (mc.screen instanceof FxStudioScreen) seek(duration());
                else {
                    stop();
                    return;
                }
            }
        }
        sampledSpeed = playing && !mc.isPaused() ? speed : 0;
        if (scene != null && age < duration()) {
            int last = Math.max((int) age, (int) Math.ceil(age + sampledSpeed) - 1);
            scene.tick(world, Math.min(duration() - 1, last));
        }
    }

    static void draw(VisualPipelineFrame frame) {
        if (world != frame.level() || generation != VisualMaterials.generation()) return;
        float sample = age + (playing ? sampledSpeed * Math.min(.99999f, frame.partialTick()) : 0);
        try {
            if (scene != null) scene.draw(frame, BUFFER, sample);
        } finally {
            BUFFER.endBatch();
        }
    }

    static List<String> status() {
        return List.of((scene != null ? scene.id() : "idle")
                + " " + age + "/" + duration() + " x" + speed + (playing ? " playing" : " paused")
                + (loop ? " loop" : ""), RitualReplay.status(), scene == null ? "-" : scene.diagnostics());
    }
}
