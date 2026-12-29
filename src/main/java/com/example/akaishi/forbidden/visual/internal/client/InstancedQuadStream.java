package com.example.akaishi.forbidden.visual.internal.client;

import com.mojang.blaze3d.vertex.BufferUploader;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * OpenGL 3.3 instanced quad stream with a compact 32-byte per-instance off-heap layout
 * and a zero-allocation camera-basis scalar expansion fallback.
 *
 * <p>32-byte per-instance layout:</p>
 * <ul>
 *   <li>{@code [0..11]} {@code float3} center (attrib 1, divisor 1)</li>
 *   <li>{@code [12..15]} {@code half2} half-extent {@code (halfW, halfH)} (attrib 2, divisor 1)</li>
 *   <li>{@code [16..23]} {@code unorm16x4} UV rect {@code (u0, v0, u1, v1)} (attrib 3, divisor 1)</li>
 *   <li>{@code [24..27]} {@code unorm8x4} RGBA color (attrib 4, divisor 1)</li>
 *   <li>{@code [28..31]} {@code snorm16x2} rotation {@code (cosRoll, sinRoll)} (attrib 5, divisor 1)</li>
 * </ul>
 */
public final class InstancedQuadStream implements AutoCloseable {
    public static final int INSTANCE_STRIDE = 32;
    public static final int MAX_INSTANCES = 16_384;
    private static final int RING_SLOTS = 3;
    private static final long RING_BUFFER_BYTES = (long) MAX_INSTANCES * INSTANCE_STRIDE;
    private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    /** Callback for zero-allocation camera-basis billboard expansion when instanced shaders are inactive. */
    @FunctionalInterface
    public interface QuadCornerConsumer {
        void accept(float x0, float y0, float z0,
                    float x1, float y1, float z1,
                    float x2, float y2, float z2,
                    float x3, float y3, float z3);
    }

    private final ByteBuffer staging = BufferUtils.createByteBuffer(MAX_INSTANCES * INSTANCE_STRIDE);
    private final long stagingAddress = MemoryUtil.memAddress(staging);
    private final int[] vaos = new int[RING_SLOTS];
    private final int[] instanceVbos = new int[RING_SLOTS];
    private int unitQuadVbo;
    private boolean initialized;
    private boolean active;
    private int ringSlot;
    private int instanceCount;

    public InstancedQuadStream() { }

    public void begin() {
        if (active) throw new IllegalStateException("Nested InstancedQuadStream.begin()");
        active = true;
        instanceCount = 0;
        staging.clear();
    }

    public void end() {
        active = false;
    }

    public boolean push(float cx, float cy, float cz,
                        float halfW, float halfH,
                        float u0, float v0, float u1, float v1,
                        int argb, float rollRadians) {
        if (instanceCount >= MAX_INSTANCES) return false;
        if (!Float.isFinite(cx) || !Float.isFinite(cy) || !Float.isFinite(cz)
                || !Float.isFinite(halfW) || !Float.isFinite(halfH)) {
            return false;
        }
        long addr = stagingAddress + (long) instanceCount * INSTANCE_STRIDE;
        packInstance32B(addr, cx, cy, cz, halfW, halfH, u0, v0, u1, v1, argb, rollRadians);
        instanceCount++;
        return true;
    }

    public int count() {
        return instanceCount;
    }

    public long stagingAddress() {
        return stagingAddress;
    }

    /** Returns a read-only native-order slice of packed 32-byte records for parity verification. */
    public ByteBuffer packedSliceForTest() {
        ByteBuffer dup = staging.duplicate().order(ByteOrder.nativeOrder());
        dup.position(0).limit(instanceCount * INSTANCE_STRIDE);
        return dup;
    }

    /** Uploads all staged instances to the next rotating VBO slot and executes one GL 3.3 instanced draw. */
    public void drawInstanced() {
        if (instanceCount <= 0) return;
        BufferUploader.invalidate();
        if (!initialized) initialize();

        ringSlot = (ringSlot + 1) % RING_SLOTS;
        int vao = vaos[ringSlot];
        int vbo = instanceVbos[ringSlot];
        staging.position(0).limit(instanceCount * INSTANCE_STRIDE);

        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, RING_BUFFER_BYTES, GL15.GL_STREAM_DRAW);
        GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, 0L, staging);
        GL31.glDrawArraysInstanced(GL11.GL_TRIANGLE_FAN, 0, 4, instanceCount);
    }

    private void initialize() {
        unitQuadVbo = GL15.glGenBuffers();
        try {
            if (unitQuadVbo == 0) {
                throw new IllegalStateException("Instanced unit quad VBO allocation failed");
            }
            var unitCorners = BufferUtils.createFloatBuffer(8);
            unitCorners.put(-1f).put(-1f)
                    .put(-1f).put(1f)
                    .put(1f).put(1f)
                    .put(1f).put(-1f)
                    .flip();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, unitQuadVbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, unitCorners, GL15.GL_STATIC_DRAW);

            for (int slot = 0; slot < RING_SLOTS; slot++) {
                int vao = GL30.glGenVertexArrays();
                int vbo = GL15.glGenBuffers();
                vaos[slot] = vao;
                instanceVbos[slot] = vbo;
                if (vao == 0 || vbo == 0) {
                    throw new IllegalStateException("Instanced quad ring slot allocation failed at slot " + slot);
                }
                GL30.glBindVertexArray(vao);

                // Per-vertex unit corner [-1, 1]^2 at attrib 0
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, unitQuadVbo);
                GL20.glVertexAttribPointer(0, 2, GL11.GL_FLOAT, false, 8, 0L);
                GL20.glEnableVertexAttribArray(0);
                GL33.glVertexAttribDivisor(0, 0);

                // Per-instance 32-byte attributes at attribs 1..5
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, RING_BUFFER_BYTES, GL15.GL_STREAM_DRAW);
                GL20.glVertexAttribPointer(1, 3, GL11.GL_FLOAT, false, INSTANCE_STRIDE, 0L);
                GL20.glVertexAttribPointer(2, 2, GL30.GL_HALF_FLOAT, false, INSTANCE_STRIDE, 12L);
                GL20.glVertexAttribPointer(3, 4, GL11.GL_UNSIGNED_SHORT, true, INSTANCE_STRIDE, 16L);
                GL20.glVertexAttribPointer(4, 4, GL11.GL_UNSIGNED_BYTE, true, INSTANCE_STRIDE, 24L);
                GL20.glVertexAttribPointer(5, 2, GL11.GL_SHORT, true, INSTANCE_STRIDE, 28L);
                for (int attrib = 1; attrib <= 5; attrib++) {
                    GL20.glEnableVertexAttribArray(attrib);
                    GL33.glVertexAttribDivisor(attrib, 1);
                }
            }
            ringSlot = RING_SLOTS - 1;
            initialized = true;
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    @Override
    public void close() {
        for (int slot = 0; slot < RING_SLOTS; slot++) {
            if (vaos[slot] != 0) {
                GL30.glDeleteVertexArrays(vaos[slot]);
                vaos[slot] = 0;
            }
            if (instanceVbos[slot] != 0) {
                GL15.glDeleteBuffers(instanceVbos[slot]);
                instanceVbos[slot] = 0;
            }
        }
        if (unitQuadVbo != 0) {
            GL15.glDeleteBuffers(unitQuadVbo);
            unitQuadVbo = 0;
        }
        initialized = false;
        active = false;
        instanceCount = 0;
        ringSlot = 0;
    }

    /** Packs one 32-byte instanced quad directly into native memory. */
    public static void packInstance32B(long addr,
                                       float cx, float cy, float cz,
                                       float halfW, float halfH,
                                       float u0, float v0, float u1, float v1,
                                       int argb, float rollRadians) {
        MemoryUtil.memPutFloat(addr, cx);
        MemoryUtil.memPutFloat(addr + 4L, cy);
        MemoryUtil.memPutFloat(addr + 8L, cz);
        MemoryUtil.memPutShort(addr + 12L, floatToHalf(halfW));
        MemoryUtil.memPutShort(addr + 14L, floatToHalf(halfH));
        MemoryUtil.memPutShort(addr + 16L, quantizeUnorm16(u0));
        MemoryUtil.memPutShort(addr + 18L, quantizeUnorm16(v0));
        MemoryUtil.memPutShort(addr + 20L, quantizeUnorm16(u1));
        MemoryUtil.memPutShort(addr + 22L, quantizeUnorm16(v1));
        MemoryUtil.memPutInt(addr + 24L, packRgbaNativeOrder(argb));
        float sin = rollRadians == 0f ? 0f : org.joml.Math.sin(rollRadians);
        float cos = rollRadians == 0f ? 1f : org.joml.Math.cosFromSin(sin, rollRadians);
        MemoryUtil.memPutShort(addr + 28L, quantizeSnorm16(cos));
        MemoryUtil.memPutShort(addr + 30L, quantizeSnorm16(sin));
    }

    /** Extracts camera right (+X) and up (+Y) basis vectors once per frame for scalar billboard expansion. */
    public static void extractCameraBasis(Quaternionf cameraRotation, Vector3f outRight, Vector3f outUp) {
        cameraRotation.transform(1f, 0f, 0f, outRight);
        cameraRotation.transform(0f, 1f, 0f, outUp);
    }

    /** Zero-allocation camera-basis billboard expansion writing 4 XYZ corners (12 floats) into {@code out12}. */
    public static void expandBillboardCorners(Vector3f right, Vector3f up,
                                              float cx, float cy, float cz,
                                              float halfW, float halfH, float spinRadians,
                                              float[] out12) {
        float sin = spinRadians == 0f ? 0f : org.joml.Math.sin(spinRadians);
        float cos = spinRadians == 0f ? 1f : org.joml.Math.cosFromSin(sin, spinRadians);
        float axX = (right.x * cos + up.x * sin) * halfW;
        float axY = (right.y * cos + up.y * sin) * halfW;
        float axZ = (right.z * cos + up.z * sin) * halfW;
        float ayX = (up.x * cos - right.x * sin) * halfH;
        float ayY = (up.y * cos - right.y * sin) * halfH;
        float ayZ = (up.z * cos - right.z * sin) * halfH;
        out12[0] = cx - axX - ayX; out12[1] = cy - axY - ayY; out12[2] = cz - axZ - ayZ;
        out12[3] = cx - axX + ayX; out12[4] = cy - axY + ayY; out12[5] = cz - axZ + ayZ;
        out12[6] = cx + axX + ayX; out12[7] = cy + axY + ayY; out12[8] = cz + axZ + ayZ;
        out12[9] = cx + axX - ayX; out12[10] = cy + axY - ayY; out12[11] = cz + axZ - ayZ;
    }

    /** Zero-allocation camera-basis billboard expansion invoking a consumer without allocating a float array. */
    public static void expandBillboardCorners(float rx, float ry, float rz,
                                              float ux, float uy, float uz,
                                              float cx, float cy, float cz,
                                              float halfW, float halfH, float spinRadians,
                                              QuadCornerConsumer out) {
        float sin = spinRadians == 0f ? 0f : org.joml.Math.sin(spinRadians);
        float cos = spinRadians == 0f ? 1f : org.joml.Math.cosFromSin(sin, spinRadians);
        float axX = (rx * cos + ux * sin) * halfW;
        float axY = (ry * cos + uy * sin) * halfW;
        float axZ = (rz * cos + uz * sin) * halfW;
        float ayX = (ux * cos - rx * sin) * halfH;
        float ayY = (uy * cos - ry * sin) * halfH;
        float ayZ = (uz * cos - rz * sin) * halfH;
        out.accept(
                cx - axX - ayX, cy - axY - ayY, cz - axZ - ayZ,
                cx - axX + ayX, cy - axY + ayY, cz - axZ + ayZ,
                cx + axX + ayX, cy + axY + ayY, cz + axZ + ayZ,
                cx + axX - ayX, cy + axY - ayY, cz + axZ - ayZ);
    }

    public static int packRgbaNativeOrder(int argb) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int a = (argb >>> 24) & 0xFF;
        return LITTLE_ENDIAN
                ? (r | (g << 8) | (b << 16) | (a << 24))
                : ((r << 24) | (g << 16) | (b << 8) | a);
    }

    public static short quantizeUnorm16(float value) {
        if (!Float.isFinite(value) || value <= 0f) return 0;
        if (value >= 1f) return (short) 0xFFFF;
        return (short) Math.round(value * 65535.0f);
    }

    public static short quantizeSnorm16(float value) {
        if (!Float.isFinite(value)) return 0;
        if (value <= -1f) return (short) -32767;
        if (value >= 1f) return (short) 32767;
        return (short) Math.round(value * 32767.0f);
    }

    /** IEEE-754 binary32 -> binary16 (round-to-nearest-even). */
    public static short floatToHalf(float value) {
        int bits = Float.floatToRawIntBits(value);
        int sign = (bits >>> 16) & 0x8000;
        int exp = (bits >>> 23) & 0xFF;
        int mant = bits & 0x7FFFFF;
        if (exp == 0xFF) {
            if (mant == 0) return (short) (sign | 0x7C00); // +/-Infinity
            int payload = mant >>> 13;
            return (short) (sign | 0x7E00 | (payload == 0 ? 1 : payload)); // quiet NaN
        }
        int unbiased = exp - 127;
        if (unbiased > 15) {
            return (short) (sign | 0x7C00); // overflow -> Infinity
        }
        if (unbiased < -14) {
            if (unbiased < -25) return (short) sign; // underflow -> signed zero
            int sig = mant | 0x800000;
            int shift = -14 - unbiased + 13; // 14..24
            int halfMant = sig >>> shift;
            int rem = sig & ((1 << shift) - 1);
            int halfBit = 1 << (shift - 1);
            if (rem > halfBit || (rem == halfBit && (halfMant & 1) != 0)) {
                halfMant++;
            }
            return (short) (sign | halfMant);
        }
        int halfExp = (unbiased + 15) << 10;
        int halfMant = mant >>> 13;
        int rem = mant & 0x1FFF;
        if (rem > 0x1000 || (rem == 0x1000 && (halfMant & 1) != 0)) {
            halfMant++;
            if (halfMant == 0x400) {
                halfMant = 0;
                halfExp += 0x400;
                if (halfExp >= 0x7C00) {
                    return (short) (sign | 0x7C00);
                }
            }
        }
        return (short) (sign | halfExp | halfMant);
    }

    /** IEEE-754 binary16 -> binary32. */
    public static float halfToFloat(short half) {
        int h = half & 0xFFFF;
        int sign = (h & 0x8000) << 16;
        int exp = (h >>> 10) & 0x1F;
        int mant = h & 0x03FF;
        if (exp == 0) {
            if (mant == 0) return Float.intBitsToFloat(sign);
            int shift = Integer.numberOfLeadingZeros(mant) - 21; // 1..10
            int normMant = (mant << shift) & 0x03FF;
            int floatExp = (127 - 14 - shift) << 23;
            return Float.intBitsToFloat(sign | floatExp | (normMant << 13));
        }
        if (exp == 0x1F) {
            return Float.intBitsToFloat(sign | 0x7F800000 | (mant << 13));
        }
        return Float.intBitsToFloat(sign | ((exp + (127 - 15)) << 23) | (mant << 13));
    }
}
