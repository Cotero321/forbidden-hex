package com.example.akaishi.forbidden.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** Reading topics share their original research; they never grant another gameplay unlock. */
public final class CodexTopics {
    public record Topic(String path, String parent, int firstStage, String fact) {
        public ResourceLocation id() { return key(path); }
        public ResourceLocation parentId() { return key(parent); }
        public int lastStage() {
            return switch (parent) {
                case "words", "inks" -> path.equals("ink_bottle") ? 1 : 2;
                case "wand_parts" -> path.equals("wand_part_materials") ? 2 : 1;
                case "ancient_spells" -> path.equals("ancient_core_sources") ? 1 : 2;
                case "fume" -> path.equals("fume_collection") ? 1 : path.equals("fume_refining") ? 3 : 2;
                case "ritual" -> path.endsWith("_catalog") || path.endsWith("_rain") ? 3 : 2;
                default -> firstStage;
            };
        }
    }

    private static final List<Topic> TOPICS = build();

    private CodexTopics() {}

    private static List<Topic> build() {
        List<Topic> topics = new ArrayList<>();
        add(topics, "words", 2, "word_structure");
        for (String category : List.of("effect", "delivery", "shape", "timing", "modifier", "target")) {
            topics.add(new Topic("words_" + category, "words", 1, "category/" + category));
        }
        add(topics, "inks", 1, "ink_bottle", "ink_making");
        String[] inks = {"ember", "earth", "gale", "vine", "blight", "order", "chaos", "abyss", "radiance", "gloom", "astral"};
        for (int i = 0; i < inks.length; i++) {
            topics.add(new Topic("ink_" + inks[i], "inks", 1, "ink/" + i));
        }
        add(topics, "wand_parts", 1, "wand_part_materials", "wand_casting_traits", "wand_pool_traits",
                "wand_tips", "wand_handles", "wand_cores");
        add(topics, "ancient_spells", 1, "ancient_core_sources");
        add(topics, "ancient_spells", 2, "ancient_spell_notation");
        for (AncientSpell spell : AncientSpell.values()) {
            topics.add(new Topic("ancient_" + spell.id(), "ancient_spells", 2, "ancient/" + spell.id()));
        }
        add(topics, "fume", 1, "fume_collection");
        add(topics, "fume", 2, "fume_capacity_3", "fume_capacity_4", "fume_capacity_6");
        add(topics, "fume", 2, "fume_refining");
        add(topics, "ritual", 1, "ritual_layout");
        add(topics, "ritual", 2, "ritual_offerings", "ritual_power", "ritual_interruption", "ritual_pacts");
        add(topics, "ritual", 2, "ritual_call_rain", "ritual_clear_rain");
        add(topics, "ritual", 3, "ritual_white_catalog",
                "ritual_red_catalog", "ritual_ender_catalog");
        return List.copyOf(topics);
    }

    private static void add(List<Topic> topics, String parent, int stage, String... paths) {
        for (String path : paths) topics.add(new Topic(path, parent, stage, ""));
    }

    public static List<Topic> children(ResourceLocation parent) {
        return TOPICS.stream().filter(topic -> topic.parentId().equals(parent)).toList();
    }

    public static Topic get(ResourceLocation id) {
        return TOPICS.stream().filter(topic -> topic.id().equals(id)).findFirst().orElse(null);
    }

    public static String source(String chapter) {
        Topic topic = get(key(chapter));
        return topic == null ? chapter : topic.parent();
    }

    static List<CodexNode> expand(List<CodexNode> originals) {
        List<CodexNode> nodes = new ArrayList<>();
        for (CodexNode parent : originals) {
            nodes.add(parent);
            for (Topic topic : children(parent.id())) {
                nodes.add(new CodexNode(topic.id(), parent.family(), parent.forbidden(), parent.cog(), List.of(),
                        List.of(parent.id()), List.of(CodexStage.of()), List.of(), List.of(), null));
            }
        }
        if (nodes.size() > 256 || nodes.stream().map(CodexNode::id).distinct().count() != nodes.size()) {
            throw new IllegalStateException("Invalid codex topic table");
        }
        return List.copyOf(nodes);
    }

    private static ResourceLocation key(String path) { return new ResourceLocation(AkaishiMod.MOD_ID, path); }
}
