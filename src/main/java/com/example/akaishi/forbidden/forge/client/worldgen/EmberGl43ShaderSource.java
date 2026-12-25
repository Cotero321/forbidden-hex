package com.example.akaishi.forbidden.forge.client.worldgen;

import com.example.akaishi.forbidden.nether.worldgen.compute.EmberLatticePayload;

/**
 * GLSL 430 core FP64 compute shaders mirroring {@code EmberNoiseSnapshots} and {@code EmberCpuFastPath}
 * with flat scalar SSBO layouts (zero vendor struct-padding ambiguity across NVIDIA, AMD, and Intel).
 *
 * <p>Flat per-chunk readback layout ({@value #CHUNK_PAYLOAD_DOUBLES} doubles = 17,872 bytes):
 * <ul>
 *   <li>{@code [0 .. 1624]}: {@code latDensity[25 * 65]}</li>
 *   <li>{@code [1625 .. 1649]}: {@code latRelief[25]}</li>
 *   <li>{@code [1650 .. 1685]}: {@code haloRidge[36]}</li>
 *   <li>{@code [1686 .. 1721]}: {@code haloHabitat[36]}</li>
 *   <li>{@code [1722 .. 1977]}: {@code colMoisture[256]}</li>
 *   <li>{@code [1978 .. 2233]}: {@code colRidge[256]}</li>
 * </ul>
 */
public final class EmberGl43ShaderSource {
    public static final int OFFSET_LAT_DENSITY = 0;
    public static final int OFFSET_LAT_RELIEF = OFFSET_LAT_DENSITY + EmberLatticePayload.LATTICE_TOTAL; // 1625
    public static final int OFFSET_HALO_RIDGE = OFFSET_LAT_RELIEF + EmberLatticePayload.LATTICE_COLUMNS; // 1650
    public static final int OFFSET_HALO_HABITAT = OFFSET_HALO_RIDGE + EmberLatticePayload.HALO_COLUMNS; // 1686
    public static final int OFFSET_COL_MOISTURE = OFFSET_HALO_HABITAT + EmberLatticePayload.HALO_COLUMNS; // 1722
    public static final int OFFSET_COL_RIDGE = OFFSET_COL_MOISTURE + EmberLatticePayload.BLOCK_COLUMNS; // 1978
    public static final int CHUNK_PAYLOAD_DOUBLES = OFFSET_COL_RIDGE + EmberLatticePayload.BLOCK_COLUMNS; // 2234

    public static final int PASS1_ITEMS_PER_CHUNK = 25 + 36 + 256; // 317
    public static final int PASS2_ITEMS_PER_CHUNK = EmberLatticePayload.LATTICE_TOTAL; // 1625

    private EmberGl43ShaderSource() {
    }

    private static final String COMMON_NOISE_HEADER = """
            #version 430 core

            layout(std430, binding = 0) readonly buffer OctaveParamsBuf {
                double octaveParams[];
            };
            layout(std430, binding = 1) readonly buffer PermTableBuf {
                int permTable[];
            };
            layout(std430, binding = 2) readonly buffer NoiseMetaBuf {
                ivec4 noiseMeta[7];
            };
            layout(std430, binding = 3) readonly buffer NoiseScaleBuf {
                double noiseValueFactor[7];
            };
            layout(std430, binding = 4) readonly buffer ChunkCoordsBuf {
                ivec2 chunkCoords[];
            };
            layout(std430, binding = 5) buffer LatColumnsBuf {
                double latCols[];
            };
            layout(std430, binding = 6) buffer PayloadOutBuf {
                double payloadOut[];
            };

            uniform int uBatchSize;

            const double NORMAL_INPUT_FACTOR = 1.0181268882175227LF;
            const double WRAP_SPAN = 33554432.0LF;
            const double INV_WRAP_SPAN = 2.98023223876953125e-8LF; // exact 2^-25 in IEEE-754 binary64
            const double INV_256 = 0.00390625LF; // exact 2^-8 in IEEE-754 binary64

            const ivec3 GRADIENT[16] = ivec3[16](
                ivec3(1, 1, 0), ivec3(-1, 1, 0), ivec3(1, -1, 0), ivec3(-1, -1, 0),
                ivec3(1, 0, 1), ivec3(-1, 0, 1), ivec3(1, 0, -1), ivec3(-1, 0, -1),
                ivec3(0, 1, 1), ivec3(0, -1, 1), ivec3(0, 1, -1), ivec3(0, -1, -1),
                ivec3(1, 1, 0), ivec3(0, -1, 1), ivec3(-1, 1, 0), ivec3(0, -1, -1)
            );

            double wrapCoord(double v) {
                precise double q = floor(v * INV_WRAP_SPAN + 0.5LF);
                precise double r = v - q * WRAP_SPAN;
                return r;
            }

            int floorMod256(double fl) {
                // Exact modulo 256 in FP64 domain before int() cast: avoids both >2^24 float-intermediary
                // driver bugs and negative signed-int bitmask edge cases.
                precise double m = fl - 256.0LF * floor(fl * INV_256);
                return int(m);
            }

            double smoothstepMc(double x) {
                precise double a = x * 6.0LF - 15.0LF;
                precise double b = x * a + 10.0LF;
                precise double r = x * x * x * b;
                return r;
            }

            double lerpMc(double t, double a, double b) {
                precise double diff = b - a;
                precise double prod = t * diff;
                precise double r = a + prod;
                return r;
            }

            double lerp2Mc(double tx, double ty, double d00, double d10, double d01, double d11) {
                return lerpMc(ty, lerpMc(tx, d00, d10), lerpMc(tx, d01, d11));
            }

            double lerp3Mc(double tx, double ty, double tz,
                           double d000, double d100, double d010, double d110,
                           double d001, double d101, double d011, double d111) {
                return lerpMc(tz,
                    lerp2Mc(tx, ty, d000, d100, d010, d110),
                    lerp2Mc(tx, ty, d001, d101, d011, d111));
            }

            double clampedMap(double v, double oldMin, double oldMax, double newMin, double newMax) {
                precise double t = (v - oldMin) / (oldMax - oldMin);
                if (t < 0.0LF) return newMin;
                if (t > 1.0LF) return newMax;
                return lerpMc(t, newMin, newMax);
            }

            double gradDot(int gradIndex, double x, double y, double z) {
                ivec3 g = GRADIENT[gradIndex & 15];
                precise double px = double(g.x) * x;
                precise double py = double(g.y) * y;
                precise double pz = double(g.z) * z;
                precise double r = (px + py) + pz;
                return r;
            }

            int permAt(int base, int idx) {
                return permTable[base + (idx & 255)];
            }

            double sampleOctaveAt(int octIdx, double sx, double sy, double sz) {
                double flX = floor(sx);
                double flY = floor(sy);
                double flZ = floor(sz);
                int ix = floorMod256(flX);
                int iy = floorMod256(flY);
                int iz = floorMod256(flZ);
                precise double fx = sx - flX;
                precise double fy = sy - flY;
                precise double fz = sz - flZ;

                int permBase = octIdx * 256;
                int i = permAt(permBase, ix);
                int j = permAt(permBase, ix + 1);
                int k = permAt(permBase, i + iy);
                int l = permAt(permBase, i + iy + 1);
                int i1 = permAt(permBase, j + iy);
                int j1 = permAt(permBase, j + iy + 1);

                double d0 = gradDot(permAt(permBase, k + iz), fx, fy, fz);
                double d1 = gradDot(permAt(permBase, i1 + iz), fx - 1.0LF, fy, fz);
                double d2 = gradDot(permAt(permBase, l + iz), fx, fy - 1.0LF, fz);
                double d3 = gradDot(permAt(permBase, j1 + iz), fx - 1.0LF, fy - 1.0LF, fz);
                double d4 = gradDot(permAt(permBase, k + iz + 1), fx, fy, fz - 1.0LF);
                double d5 = gradDot(permAt(permBase, i1 + iz + 1), fx - 1.0LF, fy, fz - 1.0LF);
                double d6 = gradDot(permAt(permBase, l + iz + 1), fx, fy - 1.0LF, fz - 1.0LF);
                double d7 = gradDot(permAt(permBase, j1 + iz + 1), fx - 1.0LF, fy - 1.0LF, fz - 1.0LF);

                double smx = smoothstepMc(fx);
                double smy = smoothstepMc(fy);
                double smz = smoothstepMc(fz);
                return lerp3Mc(smx, smy, smz, d0, d1, d2, d3, d4, d5, d6, d7);
            }

            double evalOctave3D(int octIdx, double x, double y, double z) {
                int pBase = octIdx * 6;
                double xo = octaveParams[pBase + 0];
                double yo = octaveParams[pBase + 1];
                double zo = octaveParams[pBase + 2];
                double freq = octaveParams[pBase + 4];

                precise double sx = wrapCoord(x * freq) + xo;
                precise double sy = wrapCoord(y * freq) + yo;
                precise double sz = wrapCoord(z * freq) + zo;
                return sampleOctaveAt(octIdx, sx, sy, sz);
            }

            double evalOctave2D(int octIdx, double x, double z) {
                int pBase = octIdx * 6;
                double xo = octaveParams[pBase + 0];
                double yo = octaveParams[pBase + 1];
                double zo = octaveParams[pBase + 2];
                double freq = octaveParams[pBase + 4];

                precise double sx = wrapCoord(x * freq) + xo;
                precise double sz = wrapCoord(z * freq) + zo;
                return sampleOctaveAt(octIdx, sx, yo, sz);
            }

            double evalPerlin3D(int startOct, int count, double x, double y, double z) {
                precise double total = 0.0LF;
                for (int n = 0; n < count; n++) {
                    int octIdx = startOct + n;
                    int pBase = octIdx * 6;
                    double amp = octaveParams[pBase + 3];
                    double valFactor = octaveParams[pBase + 5];
                    precise double term = (amp * evalOctave3D(octIdx, x, y, z)) * valFactor;
                    total += term;
                }
                return total;
            }

            double evalPerlin2D(int startOct, int count, double x, double z) {
                precise double total = 0.0LF;
                for (int n = 0; n < count; n++) {
                    int octIdx = startOct + n;
                    int pBase = octIdx * 6;
                    double amp = octaveParams[pBase + 3];
                    double valFactor = octaveParams[pBase + 5];
                    precise double term = (amp * evalOctave2D(octIdx, x, z)) * valFactor;
                    total += term;
                }
                return total;
            }

            double evalNormal3D(int noiseIdx, double x, double y, double z) {
                ivec4 meta = noiseMeta[noiseIdx];
                precise double a = evalPerlin3D(meta.x, meta.y, x, y, z);
                precise double b = evalPerlin3D(meta.z, meta.w,
                        x * NORMAL_INPUT_FACTOR, y * NORMAL_INPUT_FACTOR, z * NORMAL_INPUT_FACTOR);
                precise double r = (a + b) * noiseValueFactor[noiseIdx];
                return r;
            }

            double evalNormal2D(int noiseIdx, double x, double z) {
                ivec4 meta = noiseMeta[noiseIdx];
                precise double a = evalPerlin2D(meta.x, meta.y, x, z);
                precise double b = evalPerlin2D(meta.z, meta.w,
                        x * NORMAL_INPUT_FACTOR, z * NORMAL_INPUT_FACTOR);
                precise double r = (a + b) * noiseValueFactor[noiseIdx];
                return r;
            }

            double computeRelief(double ridge, double fold, double fault) {
                precise double base = 69.0LF + (42.0LF * ridge
                        + (121.0LF * max(0.0LF, -0.12LF + ridge)
                        + 59.0LF * min(0.0LF, 0.22LF + ridge)));
                precise double term1 = clamp(-0.25LF + 2.8LF * ridge, 0.0LF, 1.0LF)
                        * (7.0LF + clamp(41.0LF + (-94.0LF * abs(fold)), 0.0LF, 41.0LF));
                precise double term2 = clamp(-0.63LF + (-4.0LF * ridge), 0.0LF, 1.0LF)
                        * clamp(-29.0LF + 155.0LF * abs(fault), -29.0LF, 0.0LF);
                precise double r = clamp(base + (term1 + term2), 27.0LF, 209.0LF);
                return r;
            }
            """;

    /** Pass 1: Evaluates 5x5 lattice 2D fields, 6x6 halo climate, and 16x16 basin column climate. */
    public static final String COLUMN_COMPUTE_SHADER = COMMON_NOISE_HEADER + """

            layout(local_size_x = 64, local_size_y = 1, local_size_z = 1) in;

            void main() {
                uint gid = gl_GlobalInvocationID.x;
                uint totalItems = uint(uBatchSize) * 317u;
                if (gid >= totalItems) {
                    return;
                }
                int chunkIdx = int(gid / 317u);
                int item = int(gid % 317u);
                ivec2 cc = chunkCoords[chunkIdx];
                int startX = cc.x * 16;
                int startZ = cc.y * 16;
                int payBase = chunkIdx * 2234;

                if (item < 25) {
                    int lx = item % 5;
                    int lz = item / 5;
                    double wx = double(startX + lx * 4);
                    double wz = double(startZ + lz * 4);
                    double ridge = evalNormal2D(0, wx, wz);
                    double habitat = evalNormal2D(1, wx, wz);
                    double fold = evalNormal2D(4, wx, wz);
                    double fault = evalNormal2D(5, wx, wz);
                    double shaft = evalNormal2D(6, wx, wz);
                    double throat = abs(evalNormal2D(3, wx * 1.65LF, wz * 1.65LF));
                    precise double sinkhole = 0.91LF + (-1.0LF * shaft);
                    double relief = computeRelief(ridge, fold, fault);

                    int colBase = (chunkIdx * 25 + item) * 8;
                    latCols[colBase + 0] = ridge;
                    latCols[colBase + 1] = habitat;
                    latCols[colBase + 2] = fold;
                    latCols[colBase + 3] = fault;
                    latCols[colBase + 4] = shaft;
                    latCols[colBase + 5] = throat;
                    latCols[colBase + 6] = sinkhole;
                    latCols[colBase + 7] = relief;
                    payloadOut[payBase + 1625 + item] = relief;
                } else if (item < 61) {
                    int hIdx = item - 25;
                    int hx = hIdx % 6;
                    int hz = hIdx / 6;
                    double wx = double(((cc.x * 4) - 1 + hx) * 4);
                    double wz = double(((cc.y * 4) - 1 + hz) * 4);
                    payloadOut[payBase + 1650 + hIdx] = evalNormal2D(0, wx, wz);
                    payloadOut[payBase + 1686 + hIdx] = evalNormal2D(1, wx, wz);
                } else {
                    int cIdx = item - 61;
                    int lx = cIdx >> 4;
                    int lz = cIdx & 15;
                    double wx = double(startX + lx);
                    double wz = double(startZ + lz);
                    payloadOut[payBase + 1722 + cIdx] = evalNormal2D(1, wx, wz);
                    payloadOut[payBase + 1978 + cIdx] = evalNormal2D(0, wx, wz);
                }
            }
            """;

    /** Pass 2: Evaluates exact EmberTerrainDensity across all 25x65 lattice vertices per chunk. */
    public static final String DENSITY_COMPUTE_SHADER = COMMON_NOISE_HEADER + """

            layout(local_size_x = 64, local_size_y = 1, local_size_z = 1) in;

            void main() {
                uint gid = gl_GlobalInvocationID.x;
                uint totalItems = uint(uBatchSize) * 1625u;
                if (gid >= totalItems) {
                    return;
                }
                int chunkIdx = int(gid / 1625u);
                int rem = int(gid % 1625u);
                int cornerIdx = rem / 65;
                int cy = rem % 65;

                int y = -256 + cy * 8;
                int outIdx = chunkIdx * 2234 + rem;
                if (y <= -248) {
                    payloadOut[outIdx] = 1.0LF;
                    return;
                }
                if (y >= 222) {
                    payloadOut[outIdx] = -1.0LF;
                    return;
                }

                ivec2 cc = chunkCoords[chunkIdx];
                int lx = cornerIdx % 5;
                int lz = cornerIdx / 5;
                double wx = double(cc.x * 16 + lx * 4);
                double wz = double(cc.y * 16 + lz * 4);

                int colBase = (chunkIdx * 25 + cornerIdx) * 8;
                double moisture = latCols[colBase + 1];
                double fold = latCols[colBase + 2];
                double fault = latCols[colBase + 3];
                double shaft = latCols[colBase + 4];
                double channel = latCols[colBase + 5];
                double sinkhole = latCols[colBase + 6];
                double relief = latCols[colBase + 7];

                double yd = double(y);
                double yGrad = clampedMap(yd, -256.0LF, 256.0LF, 256.0LF, -256.0LF);
                double cliff = evalNormal3D(2, wx, yd * 0.6LF, wz);
                precise double cover = relief + (7.0LF * cliff + yGrad);
                precise double rock = min(0.04LF * cover, clampedMap(yd, 214.0LF, 222.0LF, 1.0LF, -1.0LF));
                double floorVal = clampedMap(yd, -248.0LF, -224.0LF, 1.0LF, -1.0LF);
                rock = min(rock, max(sinkhole, clampedMap(yd, -144.0LF, -80.0LF, 1.0LF, -1.0LF)));
                precise double roof = 0.36LF - 0.025LF * cover;
                if (rock > roof) {
                    double chamber = evalNormal3D(3, wx, yd * 1.35LF, wz);
                    precise double upper = abs(clamp((yd + 2.0LF) / 128.0LF, -1.0LF, 1.0LF) + 0.72LF * fold);
                    precise double lower = abs(clamp((yd + 132.0LF) / 124.0LF, -1.0LF, 1.0LF) + 0.68LF * shaft);
                    precise double deep = 0.10LF + abs(clamp((yd + 205.0LF) / 56.0LF, -1.0LF, 1.0LF) + 0.70LF * fold - 0.35LF * fault);
                    precise double strata = clamp(-0.095LF + 0.42LF * min(upper, min(lower, deep)), -0.052LF, 0.25LF);
                    precise double vault = abs(chamber) - 0.214LF + 0.18LF * cliff + strata
                            + clampedMap(yd, -240.0LF, -195.0LF, 0.235LF, 0.0LF);

                    precise double wall = fault + 0.21LF * cliff + clampedMap(yd, -184.0LF, 26.0LF, -0.086LF, 0.086LF);
                    precise double bottom = clampedMap(yd, -218.0LF, -116.0LF, 0.4LF, -0.4LF) + 0.27LF * fold;
                    precise double top = clampedMap(yd, -82.0LF, 50.0LF, -0.4LF, 0.4LF) + 0.36LF * shaft;
                    precise double ravine = max(max(bottom, top), abs(wall) - 0.044LF + 0.065LF * moisture);
                    precise double tube = clamp((yd + 90.0LF) / 64.0LF, -1.0LF, 1.0LF) + clamp(0.8LF * shaft, -0.5LF, 0.5LF);
                    precise double throat = max(channel, abs(tube)) - 0.085LF;
                    precise double cav = min(vault, min(ravine, throat));
                    rock = min(rock, max(roof, cav));
                }
                precise double finalDensity = max(floorVal, rock);
                payloadOut[outIdx] = finalDensity;
            }
            """;
}
