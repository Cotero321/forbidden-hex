package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.codex.CodexTopics;
import net.minecraft.resources.ResourceLocation;

/** One owner for each moved diagram, shared by the reader and legacy links. */
final class CodexTopicReferences {
    private CodexTopicReferences() {}

    static ResourceLocation owner(ResourceLocation original, CodexGuideReferences.Key key) {
        if (key == null) return original;
        String parent = CodexTopics.source(original.getPath());
        for (var child : CodexTopics.children(CodexGuideReferences.id(parent))) {
            if (CodexGuideText.stages(child.id()).stream().flatMap(java.util.List::stream)
                    .anyMatch(paragraph -> key.equals(paragraph.reference()))) return child.id();
        }
        String path = key.id().getPath();
        String target = switch (parent) {
            case "ancient_spells" -> "ancient_core_sources";
            case "wand_parts" -> path.startsWith("wand_parts/tip_") ? "wand_tips"
                    : path.startsWith("wand_parts/handle_") ? "wand_handles"
                    : path.startsWith("wand_parts/core_") ? "wand_cores" : parent;
            case "inks" -> path.startsWith("source_forbidden_hex_ink_")
                    ? "ink_" + path.substring("source_forbidden_hex_ink_".length()) : parent;
            case "fume" -> path.startsWith("alchemy/refine_") ? "fume_refining" : "fume_collection";
            case "ritual" -> path.contains("chalk") || path.contains("ritual_core") || path.contains("ritual_pedestal")
                    ? "ritual_layout" : path.contains("life_pact") || path.contains("waystone")
                    ? "ritual_pacts" : path.contains("dagger") ? "ritual_power" : parent;
            default -> parent;
        };
        return CodexGuideReferences.id(target);
    }
}
