package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Legacy candidate masks and G14 accepted-piece footprints, with no terrain sampling or chunk generation. */
public final class NetherEcologyReservations {
    public record Mask(NetherLandmarkPlanner.Area area, int minY, int maxY) {
        public boolean contains(BlockPos pos) {
            return pos.getY() >= minY && pos.getY() <= maxY && area.contains(pos.getX(), pos.getZ());
        }
    }

    private NetherEcologyReservations() { }

    public static List<Mask> forChunk(NetherLandmarkPlanner planner, ChunkPos chunk) {
        var area = chunkArea(chunk);
        List<Mask> result = palaceMasks(planner, chunk);
        // Maximum connector budget32 + shaft/landing margin12. Include neighboring cells at cell edges.
        int minX = Math.floorDiv(chunk.getMinBlockX() - 44, NetherLandmarkPlanner.PASSAGE_REGION);
        int maxX = Math.floorDiv(chunk.getMaxBlockX() + 44, NetherLandmarkPlanner.PASSAGE_REGION);
        int minZ = Math.floorDiv(chunk.getMinBlockZ() - 44, NetherLandmarkPlanner.PASSAGE_REGION);
        int maxZ = Math.floorDiv(chunk.getMaxBlockZ() + 44, NetherLandmarkPlanner.PASSAGE_REGION);
        for (int rz = minZ; rz <= maxZ; rz++) for (int rx = minX; rx <= maxX; rx++) {
            for (var candidate : planner.passages(rx, rz)) {
                if (candidate.status() != NetherLandmarkPlanner.Status.PENDING_TERRAIN) continue;
                int r = candidate.horizontalBudget() + 12;
                var envelope = new NetherLandmarkPlanner.Area(candidate.x() - r, candidate.z() - r,
                        candidate.x() + r + 1, candidate.z() + r + 1);
                if (envelope.overlaps(area)) result.add(new Mask(envelope, 0, 255));
            }
        }
        return List.copyOf(result);
    }

    /** Features run after STRUCTURE_REFERENCES. Use only starts in the generation region's vanilla cache. */
    public static List<Mask> forDecoration(WorldGenLevel world, NetherLandmarkPlanner planner, ChunkPos chunk,
                                           NoiseBasedChunkGenerator generator) {
        if (!generator.stable(NetherWorldgen.G14_SETTINGS)
                && !(generator.stable(NetherWorldgen.G11F_SETTINGS) && PerChunkLandmarkPlacement.find(
                        world.registryAccess(), PerChunkLandmarkPlacement.PASSAGE_F_SET) != null)) return forChunk(planner, chunk);
        var manager = world.getLevel().structureManager();
        if (world instanceof WorldGenRegion region) manager = manager.forWorldGenRegion(region);
        var pieces = manager.startsForStructure(chunk, s -> s instanceof T1PassageStructure || s instanceof IncinerationRuinStructure).stream()
                .flatMap(start -> start.getPieces().stream()).toList();
        return forPieces(planner, chunk, pieces);
    }

    /** Pure G14 footprint builder. Failed candidates and absent optional modules reserve no ground. */
    public static List<Mask> forPieces(NetherLandmarkPlanner planner, ChunkPos chunk,
                                      Collection<? extends StructurePiece> pieces) {
        List<Mask> result = palaceMasks(planner, chunk);
        int[] min = new int[256], max = new int[256];
        java.util.Arrays.fill(min, Integer.MAX_VALUE);
        java.util.Arrays.fill(max, Integer.MIN_VALUE);
        for (var piece : pieces) {
            if (!piece.getBoundingBox().intersects(chunk.getMinBlockX(), chunk.getMinBlockZ(),
                    chunk.getMaxBlockX(), chunk.getMaxBlockZ())) continue;
            Collection<BlockPos> program;
            if (piece instanceof T1PassagePiece shaft) program = new T1PassageLayout(shaft.plan()).blocks().keySet();
            else if (piece instanceof NetherSettlementPiece building) {
                building.visitProgram(chunk, (pos, state) -> includeColumn(min, max, pos));
                continue;
            } else if (piece instanceof IncinerationRuinPiece ruin) {
                ruin.visitProgram(piece.getBoundingBox(), (pos, state) -> includeColumn(min, max, pos));
                continue;
            } else continue;
            for (var pos : program) {
                if ((pos.getX() >> 4) != chunk.x || (pos.getZ() >> 4) != chunk.z) continue;
                includeColumn(min, max, pos);
            }
        }
        // Merge identical adjacent columns into row runs, never a house-to-road bounding rectangle.
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16;) {
            int i = z * 16 + x, end = x + 1;
            if (min[i] == Integer.MAX_VALUE) { x++; continue; }
            while (end < 16 && min[z * 16 + end] == min[i] && max[z * 16 + end] == max[i]) end++;
            result.add(new Mask(new NetherLandmarkPlanner.Area(chunk.getMinBlockX() + x, chunk.getMinBlockZ() + z,
                    (long) chunk.getMinBlockX() + end, (long) chunk.getMinBlockZ() + z + 1), min[i], max[i]));
            x = end;
        }
        return List.copyOf(result);
    }

    private static NetherLandmarkPlanner.Area chunkArea(ChunkPos chunk) {
        return new NetherLandmarkPlanner.Area(chunk.getMinBlockX(), chunk.getMinBlockZ(),
                (long) chunk.getMinBlockX() + 16, (long) chunk.getMinBlockZ() + 16);
    }

    private static void includeColumn(int[] min, int[] max, BlockPos pos) {
        int index = (pos.getZ() & 15) * 16 + (pos.getX() & 15);
        min[index] = Math.min(min[index], pos.getY());
        max[index] = Math.max(max[index], pos.getY());
    }

    private static List<Mask> palaceMasks(NetherLandmarkPlanner planner, ChunkPos chunk) {
        var area = chunkArea(chunk);
        List<Mask> result = new ArrayList<>();
        for (var palace : planner.nearbyPalaces(chunk.getMinBlockX(), chunk.getMinBlockZ()))
            if (palace.status() == NetherLandmarkPlanner.Status.PENDING_TERRAIN && palace.reservation().overlaps(area))
                result.add(new Mask(palace.reservation(), 128, 255));
        return result;
    }
}
