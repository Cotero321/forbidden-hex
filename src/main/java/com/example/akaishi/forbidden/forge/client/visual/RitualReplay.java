package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.visual.api.client.preview.FxPreviewScene;
import com.example.akaishi.forbidden.visual.api.timeline.FxTimeline;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.List;

/** Explicit development capture. Keep one altar, no live entity references or gameplay callbacks. */
final class RitualReplay implements FxPreviewScene {
    private static final int MAX_EVENTS = 48;
    private static final int MAX_TICKS = 1200;
    private record Flight(Vec3 from, Vec3 to, ItemStack stack) { }
    private static FxTimeline.Builder<Flight> capture;
    private static ClientLevel world;
    private static BlockPos core;
    private static int count;
    private static long first;
    private static int cut;
    private static boolean truncated, finished;

    static void arm(ClientLevel level) {
        reset();
        world = level;
        capture = new FxTimeline.Builder<>();
    }

    static void reset() {
        capture = null;
        world = null;
        core = null;
        count = 0;
        cut = MAX_TICKS;
        finished = truncated = false;
    }

    static void finish() {
        if (world != null && capture != null && !finished) {
            if (core != null) cut = (int) Math.min(cut, Math.max(0L, world.getGameTime() - first));
            finished = true;
        }
    }

    static void checkWorld(ClientLevel level) {
        if (world != null && level != world) reset();
        else if (core != null && level.getGameTime() - first >= MAX_TICKS) finish();
    }

    static void record(ClientLevel level, BlockPos pos, long start, Vec3 from, Vec3 to, ItemStack item) {
        if (capture == null || level != world || finished || cut != MAX_TICKS) return;
        if (core == null) {
            core = pos.immutable();
            first = level.getGameTime();
        }
        if (!core.equals(pos)) return;
        long at = start - first;
        if (at < 0 || at > MAX_TICKS - RitualOfferingFlight.TICKS || count >= MAX_EVENTS) {
            truncated = true;
            return;
        }
        capture.add((int) at, 0, RitualOfferingFlight.TICKS, new Flight(from, to, item.copyWithCount(1)));
        count++;
    }

    static void cancel(ClientLevel level, BlockPos pos) {
        if (world == level && pos.equals(core)) finish();
    }

    static String status() {
        return "ritual " + (world == null ? "idle " : finished ? "stopped " : "armed ") + count + "/" + MAX_EVENTS + (truncated ? " truncated" : "") + (cut < MAX_TICKS ? " cut@" + cut : "");
    }

    static RitualReplay snapshot(ClientLevel level) {
        if (capture == null || level != world || count == 0) return null;
        // Never project a delayed job beyond the recorded observation window.
        int end = (int) Math.min(cut, level.getGameTime() - first);
        if (end <= 0) return null;
        finish();
        var replay = new RitualReplay(capture.build(), end);
        return replay.events.cues().get(0).tick() < end ? replay : null;
    }

    private final FxTimeline<Flight> events;
    final int duration;
    private int scale = 100;
    private int trail = 1;
    private final ArrayDeque<int[]> edits = new ArrayDeque<>();

    private RitualReplay(FxTimeline<Flight> events, int end) {
        this.events = events;
        duration = Math.min(events.duration(), end);
    }

    @Override public String id() { return "ritual_replay"; }
    @Override public int duration() { return duration; }
    @Override public FxPreviewScene.Editor editor() {
        return new FxPreviewScene.Editor() {
            @Override public List<FxPreviewScene.Parameter> parameters() {
                return List.of(new FxPreviewScene.Parameter("scale", scale, 60, 140, 5),
                        new FxPreviewScene.Parameter("trail", trail, 0, 1, 1));
            }

            @Override public boolean adjust(String id, int direction) {
                FxPreviewScene.Parameter parameter = parameters().stream()
                        .filter(value -> value.id().equals(id)).findFirst().orElse(null);
                return parameter != null && set(id, parameter.value() + direction * parameter.step());
            }

            @Override public boolean set(String id, int value) {
                int nextScale = "scale".equals(id) ? Math.max(60, Math.min(140, value)) : scale;
                int nextTrail = "trail".equals(id) ? Math.max(0, Math.min(1, value)) : trail;
                if (nextScale == scale && nextTrail == trail) return false;
                if (edits.size() >= 32) edits.removeLast();
                edits.push(new int[]{scale, trail});
                scale = nextScale;
                trail = nextTrail;
                return true;
            }

            @Override public boolean undo() {
                if (edits.isEmpty()) return false;
                int[] previous = edits.pop();
                scale = previous[0];
                trail = previous[1];
                return true;
            }

            @Override public boolean reset() {
                if (scale == 100 && trail == 1) return false;
                if (edits.size() >= 32) edits.removeLast();
                edits.push(new int[]{scale, trail});
                scale = 100;
                trail = 1;
                return true;
            }
        };
    }
    @Override public void tick(ClientLevel level, int age) { }
    @Override public void clear() { }
    @Override public String diagnostics() { return status(); }

    @Override public void draw(PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffer, float age) {
        if (age >= duration) return;
        events.sample(age, 1, 0, (cue, local, seed) -> {
            Flight f = cue.data();
            RitualOfferingFlight.draw(frame.level(), buffer, frame.poseStack(), frame.camera().getPosition(),
                    f.stack, f.from, f.to, local, trail != 0, scale * .01f);
        });
    }
}
