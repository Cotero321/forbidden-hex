package com.example.akaishi.forbidden.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.table.StartupTable;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Explicit book admission. A datapack ritual with no binding stays out of the snapshot and the reader. */
public final class RitualDiagramBindings {
    /** The chapter is the actual reading topic, including the two weather pages under ritual research. */
    public record Binding(ResourceLocation ritual, ResourceLocation chapter, int minStage,
                          @Nullable RitualCategory circle) {}

    private static final List<Binding> ALL = bindings();
    private static final Map<ResourceLocation, Binding> BY_RITUAL = ALL.stream()
            .collect(Collectors.toUnmodifiableMap(Binding::ritual, binding -> binding));
    private static final Map<ResourceLocation, Binding> BY_CHAPTER = ALL.stream()
            .collect(Collectors.toUnmodifiableMap(Binding::chapter, binding -> binding));

    private RitualDiagramBindings() {}

    public static List<Binding> all() {
        return ALL;
    }

    @Nullable
    public static Binding forRitual(ResourceLocation id) {
        return BY_RITUAL.get(id);
    }

    @Nullable
    public static Binding forChapter(ResourceLocation chapter) {
        return BY_CHAPTER.get(chapter);
    }

    private static List<Binding> bindings() {
        var chapters = new HashSet<ResourceLocation>();
        return StartupTable.load("ritual_diagram_bindings.json", 51, row -> {
            var ritual = row.location("id");
            String path = "/data/" + ritual.getNamespace() + "/rituals/" + ritual.getPath() + ".json";
            // Only verify the bundled identity here. Effective recipes belong to the server reload listener.
            if (!AkaishiMod.MOD_ID.equals(ritual.getNamespace()) || RitualDiagramBindings.class.getResource(path) == null)
                throw row.invalid("id", "missing bundled ritual " + path);
            var chapter = row.location("chapter");
            CodexNode node = CodexTable.get(chapter);
            if (node == null || !chapters.add(chapter)) throw row.invalid("chapter", "unknown or duplicate " + chapter);
            var topic = CodexTopics.get(chapter);
            int min = row.count("min_stage", topic == null ? node.stageCount() : topic.lastStage());
            if (topic != null && min < topic.firstStage()) throw row.invalid("min_stage", "before topic opens");
            var circle = row.has("circle") ? row.choice("circle", RitualCategory.class) : null;
            return new Binding(ritual, chapter, min, circle);
        });
    }
}
