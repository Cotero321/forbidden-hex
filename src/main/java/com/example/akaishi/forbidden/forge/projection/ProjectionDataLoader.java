package com.example.akaishi.forbidden.forge.projection;

import com.example.akaishi.forbidden.projection.CodexProjectionBinding;
import com.example.akaishi.forbidden.projection.ProjectionApi;
import com.example.akaishi.forbidden.projection.ProjectionBlueprint;
import com.example.akaishi.forbidden.projection.data.DataBlueprint;
import com.example.akaishi.forbidden.projection.data.ProjectionJson;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads {@code data/<namespace>/forbidden_hex_projections/*.json}. Invalid files are logged and skipped; the whole
 * batch replaces the previous one only after parsing finishes.
 */
public final class ProjectionDataLoader extends SimpleJsonResourceReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String DIRECTORY = "forbidden_hex_projections";
    public static final ProjectionDataLoader INSTANCE = new ProjectionDataLoader();

    private ProjectionDataLoader() {
        super(new Gson(), DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> resources, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, ProjectionBlueprint> blueprints = new LinkedHashMap<>();
        List<CodexProjectionBinding> bindings = new ArrayList<>();
        int skipped = 0;
        for (Map.Entry<ResourceLocation, JsonElement> entry : resources.entrySet()) {
            ResourceLocation id = entry.getKey();
            if (ProjectionApi.isRegistered(id)) {
                skipped++;
                LOGGER.warn("Skipping projection {}: the id belongs to a built-in blueprint", id);
                continue;
            }
            try {
                DataBlueprint blueprint = ProjectionJson.parse(id, entry.getValue(), manager);
                blueprints.put(id, blueprint);
                bindings.addAll(blueprint.bindings());
            } catch (ProjectionJson.ProjectionDataException exception) {
                skipped++;
                LOGGER.warn("Skipping invalid projection {}: {}", id, exception.getMessage());
            }
        }
        ProjectionApi.installData(false, new ProjectionApi.DataSet(blueprints, bindings));
        LOGGER.info("Loaded {} datapack projections ({} skipped)", blueprints.size(), skipped);
    }
}
