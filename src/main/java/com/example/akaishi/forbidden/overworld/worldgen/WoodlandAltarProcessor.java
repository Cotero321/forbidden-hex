package com.example.akaishi.forbidden.overworld.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A fresh processor per placement; only accepted y0 blocks can receive stone supports. */
final class WoodlandAltarProcessor extends StructureProcessor {
    static final Codec<WoodlandAltarProcessor> CODEC = Codec.unit(WoodlandAltarProcessor::new);
    private final List<StructureBlockInfo> foundations = new ArrayList<>();
    private final boolean keepConnectedNaturalFloor;
    private final Map<BlockPos, Boolean> floorAnchors = new HashMap<>();

    WoodlandAltarProcessor() {
        this(false);
    }

    WoodlandAltarProcessor(boolean keepConnectedNaturalFloor) {
        this.keepConnectedNaturalFloor = keepConnectedNaturalFloor;
    }

    @Override
    public StructureBlockInfo process(LevelReader level, BlockPos origin, BlockPos pivot,
                                      StructureBlockInfo original, StructureBlockInfo transformed,
                                      StructurePlaceSettings settings, StructureTemplate template) {
        BlockPos local = original.pos();
        BlockPos pos = transformed.pos();
        BoundingBox clip = settings.getBoundingBox();
        BlockState incoming = transformed.state();
        // Processors run before vanilla's clip test; reject out-of-clip positions before any world read.
        if (clip == null || !clip.isInside(pos)
                || local.getX() < 0 || local.getX() >= WoodlandAltarStructure.WIDTH
                || local.getZ() < 0 || local.getZ() >= WoodlandAltarStructure.WIDTH
                || local.getY() < 0 || local.getY() >= WoodlandAltarStructure.MAX_HEIGHT
                || incoming.isAir() || incoming.is(Blocks.STRUCTURE_VOID)
                || incoming.is(Blocks.STRUCTURE_BLOCK) || incoming.is(Blocks.JIGSAW)
                || !canReplace(level, pos)) {
            return null;
        }
        BlockPos base = new BlockPos(pos.getX(), origin.getY(), pos.getZ());
        if (!clip.isInside(base) || !canReplace(level, base)
                || (supportDepth(level, base, clip) < 1
                && !hasConnectedNaturalFloor(level, base, clip, local))) {
            return null;
        }
        if (local.getY() == 0) {
            foundations.add(transformed);
        }
        return transformed;
    }

    private boolean hasConnectedNaturalFloor(LevelReader level, BlockPos base,
                                             BoundingBox clip, BlockPos local) {
        // Only the kiln's stable stone/dirt firebox floor may use lateral anchoring.
        // The gravel apron and outside barrel columns retain the vertical support rule.
        if (!keepConnectedNaturalFloor || local.getX() < 3 || local.getX() > 7
                || local.getZ() < 3 || local.getZ() > 7
                || !isNaturalGround(level.getBlockState(base))) {
            return false;
        }
        return floorAnchors.computeIfAbsent(base.immutable(), ignored -> {
            // A kiln may replace an existing cave ceiling connected to supported ground.
            // Follow only solid natural blocks at floor height: never bridge air or fill the cave.
            ArrayDeque<BlockPos> pending = new ArrayDeque<>();
            Set<BlockPos> visited = new HashSet<>();
            pending.add(base);
            visited.add(base);
            while (!pending.isEmpty()) {
                BlockPos current = pending.removeFirst();
                if (supportDepth(level, current, clip) > 0) {
                    return true;
                }
                for (BlockPos next : List.of(current.north(), current.south(),
                        current.east(), current.west())) {
                    if (Math.abs(next.getX() - base.getX()) + Math.abs(next.getZ() - base.getZ()) <= 3
                            && clip.isInside(next) && level.hasChunkAt(next)
                            && isNaturalGround(level.getBlockState(next)) && visited.add(next)) {
                        pending.addLast(next);
                    }
                }
            }
            return false;
        });
    }

    static boolean isNaturalGround(BlockState state) {
        return !state.hasBlockEntity() && state.getFluidState().isEmpty() && state.canOcclude()
                && (state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(Blocks.MOSS_BLOCK));
    }

    private static boolean isSoft(BlockState state) {
        // Deliberately exclude logs, leaves, multi-block plants and player-made replaceable blocks.
        return state.isAir() || state.is(Blocks.GRASS) || state.is(Blocks.FERN)
                || state.is(Blocks.DEAD_BUSH) || state.is(Blocks.VINE) || state.is(Blocks.GLOW_LICHEN)
                || state.is(BlockTags.SMALL_FLOWERS)
                || state.is(Blocks.BROWN_MUSHROOM) || state.is(Blocks.RED_MUSHROOM);
    }

    private static boolean canReplace(LevelReader level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        return !state.hasBlockEntity() && level.getBlockEntity(pos) == null
                && state.getFluidState().isEmpty() && (isNaturalGround(state) || isSoft(state));
    }

    /** An anchor at depth 3 requires only two new blocks; no anchor means no floating base. */
    private static int supportDepth(LevelReader level, BlockPos base, BoundingBox clip) {
        for (int depth = 1; depth <= WoodlandAltarStructure.MAX_SUPPORT + 1; depth++) {
            BlockPos below = base.below(depth);
            if (!canReplace(level, below)) {
                return -1;
            }
            BlockState state = level.getBlockState(below);
            if (isNaturalGround(state)) {
                return depth;
            }
            if (depth > WoodlandAltarStructure.MAX_SUPPORT || !clip.isInside(below)) {
                return -1;
            }
        }
        return -1;
    }

    void placeSupports(WorldGenLevel level, BoundingBox clip) {
        for (StructureBlockInfo foundation : foundations) {
            BlockPos base = foundation.pos();
            // No supports for a rejected/failed write, or below a pre-existing protected block.
            if (!level.getBlockState(base).is(foundation.state().getBlock())) {
                continue;
            }
            int depth = supportDepth(level, base, clip);
            for (int offset = depth - 1; offset >= 1; offset--) {
                BlockPos pos = base.below(offset);
                if (clip.isInside(pos) && canReplace(level, pos) && isSoft(level.getBlockState(pos))
                        && level.ensureCanWrite(pos)) {
                    level.setBlock(pos, Blocks.STONE.defaultBlockState(), WoodlandAltarPiece.PLACE_FLAGS);
                }
            }
        }
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return OverworldWorldgen.WOODLAND_ALTAR_PROTECTION.get();
    }
}
