package com.example.akaishi.forbidden.nether.worldgen.compute;

import com.example.akaishi.forbidden.mixin.EmberImprovedNoiseAccessor;
import com.example.akaishi.forbidden.mixin.EmberNormalNoiseAccessor;
import com.example.akaishi.forbidden.mixin.EmberPerlinNoiseAccessor;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;

import java.util.Arrays;

/**
 * Immutable, zero-allocation snapshots of Minecraft 1.20.1 {@link NormalNoise} / {@link PerlinNoise}
 * / {@link ImprovedNoise} state, preserving exact IEEE-754 evaluation order with vanilla.
 */
public final class EmberNoiseSnapshots {
    private static final double NORMAL_INPUT_FACTOR = 1.0181268882175227D;

    /** Exact copy of Mojang's 16-entry SimplexNoise.GRADIENT table (protected in vanilla). */
    private static final int[][] GRADIENT = {
            {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0},
            {1, 0, 1}, {-1, 0, 1}, {1, 0, -1}, {-1, 0, -1},
            {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1},
            {1, 1, 0}, {0, -1, 1}, {-1, 1, 0}, {0, -1, -1}
    };

    private EmberNoiseSnapshots() {
    }

    public record OctaveSnapshot(byte[] p, double xo, double yo, double zo, double amplitude,
                                 double freqFactor, double valueFactor) {
        public OctaveSnapshot {
            p = Arrays.copyOf(p, 256);
        }

        public double eval(double x, double y, double z) {
            double sx = PerlinNoise.wrap(x * freqFactor) + xo;
            double sy = PerlinNoise.wrap(y * freqFactor) + yo;
            double sz = PerlinNoise.wrap(z * freqFactor) + zo;
            int ix = Mth.floor(sx);
            int iy = Mth.floor(sy);
            int iz = Mth.floor(sz);
            double fx = sx - ix;
            double fy = sy - iy;
            double fz = sz - iz;
            return sampleAndLerp(ix, iy, iz, fx, fy, fz, fy);
        }

        public double eval2D(double x, double z) {
            double sx = PerlinNoise.wrap(x * freqFactor) + xo;
            double sy = yo;
            double sz = PerlinNoise.wrap(z * freqFactor) + zo;
            int ix = Mth.floor(sx);
            int iy = Mth.floor(sy);
            int iz = Mth.floor(sz);
            double fx = sx - ix;
            double fy = sy - iy;
            double fz = sz - iz;
            return sampleAndLerp(ix, iy, iz, fx, fy, fz, fy);
        }

        private int perm(int i) {
            return p[i & 255] & 255;
        }

        private double sampleAndLerp(int gridX, int gridY, int gridZ,
                                     double deltaX, double weirdDeltaY, double deltaZ, double deltaY) {
            int i = perm(gridX);
            int j = perm(gridX + 1);
            int k = perm(i + gridY);
            int l = perm(i + gridY + 1);
            int i1 = perm(j + gridY);
            int j1 = perm(j + gridY + 1);
            double d0 = gradDot(perm(k + gridZ), deltaX, weirdDeltaY, deltaZ);
            double d1 = gradDot(perm(i1 + gridZ), deltaX - 1.0D, weirdDeltaY, deltaZ);
            double d2 = gradDot(perm(l + gridZ), deltaX, weirdDeltaY - 1.0D, deltaZ);
            double d3 = gradDot(perm(j1 + gridZ), deltaX - 1.0D, weirdDeltaY - 1.0D, deltaZ);
            double d4 = gradDot(perm(k + gridZ + 1), deltaX, weirdDeltaY, deltaZ - 1.0D);
            double d5 = gradDot(perm(i1 + gridZ + 1), deltaX - 1.0D, weirdDeltaY, deltaZ - 1.0D);
            double d6 = gradDot(perm(l + gridZ + 1), deltaX, weirdDeltaY - 1.0D, deltaZ - 1.0D);
            double d7 = gradDot(perm(j1 + gridZ + 1), deltaX - 1.0D, weirdDeltaY - 1.0D, deltaZ - 1.0D);
            double sx = Mth.smoothstep(deltaX);
            double sy = Mth.smoothstep(deltaY);
            double sz = Mth.smoothstep(deltaZ);
            return Mth.lerp3(sx, sy, sz, d0, d1, d2, d3, d4, d5, d6, d7);
        }

        private static double gradDot(int gradIndex, double x, double y, double z) {
            int[] g = GRADIENT[gradIndex & 15];
            return g[0] * x + g[1] * y + g[2] * z;
        }
    }

    public record PerlinSnapshot(OctaveSnapshot[] octaves) {
        public double eval(double x, double y, double z) {
            double total = 0.0D;
            for (OctaveSnapshot octave : octaves) {
                // Exact vanilla IEEE-754 order: (amplitude * sample) * valueFactor
                total += (octave.amplitude * octave.eval(x, y, z)) * octave.valueFactor;
            }
            return total;
        }

        public double eval2D(double x, double z) {
            double total = 0.0D;
            for (OctaveSnapshot octave : octaves) {
                total += (octave.amplitude * octave.eval2D(x, z)) * octave.valueFactor;
            }
            return total;
        }
    }

    public record NormalSnapshot(PerlinSnapshot first, PerlinSnapshot second, double valueFactor, double maxValue) {
        public double eval(double x, double y, double z) {
            double d0 = x * NORMAL_INPUT_FACTOR;
            double d1 = y * NORMAL_INPUT_FACTOR;
            double d2 = z * NORMAL_INPUT_FACTOR;
            return (first.eval(x, y, z) + second.eval(d0, d1, d2)) * valueFactor;
        }

        public double eval2D(double x, double z) {
            double d0 = x * NORMAL_INPUT_FACTOR;
            double d2 = z * NORMAL_INPUT_FACTOR;
            return (first.eval2D(x, z) + second.eval2D(d0, d2)) * valueFactor;
        }

        public int octaveCount() {
            return first.octaves.length + second.octaves.length;
        }
    }

    public record EmberNoiseBundle(
            NormalSnapshot ridge,
            NormalSnapshot habitat,
            NormalSnapshot cliff,
            NormalSnapshot chamber,
            NormalSnapshot fold,
            NormalSnapshot fault,
            NormalSnapshot shaft) {

        public int totalOctaves() {
            return ridge.octaveCount() + habitat.octaveCount() + cliff.octaveCount()
                    + chamber.octaveCount() + fold.octaveCount() + fault.octaveCount() + shaft.octaveCount();
        }
    }

    public static NormalSnapshot snapshotNormal(NormalNoise noise) {
        EmberNormalNoiseAccessor access = (EmberNormalNoiseAccessor) (Object) noise;
        PerlinSnapshot first = snapshotPerlin(access.forbiddenHex$first());
        PerlinSnapshot second = snapshotPerlin(access.forbiddenHex$second());
        return new NormalSnapshot(first, second, access.forbiddenHex$valueFactor(), noise.maxValue());
    }

    public static PerlinSnapshot snapshotPerlin(PerlinNoise perlin) {
        EmberPerlinNoiseAccessor access = (EmberPerlinNoiseAccessor) (Object) perlin;
        ImprovedNoise[] levels = access.forbiddenHex$noiseLevels();
        DoubleList amplitudes = access.forbiddenHex$amplitudes();
        double freq = access.forbiddenHex$lowestFreqInputFactor();
        double val = access.forbiddenHex$lowestFreqValueFactor();

        int activeCount = 0;
        for (ImprovedNoise level : levels) {
            if (level != null) activeCount++;
        }
        OctaveSnapshot[] active = new OctaveSnapshot[activeCount];
        int cursor = 0;
        for (int i = 0; i < levels.length; i++) {
            ImprovedNoise level = levels[i];
            if (level != null) {
                byte[] p = ((EmberImprovedNoiseAccessor) (Object) level).forbiddenHex$p();
                active[cursor++] = new OctaveSnapshot(
                        p, level.xo, level.yo, level.zo, amplitudes.getDouble(i), freq, val);
            }
            freq *= 2.0D;
            val /= 2.0D;
        }
        return new PerlinSnapshot(active);
    }

    /** Direct snapshot builder for standalone unit tests running without Mixin transformation. */
    public static NormalSnapshot fromRaw(PerlinSnapshot first, PerlinSnapshot second,
                                         double valueFactor, double maxValue) {
        return new NormalSnapshot(first, second, valueFactor, maxValue);
    }
}
