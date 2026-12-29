package com.example.akaishi.forbidden.engine;

import com.example.akaishi.AkaishiMod;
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
 * 服务端数据包重载监听器：读取 {@code data/forbidden_hex/engine/<table_file>} 原始 UTF-8 字节，
 * 交由 {@link ReloadableEngineRegistry#reloadFromBytes(Map)} 复用 {@link StartupTable} 严格解码并原子切换。
 */
public final class EngineTableReloadListener extends SimplePreparableReloadListener<Map<String, byte[]>> {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final EngineTableReloadListener INSTANCE = new EngineTableReloadListener();

    private EngineTableReloadListener() {
    }

    @Override
    protected Map<String, byte[]> prepare(ResourceManager manager, ProfilerFiller profiler) {
        ReloadableEngineRegistry.ensureAllRegistered();
        Map<String, byte[]> loaded = new LinkedHashMap<>();
        for (ReloadableEngineTable<?> table : ReloadableEngineRegistry.all()) {
            ResourceLocation loc = new ResourceLocation(AkaishiMod.MOD_ID, "engine/" + table.file());
            Optional<Resource> resource = manager.getResource(loc);
            if (resource.isEmpty()) {
                continue;
            }
            try (var in = resource.get().open()) {
                loaded.put(table.file(), in.readAllBytes());
            } catch (IOException failure) {
                EngineDiagnostics.failure("engine.table", "read", loc.toString(), failure.getMessage(), failure);
            }
        }
        return loaded;
    }

    @Override
    protected void apply(Map<String, byte[]> prepared, ResourceManager manager, ProfilerFiller profiler) {
        try {
            var summary = ReloadableEngineRegistry.reloadFromBytes(prepared);
            LOGGER.info("Loaded {} reloadable engine tables ({} datapack overrides, {} builtin, {} failed)",
                    summary.total(), summary.overridden(), summary.builtin(), summary.failed());
        } catch (RuntimeException failure) {
            EngineDiagnostics.failure("engine.table", "reload", "engine_tables",
                    "Keeping previous engine tables", failure);
        }
    }
}
