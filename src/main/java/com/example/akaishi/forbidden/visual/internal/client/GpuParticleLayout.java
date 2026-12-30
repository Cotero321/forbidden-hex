package com.example.akaishi.forbidden.visual.internal.client;

import com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java binary layout packer and deterministic CPU fallback simulator for the GPU particle engine.
 *
 * <p>Strictly zero OpenGL calls and zero Minecraft world dependencies so Gate A offline self-tests can
 * verify byte-exact {@code std430} buffer alignment, PCG32 deterministic emission, curl turbulence,
 * and force-field physics on headless JVMs.</p>
 *
 * <p>Layouts (all 16-byte {@code std430} vec4 aligned):</p>
 * <ul>
 *   <li><b>ParticleState</b> ({@value #PARTICLE_STRIDE} bytes = 5 × vec4):
 *       {@code [0..15] pos_age}, {@code [16..31] vel_life}, {@code [32..47] size_roll_glow},
 *       {@code [48..63] phys_drag_grav_curl_stretch}, {@code [64..79] color_meta (rgba0, rgba1, swirl, flags)}</li>
 *   <li><b>EmitDesc</b> ({@value #EMIT_DESC_STRIDE} bytes = 7 × vec4):
 *       {@code origin_prefixEnd}, {@code vel_spread}, {@code axis_extent}, {@code life_size},
 *       {@code phys}, {@code style}, {@code colors_seed_prefixStart}</li>
 *   <li><b>ForceField</b> ({@value #FORCE_FIELD_STRIDE} bytes = 2 × vec4):
 *       {@code pos_radius}, {@code radial_swirl_up_falloff}</li>
 *   <li><b>DrawArraysIndirectCommand</b> ({@value #INDIRECT_COMMAND_BYTES} bytes = 4 × uint32):
 *       {@code count=4, instanceCount, first=0, baseInstance=0}</li>
 * </ul>
 */
public final class GpuParticleLayout {
    public static final int PARTICLE_STRIDE = 80;
    public static final int EMIT_DESC_STRIDE = 112;
    public static final int FORCE_FIELD_STRIDE = 32;
    public static final int INDIRECT_COMMAND_BYTES = 16;
    public static final int MAX_EMIT_DESCS_PER_FRAME = 256;
    public static final int MAX_FORCE_FIELDS = 8;
    public static final int CPU_FALLBACK_CAPACITY = 512;

    private GpuParticleLayout() {
    }

    /** Packs 0xAARRGGBB into little-endian RGBA8 uint32 matching GLSL unpackUnorm4x8. */
    public static int packArgbToRgba8(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return r | (g << 8) | (b << 16) | (a << 24);
    }

    public static int packShapeModeFlags(GpuParticles.Shape shape, GpuParticles.Mode mode) {
        return (shape.code() & 0xF) | ((mode.code() & 0x3) << 4);
    }

    public static int unpackShapeCode(int flags) {
        return flags & 0xF;
    }

    public static int unpackModeCode(int flags) {
        return (flags >>> 4) & 0x3;
    }

    /** Writes one 112-byte std430 EmitDesc into off-heap memory relative to the active camera anchor. */
    public static void packEmitDesc112B(long addr, GpuParticles.EmitRequest req,
                                        double anchorX, double anchorY, double anchorZ,
                                        int prefixStart, int prefixEnd, int seed) {
        float ox = (float) (req.x() - anchorX);
        float oy = (float) (req.y() - anchorY);
        float oz = (float) (req.z() - anchorZ);
        float coneCos = (float) Math.cos(Math.toRadians(req.coneDegrees()));
        int flags = packShapeModeFlags(req.shape(), req.mode());
        int rgba0 = packArgbToRgba8(req.colorStartArgb());
        int rgba1 = packArgbToRgba8(req.colorEndArgb());

        // vec4 0: origin.xyz, uintBitsToFloat(prefixEnd)
        MemoryUtil.memPutFloat(addr, ox);
        MemoryUtil.memPutFloat(addr + 4L, oy);
        MemoryUtil.memPutFloat(addr + 8L, oz);
        MemoryUtil.memPutInt(addr + 12L, prefixEnd);

        // vec4 1: vel.xyz, spread
        MemoryUtil.memPutFloat(addr + 16L, req.vx());
        MemoryUtil.memPutFloat(addr + 20L, req.vy());
        MemoryUtil.memPutFloat(addr + 24L, req.vz());
        MemoryUtil.memPutFloat(addr + 28L, req.spread());

        // vec4 2: axis.xyz, extent
        MemoryUtil.memPutFloat(addr + 32L, req.axisX());
        MemoryUtil.memPutFloat(addr + 36L, req.axisY());
        MemoryUtil.memPutFloat(addr + 40L, req.axisZ());
        MemoryUtil.memPutFloat(addr + 44L, req.extent());

        // vec4 3: minLife, maxLife, startSize, endSize
        MemoryUtil.memPutFloat(addr + 48L, req.minLifeSec());
        MemoryUtil.memPutFloat(addr + 52L, req.maxLifeSec());
        MemoryUtil.memPutFloat(addr + 56L, req.startSize());
        MemoryUtil.memPutFloat(addr + 60L, req.endSize());

        // vec4 4: drag, gravity, curlStrength, swirlStrength
        MemoryUtil.memPutFloat(addr + 64L, req.drag());
        MemoryUtil.memPutFloat(addr + 68L, req.gravity());
        MemoryUtil.memPutFloat(addr + 72L, req.curlStrength());
        MemoryUtil.memPutFloat(addr + 76L, req.swirlStrength());

        // vec4 5: glowStrength, stretchScale, coneCos, flags
        MemoryUtil.memPutFloat(addr + 80L, req.glowStrength());
        MemoryUtil.memPutFloat(addr + 84L, req.stretchScale());
        MemoryUtil.memPutFloat(addr + 88L, coneCos);
        MemoryUtil.memPutInt(addr + 92L, flags);

        // vec4 6: rgba0, rgba1, seed, prefixStart
        MemoryUtil.memPutInt(addr + 96L, rgba0);
        MemoryUtil.memPutInt(addr + 100L, rgba1);
        MemoryUtil.memPutInt(addr + 104L, seed);
        MemoryUtil.memPutInt(addr + 108L, prefixStart);
    }

    /** Writes one 32-byte std430 ForceField relative to the active camera anchor. */
    public static void packForceField32B(long addr, double x, double y, double z,
                                         double anchorX, double anchorY, double anchorZ,
                                         float radius, float radialStrength, float swirlStrength, float upwardStrength) {
        MemoryUtil.memPutFloat(addr, (float) (x - anchorX));
        MemoryUtil.memPutFloat(addr + 4L, (float) (y - anchorY));
        MemoryUtil.memPutFloat(addr + 8L, (float) (z - anchorZ));
        MemoryUtil.memPutFloat(addr + 12L, radius);
        MemoryUtil.memPutFloat(addr + 16L, radialStrength);
        MemoryUtil.memPutFloat(addr + 20L, swirlStrength);
        MemoryUtil.memPutFloat(addr + 24L, upwardStrength);
        MemoryUtil.memPutFloat(addr + 28L, 2.0f);
    }

    /** Fast deterministic PCG-style hash matching the GLSL emit shader. */
    public static int hash32(int v) {
        int state = v * 747796405 + 289133645;
        int word = ((state >>> ((state >>> 28) + 4)) ^ state) * 277803737;
        return (word >>> 22) ^ word;
    }

    public static float hashFloat01(int v) {
        return (hash32(v) & 0x00FFFFFF) * (1.0f / 16777216.0f);
    }

    /**
     * Analytic divergence-free 3D trigonometric curl field (exact match with GLSL {@code forbidden_hex_curlNoise}).
     * Writes the resulting 3D acceleration vector into {@code out3[0..2]}.
     */
    public static void curlNoise(float x, float y, float z, float timeSec, float[] out3) {
        float px = x * 0.55f + timeSec * 0.42f;
        float py = y * 0.55f - timeSec * 0.31f;
        float pz = z * 0.55f + timeSec * 0.27f;

        // Potential field psi = (sin(py)*cos(pz), sin(pz)*cos(px), sin(px)*cos(py))
        // curl(psi) = (dPsiZ/dy - dPsiY/dz, dPsiX/dz - dPsiZ/dx, dPsiY/dx - dPsiX/dy)
        float sx = (float) Math.sin(px), cx = (float) Math.cos(px);
        float sy = (float) Math.sin(py), cy = (float) Math.cos(py);
        float sz = (float) Math.sin(pz), cz = (float) Math.cos(pz);

        float dPsiZ_dy = -sx * sy;
        float dPsiY_dz = cz * cx;
        float dPsiX_dz = -sy * sz;
        float dPsiZ_dx = cx * cy;
        float dPsiY_dx = -sz * sx;
        float dPsiX_dy = cy * cz;

        out3[0] = (dPsiZ_dy - dPsiY_dz) * 0.55f;
        out3[1] = (dPsiX_dz - dPsiZ_dx) * 0.55f;
        out3[2] = (dPsiY_dx - dPsiX_dy) * 0.55f;
    }

    /** Bounded zero-allocation CPU fallback simulator mirroring the GPU shader equations. */
    public static final class CpuFallbackSim {
        public final int capacity;
        public final double[] px, py, pz;
        public final float[] vx, vy, vz;
        public final float[] age, maxLife;
        public final float[] startSize, endSize, roll, glow, drag, gravity, curl, swirl, stretch;
        public final int[] colorStart, colorEnd, mode;
        private int writeCursor;
        private int liveCount;
        private int rngCounter = 1;
        private final float[] tmpCurl = new float[3];

        public CpuFallbackSim(int capacity) {
            this.capacity = Math.max(16, capacity);
            this.px = new double[this.capacity];
            this.py = new double[this.capacity];
            this.pz = new double[this.capacity];
            this.vx = new float[this.capacity];
            this.vy = new float[this.capacity];
            this.vz = new float[this.capacity];
            this.age = new float[this.capacity];
            this.maxLife = new float[this.capacity];
            this.startSize = new float[this.capacity];
            this.endSize = new float[this.capacity];
            this.roll = new float[this.capacity];
            this.glow = new float[this.capacity];
            this.drag = new float[this.capacity];
            this.gravity = new float[this.capacity];
            this.curl = new float[this.capacity];
            this.swirl = new float[this.capacity];
            this.stretch = new float[this.capacity];
            this.colorStart = new int[this.capacity];
            this.colorEnd = new int[this.capacity];
            this.mode = new int[this.capacity];
        }

        public int liveCount() {
            return liveCount;
        }

        public void clear() {
            java.util.Arrays.fill(maxLife, 0f);
            liveCount = 0;
            writeCursor = 0;
        }

        public void emit(GpuParticles.EmitRequest req, int cappedCount) {
            int n = Math.min(cappedCount, capacity);
            float ax = req.axisX(), ay = req.axisY(), az = req.axisZ();
            float alen = (float) Math.sqrt(ax * ax + ay * ay + az * az);
            float nax = alen > 1e-5f ? ax / alen : 0f;
            float nay = alen > 1e-5f ? ay / alen : 1f;
            float naz = alen > 1e-5f ? az / alen : 0f;

            // Orthogonal tangent basis for ring/cone
            float ux = Math.abs(nay) > 0.9f ? 1f : 0f;
            float uy = Math.abs(nay) > 0.9f ? 0f : 1f;
            float tx = nay * 0f - naz * uy;
            float ty = naz * ux - nax * 0f;
            float tz = nax * uy - nay * ux;
            float tlen = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tlen > 1e-5f) {
                tx /= tlen;
                ty /= tlen;
                tz /= tlen;
            } else {
                tx = 1f;
                ty = 0f;
                tz = 0f;
            }
            float bx = nay * tz - naz * ty;
            float by = naz * tx - nax * tz;
            float bz = nax * ty - nay * tx;
            float coneCos = (float) Math.cos(Math.toRadians(req.coneDegrees()));

            for (int i = 0; i < n; i++) {
                int slot = writeCursor;
                writeCursor = (writeCursor + 1) % capacity;
                int s = (rngCounter++) * 374761393 + i * 668265263;
                float r0 = hashFloat01(s);
                float r1 = hashFloat01(s + 1);
                float r2 = hashFloat01(s + 2);
                float r3 = hashFloat01(s + 3);
                float r4 = hashFloat01(s + 4);

                // Random unit direction on sphere
                float z = 1f - 2f * r0;
                float rad = (float) Math.sqrt(Math.max(0f, 1f - z * z));
                float phi = (float) (Math.PI * 2.0 * r1);
                float dx = rad * (float) Math.cos(phi);
                float dy = z;
                float dz = rad * (float) Math.sin(phi);

                double sx = req.x(), sy = req.y(), sz = req.z();
                float svx = req.vx(), svy = req.vy(), svz = req.vz();
                switch (req.shape()) {
                    case POINT -> {
                        float sp = req.spread() * (float) Math.cbrt(r2);
                        svx += dx * sp;
                        svy += dy * sp;
                        svz += dz * sp;
                    }
                    case SPHERE -> {
                        float dist = req.extent() * (float) Math.cbrt(r2);
                        sx += dx * dist;
                        sy += dy * dist;
                        sz += dz * dist;
                        svx += dx * req.spread();
                        svy += dy * req.spread();
                        svz += dz * req.spread();
                    }
                    case SHELL -> {
                        sx += dx * req.extent();
                        sy += dy * req.extent();
                        sz += dz * req.extent();
                        float sp = req.spread() * (0.65f + 0.5f * r2);
                        svx += dx * sp;
                        svy += dy * sp;
                        svz += dz * sp;
                    }
                    case RING -> {
                        float ca = (float) Math.cos(phi), sa = (float) Math.sin(phi);
                        float rx = (tx * ca + bx * sa) * req.extent();
                        float ry = (ty * ca + by * sa) * req.extent();
                        float rz = (tz * ca + bz * sa) * req.extent();
                        sx += rx;
                        sy += ry;
                        sz += rz;
                        svx += dx * req.spread();
                        svy += dy * req.spread();
                        svz += dz * req.spread();
                    }
                    case CONE -> {
                        float cosT = 1f - r0 * (1f - coneCos);
                        float sinT = (float) Math.sqrt(Math.max(0f, 1f - cosT * cosT));
                        float ca = (float) Math.cos(phi), sa = (float) Math.sin(phi);
                        float cdx = nax * cosT + (tx * ca + bx * sa) * sinT;
                        float cdy = nay * cosT + (ty * ca + by * sa) * sinT;
                        float cdz = naz * cosT + (tz * ca + bz * sa) * sinT;
                        float baseSpeed = (float) Math.sqrt(svx * svx + svy * svy + svz * svz);
                        float mag = Math.max(0.1f, baseSpeed + (2f * r2 - 1f) * req.spread());
                        svx = cdx * mag;
                        svy = cdy * mag;
                        svz = cdz * mag;
                    }
                    case LINE -> {
                        sx += ax * r2;
                        sy += ay * r2;
                        sz += az * r2;
                        svx += dx * req.spread();
                        svy += dy * req.spread();
                        svz += dz * req.spread();
                    }
                }

                px[slot] = sx;
                py[slot] = sy;
                pz[slot] = sz;
                vx[slot] = svx;
                vy[slot] = svy;
                vz[slot] = svz;
                age[slot] = 0f;
                maxLife[slot] = req.minLifeSec() + (req.maxLifeSec() - req.minLifeSec()) * r3;
                startSize[slot] = req.startSize() * (0.75f + 0.5f * r4);
                endSize[slot] = req.endSize() * (0.75f + 0.5f * r4);
                roll[slot] = phi;
                glow[slot] = req.glowStrength();
                drag[slot] = req.drag();
                gravity[slot] = req.gravity();
                curl[slot] = req.curlStrength();
                swirl[slot] = req.swirlStrength();
                stretch[slot] = req.stretchScale();
                colorStart[slot] = req.colorStartArgb();
                colorEnd[slot] = req.colorEndArgb();
                mode[slot] = req.mode().code();
            }
        }

        public void step(float dtSec, float timeSec, GpuParticles.ForceField[] fields, int fieldCount) {
            int alive = 0;
            float clampedDt = Math.max(0f, Math.min(0.05f, dtSec));
            for (int i = 0; i < capacity; i++) {
                float life = maxLife[i];
                if (life <= 0f) continue;
                float nextAge = age[i] + clampedDt;
                if (nextAge >= life) {
                    maxLife[i] = 0f;
                    continue;
                }
                age[i] = nextAge;
                alive++;

                float curVx = vx[i], curVy = vy[i], curVz = vz[i];
                if (curl[i] > 1e-4f) {
                    curlNoise((float) px[i], (float) py[i], (float) pz[i], timeSec, tmpCurl);
                    curVx += tmpCurl[0] * curl[i] * clampedDt;
                    curVy += tmpCurl[1] * curl[i] * clampedDt;
                    curVz += tmpCurl[2] * curl[i] * clampedDt;
                }
                if (Math.abs(swirl[i]) > 1e-4f) {
                    float ang = swirl[i] * clampedDt;
                    float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                    float nvx = curVx * ca - curVz * sa;
                    float nvz = curVx * sa + curVz * ca;
                    curVx = nvx;
                    curVz = nvz;
                }
                for (int f = 0; f < fieldCount; f++) {
                    GpuParticles.ForceField ff = fields[f];
                    if (ff == null) continue;
                    float dx = (float) (px[i] - ff.x());
                    float dy = (float) (py[i] - ff.y());
                    float dz = (float) (pz[i] - ff.z());
                    float distSq = dx * dx + dy * dy + dz * dz;
                    float radSq = ff.radius() * ff.radius();
                    if (distSq >= radSq || distSq < 1e-6f) continue;
                    float dist = (float) Math.sqrt(distSq);
                    float falloff = 1f - dist / ff.radius();
                    falloff *= falloff;
                    float inv = 1f / dist;
                    float nx = dx * inv, ny = dy * inv, nz = dz * inv;
                    curVx += (nx * ff.radialStrength() - nz * ff.swirlStrength()) * falloff * clampedDt;
                    curVy += (ny * ff.radialStrength() + ff.upwardStrength()) * falloff * clampedDt;
                    curVz += (nz * ff.radialStrength() + nx * ff.swirlStrength()) * falloff * clampedDt;
                }
                curVy -= gravity[i] * clampedDt;
                if (drag[i] > 1e-4f) {
                    float damp = (float) Math.exp(-drag[i] * clampedDt);
                    curVx *= damp;
                    curVy *= damp;
                    curVz *= damp;
                }
                vx[i] = curVx;
                vy[i] = curVy;
                vz[i] = curVz;
                px[i] += curVx * clampedDt;
                py[i] += curVy * clampedDt;
                pz[i] += curVz * clampedDt;
            }
            liveCount = alive;
        }
    }

    /** Creates a native-order ByteBuffer slice for layout verification tests. */
    public static ByteBuffer allocateNative(int bytes) {
        return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
    }
}
