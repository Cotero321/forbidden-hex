package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.ClientMagicData;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CodexGuideText {
    private static final String ENGLISH = "en_us";
    private static final String CHINESE = "zh_cn";
    private static final ResourceLocation SOUL = new ResourceLocation(AkaishiMod.MOD_ID, "soul_crystal");
    private static Map<String, Map<String, List<List<Paragraph>>>> editions = Map.of();

    enum Visibility { READABLE, OBSCURED, HIDDEN }

    record Paragraph(String text, String condition, String value) {
        static Paragraph read(String line) {
            if (!line.startsWith("@")) return new Paragraph(line, "", "");
            int divider = line.indexOf('|');
            if (divider < 2) throw new IllegalArgumentException("Missing guide paragraph separator");
            String[] gate = line.substring(1, divider).split("/", 2);
            return new Paragraph(line.substring(divider + 1), gate[0], gate.length > 1 ? gate[1] : "");
        }

        CodexGuideReferences.Key reference() {
            return condition.equals("ref") ? CodexGuideReferences.Key.parse(value) : null;
        }

        ResourceLocation link() {
            return condition.equals("link") || condition.equals("research") ? ResourceLocation.tryParse(value) : null;
        }

        ResourceLocation plateArt() {
            return condition.equals("plate") ? ResourceLocation.tryParse(value) : null;
        }

        ResourceLocation inlineArt() {
            return condition.equals("art") ? ResourceLocation.tryParse(value) : null;
        }

        float inlineArtHeight() {
            if (!condition.equals("art") || text.isBlank()) {
                return 46f;
            }
            try {
                float parsed = Float.parseFloat(text.trim());
                return Float.isFinite(parsed) && parsed > 0 ? Math.max(14f, Math.min(96f, parsed)) : 46f;
            } catch (NumberFormatException ignored) {
                return 46f;
            }
        }

        Visibility visibility() {
            return switch (condition) {
                case "", "plate", "art" -> Visibility.READABLE;
                case "word" -> obscuredUnless(CodexHeldIndex.knowsWord(value));
                case "category" -> obscuredUnless(ReworkWordCatalog.all().stream().anyMatch(word ->
                        word.category().name().equalsIgnoreCase(value) && CodexHeldIndex.knowsWord(word.id())));
                case "ink" -> obscuredUnless(ClientMagicData.snapshot().level()
                        >= MagicInkTable.requiredLevel(Integer.parseInt(value)));
                case "soul" -> obscuredUnless(CodexHeldIndex.learned(SOUL));
                case "research" -> {
                    var node = ResourceLocation.tryParse(value);
                    yield node != null && CodexHeldIndex.learned(node) ? Visibility.READABLE : Visibility.HIDDEN;
                }
                case "link" -> {
                    var view = CodexHeldIndex.locate(link());
                    if (view == null) yield Visibility.HIDDEN;
                    var target = CodexHeldIndex.entry(view.volume(), view.entry());
                    yield target.state().readable() && target.progress().visibleStages() > 0
                            ? Visibility.READABLE : Visibility.OBSCURED;
                }
                case "ancient" -> CodexHeldIndex.knowsMaterial("ancient/" + value)
                        ? Visibility.READABLE : Visibility.HIDDEN;
                case "material" -> CodexHeldIndex.knowsMaterial(value)
                        ? Visibility.READABLE : Visibility.HIDDEN;
                default -> Visibility.HIDDEN;
            };
        }

        private static Visibility obscuredUnless(boolean known) {
            return known ? Visibility.READABLE : Visibility.OBSCURED;
        }
    }

    private CodexGuideText() {}

    static List<List<Paragraph>> stages(ResourceLocation node) {
        var languages = editions;
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        var fallback = languages.getOrDefault(ENGLISH, languages.getOrDefault(CHINESE, Map.of()));
        var selected = languages.getOrDefault(language, fallback);
        return selected.getOrDefault(node.getPath(), List.of());
    }

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) CodexGuideText::reload);
    }

    private static void reload(ResourceManager manager) {
        var locales = new LinkedHashSet<>(List.of(ENGLISH, CHINESE));
        locales.add(Minecraft.getInstance().getLanguageManager().getSelected());
        Map<String, Map<String, List<List<Paragraph>>>> loaded = new HashMap<>();
        for (String language : locales) {
            var path = new ResourceLocation(AkaishiMod.MOD_ID, "codex/guide/" + language + ".json");
            var resource = manager.getResource(path);
            if (resource.isEmpty()) continue;
            try (var reader = resource.get().openAsReader()) {
                Map<String, List<List<Paragraph>>> edition = new HashMap<>();
                for (var entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                    List<List<Paragraph>> stages = new ArrayList<>();
                    for (var stage : entry.getValue().getAsJsonArray()) {
                        List<Paragraph> lines = new ArrayList<>();
                        for (var line : stage.getAsJsonArray()) lines.add(Paragraph.read(line.getAsString()));
                        stages.add(List.copyOf(lines));
                    }
                    edition.put(entry.getKey(), List.copyOf(stages));
                }
                loaded.put(language, Map.copyOf(edition));
            } catch (IOException | RuntimeException error) {
                LogUtils.getLogger().error("Could not load codex edition {}", path, error);
            }
        }
        editions = Map.copyOf(loaded);
        CodexHeldPages.clearBodyCache();
        CodexHeldReferencePages.clear();
    }
}
