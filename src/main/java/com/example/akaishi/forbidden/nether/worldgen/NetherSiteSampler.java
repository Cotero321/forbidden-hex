package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.HashMap;
import java.util.Map;

/** Bounded, noise-stage geometry survey. No world chunks, structures or block writes are available. */
public final class NetherSiteSampler {
    public static final int MAX_COLUMNS = 512;
    @FunctionalInterface public interface Columns { NoiseColumn at(int x, int z); }
    public enum Status { GEOMETRY_CANDIDATE, REJECTED_PLAN, NO_UPPER_EXIT, NO_LOWER_CHAMBER, FLUID_ON_ROUTE, COLUMN_BUDGET_EXCEEDED }
    public record Survey(String planId, Status status, long shaftX, long shaftZ, int upperFeet,
                         int chamberX, int chamberZ, int lowerFeet, int horizontalDistance, int sampledColumns) { }
    private final Columns source;

    /** Explicit synthetic source is also used by fluid/budget boundary tests. */
    public NetherSiteSampler(Columns source) { this.source = java.util.Objects.requireNonNull(source); }

    public static NetherSiteSampler forG08(NoiseBasedChunkGenerator generator, RandomState state, LevelHeightAccessor height) {
        if (!generator.stable(NetherWorldgen.G08_SETTINGS) || !(NetherWorldgen.originalBiomeSource(generator.getBiomeSource()) instanceof PlannedNetherBiomeSource)
                || height.getMinBuildHeight() != 0 || height.getHeight() != 256) {
            throw new IllegalArgumentException("G08 site sampler requires its own 0..256 generation profile");
        }
        return new NetherSiteSampler((x, z) -> generator.getBaseColumn(x, z, height, state));
    }

    public Survey passage(NetherLandmarkPlanner.PassageCandidate candidate) {
        if (candidate.status() != NetherLandmarkPlanner.Status.PENDING_TERRAIN
                || candidate.x() < -NetherLandmarkPlanner.WORLD_LIMIT + 40L || candidate.x() > NetherLandmarkPlanner.WORLD_LIMIT - 40L
                || candidate.z() < -NetherLandmarkPlanner.WORLD_LIMIT + 40L || candidate.z() > NetherLandmarkPlanner.WORLD_LIMIT - 40L
                || candidate.horizontalBudget() < 0 || candidate.horizontalBudget() > 32) {
            return result(candidate, Status.REJECTED_PLAN, 0, 0, 0, 0, 0, 0);
        }
        int x = (int) candidate.x(), z = (int) candidate.z();
        Memo columns = new Memo();
        int upper = 0;
        try {
            upper = upperExit(columns, x, z);
            if (upper == 0) return result(candidate, Status.NO_UPPER_EXIT, 0, 0, 0, 0, 0, columns.size());
            boolean fluidBlocked = false;
            for (int distance = 0; distance <= candidate.horizontalBudget(); distance += 8) {
                for (int direction = 0; direction < (distance == 0 ? 1 : 4); direction++) {
                    int rx = x + (direction == 0 ? distance : direction == 1 ? -distance : 0);
                    int rz = z + (direction == 2 ? distance : direction == 3 ? -distance : 0);
                    int feet = lowerChamber(columns, rx, rz);
                    if (feet == 0) continue;
                    if (dryConnector(columns, x, z, rx, rz, feet) && dryShaft(columns, x, z, feet, upper)) {
                        return result(candidate, Status.GEOMETRY_CANDIDATE, upper, rx, rz, feet, distance, columns.size());
                    }
                    fluidBlocked = true;
                }
            }
            return result(candidate, fluidBlocked ? Status.FLUID_ON_ROUTE : Status.NO_LOWER_CHAMBER,
                    upper, 0, 0, 0, 0, columns.size());
        } catch (ColumnBudgetExceeded exhausted) {
            return result(candidate, Status.COLUMN_BUDGET_EXCEEDED, upper, 0, 0, 0, 0, columns.size());
        }
    }

    private static int upperExit(Memo columns, int x, int z) {
        int min = 256, max = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            var column = columns.at(x + dx, z + dz);
            int feet = 0;
            for (int y = 254; y >= 138; y--) if (!column.getBlock(y).isAir()) {
                if (y + 3 < 256 && solid(column, y) && clear(column, y + 1, 3)) feet = y + 1;
                break;
            }
            if (feet == 0 || feet > T1PassageLayout.MAX_UPPER_FEET) return 0;
            min = Math.min(min, feet); max = Math.max(max, feet);
        }
        // The later structure may bridge one block, but larger egress steps require another site.
        return max - min <= 1 ? max : 0;
    }

    private static int lowerChamber(Memo columns, int x, int z) {
        NoiseColumn[] floor = new NoiseColumn[9]; int i = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) floor[i++] = columns.at(x + dx, z + dz);
        // Preferred band95..118 then the explicit72..94 fallback; feet means first air, not floor Y.
        for (int feet = 118; feet >= 72; feet--) {
            boolean valid = true;
            for (var column : floor) if (!solid(column, feet - 1) || !clear(column, feet, 3)) { valid = false; break; }
            if (valid) return feet;
        }
        return 0;
    }

    private static boolean dryConnector(Memo columns, int x, int z, int rx, int rz, int feet) {
        int distance = Math.abs(rx - x) + Math.abs(rz - z);
        int sx = Integer.compare(rx, x), sz = Integer.compare(rz, z);
        for (int step = 0; step <= distance; step++) for (int width = -1; width <= 1; width++) {
            int px = x + sx * step + (sz != 0 ? width : 0);
            int pz = z + sz * step + (sx != 0 ? width : 0);
            var column = columns.at(px, pz);
            // Dry rock may be excavated and a floor placed by G09. Fluids may not be silently erased.
            for (int y = feet - 1; y <= feet + 3; y++) if (!column.getBlock(y).getFluidState().isEmpty()) return false;
        }
        return true;
    }

    private static boolean dryShaft(Memo columns, int x, int z, int lower, int upper) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            var column = columns.at(x + dx, z + dz);
            for (int y = lower - 1; y <= upper + 2; y++) if (!column.getBlock(y).getFluidState().isEmpty()) return false;
        }
        return true;
    }

    private static boolean solid(NoiseColumn column, int y) {
        var state = column.getBlock(y);
        return !state.isAir() && state.getFluidState().isEmpty();
    }
    private static boolean clear(NoiseColumn column, int feet, int height) {
        for (int y = feet; y < feet + height; y++) if (!column.getBlock(y).isAir() || !column.getBlock(y).getFluidState().isEmpty()) return false;
        return true;
    }
    private static Survey result(NetherLandmarkPlanner.PassageCandidate c, Status status, int upper,
                                 int rx, int rz, int lower, int distance, int sampled) {
        return new Survey(c.id(), status, c.x(), c.z(), upper, rx, rz, lower, distance, sampled);
    }
    private final class Memo {
        private final Map<Long, NoiseColumn> cache = new HashMap<>();
        NoiseColumn at(int x, int z) {
            long key = ((long) x << 32) ^ (z & 0xffffffffL);
            var known = cache.get(key);
            if (known != null) return known;
            if (cache.size() >= MAX_COLUMNS) throw new ColumnBudgetExceeded();
            var column = source.at(x, z); cache.put(key, column); return column;
        }
        int size() { return cache.size(); }
    }
    private static final class ColumnBudgetExceeded extends RuntimeException { }
}
