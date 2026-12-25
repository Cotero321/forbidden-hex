package com.example.akaishi.forbidden.nether.worldgen.compute;

/**
 * Intermediate 3D density lattice and 2D climate fields for a single Ember chunk.
 *
 * <p>Produced either by CPU ({@link EmberCpuFastPath#computeLatticeCpu}) or by the optional
 * client OpenGL 4.3 FP64 compute shader backend, then assembled into a full {@link EmberChunkData}
 * via {@link EmberCpuFastPath#assembleChunkFromLattice} with identical bit-exact results.
 */
public final class EmberLatticePayload {
    public static final int LATTICE_COLUMNS = 25;
    public static final int LATTICE_Y_SAMPLES = 65;
    public static final int LATTICE_TOTAL = LATTICE_COLUMNS * LATTICE_Y_SAMPLES; // 1625
    public static final int HALO_COLUMNS = 36; // 6 x 6
    public static final int BLOCK_COLUMNS = 256; // 16 x 16

    /** Flat 3D density lattice: {@code cornerIdx * 65 + cy}, cornerIdx = lz * 5 + lx. */
    public final double[] latDensity;
    /** 5 x 5 horizontal relief height at lattice corners. */
    public final double[] latRelief;
    /** 6 x 6 quart halo ridge (temperature) values: {@code hz * 6 + hx}. */
    public final double[] haloRidge;
    /** 6 x 6 quart halo habitat (humidity) values: {@code hz * 6 + hx}. */
    public final double[] haloHabitat;
    /** 16 x 16 per-block moisture values for {@code EmberBasins}: {@code (lx << 4) | lz}. */
    public final double[] colMoisture;
    /** 16 x 16 per-block ridge values for {@code EmberBasins}: {@code (lx << 4) | lz}. */
    public final double[] colRidge;

    public EmberLatticePayload(double[] latDensity,
                               double[] latRelief,
                               double[] haloRidge,
                               double[] haloHabitat,
                               double[] colMoisture,
                               double[] colRidge) {
        this.latDensity = latDensity;
        this.latRelief = latRelief;
        this.haloRidge = haloRidge;
        this.haloHabitat = haloHabitat;
        this.colMoisture = colMoisture;
        this.colRidge = colRidge;
    }

    /**
     * Compares this payload against a CPU reference payload and returns the maximum absolute error
     * across density lattice, 6x6 halo climate, and 16x16 column climate.
     */
    public double maxDiffAgainst(EmberLatticePayload reference) {
        double max = 0.0D;
        max = Math.max(max, maxAbsDiff(latDensity, reference.latDensity));
        max = Math.max(max, maxAbsDiff(latRelief, reference.latRelief));
        max = Math.max(max, maxAbsDiff(haloRidge, reference.haloRidge));
        max = Math.max(max, maxAbsDiff(haloHabitat, reference.haloHabitat));
        max = Math.max(max, maxAbsDiff(colMoisture, reference.colMoisture));
        max = Math.max(max, maxAbsDiff(colRidge, reference.colRidge));
        return max;
    }

    private static double maxAbsDiff(double[] a, double[] b) {
        int len = Math.min(a.length, b.length);
        double max = 0.0D;
        for (int i = 0; i < len; i++) {
            double d = Math.abs(a[i] - b[i]);
            if (Double.isNaN(d)) {
                return Double.POSITIVE_INFINITY;
            }
            if (d > max) {
                max = d;
            }
        }
        return max;
    }
}
