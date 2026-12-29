package com.example.akaishi.forbidden.projection;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * One required block of a blueprint, in blueprint-local coordinates. The cell is shown from {@code stage} on;
 * stages are cumulative. {@code matcher} accepts blocks already in the world. Only {@code options} participates
 * in automatic building, in preference order (see {@link ProjectionMaterials}).
 */
public record ProjectionCell(BlockPos offset, BlockState preview, BlockMatcher matcher, List<BuildOption> options,
                             int stage) {
    public ProjectionCell {
        offset = offset.immutable();
        options = List.copyOf(options);
        stage = Math.max(0, stage);
    }

    /** Block-level match, built from the preview state itself. */
    public static ProjectionCell of(BlockPos offset, BlockState preview) {
        return new ProjectionCell(offset, preview, BlockMatcher.block(preview.getBlock()),
                List.of(BuildOption.of(preview)), 0);
    }

    public static ProjectionCell of(BlockPos offset, BlockState preview, BlockMatcher matcher) {
        return new ProjectionCell(offset, preview, matcher, List.of(BuildOption.of(preview)), 0);
    }

    public ProjectionCell withStage(int value) {
        return new ProjectionCell(offset, preview, matcher, options, value);
    }

    public ProjectionCell withOptions(List<BuildOption> value) {
        return new ProjectionCell(offset, preview, matcher, value, stage);
    }

    public boolean buildable() {
        return !options.isEmpty();
    }
}
