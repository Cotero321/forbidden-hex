package com.example.akaishi.forbidden.forge.client.projection;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.projection.ProjectionNetwork;
import com.example.akaishi.forbidden.projection.BlockMatcher;
import com.example.akaishi.forbidden.projection.ProjectionApi;
import com.example.akaishi.forbidden.projection.ProjectionBlueprint;
import com.example.akaishi.forbidden.projection.ProjectionCell;
import com.example.akaishi.forbidden.projection.ProjectionMaterials;
import com.example.akaishi.forbidden.projection.ProjectionPlacement;
import com.example.akaishi.forbidden.projection.ProjectionSpecimen;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.StructureProjectionRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.StructureProjectionRenderer.Cell;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

/**
 * Client state of the projection system: choosing a spot with a live ghost, the placed projection with progress,
 * layer and stage filters, pinned specimens and the specimen of the page being read. Every world drawing goes
 * through one registered world graph pass. Server state is never changed here except by the build request.
 */
public final class ProjectionClient {
    private static final String MSG = "projection.forbidden_hex.";
    private static final double RANGE = 64.0;
    private static final int GHOST_LIMIT = 4096;
    private static final int MAX_PINNED = 8;
    private static final int REFRESH_TICKS = 5;
    private static final StructureProjectionRenderer.Style STYLE =
            new StructureProjectionRenderer.Style(0x73A6D9FF, 0xE65CD1FF, 0xE6FF4A38);
    private static final StructureProjectionRenderer.Style GHOST =
            new StructureProjectionRenderer.Style(0x52A6D9FF, 0xB35CD1FF, 0xE6FF4A38);
    private static final StructureProjectionRenderer.Style SELECTED =
            new StructureProjectionRenderer.Style(0x73FFCA60, 0xFFFAC268, 0xFFFAC268);

    public enum Mode { NONE, SELECTING, ACTIVE }

    /** A specimen tied to what the reader is looking at, such as a codex drop page. */
    public interface PageSpecimen {
        /** False once the reader turns away from the source; the specimen is then dropped. */
        boolean valid(LocalPlayer player);

        /** Per-tick update; false drops the specimen. */
        boolean refresh(ClientLevel level);

        void draw(PoseStack poses, Vec3 camera, float partialTick, VisualRenderGraph.PassContext<VisualPipelineFrame> pass);

        /** The world specimen this page specimen becomes when pinned, or null when it cannot be pinned. */
        @Nullable
        Pin pin();
    }

    public record Pin(ProjectionSpecimen specimen, Vec3 position) {
    }

    private record Pinned(ProjectionSpecimen specimen, Vec3 position, ResourceKey<Level> dimension) {
    }

    private record Drawn(ProjectionSpecimen specimen, Vec3 position, float yaw) {
    }

    /** Material still needed by the projection, compared with the reader's inventory. */
    public record Need(Item item, Component name, int count, int have) {
        public int missing() {
            return count - Math.min(count, have);
        }

        public boolean manual() {
            return item == Items.AIR;
        }
    }

    /** What the HUD shows. */
    public record Status(Mode mode, Component title, Component variant, Component stage, int matched, int total,
                         int obstructed, int layer, int layers, Rotation rotation, Mirror mirror, boolean locked,
                         boolean complete, boolean buildable, boolean ghost, boolean rotatable, boolean mirrorable,
                         boolean variants, boolean stages, List<Need> needs) {
        static final Status NONE = new Status(Mode.NONE, Component.empty(), Component.empty(), Component.empty(),
                0, 0, 0, -1, 0, Rotation.NONE, Mirror.NONE, false, false, false, false, false, false, false, false,
                List.of());
    }

    private static Mode mode = Mode.NONE;
    private static ResourceLocation blueprintId;
    /** During selection the anchor follows the crosshair; {@link #ghostValid} says whether it is usable. */
    private static ProjectionPlacement placement;
    private static boolean ghostValid;
    private static Object ghostKey;
    private static IntPredicate variantAllowed = variant -> true;
    private static boolean requireCodex;
    private static boolean locked;
    private static ResourceKey<Level> dimension;
    private static int layerView = -1;
    private static List<Integer> layerHeights = List.of();
    private static int refreshIn;
    /** World bounds of the active placement, refreshed with the scan so range checks stay cheap. */
    private static AABB bounds;

    private static List<Cell> visible = List.of();
    private static List<Cell> highlighted = List.of();
    private static List<Cell> markers = List.of();
    private static List<Drawn> drawn = List.of();
    private static Status status = Status.NONE;

    private static final List<Pinned> PINNED = new ArrayList<>();
    private static final Map<ProjectionSpecimen, Entity> ENTITIES = new HashMap<>();
    private static PageSpecimen page;
    private static ClientLevel world;

    private static Predicate<LocalPlayer> holdsCodex = player -> false;
    private static BooleanSupplier codexOpen = () -> false;

    private ProjectionClient() {
    }

    public static void register(IEventBus forgeBus) {
        forgeBus.addListener(ProjectionClient::tick);
        forgeBus.addListener(ProjectionClient::place);
        forgeBus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            clearAll();
            PINNED.clear();
            ProjectionApi.installData(true, ProjectionApi.DataSet.EMPTY);
        });
        ProjectionNetwork.registerClient(new ProjectionNetwork.ControlReceiver() {
            @Override
            public void clear() {
                clearAll();
                PINNED.clear();
            }

            @Override
            public void select(ResourceLocation blueprint, int variant) {
                ProjectionClient.select(blueprint, variant, v -> true, false);
            }

            @Override
            public void show(ProjectionPlacement placement) {
                ProjectionClient.show(placement, true);
            }

            @Override
            public void specimen(ProjectionSpecimen specimen, Vec3 position) {
                pin(specimen, position);
            }
        });
        VisualPipeline.registerWorldGraphPass(new ResourceLocation(AkaishiMod.MOD_ID, "projection"),
                ProjectionClient::hasDrawing,
                (frame, pass) -> draw(frame.poseStack(), frame.camera().getPosition(), frame.frustum(),
                        frame.partialTick(), pass));
    }

    /** Lets the codex tell whether the reader holds or is reading the book without exposing its internals. */
    public static void setCodexHooks(Predicate<LocalPlayer> holds, BooleanSupplier open) {
        holdsCodex = Objects.requireNonNull(holds);
        codexOpen = Objects.requireNonNull(open);
    }

    // ---- public control ----

    public static Mode mode() {
        return mode;
    }

    public static boolean locked() {
        return locked;
    }

    public static Status status() {
        return status;
    }

    /** Whether the current projection belongs to the dimension the reader is in. */
    public static boolean showingHere() {
        return mode != Mode.NONE && world != null && (dimension == null || dimension == world.dimension());
    }

    /** Starts choosing a spot. The ghost follows the crosshair; use-item places it. */
    public static void select(ResourceLocation id, int variant, IntPredicate allowed, boolean needsCodex) {
        LocalPlayer player = Minecraft.getInstance().player;
        ProjectionBlueprint blueprint = ProjectionApi.blueprint(id, true).orElse(null);
        if (player == null) return;
        if (blueprint == null) {
            message(player, "unknown", id.toString());
            return;
        }
        clearProjection();
        mode = Mode.SELECTING;
        blueprintId = id;
        variantAllowed = allowed;
        requireCodex = needsCodex;
        placement = ProjectionApi.normalize(blueprint, new ProjectionPlacement(id, variant, 0, player.blockPosition(),
                blueprint.initialRotation(player.getDirection()), Mirror.NONE));
        message(player, "select", blueprint.title());
        updateStatus(blueprint, 0, 0, 0, false, List.of());
    }

    /** Shows a placed projection directly, as the operator command does. */
    public static void show(ProjectionPlacement requested, boolean lock) {
        LocalPlayer player = Minecraft.getInstance().player;
        ProjectionBlueprint blueprint = ProjectionApi.blueprint(requested.blueprint(), true).orElse(null);
        if (player == null) return;
        if (blueprint == null) {
            message(player, "unknown", requested.blueprint().toString());
            return;
        }
        clearProjection();
        blueprintId = requested.blueprint();
        variantAllowed = v -> true;
        activate(player, ProjectionApi.normalize(blueprint, requested), lock);
    }

    public static void pin(ProjectionSpecimen specimen, Vec3 position) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (PINNED.size() >= MAX_PINNED) PINNED.remove(0);
        PINNED.add(new Pinned(specimen, position, level.dimension()));
    }

    public static boolean hasPinned() {
        return !PINNED.isEmpty();
    }

    public static void clearPinned() {
        PINNED.clear();
        pruneEntities();
    }

    public static void setPageSpecimen(@Nullable PageSpecimen specimen) {
        page = specimen;
    }

    @Nullable
    public static PageSpecimen pageSpecimen() {
        return page;
    }

    /** Sneak + projection key: next variant the opener allows. */
    public static boolean cycleVariant(LocalPlayer player) {
        ProjectionBlueprint blueprint = blueprint();
        if (blueprint == null || mode == Mode.NONE) return false;
        int count = Math.max(1, blueprint.variants());
        for (int step = 1; step < count; step++) {
            int next = (placement.variant() + step) % count;
            if (variantAllowed.test(next)) {
                placement = ProjectionApi.normalize(blueprint, placement.withVariant(next));
                layerView = -1;
                message(player, "variant", blueprint.variantName(next));
                changed();
                return true;
            }
        }
        return false;
    }

    /** Removes the selection or projection. Locked projections stay unless {@code force}. */
    public static boolean cancel(LocalPlayer player, boolean force) {
        if (mode == Mode.NONE) return false;
        if (locked && !force) {
            message(player, "locked_hint", ProjectionKeys.LOCK.getTranslatedKeyMessage());
            return false;
        }
        clearProjection();
        message(player, "cancelled");
        return true;
    }

    public static void clearAll() {
        clearProjection();
        page = null;
    }

    // ---- ticking ----

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        int rotate = ProjectionKeys.drain(ProjectionKeys.ROTATE);
        int layer = ProjectionKeys.drain(ProjectionKeys.LAYER);
        int lock = ProjectionKeys.drain(ProjectionKeys.LOCK);
        int build = ProjectionKeys.drain(ProjectionKeys.BUILD);
        if (world != minecraft.level) {
            world = minecraft.level;
            page = null;
            ENTITIES.clear();
            if (!locked || world == null) clearProjection();
        }
        if (player == null || world == null || !player.isAlive() || player.isSpectator()) {
            // Locked projections survive death, respawn and spectating; only logout or losing the level drops them.
            page = null;
            if (!locked || world == null) clearProjection();
            return;
        }
        if (page != null && (!page.valid(player) || !page.refresh(world))) page = null;
        boolean here = dimension == null || dimension == world.dimension();
        boolean input = minecraft.screen == null;
        if (input && lock > 0) toggleLock(player);
        if (mode == Mode.SELECTING) {
            if (requireCodex && !holdsCodex.test(player)) {
                clearProjection();
            } else {
                if (input) handleTransforms(player, rotate, layer);
                updateGhost(player);
            }
        } else if (mode == Mode.ACTIVE && here) {
            if (input) handleTransforms(player, rotate, layer);
            if (input && build > 0) requestBuild(player);
            if (mode == Mode.ACTIVE && !locked && outOfRange(player)) {
                clearProjection();
            } else if (mode == Mode.ACTIVE && --refreshIn <= 0) {
                refresh(player);
            }
        }
        long age = world.getGameTime();
        for (Map.Entry<ProjectionSpecimen, Entity> entry : ENTITIES.entrySet()) {
            SpecimenRenderer.animate(entry.getValue(), entry.getKey(), age);
        }
    }

    private static void handleTransforms(LocalPlayer player, int rotate, int layer) {
        ProjectionBlueprint blueprint = blueprint();
        if (blueprint == null) return;
        boolean sneak = player.isShiftKeyDown();
        for (int i = 0; i < rotate; i++) {
            if (sneak) {
                if (!blueprint.mirrorable()) continue;
                Mirror next = placement.mirror() == Mirror.NONE ? Mirror.FRONT_BACK : Mirror.NONE;
                placement = placement.withMirror(next);
                message(player, next == Mirror.NONE ? "mirror_off" : "mirror_on");
            } else {
                if (!blueprint.rotatable()) continue;
                placement = placement.withRotation(placement.rotation().getRotated(Rotation.CLOCKWISE_90));
                message(player, "rotation", degrees(placement.rotation()));
            }
            changed();
        }
        for (int i = 0; i < layer; i++) {
            if (sneak) {
                int stages = Math.max(1, blueprint.stages(placement.variant()));
                if (stages < 2) continue;
                placement = placement.withStage((placement.stage() + 1) % stages);
                Component name = blueprint.stageName(placement.variant(), placement.stage());
                message(player, "stage", name.getString().isEmpty()
                        ? Component.literal(String.valueOf(placement.stage() + 1)) : name);
            } else {
                int count = layerHeights.size();
                if (count < 2) continue;
                layerView = layerView + 1 >= count ? -1 : layerView + 1;
                if (layerView < 0) message(player, "layer_all");
                else message(player, "layer", layerView + 1, count);
            }
            changed();
        }
    }

    private static void toggleLock(LocalPlayer player) {
        if (page != null) {
            Pin pin = page.pin();
            if (pin != null) {
                pin(pin.specimen(), pin.position());
                page = null;
                message(player, "pinned");
            }
            return;
        }
        if (mode == Mode.ACTIVE) {
            locked = !locked;
            message(player, locked ? "locked" : "unlocked");
            changed();
        } else if (mode == Mode.SELECTING) {
            message(player, "place_first");
        }
    }

    private static void requestBuild(LocalPlayer player) {
        ProjectionBlueprint blueprint = blueprint();
        if (blueprint == null) return;
        if (!blueprint.buildable() || ProjectionApi.cells(blueprint, placement).isEmpty()) {
            message(player, "build.not_buildable");
        } else if (!holdsCodex.test(player)) {
            message(player, "hold_codex");
        } else {
            ProjectionNetwork.sendBuild(placement);
        }
    }

    // ---- selection ----

    private static void place(InputEvent.InteractionKeyMappingTriggered event) {
        if (mode != Mode.SELECTING || !event.isUseItem()) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || world == null || world != minecraft.level || player.isSpectator()) return;
        if (requireCodex && !holdsCodex.test(player)) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (requireCodex && codexOpen.getAsBoolean()) return;
        ProjectionBlueprint blueprint = blueprint();
        if (blueprint == null) return;
        Candidate candidate = candidate(player, blueprint);
        if (candidate == null) return;
        if (candidate.rejection() != null) {
            player.displayClientMessage(candidate.rejection(), true);
            return;
        }
        activate(player, candidate.placement(), false);
        message(player, "placed", blueprint.title());
    }

    private record Candidate(@Nullable ProjectionPlacement placement, @Nullable Component rejection) {
    }

    @Nullable
    private static Candidate candidate(LocalPlayer player, ProjectionBlueprint blueprint) {
        if (!(Minecraft.getInstance().hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        var anchor = blueprint.anchor(new ProjectionBlueprint.AnchorContext(world, hit.getBlockPos(), hit.getDirection(),
                player.getDirection(), placement.variant()));
        if (!anchor.accepted()) {
            return new Candidate(null, anchor.rejection() == null ? Component.empty() : anchor.rejection());
        }
        ProjectionPlacement next = placement.withAnchor(anchor.position());
        Component problem = boundsProblem(blueprint, next);
        return problem == null ? new Candidate(next, null) : new Candidate(null, problem);
    }

    @Nullable
    private static Component boundsProblem(ProjectionBlueprint blueprint, ProjectionPlacement candidate) {
        AABB bounds = ProjectionApi.worldBounds(blueprint, candidate);
        if (bounds.minY < world.getMinBuildHeight() || bounds.maxY > world.getMaxBuildHeight()) {
            return Component.translatable(MSG + "height");
        }
        var border = world.getWorldBorder();
        if (!border.isWithinBounds(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ))
                || !border.isWithinBounds(BlockPos.containing(bounds.maxX - 1, bounds.minY, bounds.maxZ - 1))) {
            return Component.translatable(MSG + "border");
        }
        return null;
    }

    private static void updateGhost(LocalPlayer player) {
        ProjectionBlueprint blueprint = blueprint();
        if (blueprint == null) {
            clearProjection();
            return;
        }
        Candidate candidate = candidate(player, blueprint);
        ProjectionPlacement next = candidate == null ? null : candidate.placement();
        ghostValid = next != null;
        Object key = next == null ? null : List.of(next, layerView, world.getGameTime() / REFRESH_TICKS);
        if (Objects.equals(key, ghostKey)) return;
        ghostKey = key;
        if (next == null) {
            visible = highlighted = markers = List.of();
            drawn = List.of();
            updateStatus(blueprint, 0, 0, 0, false, List.of());
            return;
        }
        placement = next;
        scan(player, blueprint, true);
    }

    private static void activate(LocalPlayer player, ProjectionPlacement chosen, boolean initiallyLocked) {
        // A control packet can arrive before the first end-of-tick update in the destination level.
        if (world != player.clientLevel) {
            world = player.clientLevel;
            page = null;
            ENTITIES.clear();
        }
        mode = Mode.ACTIVE;
        placement = chosen;
        dimension = world.dimension();
        layerView = -1;
        locked = initiallyLocked;
        refresh(player);
    }

    // ---- refresh ----

    private static void refresh(LocalPlayer player) {
        refreshIn = REFRESH_TICKS;
        ProjectionBlueprint blueprint = blueprint();
        if (blueprint == null) {
            message(player, "unknown", String.valueOf(blueprintId));
            clearProjection();
            return;
        }
        placement = ProjectionApi.normalize(blueprint, placement);
        boolean complete = scan(player, blueprint, false);
        if (complete && blueprint.clearsWhenComplete() && !locked) {
            clearProjection();
            message(player, "complete", blueprint.title());
        }
    }

    /** Compares cells with the world, fills the draw lists and HUD status; true when the projection is complete. */
    private static boolean scan(LocalPlayer player, ProjectionBlueprint blueprint, boolean ghost) {
        List<ProjectionCell> cells = ProjectionApi.cells(blueprint, placement);
        bounds = ProjectionApi.worldBounds(blueprint, placement);
        Set<Integer> heights = new TreeSet<>();
        for (ProjectionCell cell : cells) heights.add(placement.world(cell.offset()).getY());
        layerHeights = List.copyOf(heights);
        if (layerView >= layerHeights.size()) layerView = -1;
        Integer onlyY = layerView < 0 ? null : layerHeights.get(layerView);

        List<Cell> missing = new ArrayList<>();
        List<ProjectionCell> unmatched = new ArrayList<>();
        int matched = 0;
        int obstructed = 0;
        boolean allLoaded = true;
        int index = 0;
        for (ProjectionCell cell : cells) {
            if (ghost && index++ >= GHOST_LIMIT) break;
            BlockPos pos = placement.world(cell.offset());
            if (!world.hasChunkAt(pos)) {
                allLoaded = false;
                continue;
            }
            BlockState current = world.getBlockState(pos);
            if (cell.matcher().test(new BlockMatcher.Context(world, pos, current, placement.localState(current), placement))) {
                matched++;
                continue;
            }
            boolean blocked = !current.canBeReplaced();
            if (blocked) obstructed++;
            if (onlyY == null || onlyY == pos.getY()) {
                missing.add(new Cell(pos, placement.worldState(cell.preview()), blocked));
            }
            if (!ghost) unmatched.add(cell);
        }
        visible = missing;
        markers = outline(blueprint.markers(world, placement), onlyY);
        highlighted = outline(blueprint.highlights(world, placement), null);
        List<Drawn> creatures = new ArrayList<>();
        for (ProjectionSpecimen specimen : ProjectionApi.specimens(blueprint, placement)) {
            creatures.add(new Drawn(specimen, placement.world(specimen.offset()), placement.worldYaw(specimen.yaw())));
        }
        drawn = creatures;
        pruneEntities();

        boolean complete = !ghost && allLoaded && !cells.isEmpty() && missing.isEmpty() && matched == cells.size()
                && blueprint.complete(world, placement);
        updateStatus(blueprint, matched, cells.size(), obstructed, complete, needs(player, unmatched));
        return complete;
    }

    private static List<Cell> outline(List<BlockPos> positions, @Nullable Integer onlyY) {
        List<Cell> cells = new ArrayList<>(positions.size());
        for (BlockPos pos : positions) {
            if (world.isOutsideBuildHeight(pos) || !world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)) continue;
            if (onlyY != null && onlyY != pos.getY()) continue;
            cells.add(new Cell(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), false));
        }
        return cells;
    }

    private static void updateStatus(ProjectionBlueprint blueprint, int matched, int total, int obstructed,
                                     boolean complete, List<Need> needs) {
        int variant = placement.variant();
        boolean variants = false;
        for (int i = 0; i < blueprint.variants(); i++) {
            if (i != variant && variantAllowed.test(i)) {
                variants = true;
                break;
            }
        }
        status = new Status(mode, blueprint.title(), blueprint.variants() > 1 ? blueprint.variantName(variant) : Component.empty(),
                blueprint.stages(variant) > 1 ? blueprint.stageName(variant, placement.stage()) : Component.empty(),
                matched, total, obstructed, layerView, layerHeights.size(), placement.rotation(), placement.mirror(),
                locked, complete, blueprint.buildable() && total > 0, mode == Mode.SELECTING && ghostValid,
                blueprint.rotatable(), blueprint.mirrorable(), variants, blueprint.stages(variant) > 1, List.copyOf(needs));
    }

    private static void changed() {
        refreshIn = 0;
        ghostKey = null;
        LocalPlayer player = Minecraft.getInstance().player;
        ProjectionBlueprint blueprint = blueprint();
        if (player != null && blueprint != null && mode == Mode.ACTIVE) refresh(player);
        else if (player != null && blueprint != null) updateStatus(blueprint, status.matched(), status.total(),
                status.obstructed(), false, status.needs());
    }

    private static boolean outOfRange(LocalPlayer player) {
        if (bounds == null) return false;
        double dx = Math.max(0, Math.max(bounds.minX - player.getX(), player.getX() - bounds.maxX));
        double dz = Math.max(0, Math.max(bounds.minZ - player.getZ(), player.getZ() - bounds.maxZ));
        double dy = Math.max(0, Math.max(bounds.minY - player.getY(), player.getY() - bounds.maxY));
        return dx * dx + dy * dy + dz * dz > RANGE * RANGE;
    }

    // ---- drawing ----

    private static boolean hasDrawing() {
        if (world == null || world != Minecraft.getInstance().level) return false;
        boolean here = dimension == null || dimension == world.dimension();
        return page != null || !PINNED.isEmpty()
                || (mode != Mode.NONE && here && (!visible.isEmpty() || !markers.isEmpty() || !highlighted.isEmpty() || !drawn.isEmpty()));
    }

    private static void draw(PoseStack poses, Vec3 camera, Frustum frustum, float partialTick,
                             VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (page != null && player != null && page.valid(player)) page.draw(poses, camera, partialTick, pass);
        boolean here = dimension == null || dimension == world.dimension();
        if (mode != Mode.NONE && here) {
            StructureProjectionRenderer.Style style = mode == Mode.SELECTING ? GHOST : STYLE;
            if (!visible.isEmpty()) {
                StructureProjectionRenderer.render(new StructureProjectionRenderer.Context(poses, camera, frustum, visible, style), pass);
            }
            if (!markers.isEmpty()) {
                StructureProjectionRenderer.render(new StructureProjectionRenderer.Context(poses, camera, frustum, markers, style), pass);
            }
            if (!highlighted.isEmpty()) {
                StructureProjectionRenderer.render(new StructureProjectionRenderer.Context(poses, camera, frustum, highlighted, SELECTED), pass);
            }
            for (Drawn creature : drawn) {
                drawSpecimen(poses, camera, frustum, creature.specimen(), creature.position(), creature.yaw(), partialTick, pass);
            }
        }
        for (Pinned pinned : PINNED) {
            if (pinned.dimension() != world.dimension()) continue;
            drawSpecimen(poses, camera, frustum, pinned.specimen(), pinned.position(), pinned.specimen().yaw(), partialTick, pass);
        }
    }

    private static void drawSpecimen(PoseStack poses, Vec3 camera, Frustum frustum, ProjectionSpecimen specimen,
                                     Vec3 position, float yaw, float partialTick,
                                     VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        Entity entity = ENTITIES.computeIfAbsent(specimen, key -> SpecimenRenderer.create(world, key));
        if (entity == null) return;
        double half = Math.max(entity.getBbWidth(), entity.getBbHeight()) * specimen.scale();
        if (frustum != null && !frustum.isVisible(new AABB(position, position).inflate(half))) return;
        SpecimenRenderer.drawAt(poses, camera, position, yaw, specimen.scale(), entity, specimen.caption(), partialTick, pass);
    }

    // ---- helpers ----

    @Nullable
    private static ProjectionBlueprint blueprint() {
        return blueprintId == null ? null : ProjectionApi.blueprint(blueprintId, true).orElse(null);
    }

    private static void clearProjection() {
        mode = Mode.NONE;
        blueprintId = null;
        placement = null;
        ghostValid = false;
        ghostKey = null;
        locked = false;
        requireCodex = false;
        dimension = null;
        layerView = -1;
        layerHeights = List.of();
        bounds = null;
        variantAllowed = variant -> true;
        visible = highlighted = markers = List.of();
        drawn = List.of();
        status = Status.NONE;
        pruneEntities();
    }

    private static void pruneEntities() {
        Set<ProjectionSpecimen> keep = new HashSet<>();
        for (Drawn creature : drawn) keep.add(creature.specimen());
        for (Pinned pinned : PINNED) keep.add(pinned.specimen());
        ENTITIES.keySet().retainAll(keep);
    }

    private static List<Need> needs(LocalPlayer player, List<ProjectionCell> unmatched) {
        if (unmatched.isEmpty()) return List.of();
        boolean free = player.getAbilities().instabuild;
        var plan = ProjectionMaterials.allocate(unmatched,
                free ? Map.of() : ProjectionMaterials.inventoryCounts(player.getInventory()), free);
        List<Need> rows = new ArrayList<>();
        for (var row : plan.requirements()) {
            rows.add(new Need(row.item(), row.item().getDescription(), row.count(), row.have()));
        }
        plan.manual().forEach((block, count) -> rows.add(new Need(Items.AIR, block.getName(), count, 0)));
        // Shortages must not disappear behind the HUD's row limit.
        rows.sort(java.util.Comparator.comparing(row -> row.missing() == 0));
        return rows;
    }

    static int degrees(Rotation rotation) {
        return switch (rotation) {
            case CLOCKWISE_90 -> 90;
            case CLOCKWISE_180 -> 180;
            case COUNTERCLOCKWISE_90 -> 270;
            default -> 0;
        };
    }

    private static void message(LocalPlayer player, String key, Object... arguments) {
        player.displayClientMessage(Component.translatable(MSG + key, arguments), true);
    }
}
