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
        public boolean experience() { return fact.startsWith("experience/"); }
        public int lastStage() {
            if (experience()) return switch (fact) {
                case "experience/wand", "experience/armor", "experience/soul", "experience/exploration" -> 3;
                default -> 4;
            };
            return switch (parent) {
                case "words", "inks" -> path.equals("ink_bottle") ? 1 : 2;
                case "wand_parts" -> path.equals("wand_part_materials") ? 2 : 1;
                case "ancient_spells" -> path.equals("ancient_core_sources") ? 1 : 2;
                case "fume" -> path.equals("fume_collection") ? 1 : path.equals("fume_refining") ? 3 : 2;
                case "ritual" -> path.endsWith("_catalog") || path.endsWith("_rain") ? 3 : 2;
                case "source_machines" -> path.equals("source_distilling") ? 3 : firstStage;
                case "transmutation" -> path.equals("material_processing") || path.equals("material_metals")
                        || path.equals("material_hides") || path.equals("material_threads") || path.equals("material_silks") ? 2 : firstStage;
                case "life_fusion" -> path.equals("life_materials") ? 3 : firstStage;
                case "armor_forge" -> path.equals("armor_parts") ? 2 : path.equals("armor_assembly") ? 3 : firstStage;
                case "familiar" -> path.equals("familiar_refit") || path.equals("familiar_materials") ? 2 : firstStage;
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
        add(topics, "crushing", 1, "crusher_setup", "powder_combine");
        add(topics, "crushing", 2, "crushing_coarse");
        add(topics, "crushing", 3, "crushing_fine");
        add(topics, "distilling", 1, "distiller_setup");
        add(topics, "distilling", 2, "distilling_operation", "distilling_first_refining");
        add(topics, "distilling", 3, "distilling_refining");
        add(topics, "source_machines", 2, "source_crushing", "source_distilling");
        add(topics, "source_machines", 3, "source_machine_checks");
        add(topics, "transmutation", 1, "material_processing", "material_metals", "material_hides", "material_threads", "material_silks");
        add(topics, "transmutation", 2, "material_activation");
        add(topics, "transmutation", 3, "philosophers_stone");
        add(topics, "transmutation", 4, "stone_uses");
        add(topics, "life_fusion", 1, "life_furnace_setup", "life_materials");
        add(topics, "life_fusion", 2, "life_furnace_area", "biomass_compression");
        add(topics, "armor_forge", 1, "forge_setup", "armor_parts");
        add(topics, "armor_forge", 2, "armor_assembly");
        add(topics, "familiar", 1, "familiar_templates", "familiar_parts", "familiar_contract",
                "familiar_materials", "familiar_refit");
        add(topics, "familiar", 2, "familiar_commands", "familiar_revival");
        add(topics, "familiar", 3, "familiar_skills");
        add(topics, "chimera", 1, "chimera_furnace");
        add(topics, "chimera", 2, "chimera_reroll", "chimera_directed");
        add(topics, "chimera", 3, "chimera_loot");
        topics.add(new Topic("experience_source_silk", "transmutation", 1, "experience/source_silk"));
        topics.add(new Topic("experience_skip_night", "white_skip_night", 1, "experience/skip_night"));
        topics.add(new Topic("experience_withered_cow", "withered_beasts", 1, "experience/withered_cow"));
        experience(topics, "materials", "transmutation");
        experience(topics, "crushing", "crushing");
        experience(topics, "distilling", "distilling");
        experience(topics, "source_machines", "source_machines");
        experience(topics, "biomass", "life_fusion");
        experience(topics, "fumes", "fume");
        experience(topics, "brewing", "brewing");
        experience(topics, "source_energy", "source_energy");
        experience(topics, "inscription", "inscription");
        experience(topics, "white_rituals", "ritual");
        experience(topics, "red_rituals", "ritual");
        experience(topics, "ender_rituals", "ritual");
        experience(topics, "withered_sheep", "withered_beasts");
        experience(topics, "mountain_horse", "withered_beasts");
        experience(topics, "plants", "herbs");
        experience(topics, "wand", "wand");
        experience(topics, "familiar", "familiar");
        experience(topics, "armor", "armor_forge");
        experience(topics, "soul", "soul_crystal");
        experience(topics, "exploration", "forbidden_codex");
        return List.copyOf(topics);
    }

    private static void add(List<Topic> topics, String parent, int stage, String... paths) {
        for (String path : paths) topics.add(new Topic(path, parent, stage, ""));
    }

    private static void experience(List<Topic> topics, String path, String parent) {
        topics.add(new Topic("experience_" + path, parent, 1, "experience/" + path));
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
        if (nodes.size() > 65536 || nodes.stream().map(CodexNode::id).distinct().count() != nodes.size()) {
            throw new IllegalStateException("Invalid codex topic table");
        }
        return List.copyOf(nodes);
    }

    private static ResourceLocation key(String path) { return new ResourceLocation(AkaishiMod.MOD_ID, path); }
}
