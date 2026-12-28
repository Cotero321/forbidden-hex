package com.example.akaishi.forbidden.projection.builtin;

import com.example.akaishi.forbidden.altar.OfferingPedestalBlock;
import com.example.akaishi.forbidden.altar.SourceAltarBlock;
import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceAltarRules;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.projection.ProjectionBlueprint;
import com.example.akaishi.forbidden.projection.ProjectionPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Range markers around a formed source altar: variant 0 the light radius, variant 1 the offering radius. */
final class SourceAltarEnvironmentBlueprint implements ProjectionBlueprint {
    private static final String KEY = "projection.forbidden_hex.blueprint.source_altar_environment";

    @Override
    public Component title() {
        return Component.translatable(KEY);
    }

    @Override
    public int variants() {
        return 2;
    }

    @Override
    public Component variantName(int variant) {
        return Component.translatable(KEY + ".variant." + variant);
    }

    @Override
    public boolean rotatable() {
        return false;
    }

    @Override
    public boolean buildable() {
        return false;
    }

    @Override
    public ProjectionAnchor anchor(AnchorContext context) {
        BlockState state = context.level().getBlockState(context.clicked());
        if (!(state.getBlock() instanceof SourceAltarBlock) || !state.getValue(SourceAltarBlock.FORMED)) {
            return ProjectionAnchor.reject(Component.translatable("projection.forbidden_hex.reject.formed_source_altar"));
        }
        return ProjectionAnchor.accept(SourceAltarStructure.layout(context.clicked(), state).origin());
    }

    @Override
    public List<BlockPos> markers(Level level, ProjectionPlacement placement) {
        return placement.variant() == 0 ? lights(level, placement.anchor()) : offerings(level, placement.anchor());
    }

    @Override
    public List<BlockPos> highlights(Level level, ProjectionPlacement placement) {
        return placement.variant() == 1 ? selectedOfferings(level, placement.anchor()) : List.of();
    }

    private static List<BlockPos> lights(Level level, BlockPos anchor) {
        int height = level.getBlockEntity(anchor) instanceof SourceAltarBlockEntity altar
                ? altar.requestedHeight() : SourceAltarRules.BASE_HEIGHT;
        int radius = SourceAltarRules.RADIUS;
        Set<BlockPos> edge = new LinkedHashSet<>();
        // Space the boundary markers so the full environment radius stays legible from the altar.
        for (int step = 0; step < 24; step++) {
            double angle = step * Math.PI / 12;
            int dx = (int) (Math.cos(angle) * radius);
            int dz = (int) (Math.sin(angle) * radius);
            edge.add(anchor.offset(dx, -height, dz));
            edge.add(anchor.offset(dx, 0, dz));
            edge.add(anchor.offset(dx, height, dz));
        }
        return List.copyOf(edge);
    }

    private static List<BlockPos> offerings(Level level, BlockPos anchor) {
        int radius = SourceAltarRules.PEDESTAL_RADIUS;
        int height = SourceAltarRules.PEDESTAL_HEIGHT;
        Set<BlockPos> edge = new LinkedHashSet<>();
        for (int dz = -radius; dz <= radius; dz++) {
            int dx = (int) Math.sqrt(radius * radius - dz * dz);
            for (int dy : new int[]{-height, height}) {
                edge.add(anchor.offset(-dx, dy, dz));
                edge.add(anchor.offset(dx, dy, dz));
                edge.add(anchor.offset(dz, dy, -dx));
                edge.add(anchor.offset(dz, dy, dx));
            }
        }
        return List.copyOf(edge);
    }

    /** The four pedestals the altar actually reads: nearest first, ties broken by the altar's own ordering. */
    private static List<BlockPos> selectedOfferings(Level level, BlockPos anchor) {
        int radius = SourceAltarRules.PEDESTAL_RADIUS;
        int height = SourceAltarRules.PEDESTAL_HEIGHT;
        List<BlockPos> candidates = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z > radius * radius) continue;
                for (int y = -height; y <= height; y++) {
                    BlockPos position = anchor.offset(x, y, z);
                    if (level.hasChunkAt(position) && level.getBlockState(position).getBlock() instanceof OfferingPedestalBlock) {
                        candidates.add(position);
                    }
                }
            }
        }
        candidates.sort(Comparator.comparingDouble((BlockPos pos) -> pos.distSqr(anchor))
                .thenComparing(SourceAltarStructure.POSITION_ORDER));
        return candidates.stream().limit(4).toList();
    }
}
