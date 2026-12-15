package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.altar.OfferingPedestalBlock;
import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceAltarRules;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.transmutation.LifeFurnaceRules;
import com.example.akaishi.forbidden.visual.api.client.render.StructureProjectionRenderer.Cell;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Marks usable space and contributing pedestals with the library's world-space cell outlines. */
final class CodexAuxiliaryProjection {
    private CodexAuxiliaryProjection() {}

    static List<Cell> lights(ClientLevel level, BlockPos anchor) {
        int height = level.getBlockEntity(anchor) instanceof SourceAltarBlockEntity altar
                ? altar.requestedHeight() : SourceAltarRules.BASE_HEIGHT;
        int radius = SourceAltarRules.RADIUS;
        Set<BlockPos> edge = new LinkedHashSet<>();
        // Space the boundary markers so the full environment radius remains legible from the altar.
        for (int step = 0; step < 24; step++) {
            double angle = step * Math.PI / 12;
            int dx = (int) (Math.cos(angle) * radius);
            int dz = (int) (Math.sin(angle) * radius);
            edge.add(anchor.offset(dx, -height, dz));
            edge.add(anchor.offset(dx, 0, dz));
            edge.add(anchor.offset(dx, height, dz));
        }
        return eligible(level, edge);
    }

    static List<Cell> offerings(ClientLevel level, BlockPos anchor) {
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
        return eligible(level, edge);
    }

    static List<Cell> selectedOfferings(ClientLevel level, BlockPos anchor) {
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
        return candidates.stream().limit(4).map(CodexAuxiliaryProjection::outline).toList();
    }

    static List<Cell> furnace(ClientLevel level, BlockPos anchor) {
        int maxX = LifeFurnaceRules.STRUCTURE_WIDTH - 1;
        int maxY = LifeFurnaceRules.STRUCTURE_HEIGHT - 1;
        int maxZ = LifeFurnaceRules.STRUCTURE_DEPTH - 1;
        Set<BlockPos> edge = new LinkedHashSet<>();
        for (BlockPos offset : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(maxX, maxY, maxZ))) {
            boolean atX = offset.getX() == 0 || offset.getX() == maxX;
            boolean atY = offset.getY() == 0 || offset.getY() == maxY;
            boolean atZ = offset.getZ() == 0 || offset.getZ() == maxZ;
            if (atX && (atY || atZ) || atY && atZ) edge.add(anchor.offset(offset).immutable());
        }
        return eligible(level, edge);
    }

    private static List<Cell> eligible(ClientLevel level, Set<BlockPos> positions) {
        return positions.stream().filter(pos -> !level.isOutsideBuildHeight(pos) && level.hasChunkAt(pos)
                && level.getWorldBorder().isWithinBounds(pos)).map(CodexAuxiliaryProjection::outline).toList();
    }

    private static Cell outline(BlockPos position) {
        return new Cell(position, Blocks.AIR.defaultBlockState(), false);
    }
}
