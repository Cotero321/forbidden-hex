package com.example.akaishi.forbidden.projection;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Single entry point of the projection system. Code registers blueprints and codex bindings during common setup;
 * datapack blueprints are installed per logical side by the reload listener (server) and its sync (client).
 * Code-registered ids always win over datapack ids so a datapack cannot replace a built-in structure.
 */
public final class ProjectionApi {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Upper bound of cells one blueprint variant may declare. */
    public static final int MAX_CELLS = 32768;

    private static final Map<ResourceLocation, ProjectionBlueprint> REGISTERED = new LinkedHashMap<>();
    private static final List<CodexProjectionBinding> BINDINGS = new ArrayList<>();
    private static volatile DataSet serverData = DataSet.EMPTY;
    private static volatile DataSet clientData = DataSet.EMPTY;

    private ProjectionApi() {
    }

    /** Datapack blueprints and their codex bindings for one logical side. */
    public record DataSet(Map<ResourceLocation, ProjectionBlueprint> blueprints,
                          List<CodexProjectionBinding> bindings) {
        public static final DataSet EMPTY = new DataSet(Map.of(), List.of());

        public DataSet {
            blueprints = Map.copyOf(blueprints);
            bindings = List.copyOf(bindings);
        }
    }

    public static synchronized void register(ResourceLocation id, ProjectionBlueprint blueprint) {
        if (REGISTERED.putIfAbsent(id, blueprint) != null) {
            throw new IllegalStateException("Duplicate projection blueprint " + id);
        }
    }

    public static synchronized void bindCodexEntry(CodexProjectionBinding binding) {
        BINDINGS.add(binding);
    }

    public static synchronized Optional<ProjectionBlueprint> blueprint(ResourceLocation id, boolean clientSide) {
        ProjectionBlueprint registered = REGISTERED.get(id);
        if (registered != null) return Optional.of(registered);
        return Optional.ofNullable(data(clientSide).blueprints().get(id));
    }

    public static synchronized Set<ResourceLocation> ids(boolean clientSide) {
        Set<ResourceLocation> ids = new LinkedHashSet<>(REGISTERED.keySet());
        ids.addAll(data(clientSide).blueprints().keySet());
        return ids;
    }

    public static synchronized boolean isRegistered(ResourceLocation id) {
        return REGISTERED.containsKey(id);
    }

    /** Code bindings first, then datapack bindings, for one codex chapter. */
    public static synchronized List<CodexProjectionBinding> codexBindings(ResourceLocation entry, boolean clientSide) {
        List<CodexProjectionBinding> result = new ArrayList<>();
        for (CodexProjectionBinding binding : BINDINGS) {
            if (binding.entry().equals(entry)) result.add(binding);
        }
        for (CodexProjectionBinding binding : data(clientSide).bindings()) {
            if (binding.entry().equals(entry) && blueprint(binding.blueprint(), clientSide).isPresent()) {
                result.add(binding);
            }
        }
        return result;
    }

    public static void installData(boolean clientSide, DataSet data) {
        if (clientSide) {
            clientData = data;
        } else {
            serverData = data;
        }
        LOGGER.debug("Installed {} datapack projection blueprints ({} side)", data.blueprints().size(),
                clientSide ? "client" : "server");
    }

    public static DataSet data(boolean clientSide) {
        return clientSide ? clientData : serverData;
    }

    /** Clamps variant and stage and drops transforms the blueprint does not support. */
    public static ProjectionPlacement normalize(ProjectionBlueprint blueprint, ProjectionPlacement placement) {
        int variants = Math.max(1, blueprint.variants());
        int variant = Math.min(placement.variant(), variants - 1);
        int stages = Math.max(1, blueprint.stages(variant));
        return new ProjectionPlacement(placement.blueprint(), variant, Math.min(placement.stage(), stages - 1),
                placement.anchor(), blueprint.rotatable() ? placement.rotation() : Rotation.NONE,
                blueprint.mirrorable() ? placement.mirror() : Mirror.NONE);
    }

    /** Cells shown at the placement's variant and stage, still in local coordinates. */
    public static List<ProjectionCell> cells(ProjectionBlueprint blueprint, ProjectionPlacement placement) {
        List<ProjectionCell> all = blueprint.cells(placement.variant());
        List<ProjectionCell> shown = new ArrayList<>(all.size());
        for (ProjectionCell cell : all) {
            if (cell.stage() <= placement.stage()) shown.add(cell);
        }
        return shown;
    }

    public static List<ProjectionSpecimen> specimens(ProjectionBlueprint blueprint, ProjectionPlacement placement) {
        List<ProjectionSpecimen> shown = new ArrayList<>();
        for (ProjectionSpecimen specimen : blueprint.specimens(placement.variant())) {
            if (specimen.stage() <= placement.stage()) shown.add(specimen);
        }
        return shown;
    }

    /** World-space bounds of a placement, from the blueprint's local bounds. */
    public static AABB worldBounds(ProjectionBlueprint blueprint, ProjectionPlacement placement) {
        AABB local = blueprint.localBounds(placement.variant());
        BlockPos a = placement.world(BlockPos.containing(local.minX, local.minY, local.minZ));
        BlockPos b = placement.world(BlockPos.containing(Math.ceil(local.maxX) - 1, Math.ceil(local.maxY) - 1,
                Math.ceil(local.maxZ) - 1));
        return new AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
    }

    /** Block extents of cells plus specimen feet; a single block at the origin when both are empty. */
    public static AABB extent(Collection<ProjectionCell> cells, Collection<ProjectionSpecimen> specimens) {
        if (cells.isEmpty() && specimens.isEmpty()) return new AABB(BlockPos.ZERO);
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (ProjectionCell cell : cells) {
            BlockPos p = cell.offset();
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX() + 1);
            maxY = Math.max(maxY, p.getY() + 1);
            maxZ = Math.max(maxZ, p.getZ() + 1);
        }
        for (ProjectionSpecimen specimen : specimens) {
            BlockPos p = BlockPos.containing(specimen.offset());
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX() + 1);
            maxY = Math.max(maxY, p.getY() + 1);
            maxZ = Math.max(maxZ, p.getZ() + 1);
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }
}
