package com.example.akaishi.forbidden.nether.worldgen;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;

import java.util.concurrent.ExecutionException;

/** G08 v1 shallow natural basin, independent of whether buildings are enabled. */
public final class PalaceTerrainField {
    private final NetherLandmarkPlanner planner;
    // Instance-scoped, bounded and recreated by density visitors. Never a global world/seed cache.
    // Concurrent segmented cache avoids synchronized contention under C2ME parallel chunk generation.
    private final Cache<Long, NetherLandmarkPlanner.PalacePlan> plans =
            CacheBuilder.newBuilder().maximumSize(64).build();

    public PalaceTerrainField(NetherLandmarkPlanner planner) { this.planner = java.util.Objects.requireNonNull(planner); }

    public double height(int x, int z, double rawHeight) {
        return height(x, z, rawHeight, rawHeight);
    }

    public double height(int x, int z, double rawHeight, double reliefHeight) {
        if (!Double.isFinite(rawHeight) || rawHeight < 140 || rawHeight > 184) {
            throw new IllegalArgumentException("G08 requires the frozen finite G05/G06 raw height channel");
        }
        int rx = NetherLandmarkPlanner.palaceRegionAt(x), rz = NetherLandmarkPlanner.palaceRegionAt(z);
        double cut = 0;
        double coreWeight = 0;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            var plan = plan(rx + dx, rz + dz);
            if (plan.status() != NetherLandmarkPlanner.Status.PENDING_TERRAIN) continue;
            double weight = weight(plan.core(), x, z);
            if (weight == 0) continue;
            coreWeight = Math.max(coreWeight, weight);
            double target = Math.max(140, Math.min(156, plan.minRawHeight()));
            cut = Math.max(cut, weight * Math.min(16, Math.max(0, rawHeight - target)));
        }
        return rawHeight - cut + (1 - coreWeight) * (reliefHeight - rawHeight);
    }

    /** Continuous block-space core edges, smoothstep to zero across the 128-block transition. */
    public static double weight(NetherLandmarkPlanner.Area core, int x, int z) {
        double outsideX = Math.max(0, Math.max(core.minX() - x, x - core.maxX()));
        double outsideZ = Math.max(0, Math.max(core.minZ() - z, z - core.maxZ()));
        double distance = Math.max(outsideX, outsideZ);
        if (distance >= NetherLandmarkPlanner.PALACE_TRANSITION) return 0;
        double t = distance / NetherLandmarkPlanner.PALACE_TRANSITION;
        return 1 - t * t * (3 - 2 * t);
    }

    private NetherLandmarkPlanner.PalacePlan plan(int rx, int rz) {
        long key = ((long) rx << 32) ^ (rz & 0xffffffffL);
        try {
            return plans.get(key, () -> planner.palace(rx, rz));
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException("PalaceTerrainField plan failed", e.getCause());
        }
    }
}
