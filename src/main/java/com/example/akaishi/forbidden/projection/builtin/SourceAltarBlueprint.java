package com.example.akaishi.forbidden.projection.builtin;

import com.example.akaishi.forbidden.altar.SourceAltarBlock;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceAltarStructure.Layout;
import com.example.akaishi.forbidden.projection.BlockMatcher;
import com.example.akaishi.forbidden.projection.ProjectionBlueprint;
import com.example.akaishi.forbidden.projection.ProjectionCell;
import com.example.akaishi.forbidden.projection.ProjectionPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The 3x2 source altar. Local cells follow {@code Layout(origin, NORTH)}; rotating the placement turns the layout's
 * facing with it. Mirroring would swap the layout's clockwise run, so it is disabled.
 */
final class SourceAltarBlueprint implements ProjectionBlueprint {
    private List<ProjectionCell> cells;

    @Override
    public Component title() {
        return Component.translatable("projection.forbidden_hex.blueprint.source_altar");
    }

    @Override
    public synchronized List<ProjectionCell> cells(int variant) {
        if (cells == null) {
            BlockState preview = SourceAltarContent.SOURCE_ALTAR.get().defaultBlockState();
            BlockMatcher matcher = SourceAltarBlueprint::matches;
            cells = members(new Layout(BlockPos.ZERO, Direction.NORTH)).stream()
                    .map(pos -> ProjectionCell.of(pos, preview, matcher)).toList();
        }
        return cells;
    }

    /** An unformed slab always counts; a formed one only when its whole structure lies inside this projection. */
    private static boolean matches(BlockMatcher.Context context) {
        BlockState current = context.state();
        if (!(current.getBlock() instanceof SourceAltarBlock)) return false;
        if (!current.getValue(SourceAltarBlock.FORMED)) return true;
        Set<BlockPos> projected = worldMembers(context.placement());
        return projected.containsAll(members(SourceAltarStructure.layout(context.pos(), current)));
    }

    private static Set<BlockPos> worldMembers(ProjectionPlacement placement) {
        Set<BlockPos> result = new HashSet<>();
        for (BlockPos local : members(new Layout(BlockPos.ZERO, Direction.NORTH))) result.add(placement.world(local));
        return result;
    }

    static List<BlockPos> members(Layout layout) {
        return SourceAltarBlock.PART.getPossibleValues().stream().sorted().map(layout::member).toList();
    }

    @Override
    public boolean mirrorable() {
        return false;
    }

    /** The layout extends clockwise along its long edge; face it counter-clockwise so that edge runs across view. */
    @Override
    public Rotation initialRotation(Direction playerFacing) {
        return switch (playerFacing.getCounterClockWise()) {
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    @Override
    public boolean complete(Level level, ProjectionPlacement placement) {
        for (BlockPos pos : worldMembers(placement)) {
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof SourceAltarBlock) || !state.getValue(SourceAltarBlock.FORMED)) return false;
        }
        return true;
    }

    @Override
    public void afterBuild(ServerLevel level, ProjectionPlacement placement, ServerPlayer player) {
        SourceAltarStructure.refresh(level, placement.anchor());
    }
}
