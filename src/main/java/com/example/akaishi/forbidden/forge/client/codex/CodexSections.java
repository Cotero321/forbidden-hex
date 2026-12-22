package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.codex.CodexNode;
import com.example.akaishi.forbidden.codex.CodexTopics;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Local reading categories. Chapter IDs and the server's research table stay stable. */
final class CodexSections {
    record Section(String id, List<Integer> entries) {
        Component name() { return Component.translatable("gui.forbidden_hex.codex.section." + id); }
        int first() { return entries.get(0); }
    }

    private static final List<List<Section>> VOLUMES = build();

    private CodexSections() {}

    private static final List<String> WORLD_ORDER = List.of(
            "world_beginning", "world_nether", "world_ember", "world_creatures", "world_remnants", "world_court");
    private static final List<String> WORLD_EMBER_CHAPTERS = List.of(
            "ember_gate", "ember_realm", "ember_omens", "ember_depths", "ember_craft");

    private static List<List<Section>> build() {
        List<List<Section>> volumes = new ArrayList<>();
        for (int volume = 0; volume < CodexHeldIndex.volumes(); volume++) {
            var groups = new java.util.LinkedHashMap<String, List<Integer>>();
            boolean isWorld = CodexHeldIndex.size(volume) > 0
                    && CodexHeldIndex.entry(volume, 0).node().family().equals("world");
            if (isWorld) {
                for (String key : WORLD_ORDER) groups.put(key, new ArrayList<>());
            }
            for (int entry = 0; entry < CodexHeldIndex.size(volume); entry++) {
                String group = section(CodexHeldIndex.entry(volume, entry).node());
                groups.computeIfAbsent(group, ignored -> new ArrayList<>()).add(entry);
            }
            if (isWorld) {
                var emberEntries = groups.get("world_ember");
                if (emberEntries != null) {
                    int vol = volume;
                    emberEntries.sort(java.util.Comparator.comparingInt(idx -> {
                        int order = WORLD_EMBER_CHAPTERS.indexOf(CodexHeldIndex.entry(vol, idx).node().id().getPath());
                        return order >= 0 ? order : WORLD_EMBER_CHAPTERS.size();
                    }));
                }
                groups.values().removeIf(List::isEmpty);
            }
            volumes.add(groups.entrySet().stream().map(group -> new Section(group.getKey(), List.copyOf(group.getValue()))).toList());
        }
        return List.copyOf(volumes);
    }

    private static String section(CodexNode node) {
        String id = node.id().getPath();
        String parent = CodexTopics.source(id);
        return switch (node.family()) {
            case "world" -> Set.of("forbidden_codex", "sanity", "shadows", "unnameable").contains(parent) ? "world_beginning"
                    : Set.of("ember_nether", "nether_ores").contains(parent) ? "world_nether"
                    : Set.of("ember_gate", "ember_realm", "ember_omens", "ember_depths", "ember_craft").contains(parent) ? "world_ember"
                    : Set.of("withered_beasts", "ash_fauna", "ember_wildlife", "ember_predators").contains(parent) ? "world_creatures"
                    : Set.of("withered_remnant", "ember_harbor").contains(parent) ? "world_remnants" : "world_court";
            case "spellcraft" -> {
                if (parent.equals("ancient_spells")) {
                    var spell = java.util.Arrays.stream(AncientSpell.values()).filter(value -> id.equals("ancient_" + value.id())).findFirst();
                    yield spell.isPresent() ? "ancient_tier_" + spell.get().tier() : "ancient_basics";
                }
                yield parent.equals("words") ? "spell_words" : Set.of("inscription", "magic_cores").contains(parent)
                        ? "spell_inscription" : parent.equals("inks") ? "spell_inks" : "spell_wands";
            }
            case "source" -> Set.of("source_energy", "candles").contains(parent) ? "source_basics"
                    : id.equals("altar_implements") ? "source_implements" : "source_mother";
            case "alchemy" -> switch (parent) {
                case "crushing" -> "alchemy_crushing";
                case "distilling" -> "alchemy_distilling";
                case "source_machines" -> "alchemy_machines";
                case "transmutation" -> "alchemy_materials";
                case "life_fusion" -> "alchemy_biomass";
                case "armor_forge" -> "alchemy_equipment";
                case "familiar" -> "alchemy_familiars";
                case "chimera" -> "alchemy_chimeras";
                default -> throw new IllegalArgumentException("Unknown alchemy chapter " + parent);
            };
            case "witchcraft" -> {
                if (id.equals("experience_white_rituals")) yield "ritual_white";
                if (id.equals("experience_red_rituals")) yield "ritual_red";
                if (id.equals("experience_ender_rituals")) yield "ritual_ender";
                if (parent.equals("ritual")) yield id.equals("ritual_white_catalog") || id.endsWith("_rain") ? "ritual_white"
                        : id.equals("ritual_red_catalog") ? "ritual_red" : id.equals("ritual_ender_catalog") ? "ritual_ender" : "ritual_basics";
                yield parent.startsWith("white_") ? "ritual_white" : parent.startsWith("red_") ? "ritual_red"
                        : parent.startsWith("ender_") ? "ritual_ender" : id.equals("summon_chimera") ? "ritual_summoning"
                        : parent.equals("fume") ? "witch_fumes" : "witch_brewing";
            }
            default -> throw new IllegalArgumentException("Unknown codex volume " + node.family());
        };
    }

    static List<Section> all(int volume) { return VOLUMES.get(volume); }
    static int index(int volume, int entry) {
        var sections = all(volume);
        for (int i = 0; i < sections.size(); i++) if (sections.get(i).entries().contains(entry)) return i;
        return 0;
    }
    static Section at(int volume, int entry) { return all(volume).get(index(volume, entry)); }
    static int row(int volume, int entry) { return at(volume, entry).entries().indexOf(entry); }
}
