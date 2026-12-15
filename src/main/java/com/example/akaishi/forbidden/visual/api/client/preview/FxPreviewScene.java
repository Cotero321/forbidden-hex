package com.example.akaishi.forbidden.visual.api.client.preview;

import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;

import java.util.List;

/**
 * Client-only, development-time input for the shared visual preview studio.
 *
 * <p>A scene contains a bounded visual snapshot. It must not resolve gameplay outcomes, retain
 * live entities, or emit gameplay events. {@link #tick(ClientLevel, int)} advances only visual
 * state to an absolute scene tick. {@link #draw(PostCompositeLayer.Frame,
 * MultiBufferSource.BufferSource, float)} samples that state for display and must not advance it.
 * The studio calls {@link #clear()} once after accepting a scene when its preview session ends.
 * Implementations should make cleanup safe even if their own initialization was partial.</p>
 */
public interface FxPreviewScene {
    /** Optional parameter editor used by the shared development workbench. */
    default Editor editor() { return null; }

    record Parameter(String id, int value, int min, int max, int step) {
        public Parameter {
            if (id == null || id.isBlank() || min > max || step < 1) {
                throw new IllegalArgumentException("Invalid preview parameter");
            }
        }
    }

    /** A scene-owned editor keeps its document and undo history with the scene. */
    interface Editor {
        List<Parameter> parameters();
        boolean adjust(String id, int direction);
        boolean set(String id, int value);
        boolean undo();
        boolean reset();
    }
    /** Stable lowercase diagnostic identifier, for example {@code spell_cast_replay}. */
    String id();

    /** Preview duration in ticks. The studio accepts values from 1 through 72000. */
    int duration();

    /** Advance scene-owned visual state toward this absolute tick. */
    default void tick(ClientLevel level, int age) { }

    /** Draw a read-only sample at the requested fractional tick using the host-owned frame and buffer. */
    void draw(PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffer, float age);

    /** Release scene-owned client resources when the host closes the preview. */
    default void clear() { }

    /** Small development-only diagnostic summary shown by the preview controls. */
    default String diagnostics() { return ""; }
}
