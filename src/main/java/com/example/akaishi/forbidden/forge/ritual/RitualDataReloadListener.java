package com.example.akaishi.forbidden.forge.ritual;

import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualDefinitionParser;
import com.example.akaishi.forbidden.ritual.data.RitualRegistry;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 服务端数据包重载监听器：读取 data/&lt;namespace&gt;/rituals/*.json。
 * 无效条目只写日志并跳过，不会让存档崩溃；整批解析完才一次性替换注册表。
 */
public final class RitualDataReloadListener extends SimpleJsonResourceReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final RitualDataReloadListener INSTANCE = new RitualDataReloadListener();

    private RitualDataReloadListener() {
        super(new Gson(), "rituals");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> resources, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, RitualDefinition> next = new LinkedHashMap<>();
        int skipped = 0;
        for (Map.Entry<ResourceLocation, JsonElement> entry : resources.entrySet()) {
            ResourceLocation id = entry.getKey();
            try {
                next.put(id, RitualDefinitionParser.parse(id, entry.getValue(), RitualDefinitionParser.BUILT_IN));
            } catch (RuntimeException exception) {
                skipped++;
                LOGGER.warn("Skipping invalid ritual {}: {}", id, exception.getMessage());
            }
        }
        // 识别组合相同的仪式无法区分：全部跳过，不依赖加载顺序
        for (Map.Entry<ResourceLocation, java.util.List<ResourceLocation>> conflict
                : RitualDefinitionParser.identityConflicts(next.values()).entrySet()) {
            next.remove(conflict.getKey());
            skipped++;
            LOGGER.warn("Skipping ritual {}: same category, center item and stage 1 item offerings as {}",
                    conflict.getKey(), conflict.getValue());
        }
        RitualRegistry.replace(next);
        RitualDiagramSync.replace(next.keySet(), resources);
        LOGGER.info("Loaded {} rituals ({} skipped)", next.size(), skipped);
    }
}
