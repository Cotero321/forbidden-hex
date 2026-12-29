package com.example.akaishi.forbidden.forge.projection;

import com.example.akaishi.forbidden.item.AkaishiCodexItem;
import com.example.akaishi.forbidden.projection.BlockMatcher;
import com.example.akaishi.forbidden.projection.BuildOption;
import com.example.akaishi.forbidden.projection.ProjectionApi;
import com.example.akaishi.forbidden.projection.ProjectionBlueprint;
import com.example.akaishi.forbidden.projection.ProjectionCell;
import com.example.akaishi.forbidden.projection.ProjectionMaterials;
import com.example.akaishi.forbidden.projection.ProjectionPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Server-authoritative one-click build for any buildable blueprint. The client names only the blueprint and its
 * placement; the server re-derives every cell, checks the codex, reach, permissions, loaded chunks, obstructions,
 * support and materials, then places bottom-up through Forge's snapshot protocol and spends the chosen materials.
 * Any failure restores every captured block and leaves the inventory untouched.
 */
public final class ProjectionBuildService {
    private static final String MESSAGES = "projection.forbidden_hex.build.";
    private static final double RANGE = 64.0;
    /** Cells one build may place, bounding the work a single request can cause. */
    public static final int MAX_BUILD_CELLS = 4096;

    public enum Result {
        INVALID, NOT_BUILDABLE, TOO_FAR, TOO_LARGE, NOT_LOADED, OBSTRUCTED, UNSUPPORTED, MISSING, ALREADY_COMPLETE,
        DENIED, BUILT
    }

    private record Planned(BlockPos position, BlockState state, BuildOption option) {
    }

    private ProjectionBuildService() {
    }

    /**
     * @param command operator commands skip the codex and reach checks; permissions and materials still apply
     */
    public static Result build(ServerPlayer player, ProjectionPlacement requested, boolean command) {
        ProjectionBlueprint blueprint = ProjectionApi.blueprint(requested.blueprint(), false).orElse(null);
        if (blueprint == null || !player.isAlive() || player.isSpectator() || (!command && !holdsCodex(player))) {
            return Result.INVALID;
        }
        ProjectionPlacement placement = ProjectionApi.normalize(blueprint, requested);
        List<ProjectionCell> cells = ProjectionApi.cells(blueprint, placement);
        if (!blueprint.buildable() || cells.isEmpty()) {
            message(player, "not_buildable");
            return Result.NOT_BUILDABLE;
        }
        if (cells.size() > MAX_BUILD_CELLS) {
            message(player, "too_large", MAX_BUILD_CELLS);
            return Result.TOO_LARGE;
        }
        if (!player.mayBuild()) {
            message(player, "denied");
            return Result.DENIED;
        }
        if (!command) {
            AABB bounds = ProjectionApi.worldBounds(blueprint, placement);
            double dx = Math.max(0, Math.max(bounds.minX - player.getX(), player.getX() - bounds.maxX));
            double dy = Math.max(0, Math.max(bounds.minY - player.getY(), player.getY() - bounds.maxY));
            double dz = Math.max(0, Math.max(bounds.minZ - player.getZ(), player.getZ() - bounds.maxZ));
            if (dx * dx + dy * dy + dz * dz > RANGE * RANGE) {
                message(player, "far");
                return Result.TOO_FAR;
            }
        }
        ServerLevel level = player.serverLevel();
        if (level.captureBlockSnapshots || level.restoringBlockSnapshots) {
            message(player, "denied");
            return Result.DENIED;
        }
        List<ProjectionCell> unmatched = new ArrayList<>();
        for (ProjectionCell cell : cells) {
            BlockPos pos = placement.world(cell.offset());
            if (level.isOutsideBuildHeight(pos) || !level.isLoaded(pos)) {
                message(player, "unloaded");
                return Result.NOT_LOADED;
            }
            BlockState current = level.getBlockState(pos);
            if (cell.matcher().test(new BlockMatcher.Context(level, pos, current, placement.localState(current), placement))) {
                continue;
            }
            if (!current.canBeReplaced() || current.hasBlockEntity() || !level.getWorldBorder().isWithinBounds(pos)) {
                message(player, "obstructed");
                return Result.OBSTRUCTED;
            }
            if (!level.mayInteract(player, pos)) {
                message(player, "denied");
                return Result.DENIED;
            }
            unmatched.add(cell);
        }
        if (unmatched.isEmpty()) {
            message(player, "complete");
            return Result.ALREADY_COMPLETE;
        }
        boolean free = player.getAbilities().instabuild;
        var materials = ProjectionMaterials.allocate(unmatched,
                free ? Map.of() : ProjectionMaterials.inventoryCounts(player.getInventory()), free);
        if (!materials.ready() || materials.choices().size() != unmatched.size()) {
            MutableComponent list = Component.empty();
            for (var row : materials.requirements()) {
                if (row.missing() == 0) continue;
                if (!list.getSiblings().isEmpty()) list.append(", ");
                list.append(row.item().getDescription()).append(" ×" + row.missing());
            }
            if (!list.getSiblings().isEmpty()) {
                player.displayClientMessage(Component.translatable(MESSAGES + "missing", list), false);
            }
            materials.manual().forEach((block, count) -> player.displayClientMessage(
                    Component.translatable(MESSAGES + "manual", block.getName(), count), false));
            return Result.MISSING;
        }

        List<Planned> plan = new ArrayList<>(unmatched.size());
        for (var choice : materials.choices()) {
            BlockPos pos = placement.world(choice.cell().offset());
            BlockState target = placement.worldState(choice.option().state());
            if (!level.isUnobstructed(target, pos, CollisionContext.empty())) {
                message(player, "obstructed");
                return Result.OBSTRUCTED;
            }
            plan.add(new Planned(pos, target, choice.option()));
        }
        Result placed = place(player, level, plan, materials.requirements());
        if (placed != Result.BUILT) {
            message(player, placed == Result.UNSUPPORTED ? "unsupported" : "denied");
            return placed;
        }
        for (Planned planned : plan) {
            BlockPos pos = planned.position();
            BuildOption option = planned.option();
            BlockState state = level.getBlockState(pos);
            if (state == planned.state()) {
                state.getBlock().setPlacedBy(level, pos, state, player, new ItemStack(option.cost()));
            }
            if (option.afterPlace() != null) option.afterPlace().placed(level, pos, player, placement);
        }
        blueprint.afterBuild(level, placement, player);
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level,
                com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.ritualCue(
                        SoundEvents.ENCHANTMENT_TABLE_USE, placement.anchor(), 1.0f, 0.8f, false));
        player.displayClientMessage(Component.translatable(MESSAGES + "done", plan.size()), true);
        return Result.BUILT;
    }

    private static Result place(ServerPlayer player, ServerLevel level, List<Planned> plan,
                                List<ProjectionMaterials.Requirement> costs) {
        // Follow Forge's item-placement protocol: defer placement callbacks until the event accepts the snapshots.
        List<BlockSnapshot> snapshots = new ArrayList<>(plan.size());
        int start = level.capturedBlockSnapshots.size();
        boolean committed = false;
        Result result = Result.DENIED;
        try {
            level.captureBlockSnapshots = true;
            boolean placed = true;
            try {
                for (Planned planned : plan) {
                    if (!level.setBlock(planned.position(), planned.state(), Block.UPDATE_ALL)) {
                        placed = false;
                        break;
                    }
                }
            } finally {
                level.captureBlockSnapshots = false;
                var captured = level.capturedBlockSnapshots.subList(start, level.capturedBlockSnapshots.size());
                snapshots.addAll(captured);
                captured.clear();
            }
            if (!placed || snapshots.size() != plan.size()) return result;
            // Every block now sees its planned neighbours, so support is judged on the finished structure.
            for (Planned planned : plan) {
                if (!planned.state().canSurvive(level, planned.position())) {
                    result = Result.UNSUPPORTED;
                    return result;
                }
            }
            boolean cancelled = snapshots.size() == 1
                    ? ForgeEventFactory.onBlockPlace(player, snapshots.get(0), Direction.UP)
                    : ForgeEventFactory.onMultiBlockPlace(player, snapshots, Direction.UP);
            if (cancelled || !hasMaterials(player, costs)) return result;
            for (Planned planned : plan) {
                if (level.getBlockState(planned.position()) != planned.state()) return result;
            }
            costs.forEach(row -> consume(player, row.item(), row.count()));
            committed = true;
        } finally {
            if (!committed) {
                level.restoringBlockSnapshots = true;
                try {
                    for (int i = snapshots.size() - 1; i >= 0; i--) {
                        snapshots.get(i).restore(true, false);
                    }
                } finally {
                    level.restoringBlockSnapshots = false;
                }
            }
        }
        for (BlockSnapshot snapshot : snapshots) {
            BlockPos pos = snapshot.getPos();
            BlockState oldState = snapshot.getReplacedBlock();
            BlockState state = level.getBlockState(pos);
            state.onPlace(level, pos, oldState, false);
            level.markAndNotifyBlock(pos, level.getChunkAt(pos), oldState, state, snapshot.getFlag(), 512);
        }
        player.getInventory().setChanged();
        return Result.BUILT;
    }

    private static boolean hasMaterials(ServerPlayer player, List<ProjectionMaterials.Requirement> costs) {
        if (costs.isEmpty()) return true;
        var counts = ProjectionMaterials.inventoryCounts(player.getInventory());
        return costs.stream().allMatch(row -> counts.getOrDefault(row.item(), 0) >= row.count());
    }

    static boolean holdsCodex(ServerPlayer player) {
        return player.getMainHandItem().getItem() instanceof AkaishiCodexItem
                || player.getOffhandItem().getItem() instanceof AkaishiCodexItem;
    }

    private static void consume(ServerPlayer player, Item item, int count) {
        for (NonNullList<ItemStack> list : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack stack : list) {
                if (!stack.isEmpty() && stack.is(item)) {
                    int removed = Math.min(count, stack.getCount());
                    stack.shrink(removed);
                    count -= removed;
                    if (count == 0) return;
                }
            }
        }
    }

    private static void message(ServerPlayer player, String key, Object... arguments) {
        player.displayClientMessage(Component.translatable(MESSAGES + key, arguments), true);
    }
}
