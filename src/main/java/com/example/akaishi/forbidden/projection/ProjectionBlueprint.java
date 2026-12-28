package com.example.akaishi.forbidden.projection;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A structure, area or creature arrangement that can be projected into the world. Every method has a default so a
 * caller only overrides what its content needs. Implementations live in common code: the server re-derives cells
 * from the same blueprint when it validates a one-click build, so cells must not depend on client state.
 *
 * <p>Register with {@link ProjectionApi#register}. Datapacks add blueprints under
 * {@code data/<namespace>/forbidden_hex_projections/}.
 */
public interface ProjectionBlueprint {
    Component title();

    /** Alternative layouts (tiers, chalk colours, area kinds). */
    default int variants() {
        return 1;
    }

    default Component variantName(int variant) {
        return Component.empty();
    }

    /** Cumulative display stages of one variant; a cell or specimen appears from its own stage on. */
    default int stages(int variant) {
        return 1;
    }

    default Component stageName(int variant, int stage) {
        return Component.empty();
    }

    /** Required blocks of every stage, in blueprint-local coordinates. Called often; cache heavy layouts. */
    default List<ProjectionCell> cells(int variant) {
        return List.of();
    }

    default List<ProjectionSpecimen> specimens(int variant) {
        return List.of();
    }

    default boolean rotatable() {
        return true;
    }

    default boolean mirrorable() {
        return rotatable();
    }

    /** Whether the server may fill the missing cells. Blueprints without cells are never buildable. */
    default boolean buildable() {
        return true;
    }

    /** Whether an unlocked projection removes itself once every cell matches and {@link #complete} holds. */
    default boolean clearsWhenComplete() {
        return true;
    }

    /** Rotation picked when selection starts. The default turns the blueprint's north toward the view direction. */
    default Rotation initialRotation(Direction playerFacing) {
        if (!rotatable()) return Rotation.NONE;
        return switch (playerFacing) {
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    /** Maps the clicked block face to an anchor, or rejects the spot. Default: the block in front of the face. */
    default ProjectionAnchor anchor(AnchorContext context) {
        return ProjectionAnchor.accept(context.clicked().relative(context.face()));
    }

    /** Extra completion condition checked after every loaded cell matches (for example a formed flag). */
    default boolean complete(Level level, ProjectionPlacement placement) {
        return true;
    }

    /** World-space outline-only markers for areas and ranges. Recomputed every refresh. */
    default List<BlockPos> markers(Level level, ProjectionPlacement placement) {
        return List.of();
    }

    /** World-space outlines drawn in the highlight colour. */
    default List<BlockPos> highlights(Level level, ProjectionPlacement placement) {
        return List.of();
    }

    /** Local bounds used for height and border checks. Default: cell and specimen extents. */
    default AABB localBounds(int variant) {
        return ProjectionApi.extent(cells(variant), specimens(variant));
    }

    /** Server-side follow-up after a committed one-click build (for example forming a multiblock). */
    default void afterBuild(ServerLevel level, ProjectionPlacement placement, ServerPlayer player) {
    }

    record AnchorContext(Level level, BlockPos clicked, Direction face, Direction playerFacing, int variant) {
    }

    record ProjectionAnchor(@Nullable BlockPos position, @Nullable Component rejection) {
        public static ProjectionAnchor accept(BlockPos position) {
            return new ProjectionAnchor(position.immutable(), null);
        }

        public static ProjectionAnchor reject(Component reason) {
            return new ProjectionAnchor(null, reason);
        }

        public boolean accepted() {
            return position != null;
        }
    }
}
