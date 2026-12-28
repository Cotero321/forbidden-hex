package com.example.akaishi.forbidden.forge.client.projection;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * Keys that act on an open projection. They only consume clicks while a projection or specimen exists, so the
 * defaults stay free for other uses otherwise. Sneak selects each key's secondary action.
 */
public final class ProjectionKeys {
    private static final String CATEGORY = "key.category.forbidden_hex";

    /** Rotate; sneak mirrors. */
    public static final KeyMapping ROTATE = key("projection_rotate", GLFW.GLFW_KEY_R);
    /** Next Y layer; sneak advances the cumulative stage. */
    public static final KeyMapping LAYER = key("projection_layer", GLFW.GLFW_KEY_G);
    /** Lock the projection, or pin the specimen in front of the reader. */
    public static final KeyMapping LOCK = key("projection_lock", GLFW.GLFW_KEY_K);
    /** Ask the server to fill the missing blocks. */
    public static final KeyMapping BUILD = key("projection_build", GLFW.GLFW_KEY_N);

    private ProjectionKeys() {
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.forbidden_hex." + name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM,
                code, CATEGORY);
    }

    public static void registerKeyMapping(RegisterKeyMappingsEvent event) {
        event.register(ROTATE);
        event.register(LAYER);
        event.register(LOCK);
        event.register(BUILD);
    }

    static int drain(KeyMapping mapping) {
        int clicks = 0;
        while (mapping.consumeClick()) clicks++;
        return clicks;
    }
}
