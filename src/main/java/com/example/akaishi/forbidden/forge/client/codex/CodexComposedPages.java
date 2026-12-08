package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CodexComposedPages extends SimplePreparableReloadListener<Map<ResourceLocation, List<CodexGuideReferences.Reference>>> {
    private static final FileToIdConverter FILES = FileToIdConverter.json("codex/pages");
    private static Map<ResourceLocation, List<CodexGuideReferences.Reference>> chapters = Map.of();

    private record Sheet(ResourceLocation id, CodexComposedPage page) {
        CodexGuideReferences.Reference reference() {
            var key = new CodexGuideReferences.Key(CodexGuideReferences.Kind.COMPOSED, id);
            return new CodexGuideReferences.Reference(key, page.stage(), (canvas, level) -> page.draw(canvas), null);
        }
    }

    static List<CodexGuideReferences.Reference> forChapter(ResourceLocation chapter) {
        return chapters.getOrDefault(chapter, List.of());
    }

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new CodexComposedPages());
    }

    @Override
    protected Map<ResourceLocation, List<CodexGuideReferences.Reference>> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Map<ResourceLocation, CodexPageImage> images = new HashMap<>();
        CodexComposedPage.ImageResolver resolve = texture -> {
            var image = images.get(texture);
            if (image == null) {
                image = CodexPageImage.load(resources, texture);
                images.put(texture, image);
            }
            return image;
        };
        Map<ResourceLocation, List<Sheet>> sheets = new HashMap<>();
        for (var file : FILES.listMatchingResources(resources).entrySet()) {
            try (var reader = file.getValue().openAsReader()) {
                var page = CodexComposedPage.parse(JsonParser.parseReader(reader).getAsJsonObject(), resolve);
                var chapter = CodexTable.get(page.chapter());
                if (chapter == null || page.stage() > chapter.stageCount()) {
                    throw new IllegalArgumentException("Unknown chapter or stage: " + page.chapter() + " / " + page.stage());
                }
                sheets.computeIfAbsent(page.chapter(), ignored -> new ArrayList<>())
                        .add(new Sheet(FILES.fileToId(file.getKey()), page));
            } catch (IOException | RuntimeException error) {
                LogUtils.getLogger().warn("Could not load codex page {} from {}", file.getKey(), file.getValue().sourcePackId(), error);
            }
        }
        Map<ResourceLocation, List<CodexGuideReferences.Reference>> result = new HashMap<>();
        sheets.forEach((chapter, pages) -> result.put(chapter, pages.stream()
                .sorted(Comparator.comparingInt((Sheet sheet) -> sheet.page().order()).thenComparing(Sheet::id))
                .map(Sheet::reference).toList()));
        return Map.copyOf(result);
    }

    @Override
    protected void apply(Map<ResourceLocation, List<CodexGuideReferences.Reference>> pages,
                         ResourceManager resources, ProfilerFiller profiler) {
        chapters = pages;
        CodexHeldReferencePages.clear();
    }
}
