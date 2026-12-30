package com.example.akaishi.forbidden.engine;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionCueOverrides;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 服务端数据包重载监听器：
 * <ul>
 *   <li>读取 {@code data/forbidden_hex/engine/<table_file>} 原始 UTF-8 字节交由 {@link ReloadableEngineRegistry#reloadFromBytes(Map)}；</li>
 *   <li>扫描 {@code data/<ns>/action_cues/*.json} 原始 UTF-8 字节交由 {@link ActionCueOverrides#reloadFromBytes(Map)}。</li>
 * </ul>
 */
public final class EngineTableReloadListener extends SimplePreparableReloadListener<EngineTableReloadListener.Prepared> {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final EngineTableReloadListener INSTANCE = new EngineTableReloadListener();

    public record Prepared(Map<String, byte[]> engineTables, Map<String, byte[]> actionCueFiles) { }

    private EngineTableReloadListener() {
    }

    @Override
    protected Prepared prepare(ResourceManager manager, ProfilerFiller profiler) {
        ReloadableEngineRegistry.ensureAllRegistered();
        Map<String, byte[]> loadedTables = new LinkedHashMap<>();
        for (ReloadableEngineTable<?> table : ReloadableEngineRegistry.all()) {
            ResourceLocation loc = new ResourceLocation(AkaishiMod.MOD_ID, "engine/" + table.file());
            Optional<Resource> resource = manager.getResource(loc);
            if (resource.isEmpty()) {
                continue;
            }
            try (var in = resource.get().open()) {
                loadedTables.put(table.file(), in.readAllBytes());
            } catch (IOException failure) {
                EngineDiagnostics.failure("engine.table", "read", loc.toString(), failure.getMessage(), failure);
            }
        }

        Map<String, byte[]> loadedCues = new LinkedHashMap<>();
        Map<ResourceLocation, Resource> cueResources = manager.listResources("action_cues",
                loc -> loc.getPath().endsWith(".json"));
        for (var entry : cueResources.entrySet()) {
            ResourceLocation loc = entry.getKey();
            try (var in = entry.getValue().open()) {
                loadedCues.put(loc.toString(), in.readAllBytes());
            } catch (IOException failure) {
                EngineDiagnostics.failure("action.cue", "read", loc.toString(), failure.getMessage(), failure);
            }
        }
        return new Prepared(loadedTables, loadedCues);
    }

    @Override
    protected void apply(Prepared prepared, ResourceManager manager, ProfilerFiller profiler) {
        try {
            var summary = ReloadableEngineRegistry.reloadFromBytes(prepared.engineTables());
            LOGGER.info("Loaded {} reloadable engine tables ({} datapack overrides, {} builtin, {} failed)",
                    summary.total(), summary.overridden(), summary.builtin(), summary.failed());
        } catch (RuntimeException failure) {
            EngineDiagnostics.failure("engine.table", "reload", "engine_tables",
                    "Keeping previous engine tables", failure);
        }
        try {
            var cueSummary = ActionCueOverrides.reloadFromBytes(prepared.actionCueFiles());
            if (cueSummary.files() > 0 || cueSummary.overriddenActions() > 0 || cueSummary.failed() > 0) {
                LOGGER.info("Loaded {} action_cues override files ({} overridden actions, {} failed)",
                        cueSummary.files(), cueSummary.overriddenActions(), cueSummary.failed());
            }
        } catch (RuntimeException failure) {
            EngineDiagnostics.failure("action.cue", "reload", "action_cues",
                    "Keeping previous action_cues overrides", failure);
        }
    }
}
