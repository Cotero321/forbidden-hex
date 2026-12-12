package com.example.akaishi.forbidden.ember;

import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import net.minecraft.server.level.ServerPlayer;

/** Discovery opens the field notes. Only study in the held codex authorizes activation. */
public final class EmberKnowledge {
    public static final String CORE = "forbidden_hex:ember_gate_core";
    public static final String SAMPLE = "forbidden_hex:crimson_obsidian";
    private static final String CHAPTER = "forbidden_hex:ember_gate";

    private EmberKnowledge() {}

    public static void inspect(ServerPlayer player) {
        var state = SanityServiceImpl.state(player);
        if (state != null && !player.isSpectator()) state.markFirstSeen(CORE);
    }

    public static boolean unlocked(ServerPlayer player) {
        var state = SanityServiceImpl.state(player);
        return state != null && state.hasCodexNode(CHAPTER);
    }
}
