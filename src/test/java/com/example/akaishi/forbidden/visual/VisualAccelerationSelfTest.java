package com.example.akaishi.forbidden.visual;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.internal.client.VisualBloomProbeGraphSelfTest;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import it.unimi.dsi.fastutil.ints.IntArrays;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryUtil;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Gate A standalone architecture & algorithm verification suite for the Visual Acceleration Engine:
 * <ol>
 *   <li>28-byte off-heap {@link MemoryUtil} direct-write bit-exact parity against {@link GeometryPass.Writer},
 *       pre-transformed eye-space write parity, NaN/Infinity/overflow guards, and incomplete-quad handling;</li>
 *   <li>Zero-allocation primitive-array translucent quad sort equivalence against {@code GeometryStream.sortQuads()}
 *       and Mojang {@link VertexSorting#DISTANCE_TO_ORIGIN} (including coplanar ties and 16,383-quad full batches);</li>
 *   <li>3-slot ring buffer rotation, 65,532-vertex multi-batch chunking, 32-byte GL 3.3 instanced quad binary layout,
 *       and camera basis-vector scalar billboard expansion parity against {@link Quaternionf} particle corners;</li>
 *   <li>Conservative frustum sphere and long-beam capsule culling via {@link Frustum} (zero false negatives across
 *       randomized camera poses, including cross-screen beams with both endpoints outside the frustum);</li>
 *   <li>Per-view lazy shared depth/color snapshot deduplication, invalidation lifecycle, and chained verification of
 *       {@link VisualRenderGraphSelfTest}, {@link VisualBloomProbeGraphSelfTest}, {@link VisualEffectAssetProbeSelfTest},
 *       and {@link ClientVisualBudget#contractCheck()};</li>
 *   <li>ASM bytecode boundaries: zero gameplay coupling in {@code visual/api/**} & {@code visual/internal/**},
 *       zero client/GL/LWJGL bytecode in common {@code visual/**} packages, and zero client visual leaks in server entrypoints.</li>
 * </ol>
 */
public final class VisualAccelerationSelfTest {
    private static final int VERTEX_STRIDE = 28;
    private static final int QUAD_STRIDE = 4 * VERTEX_STRIDE; // 112 bytes
    private static final int MAX_QUADS_PER_BATCH = GeometryPass.MAX_VERTICES / 4; // 16,383
    private static final int INSTANCE_STRIDE = 32;
    private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    private static final String MOD_PREFIX = "com/example/akaishi/";
    private static final String VISUAL_ROOT_PREFIX = "com/example/akaishi/forbidden/visual/";
    private static final String VISUAL_API_PREFIX = "com/example/akaishi/forbidden/visual/api/";
    private static final String VISUAL_INTERNAL_PREFIX = "com/example/akaishi/forbidden/visual/internal/";

    /** Explicit host-wiring bridges permitted from visual/api and visual/internal. Zero gameplay packages allowed. */
    private static final Set<String> ALLOWED_VISUAL_HOST_ADAPTERS = Set.of(
            "com/example/akaishi/AkaishiMod",
            "com/example/akaishi/forbidden/AkaishiForbiddenMod",
            "com/example/akaishi/forbidden/forge/client/ForbiddenVisualConfig",
            "com/example/akaishi/forbidden/forge/client/visual/MinecraftTransientTarget",
            "com/example/akaishi/forbidden/forge/client/visual/ForbiddenVisualBudgets",
            "com/example/akaishi/forbidden/mixin/visual/PostChainAccess"
    );

    /** Gameplay/content tokens forbidden in visual/api and visual/internal class, field, and method declarations. */
    private static final Pattern FORBIDDEN_DOMAIN_IDENTIFIER = Pattern.compile(
            "(?i)(ritual|spell|ancient|agaitolos|royal|sanity|codex|ember|chimera|wand|nether)"
    );

    private static final List<String> FORBIDDEN_CLIENT_PREFIXES = List.of(
            "net/minecraft/client/",
            "com/mojang/blaze3d/",
            "org/lwjgl/",
            "net/minecraftforge/client/",
            "com/example/akaishi/forbidden/visual/api/client/",
            "com/example/akaishi/forbidden/visual/internal/client/",
            "com/example/akaishi/forbidden/forge/client/"
    );

    private static final List<String> AUDITED_SERVER_SAFE_CLASSES = List.of(
            "com/example/akaishi/forbidden/AkaishiForbiddenMod",
            "com/example/akaishi/forbidden/forge/AkaishiForbiddenModForge",
            "com/example/akaishi/forbidden/menu/AkaishiForbiddenMenuRegs",
            "com/example/akaishi/forbidden/sanity/SanitySyncS2C",
            "com/example/akaishi/forbidden/magic/MagicSyncS2C",
            "com/example/akaishi/forbidden/magic/cast/MagicCastStateS2C",
            "com/example/akaishi/forbidden/nether/PalaceMusicSync",
            "com/example/akaishi/effect/ScreenFlashS2C",
            "com/example/akaishi/forbidden/boss/agaitolos/AgaitolosIntroCueS2C",
            "com/example/akaishi/forbidden/boss/agaitolos/arena/AgaitolosPreludeSync",
            "com/example/akaishi/forbidden/armor/EmberNetherArmorItem",
            "com/example/akaishi/forbidden/armor/ForgedGeoArmorItem",
            "com/example/akaishi/forbidden/action/net/ActionNetwork",
            "com/example/akaishi/forbidden/sound/composer/ModSoundRouter",
            "com/example/akaishi/forbidden/magic/ancient/AncientSpellFx",
            "com/example/akaishi/forbidden/magic/rework/ReworkCastFx",
            "com/example/akaishi/forbidden/ritual/RitualFxHooks"
    );

    private VisualAccelerationSelfTest() {
    }

    public static void main(String[] args) throws Exception {
        Path classesRoot = args.length > 0
                ? Path.of(args[0])
                : Path.of("build", "classes", "java", "main");
        Path engineProbeJson = args.length > 1
                ? Path.of(args[1])
                : Path.of("src", "main", "resources", "assets", "forbidden_hex", "visual_effects", "engine_probe.json");

        java.util.concurrent.atomic.AtomicBoolean completed = new java.util.concurrent.atomic.AtomicBoolean(false);
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(15_000L);
            } catch (InterruptedException ignored) {
                return;
            }
            if (!completed.get()) {
                System.err.println("=== VisualAccelerationSelfTest WATCHDOG TIMEOUT (15s) ===");
                for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
                    Thread t = entry.getKey();
                    System.err.println("\"" + t.getName() + "\" id=" + t.getId()
                            + " daemon=" + t.isDaemon() + " state=" + t.getState());
                    for (StackTraceElement frame : entry.getValue()) {
                        System.err.println("    at " + frame);
                    }
                }
                System.err.flush();
                System.out.flush();
                Runtime.getRuntime().halt(2);
            }
        }, "VisualAccel-Watchdog");
        watchdog.setDaemon(true);
        watchdog.start();

        try {
            if (!RenderSystem.isOnRenderThread()) {
                RenderSystem.initRenderThread();
            }

            List<String> activeHooks = new ArrayList<>();
            verifyDirectOffHeap28ByteParity(activeHooks);
            System.out.println("[Gate A.1] 28-byte off-heap parity passed");
            System.out.flush();

            verifyZeroAllocTranslucentQuadSortParity();
            System.out.println("[Gate A.2] Zero-alloc quad sort parity passed");
            System.out.flush();

            verifyRingSlotBatchingAndInstancedLayoutContract(activeHooks);
            System.out.println("[Gate A.3] Ring/batch/instanced layout passed");
            System.out.flush();

            verifyFrustumSphereAndCapsuleConservativeness(activeHooks);
            System.out.println("[Gate A.4] Frustum sphere & capsule culling passed");
            System.out.flush();

            verifySharedFrameSnapshotAndGraphLifecycles(engineProbeJson, activeHooks);
            System.out.println("[Gate A.5] Shared frame snapshot & chained visual tests passed");
            System.out.flush();

            int scannedVisualClasses = verifyAsmBoundariesAndServerZeroLeakage(classesRoot);
            System.out.println("[Gate A.6] ASM boundaries & dedicated-server zero leakage passed ("
                    + scannedVisualClasses + " classes)");
            System.out.flush();

            verifyGpuParticleAndVisualV2Contracts(activeHooks);
            System.out.println("[Gate A.7] GPU particle std430/curl/fallback + 3D procedural mesh & decal shader contracts passed");
            System.out.flush();

            System.out.println("VisualAccelerationSelfTest: 7 Gate A suites passed ("
                    + scannedVisualClasses + " visual bytecode classes audited, active hooks="
                    + (activeHooks.isEmpty() ? "baseline-contracts" : String.join(",", activeHooks)) + ")");
            System.out.flush();
            completed.set(true);
            watchdog.interrupt();
        } finally {
            try {
                Class<?> utilClass = Class.forName("net.minecraft.Util", false, VisualAccelerationSelfTest.class.getClassLoader());
                utilClass.getDeclaredMethod("shutdownExecutors").invoke(null);
            } catch (Throwable ignored) {
            }
        }
    }

    // =========================================================================
    // Gate A.1: 28-Byte Off-Heap Direct Write Bit-Exact Parity & Guards
    // =========================================================================

    private static void verifyDirectOffHeap28ByteParity(List<String> activeHooks) throws Exception {
        Constructor<GeometryPass.Writer> writerCtor =
                GeometryPass.Writer.class.getDeclaredConstructor(Matrix4f.class, ByteBuffer.class);
        writerCtor.setAccessible(true);

        int vertexCount = 2_048; // multiple of 4 (512 quads)
        int byteCount = vertexCount * VERTEX_STRIDE;
        ByteBuffer prodBuf = BufferUtils.createByteBuffer(byteCount);
        ByteBuffer directBuf = MemoryUtil.memAlloc(byteCount);
        ByteBuffer pretransformedBuf = MemoryUtil.memAlloc(byteCount);
        try {
            long directBase = MemoryUtil.memAddress(directBuf);
            long preBase = MemoryUtil.memAddress(pretransformedBuf);

            Random rng = new Random(0x5F3759DF_20261225L);
            Matrix4f defaultPose = new Matrix4f().translation(1.25f, -3.5f, 8.75f).rotateXYZ(0.31f, -0.74f, 0.19f);
            GeometryPass.Writer prodWriter = writerCtor.newInstance(defaultPose, prodBuf);

            Vector3f tmpPos = new Vector3f();
            Vector3f tmpNorm = new Vector3f();

            for (int i = 0; i < vertexCount; i++) {
                Matrix4f pose = (i % 17 == 0)
                        ? new Matrix4f()
                        : new Matrix4f()
                        .translation((rng.nextFloat() - 0.5f) * 64f, (rng.nextFloat() - 0.5f) * 64f, -2f - rng.nextFloat() * 96f)
                        .rotateXYZ(rng.nextFloat() * 6.2831855f, rng.nextFloat() * 6.2831855f, rng.nextFloat() * 6.2831855f)
                        .scale(0.2f + rng.nextFloat() * 3.5f, 0.2f + rng.nextFloat() * 3.5f, 0.2f + rng.nextFloat() * 3.5f);

                float x = (rng.nextFloat() - 0.5f) * 12f;
                float y = (rng.nextFloat() - 0.5f) * 12f;
                float z = (rng.nextFloat() - 0.5f) * 12f;
                float u = (rng.nextFloat() - 0.25f) * 2f;
                float v = (rng.nextFloat() - 0.25f) * 2f;

                long off = (long) i * VERTEX_STRIDE;
                if (i % 5 == 0) {
                    // Exercise float RGBA channel clamping (<0, >1, NaN) on EnergyGeometry.Sink path
                    float r = i % 15 == 0 ? -0.3f : (i % 25 == 0 ? Float.NaN : rng.nextFloat() * 1.25f);
                    float g = rng.nextFloat() * 1.2f - 0.1f;
                    float b = rng.nextFloat();
                    float a = i % 35 == 0 ? 1.5f : rng.nextFloat();
                    prodWriter.vertex(pose, x, y, z, u, v, r, g, b, a);

                    int argb = (clampColorByte(a) << 24)
                            | (clampColorByte(r) << 16)
                            | (clampColorByte(g) << 8)
                            | clampColorByte(b);
                    writeTransformedVertexOffHeap(directBase + off, pose, x, y, z, u, v, argb, 0f, 0f, 1f, tmpPos, tmpNorm);
                    writePretransformedEyeVertexOffHeap(preBase + off, tmpPos.x, tmpPos.y, tmpPos.z, u, v, argb,
                            tmpNorm.x, tmpNorm.y, tmpNorm.z);
                } else {
                    int argb = rng.nextInt();
                    // Include degenerate zero-length normals to verify (0, 0, 1) fallback
                    float nx = (i % 31 == 0) ? 0f : (rng.nextFloat() * 2f - 1f);
                    float ny = (i % 31 == 0) ? 0f : (rng.nextFloat() * 2f - 1f);
                    float nz = (i % 31 == 0) ? 0f : (rng.nextFloat() * 2f - 1f);
                    prodWriter.vertex(pose, x, y, z, u, v, argb, nx, ny, nz);
                    writeTransformedVertexOffHeap(directBase + off, pose, x, y, z, u, v, argb, nx, ny, nz, tmpPos, tmpNorm);
                    writePretransformedEyeVertexOffHeap(preBase + off, tmpPos.x, tmpPos.y, tmpPos.z, u, v, argb,
                            tmpNorm.x, tmpNorm.y, tmpNorm.z);
                }
            }

            check(prodBuf.position() == byteCount, "Production writer byte position == " + byteCount);
            for (int b = 0; b < byteCount; b++) {
                byte expected = prodBuf.get(b);
                byte actualDirect = directBuf.get(b);
                byte actualPre = pretransformedBuf.get(b);
                if (expected != actualDirect) {
                    throw new AssertionError("28B off-heap direct write mismatch at byte " + b
                            + " (vertex " + (b / VERTEX_STRIDE) + ", fieldOffset +" + (b % VERTEX_STRIDE)
                            + "): expected=" + (expected & 0xFF) + ", actual=" + (actualDirect & 0xFF));
                }
                if (expected != actualPre) {
                    throw new AssertionError("28B pre-transformed eye-space write mismatch at byte " + b
                            + " (vertex " + (b / VERTEX_STRIDE) + ", fieldOffset +" + (b % VERTEX_STRIDE)
                            + "): expected=" + (expected & 0xFF) + ", actual=" + (actualPre & 0xFF));
                }
                if (b % VERTEX_STRIDE == 27) {
                    check(expected == 0, "Padding byte +27 must always be 0");
                }
            }

            // Guard checks: NaN / Infinity rejection
            ByteBuffer guardBuf = BufferUtils.createByteBuffer(16 * VERTEX_STRIDE);
            GeometryPass.Writer guardWriter = writerCtor.newInstance(new Matrix4f(), guardBuf);
            expectException(IllegalArgumentException.class,
                    () -> guardWriter.vertex(Float.NaN, 0f, 0f, 0f, 0f, 0xFFFFFFFF),
                    "NaN vertex position rejected");
            expectException(IllegalArgumentException.class,
                    () -> guardWriter.vertex(0f, 0f, 0f, Float.POSITIVE_INFINITY, 0f, 0xFFFFFFFF),
                    "Infinite UV rejected");

            // Guard checks: MAX_VERTICES (65,532) exact cap & overflow rejection
            ByteBuffer fullBuf = BufferUtils.createByteBuffer(GeometryPass.MAX_VERTICES * VERTEX_STRIDE);
            GeometryPass.Writer fullWriter = writerCtor.newInstance(new Matrix4f(), fullBuf);
            for (int i = 0; i < GeometryPass.MAX_VERTICES; i++) {
                fullWriter.vertex(0f, 0f, -1f, 0f, 0f, 0xFFFFFFFF);
            }
            expectException(IllegalStateException.class,
                    () -> fullWriter.vertex(0f, 0f, -1f, 0f, 0f, 0xFFFFFFFF),
                    "65,533rd vertex rejected at MAX_VERTICES");

            // Incomplete quad truncation contract (mirrors AncientBatches & upcoming PipelineGeometryBatch)
            check(truncateToCompleteQuads(0) == 0
                            && truncateToCompleteQuads(3) == 0
                            && truncateToCompleteQuads(7) == 4
                            && truncateToCompleteQuads(GeometryPass.MAX_VERTICES) == GeometryPass.MAX_VERTICES,
                    "Incomplete quad vertex truncation contract");

            // Optional Phase 2 production hook: PipelineGeometryBatch
            probeOptionalClass("com.example.akaishi.forbidden.visual.api.client.pipeline.PipelineGeometryBatch",
                    "PipelineGeometryBatch", activeHooks);
            verifyLivePipelineGeometryBatchParity(writerCtor);
        } finally {
            MemoryUtil.memFree(directBuf);
            MemoryUtil.memFree(pretransformedBuf);
        }
    }

    private static void verifyLivePipelineGeometryBatchParity(Constructor<GeometryPass.Writer> writerCtor) throws Exception {
        Class<?> batchClass = Class.forName(
                "com.example.akaishi.forbidden.visual.api.client.pipeline.PipelineGeometryBatch");
        Method sinkMethod = batchClass.getMethod("sink",
                net.minecraft.resources.ResourceLocation.class, net.minecraft.resources.ResourceLocation.class);
        Method isEmptyMethod = batchClass.getMethod("isEmpty");
        Method resetMethod = batchClass.getMethod("reset");
        Method sliceMethod = batchClass.getDeclaredMethod("channelBufferForTest",
                net.minecraft.resources.ResourceLocation.class, net.minecraft.resources.ResourceLocation.class);
        sliceMethod.setAccessible(true);
        Method writePackedMethod = GeometryPass.Writer.class.getDeclaredMethod("writePackedVertices", long.class, int.class);
        writePackedMethod.setAccessible(true);

        var mat = new net.minecraft.resources.ResourceLocation("forbidden_hex", "emissive");
        var tex = new net.minecraft.resources.ResourceLocation("forbidden_hex", "textures/misc/white.png");
        int count = 600; // Exceeds initial 256-vertex capacity to exercise off-heap grow + memCopy
        ByteBuffer expectedBuf = BufferUtils.createByteBuffer(count * VERTEX_STRIDE);
        ByteBuffer bulkCopyBuf = BufferUtils.createByteBuffer(count * VERTEX_STRIDE);
        GeometryPass.Writer refWriter = writerCtor.newInstance(new Matrix4f(), expectedBuf);
        GeometryPass.Writer bulkWriter = writerCtor.newInstance(new Matrix4f(), bulkCopyBuf);

        try (AutoCloseable batch = (AutoCloseable) batchClass.getDeclaredConstructor().newInstance()) {
            check((Boolean) isEmptyMethod.invoke(batch), "Fresh PipelineGeometryBatch is empty");
            var sink = (com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink)
                    sinkMethod.invoke(batch, mat, tex);
            Random rng = new Random(0xB16B00B5_20261226L);
            for (int i = 0; i < count; i++) {
                Matrix4f pose = new Matrix4f()
                        .translation((rng.nextFloat() - 0.5f) * 30f, (rng.nextFloat() - 0.5f) * 30f, -1f - rng.nextFloat() * 40f)
                        .rotateXYZ(rng.nextFloat() * 6.2831855f, rng.nextFloat() * 6.2831855f, rng.nextFloat() * 6.2831855f);
                float x = (rng.nextFloat() - 0.5f) * 4f;
                float y = (rng.nextFloat() - 0.5f) * 4f;
                float z = (rng.nextFloat() - 0.5f) * 4f;
                float u = rng.nextFloat();
                float v = rng.nextFloat();
                float r = rng.nextFloat();
                float g = rng.nextFloat();
                float b = rng.nextFloat();
                float a = rng.nextFloat();
                refWriter.vertex(pose, x, y, z, u, v, r, g, b, a);
                sink.vertex(pose, x, y, z, u, v, r, g, b, a);
            }
            check(!(Boolean) isEmptyMethod.invoke(batch), "Populated PipelineGeometryBatch is non-empty");
            ByteBuffer packed = (ByteBuffer) sliceMethod.invoke(batch, mat, tex);
            check(packed != null && packed.remaining() == count * VERTEX_STRIDE,
                    "PipelineGeometryBatch packed byte length == " + (count * VERTEX_STRIDE));
            for (int b = 0; b < count * VERTEX_STRIDE; b++) {
                if (expectedBuf.get(b) != packed.get(b)) {
                    throw new AssertionError("PipelineGeometryBatch 28B mismatch at byte " + b);
                }
            }
            // Verify bulk memCopy into GeometryPass.Writer matches byte-for-byte
            writePackedMethod.invoke(bulkWriter, MemoryUtil.memAddress(packed), count);
            check(bulkCopyBuf.position() == count * VERTEX_STRIDE, "Bulk writePackedVertices advances buffer position");
            for (int b = 0; b < count * VERTEX_STRIDE; b++) {
                if (expectedBuf.get(b) != bulkCopyBuf.get(b)) {
                    throw new AssertionError("GeometryPass.Writer.writePackedVertices mismatch at byte " + b);
                }
            }
            resetMethod.invoke(batch);
            check((Boolean) isEmptyMethod.invoke(batch), "Reset PipelineGeometryBatch is empty");

            // Verify submit(...) incomplete-quad rollback & boolean semantics
            Method submitMethod = batchClass.getMethod("submit",
                    net.minecraft.resources.ResourceLocation.class,
                    net.minecraft.resources.ResourceLocation.class,
                    java.util.function.Consumer.class);
            Matrix4f id = new Matrix4f();
            java.util.function.Consumer<com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink> emptyEmit = s -> { };
            java.util.function.Consumer<com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink> partialEmit = s -> {
                for (int i = 0; i < 3; i++) s.vertex(id, i, 0f, -2f, 0f, 0f, 1f, 1f, 1f, 1f);
            };
            java.util.function.Consumer<com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink> sixVertexEmit = s -> {
                for (int i = 0; i < 6; i++) s.vertex(id, i, 0f, -2f, 0f, 0f, 1f, 1f, 1f, 1f);
            };
            check(!(Boolean) submitMethod.invoke(batch, mat, tex, emptyEmit),
                    "PipelineGeometryBatch.submit returns false for empty emitter");
            check(!(Boolean) submitMethod.invoke(batch, mat, tex, partialEmit),
                    "PipelineGeometryBatch.submit rolls back <4 vertex emitter and returns false");
            ByteBuffer afterPartial = (ByteBuffer) sliceMethod.invoke(batch, mat, tex);
            check(afterPartial != null && afterPartial.remaining() == 0,
                    "PipelineGeometryBatch.submit leaves 0 bytes after rolled-back partial quad");
            check((Boolean) submitMethod.invoke(batch, mat, tex, sixVertexEmit),
                    "PipelineGeometryBatch.submit returns true for 6-vertex emitter (1 quad + 2 rolled back)");
            ByteBuffer afterSix = (ByteBuffer) sliceMethod.invoke(batch, mat, tex);
            check(afterSix != null && afterSix.remaining() == 4 * VERTEX_STRIDE,
                    "PipelineGeometryBatch.submit trims 6-vertex emitter down to 4 vertices (112 bytes)");

            // Direct sink() atomic 4-vertex quad NaN isolation: a corrupted middle quad must never shift later quads
            resetMethod.invoke(batch);
            for (int i = 0; i < 4; i++) sink.vertex(id, i, 0f, -2f, 0f, 0f, 1f, 1f, 1f, 1f);
            sink.vertex(id, 0f, 0f, -3f, 0f, 0f, 1f, 1f, 1f, 1f);
            sink.vertex(id, Float.NaN, 0f, -3f, 0f, 0f, 1f, 1f, 1f, 1f);
            sink.vertex(id, 2f, 0f, -3f, 0f, 0f, 1f, 1f, 1f, 1f);
            sink.vertex(id, 3f, 0f, -3f, 0f, 0f, 1f, 1f, 1f, 1f);
            for (int i = 0; i < 4; i++) sink.vertex(id, i, 1f, -5f, 0.5f, 0.5f, 1f, 1f, 1f, 1f);
            ByteBuffer afterNanQuad = (ByteBuffer) sliceMethod.invoke(batch, mat, tex);
            check(afterNanQuad != null && afterNanQuad.remaining() == 8 * VERTEX_STRIDE,
                    "PipelineGeometryBatch.sink drops entire NaN quad atomically without phase-shifting subsequent quads");
            float secondCommittedQuadZ = MemoryUtil.memGetFloat(MemoryUtil.memAddress(afterNanQuad) + 4L * VERTEX_STRIDE + 8L);
            check(Math.abs(secondCommittedQuadZ - (-5f)) < 1e-6f,
                    "Subsequent quad after discarded NaN quad preserves exact alignment (z=-5.0)");

            // Multi-chunk capacity (>65,532 vertices) retention
            resetMethod.invoke(batch);
            int overBatchVertices = GeometryPass.MAX_VERTICES + 4; // 65,536 vertices = 16,384 quads (2 stream chunks)
            for (int i = 0; i < overBatchVertices; i++) {
                sink.vertex(id, (i & 3), 0f, -4f, 0f, 0f, 1f, 1f, 1f, 1f);
            }
            ByteBuffer multiChunk = (ByteBuffer) sliceMethod.invoke(batch, mat, tex);
            check(multiChunk != null && multiChunk.remaining() == overBatchVertices * VERTEX_STRIDE,
                    "PipelineGeometryBatch retains >65,532 vertices across multi-chunk capacity");

            // EyeBasis particle fast-path parity & MAX_PARTICLES cap check
            check(com.example.akaishi.forbidden.visual.api.client.particle.ParticleGraphBatch.MAX_PARTICLES
                            == GeometryPass.MAX_VERTICES / 4,
                    "ParticleGraphBatch.MAX_PARTICLES matches exact GeometryPass quad limit (16,383)");
            verifyEyeBasisFastPathParity(writerCtor);
        }
    }

    private static void verifyEyeBasisFastPathParity(Constructor<GeometryPass.Writer> writerCtor) throws Exception {
        ByteBuffer refOut = BufferUtils.createByteBuffer(4 * VERTEX_STRIDE);
        ByteBuffer fastOut = BufferUtils.createByteBuffer(4 * VERTEX_STRIDE);
        GeometryPass.Writer refW = writerCtor.newInstance(new Matrix4f(), refOut);
        GeometryPass.Writer fastW = writerCtor.newInstance(new Matrix4f(), fastOut);

        Matrix4f viewPose = new Matrix4f().rotationXYZ(0.37f, -0.81f, 0.14f).translate(-0.25f, 0.1f, -0.4f);
        Quaternionf camRot = new Quaternionf().rotateYXZ(0.81f, -0.37f, 0f);
        Vector3f right = new Vector3f();
        Vector3f up = new Vector3f();
        com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream.extractCameraBasis(camRot, right, up);

        double camX = 120.5, camY = 74.25, camZ = -310.75;
        double wx = 124.2, wy = 75.8, wz = -316.1;
        float half = 0.18f, spin = 0.63f;
        float u0 = 0.125f, v0 = 0.25f, u1 = 0.375f, v1 = 0.5f;
        float r = 0.9f, g = 0.55f, b = 0.2f, a = 0.8f;

        float[] c12 = new float[12];
        com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream.expandBillboardCorners(
                right, up, (float) (wx - camX), (float) (wy - camY), (float) (wz - camZ), half, half, spin, c12);
        refW.vertex(viewPose, c12[0], c12[1], c12[2], u0, v1, r, g, b, a);
        refW.vertex(viewPose, c12[3], c12[4], c12[5], u0, v0, r, g, b, a);
        refW.vertex(viewPose, c12[6], c12[7], c12[8], u1, v0, r, g, b, a);
        refW.vertex(viewPose, c12[9], c12[10], c12[11], u1, v1, r, g, b, a);

        var eyeBasis = new com.example.akaishi.forbidden.visual.api.client.particle.ParticleGraphBatch.EyeBasis();
        eyeBasis.setupRaw(viewPose, camX, camY, camZ, right, up, null);
        eyeBasis.writeQuad(fastW, wx, wy, wz, half, half, spin, u0, v0, u1, v1, r, g, b, a);

        check(refOut.position() == 4 * VERTEX_STRIDE && fastOut.position() == 4 * VERTEX_STRIDE,
                "EyeBasis.writeQuad emits 4 complete 28-byte vertices");
        long refAddr = MemoryUtil.memAddress(refOut, 0);
        long fastAddr = MemoryUtil.memAddress(fastOut, 0);
        for (int v = 0; v < 4; v++) {
            long ra = refAddr + (long) v * VERTEX_STRIDE;
            long fa = fastAddr + (long) v * VERTEX_STRIDE;
            for (int axis = 0; axis < 3; axis++) {
                float rv = MemoryUtil.memGetFloat(ra + axis * 4L);
                float fv = MemoryUtil.memGetFloat(fa + axis * 4L);
                check(Math.abs(rv - fv) <= 1e-4f, "EyeBasis corner " + v + " axis " + axis + " matches reference");
            }
            check(MemoryUtil.memGetInt(ra + 12L) == MemoryUtil.memGetInt(fa + 12L),
                    "EyeBasis packed RGBA matches reference");
            check(MemoryUtil.memGetInt(ra + 24L) == MemoryUtil.memGetInt(fa + 24L),
                    "EyeBasis packed normal matches reference");
        }

        // Null-camera synthetic frame fallback (used when no world Camera is active, e.g. main-menu smoke test)
        ByteBuffer nullCamOut = BufferUtils.createByteBuffer(4 * VERTEX_STRIDE);
        GeometryPass.Writer nullCamW = writerCtor.newInstance(new Matrix4f(), nullCamOut);
        eyeBasis.setup(new Matrix4f(), null, null);
        eyeBasis.writeQuad(nullCamW, 0.0, 0.0, -2.0, 0.25f, 0.25f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f);
        check(nullCamOut.position() == 4 * VERTEX_STRIDE,
                "EyeBasis.setup with null camera falls back cleanly without NPE and emits 4 finite vertices");
    }

    private static void writeTransformedVertexOffHeap(long addr, Matrix4f pose,
                                                      float x, float y, float z, float u, float v, int argb,
                                                      float nx, float ny, float nz,
                                                      Vector3f outPos, Vector3f outNorm) {
        pose.transformPosition(x, y, z, outPos);
        if (!outPos.isFinite() || !Float.isFinite(u) || !Float.isFinite(v)) {
            throw new IllegalArgumentException("Geometry vertex must be finite");
        }
        pose.transformDirection(nx, ny, nz, outNorm);
        float lenSq = outNorm.lengthSquared();
        if (Float.isFinite(lenSq) && lenSq > 1.0e-12f) {
            outNorm.mul((float) (1.0 / Math.sqrt(lenSq)));
        } else {
            outNorm.set(0f, 0f, 1f);
        }
        writePretransformedEyeVertexOffHeap(addr, outPos.x, outPos.y, outPos.z, u, v, argb,
                outNorm.x, outNorm.y, outNorm.z);
    }

    private static void writePretransformedEyeVertexOffHeap(long addr,
                                                            float px, float py, float pz,
                                                            float u, float v, int argb,
                                                            float enx, float eny, float enz) {
        MemoryUtil.memPutFloat(addr, px);
        MemoryUtil.memPutFloat(addr + 4L, py);
        MemoryUtil.memPutFloat(addr + 8L, pz);
        MemoryUtil.memPutInt(addr + 12L, packRgbaNativeOrder(argb));
        MemoryUtil.memPutFloat(addr + 16L, u);
        MemoryUtil.memPutFloat(addr + 20L, v);
        MemoryUtil.memPutInt(addr + 24L, packNormalNativeOrder(
                clampSignedNormalByte(enx), clampSignedNormalByte(eny), clampSignedNormalByte(enz)));
    }

    private static int packRgbaNativeOrder(int argb) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int a = (argb >>> 24) & 0xFF;
        return LITTLE_ENDIAN
                ? (r | (g << 8) | (b << 16) | (a << 24))
                : ((r << 24) | (g << 16) | (b << 8) | a);
    }

    private static int packNormalNativeOrder(byte nx, byte ny, byte nz) {
        int x = nx & 0xFF;
        int y = ny & 0xFF;
        int z = nz & 0xFF;
        return LITTLE_ENDIAN
                ? (x | (y << 8) | (z << 16))
                : ((x << 24) | (y << 16) | (z << 8));
    }

    private static int clampColorByte(float channel) {
        if (!Float.isFinite(channel) || channel <= 0f) return 0;
        if (channel >= 1f) return 255;
        return (int) (channel * 255f + 0.5f);
    }

    private static byte clampSignedNormalByte(float channel) {
        if (!Float.isFinite(channel)) return 0;
        if (channel <= -1f) return -127;
        if (channel >= 1f) return 127;
        return (byte) Math.round(channel * 127f);
    }

    private static int truncateToCompleteQuads(int vertexCount) {
        return vertexCount <= 0 ? 0 : (vertexCount & ~3);
    }

    // =========================================================================
    // Gate A.2: Zero-Allocation Translucent Quad Sort Equivalence
    // =========================================================================

    private static void verifyZeroAllocTranslucentQuadSortParity() throws Exception {
        Class<?> streamClass = Class.forName("com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryStream");
        Constructor<?> streamCtor = streamClass.getDeclaredConstructor();
        streamCtor.setAccessible(true);
        Method beginMethod = streamClass.getDeclaredMethod("begin");
        beginMethod.setAccessible(true);
        Method endMethod = streamClass.getDeclaredMethod("end");
        endMethod.setAccessible(true);
        Method sortQuadsMethod = streamClass.getDeclaredMethod("sortQuads");
        sortQuadsMethod.setAccessible(true);

        ZeroAllocQuadSorter referenceSorter = new ZeroAllocQuadSorter(MAX_QUADS_PER_BATCH);
        ByteBuffer refBuf = BufferUtils.createByteBuffer(GeometryPass.MAX_VERTICES * VERTEX_STRIDE);

        try (AutoCloseable stream = (AutoCloseable) streamCtor.newInstance()) {
            // 1) Empty and single-quad no-op checks
            ByteBuffer sBuf = (ByteBuffer) beginMethod.invoke(stream);
            sortQuadsMethod.invoke(stream);
            check(sBuf.position() == 0, "Empty sortQuads preserves zero position");
            writeTaggedQuad(sBuf, 0, 1f, 2f, -5f, 77);
            sortQuadsMethod.invoke(stream);
            check(readQuadTag(sBuf, 0) == 77, "Single-quad sortQuads preserves payload");
            endMethod.invoke(stream);

            // 2) Coplanar / equal-distance ties (128 quads at identical radius -> must preserve stable submission order)
            sBuf = (ByteBuffer) beginMethod.invoke(stream);
            refBuf.clear();
            for (int i = 0; i < 128; i++) {
                double angle = (i * 2.0 * Math.PI) / 128.0;
                float cx = (float) (Math.cos(angle) * 10.0);
                float cy = (float) (Math.sin(angle) * 10.0);
                float cz = -12.0f;
                // Quantize to identical distance squared by placing axis-aligned pairs or exact symmetric centers
                if ((i & 3) == 0) { cx = 8f; cy = 6f; }
                else if ((i & 3) == 1) { cx = -8f; cy = 6f; }
                else if ((i & 3) == 2) { cx = 6f; cy = -8f; }
                else { cx = -6f; cy = -8f; }
                writeTaggedQuad(sBuf, i, cx, cy, cz, 1000 + i);
                writeTaggedQuad(refBuf, i, cx, cy, cz, 1000 + i);
            }
            sortQuadsMethod.invoke(stream);
            referenceSorter.sortInPlace(refBuf);
            assertBuffersEqual(refBuf, sBuf, 128 * QUAD_STRIDE, "Coplanar tie-breaking stability");
            for (int i = 0; i < 128; i++) {
                check(readQuadTag(sBuf, i) == 1000 + i, "Stable order preserved for equal-depth quad " + i);
            }
            endMethod.invoke(stream);

            // 3) Randomized depths (1,024 quads) + Mojang VertexSorting.DISTANCE_TO_ORIGIN cross-check
            Random rng = new Random(0x9E3779B97F4A7C15L);
            verifyRandomQuadBatch(stream, beginMethod, endMethod, sortQuadsMethod, referenceSorter, refBuf, rng, 1_024, true);

            // 4) Full single-batch capacity stress: 16,383 quads (65,532 vertices = 1,834,896 bytes)
            verifyRandomQuadBatch(stream, beginMethod, endMethod, sortQuadsMethod, referenceSorter, refBuf, rng, MAX_QUADS_PER_BATCH, false);
        }
    }

    private static void verifyRandomQuadBatch(Object stream, Method beginMethod, Method endMethod, Method sortQuadsMethod,
                                              ZeroAllocQuadSorter referenceSorter, ByteBuffer refBuf,
                                              Random rng, int quadCount, boolean crossCheckMojangSorting) throws Exception {
        ByteBuffer sBuf = (ByteBuffer) beginMethod.invoke(stream);
        refBuf.clear();
        Vector3f[] mojangCenters = crossCheckMojangSorting ? new Vector3f[quadCount] : null;
        try {
            for (int i = 0; i < quadCount; i++) {
                float cx = (rng.nextFloat() - 0.5f) * 120f;
                float cy = (rng.nextFloat() - 0.5f) * 80f;
                float cz = (rng.nextFloat() - 0.5f) * 120f;
                writeTaggedQuad(sBuf, i, cx, cy, cz, i);
                writeTaggedQuad(refBuf, i, cx, cy, cz, i);
                if (mojangCenters != null) {
                    int base = i * QUAD_STRIDE;
                    mojangCenters[i] = new Vector3f(
                            (refBuf.getFloat(base) + refBuf.getFloat(base + 2 * VERTEX_STRIDE)) * 0.5f,
                            (refBuf.getFloat(base + 4) + refBuf.getFloat(base + 2 * VERTEX_STRIDE + 4)) * 0.5f,
                            (refBuf.getFloat(base + 8) + refBuf.getFloat(base + 2 * VERTEX_STRIDE + 8)) * 0.5f);
                }
            }
            sortQuadsMethod.invoke(stream);
            int[] zeroAllocOrder = referenceSorter.sortInPlace(refBuf);
            if (mojangCenters != null) {
                int[] mojangOrder = VertexSorting.DISTANCE_TO_ORIGIN.sort(mojangCenters);
                check(Arrays.equals(mojangOrder, zeroAllocOrder),
                        "Zero-alloc sort order matches Mojang VertexSorting.DISTANCE_TO_ORIGIN");
            }
            assertBuffersEqual(refBuf, sBuf, quadCount * QUAD_STRIDE, "Sorted quad stream (" + quadCount + " quads)");

            // Verify monotonic descending midpoint distance squared and complete tag permutation
            boolean[] seen = new boolean[quadCount];
            float prevDistSq = Float.POSITIVE_INFINITY;
            for (int i = 0; i < quadCount; i++) {
                int base = i * QUAD_STRIDE;
                float mx = (sBuf.getFloat(base) + sBuf.getFloat(base + 2 * VERTEX_STRIDE)) * 0.5f;
                float my = (sBuf.getFloat(base + 4) + sBuf.getFloat(base + 2 * VERTEX_STRIDE + 4)) * 0.5f;
                float mz = (sBuf.getFloat(base + 8) + sBuf.getFloat(base + 2 * VERTEX_STRIDE + 8)) * 0.5f;
                float dx = 0.0f - mx;
                float dy = 0.0f - my;
                float dz = 0.0f - mz;
                float distSq = org.joml.Math.fma(dx, dx, org.joml.Math.fma(dy, dy, dz * dz));
                check(distSq <= prevDistSq, "Non-increasing distance squared at sorted quad " + i);
                prevDistSq = distSq;
                int tag = readQuadTag(sBuf, i);
                check(tag >= 0 && tag < quadCount && !seen[tag], "Unique intact quad tag after permutation: " + tag);
                seen[tag] = true;
            }
        } finally {
            endMethod.invoke(stream);
        }
    }

    private static void writeTaggedQuad(ByteBuffer buf, int quadIndex, float cx, float cy, float cz, int tag) {
        // Encode unique 24-bit quad tag in RGB + distinct per-corner alpha/UV/normal so any byte shift is caught
        float half = 0.35f;
        float[][] offsets = {{-half, -half, -0.05f}, {half, -half, 0.02f}, {half, half, 0.05f}, {-half, half, -0.02f}};
        for (int corner = 0; corner < 4; corner++) {
            buf.putFloat(cx + offsets[corner][0]);
            buf.putFloat(cy + offsets[corner][1]);
            buf.putFloat(cz + offsets[corner][2]);
            buf.put((byte) ((tag >>> 16) & 0xFF));
            buf.put((byte) ((tag >>> 8) & 0xFF));
            buf.put((byte) (tag & 0xFF));
            buf.put((byte) (0xC0 + corner));
            buf.putFloat(corner * 0.25f + (quadIndex & 7) * 0.01f);
            buf.putFloat(1f - corner * 0.25f);
            buf.put((byte) (corner * 17 - 25));
            buf.put((byte) (40 - corner * 13));
            buf.put((byte) 99);
            buf.put((byte) 0);
        }
    }

    private static int readQuadTag(ByteBuffer buf, int quadIndex) {
        int base = quadIndex * QUAD_STRIDE;
        int r = buf.get(base + 12) & 0xFF;
        int g = buf.get(base + 13) & 0xFF;
        int b = buf.get(base + 14) & 0xFF;
        int tag = (r << 16) | (g << 8) | b;
        for (int corner = 0; corner < 4; corner++) {
            int off = base + corner * VERTEX_STRIDE;
            int cr = buf.get(off + 12) & 0xFF;
            int cg = buf.get(off + 13) & 0xFF;
            int cb = buf.get(off + 14) & 0xFF;
            int ca = buf.get(off + 15) & 0xFF;
            if (((cr << 16) | (cg << 8) | cb) != tag || ca != (0xC0 + corner) || buf.get(off + 27) != 0) {
                throw new AssertionError("Corrupted vertex corner " + corner + " in sorted quad " + quadIndex);
            }
        }
        return tag;
    }

    private static void assertBuffersEqual(ByteBuffer expected, ByteBuffer actual, int byteLength, String label) {
        for (int i = 0; i < byteLength; i++) {
            if (expected.get(i) != actual.get(i)) {
                throw new AssertionError(label + " byte mismatch at " + i
                        + " (quad " + (i / QUAD_STRIDE) + ", byte +" + (i % QUAD_STRIDE) + ")");
            }
        }
    }

    /** Reference zero-allocation primitive quad sorter (preallocated arrays, zero per-frame heap objects). */
    private static final class ZeroAllocQuadSorter {
        private final float[] distSq;
        private final int[] order;
        private final int[] scratch;
        private final byte[] quadScratch = new byte[QUAD_STRIDE];

        ZeroAllocQuadSorter(int maxQuads) {
            this.distSq = new float[maxQuads];
            this.order = new int[maxQuads];
            this.scratch = new int[maxQuads];
        }

        int[] sortInPlace(ByteBuffer data) {
            int count = data.position() / QUAD_STRIDE;
            if (count < 2) {
                return count == 1 ? new int[]{0} : new int[0];
            }
            for (int i = 0; i < count; i++) {
                int a = i * QUAD_STRIDE;
                int b = a + 2 * VERTEX_STRIDE;
                float mx = (data.getFloat(a) + data.getFloat(b)) * 0.5f;
                float my = (data.getFloat(a + 4) + data.getFloat(b + 4)) * 0.5f;
                float mz = (data.getFloat(a + 8) + data.getFloat(b + 8)) * 0.5f;
                float dx = 0.0f - mx;
                float dy = 0.0f - my;
                float dz = 0.0f - mz;
                distSq[i] = org.joml.Math.fma(dx, dx, org.joml.Math.fma(dy, dy, dz * dz));
                order[i] = i;
                scratch[i] = i;
            }
            IntArrays.mergeSort(order, 0, count, (a, b) -> Float.compare(distSq[b], distSq[a]), scratch);
            int[] snapshotOrder = Arrays.copyOf(order, count);
            for (int i = 0; i < count; i++) {
                if (order[i] == i) continue;
                data.get(i * QUAD_STRIDE, quadScratch);
                int dest = i;
                int steps = 0;
                while (order[dest] != i) {
                    if (++steps > count) {
                        throw new IllegalStateException("Corrupted quad sort permutation cycle at index " + i);
                    }
                    int source = order[dest];
                    data.put(dest * QUAD_STRIDE, data, source * QUAD_STRIDE, QUAD_STRIDE);
                    order[dest] = dest;
                    dest = source;
                }
                data.put(dest * QUAD_STRIDE, quadScratch);
                order[dest] = dest;
            }
            return snapshotOrder;
        }
    }

    // =========================================================================
    // Gate A.3: Ring-Buffer State Machine, 32B Instanced Layout & Billboard Math
    // =========================================================================

    private static void verifyRingSlotBatchingAndInstancedLayoutContract(List<String> activeHooks) throws Exception {
        // 1) Unsigned-short element buffer safety & primitive LCM contract
        check(GeometryPass.MAX_VERTICES == 65_532, "MAX_VERTICES == 65,532");
        check(GeometryPass.MAX_VERTICES < 0xFFFF, "MAX_VERTICES strictly below 0xFFFF primitive restart index");
        check(GeometryPass.MAX_VERTICES % 12 == 0, "MAX_VERTICES divisible by lcm(2, 3, 4) == 12");

        // 2) GeometryStream re-entrancy lock contract
        Class<?> streamClass = Class.forName("com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryStream");
        Constructor<?> streamCtor = streamClass.getDeclaredConstructor();
        streamCtor.setAccessible(true);
        Method beginMethod = streamClass.getDeclaredMethod("begin");
        beginMethod.setAccessible(true);
        Method endMethod = streamClass.getDeclaredMethod("end");
        endMethod.setAccessible(true);
        try (AutoCloseable stream = (AutoCloseable) streamCtor.newInstance()) {
            beginMethod.invoke(stream);
            expectException(IllegalStateException.class, () -> {
                try {
                    beginMethod.invoke(stream);
                } catch (java.lang.reflect.InvocationTargetException ite) {
                    if (ite.getCause() instanceof RuntimeException re) throw re;
                    throw new RuntimeException(ite.getCause());
                } catch (ReflectiveOperationException roe) {
                    throw new RuntimeException(roe);
                }
            }, "Nested GeometryStream.begin() must fail fast");
            endMethod.invoke(stream);
            // Must succeed cleanly after end()
            beginMethod.invoke(stream);
            endMethod.invoke(stream);
        }

        // 3) 3-slot ring rotation & >65,532 vertex multi-batch chunking state machine
        RingSlotStateMachine ring = new RingSlotStateMachine(3, GeometryPass.MAX_VERTICES);
        List<RingSlotStateMachine.DrawSlice> slices = ring.planQuads(40_000);
        check(slices.size() == 3, "40,000 quads split into 3 bounded batches");
        check(slices.get(0).slot() == 0 && slices.get(0).vertices() == 65_532, "Batch 0 uses slot 0 with 65,532 vertices");
        check(slices.get(1).slot() == 1 && slices.get(1).vertices() == 65_532, "Batch 1 uses slot 1 with 65,532 vertices");
        check(slices.get(2).slot() == 2 && slices.get(2).vertices() == (40_000 - 2 * MAX_QUADS_PER_BATCH) * 4,
                "Batch 2 uses slot 2 with remainder vertices");
        List<RingSlotStateMachine.DrawSlice> nextFrame = ring.planQuads(100);
        check(nextFrame.size() == 1 && nextFrame.get(0).slot() == 0 && nextFrame.get(0).vertices() == 400,
                "Ring slot wraps 2 -> 0 cleanly");
        int prevGen = ring.generation();
        ring.onResourceReload();
        check(ring.generation() == prevGen + 1 && ring.nextSlot() == 0, "Reload resets ring cursor and increments epoch");
        ring.close();
        expectException(IllegalStateException.class, () -> ring.planQuads(1), "Closed ring rejects submissions");

        // 4) 32-byte GL 3.3 instanced quad attribute layout packing & round-trip precision
        int instanceCount = 1_024;
        ByteBuffer instanceBuf = MemoryUtil.memAlloc(instanceCount * INSTANCE_STRIDE);
        try {
            long base = MemoryUtil.memAddress(instanceBuf);
            Random rng = new Random(0x243F6A8885A308D3L);
            for (int i = 0; i < instanceCount; i++) {
                float cx = (rng.nextFloat() - 0.5f) * 96f;
                float cy = (rng.nextFloat() - 0.5f) * 96f;
                float cz = -0.5f - rng.nextFloat() * 96f;
                float halfW = 0.02f + rng.nextFloat() * 1.5f;
                float halfH = 0.02f + rng.nextFloat() * 2.5f;
                float u0 = rng.nextFloat() * 0.875f;
                float v0 = rng.nextFloat() * 0.875f;
                float u1 = u0 + 0.015625f + rng.nextFloat() * 0.1f;
                float v1 = v0 + 0.015625f + rng.nextFloat() * 0.1f;
                int argb = rng.nextInt();
                float roll = (rng.nextFloat() - 0.5f) * 6.2831855f;

                long addr = base + (long) i * INSTANCE_STRIDE;
                packInstancedQuad32B(addr, cx, cy, cz, halfW, halfH, u0, v0, u1, v1, argb, roll);

                check(MemoryUtil.memGetFloat(addr) == cx
                                && MemoryUtil.memGetFloat(addr + 4L) == cy
                                && MemoryUtil.memGetFloat(addr + 8L) == cz,
                        "32B instance center exact IEEE-754 float3");
                float unpackedW = halfToFloat(MemoryUtil.memGetShort(addr + 12L));
                float unpackedH = halfToFloat(MemoryUtil.memGetShort(addr + 14L));
                check(Math.abs(unpackedW - halfW) <= Math.max(1e-3f, halfW * 1e-3f)
                                && Math.abs(unpackedH - halfH) <= Math.max(1e-3f, halfH * 1e-3f),
                        "32B instance FP16 extent precision");
                float uu0 = (MemoryUtil.memGetShort(addr + 16L) & 0xFFFF) / 65535.0f;
                float uv0 = (MemoryUtil.memGetShort(addr + 18L) & 0xFFFF) / 65535.0f;
                float uu1 = (MemoryUtil.memGetShort(addr + 20L) & 0xFFFF) / 65535.0f;
                float uv1 = (MemoryUtil.memGetShort(addr + 22L) & 0xFFFF) / 65535.0f;
                float uvTol = 1.0f / 65535.0f + 1e-6f;
                check(Math.abs(uu0 - u0) <= uvTol && Math.abs(uv0 - v0) <= uvTol
                                && Math.abs(uu1 - u1) <= uvTol && Math.abs(uv1 - v1) <= uvTol,
                        "32B instance unorm16x4 UV precision <= 1/65535");
                check(MemoryUtil.memGetInt(addr + 24L) == packRgbaNativeOrder(argb),
                        "32B instance RGBA8 exact color");
                float cosR = MemoryUtil.memGetShort(addr + 28L) / 32767.0f;
                float sinR = MemoryUtil.memGetShort(addr + 30L) / 32767.0f;
                check(Math.abs(cosR - (float) Math.cos(roll)) <= 1e-4f
                                && Math.abs(sinR - (float) Math.sin(roll)) <= 1e-4f,
                        "32B instance snorm16x2 (cosRoll, sinRoll) precision <= 1e-4");
            }
        } finally {
            MemoryUtil.memFree(instanceBuf);
        }

        // 5) Zero-alloc camera right/up basis scalar expansion parity vs Photon/Mote/GlowMote Quaternionf corners
        Random rng = new Random(0x13198A2E03707344L);
        Vector3f right = new Vector3f();
        Vector3f up = new Vector3f();
        for (int i = 0; i < 512; i++) {
            Quaternionf camRot = new Quaternionf()
                    .rotateY((rng.nextFloat() - 0.5f) * 6.2831855f)
                    .rotateX((rng.nextFloat() - 0.5f) * 3.1f)
                    .rotateZ((rng.nextFloat() - 0.5f) * 0.5f);
            float cx = (rng.nextFloat() - 0.5f) * 40f;
            float cy = (rng.nextFloat() - 0.5f) * 40f;
            float cz = (rng.nextFloat() - 0.5f) * 40f;
            float half = 0.025f + rng.nextFloat() * 1.4f;
            float spin = (i % 4 == 0) ? 0f : (rng.nextFloat() - 0.5f) * 6.2831855f;

            // Legacy particle path (4 Vector3f allocations + 2N quaternion multiplies)
            Vector3f[] legacy = {
                    new Vector3f(-half, -half, 0f),
                    new Vector3f(-half, half, 0f),
                    new Vector3f(half, half, 0f),
                    new Vector3f(half, -half, 0f)
            };
            if (spin != 0f) {
                for (Vector3f c : legacy) c.rotateZ(spin);
            }
            for (Vector3f c : legacy) c.rotate(camRot).add(cx, cy, cz);

            // Accelerated basis-vector scalar path (extract camera right/up once per frame, scalar FMA per particle)
            camRot.transform(1f, 0f, 0f, right);
            camRot.transform(0f, 1f, 0f, up);
            float sin = spin == 0f ? 0f : org.joml.Math.sin(spin);
            float cos = spin == 0f ? 1f : org.joml.Math.cosFromSin(sin, spin);
            // Rotated local X and Y axes scaled by half
            float axX = (right.x * cos + up.x * sin) * half;
            float axY = (right.y * cos + up.y * sin) * half;
            float axZ = (right.z * cos + up.z * sin) * half;
            float ayX = (up.x * cos - right.x * sin) * half;
            float ayY = (up.y * cos - right.y * sin) * half;
            float ayZ = (up.z * cos - right.z * sin) * half;

            float[][] fast = {
                    {cx - axX - ayX, cy - axY - ayY, cz - axZ - ayZ},
                    {cx - axX + ayX, cy - axY + ayY, cz - axZ + ayZ},
                    {cx + axX + ayX, cy + axY + ayY, cz + axZ + ayZ},
                    {cx + axX - ayX, cy + axY - ayY, cz + axZ - ayZ}
            };
            for (int c = 0; c < 4; c++) {
                float dx = Math.abs(legacy[c].x - fast[c][0]);
                float dy = Math.abs(legacy[c].y - fast[c][1]);
                float dz = Math.abs(legacy[c].z - fast[c][2]);
                if (dx > 1.0e-5f || dy > 1.0e-5f || dz > 1.0e-5f) {
                    throw new AssertionError("Camera basis scalar billboard mismatch at corner " + c
                            + ": delta=(" + dx + ", " + dy + ", " + dz + ")");
                }
            }
        }

        // Verify IEEE-754 binary16 edge cases (signed zeros, subnormals, max finite 65504, overflow -> Inf, NaN)
        check(Float.floatToRawIntBits(halfToFloat(floatToHalf(0.0f))) == 0x00000000, "FP16 +0.0 exact");
        check(Float.floatToRawIntBits(halfToFloat(floatToHalf(-0.0f))) == 0x80000000, "FP16 -0.0 exact");
        check(halfToFloat(floatToHalf(1.0f)) == 1.0f && halfToFloat(floatToHalf(-2.5f)) == -2.5f, "FP16 normal exact");
        check(halfToFloat(floatToHalf(65504.0f)) == 65504.0f, "FP16 max finite 65504.0 exact");
        check(Float.isInfinite(halfToFloat(floatToHalf(65520.0f))), "FP16 round-to-even overflow -> Infinity");
        check(halfToFloat((short) 0x0001) == Math.scalb(1.0f, -24)
                && floatToHalf(Math.scalb(1.0f, -24)) == (short) 0x0001, "FP16 min positive subnormal 2^-24");
        check(Float.isNaN(halfToFloat(floatToHalf(Float.NaN))), "FP16 NaN round-trip");

        probeOptionalClass("com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream",
                "InstancedQuadStream", activeHooks);
        verifyLiveInstancedQuadStreamParity();
    }

    private static void verifyLiveInstancedQuadStreamParity() {
        check(Float.floatToRawIntBits(com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream.halfToFloat(
                com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream.floatToHalf(-0.0f))) == 0x80000000,
                "Live InstancedQuadStream FP16 -0.0 exact");
        check(com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream.halfToFloat(
                com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream.floatToHalf(65504.0f)) == 65504.0f,
                "Live InstancedQuadStream FP16 max finite exact");
        check(Float.isInfinite(com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream.halfToFloat(
                com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream.floatToHalf(65520.0f))),
                "Live InstancedQuadStream FP16 overflow -> Inf");

        try (var stream = new com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream()) {
            stream.begin();
            Random rng = new Random(0xC0DEC0DE_20261227L);
            int n = 128;
            ByteBuffer expected = MemoryUtil.memAlloc(n * 32);
            try {
                long expBase = MemoryUtil.memAddress(expected);
                for (int i = 0; i < n; i++) {
                    float cx = (rng.nextFloat() - 0.5f) * 60f;
                    float cy = (rng.nextFloat() - 0.5f) * 60f;
                    float cz = (rng.nextFloat() - 0.5f) * 60f;
                    float hw = 0.05f + rng.nextFloat() * 4.0f;
                    float hh = 0.05f + rng.nextFloat() * 4.0f;
                    float u0 = rng.nextFloat() * 0.5f;
                    float v0 = rng.nextFloat() * 0.5f;
                    float u1 = u0 + 0.1f + rng.nextFloat() * 0.4f;
                    float v1 = v0 + 0.1f + rng.nextFloat() * 0.4f;
                    int argb = rng.nextInt();
                    float roll = (i % 5 == 0) ? 0f : (rng.nextFloat() - 0.5f) * 6.2831855f;
                    check(stream.push(cx, cy, cz, hw, hh, u0, v0, u1, v1, argb, roll),
                            "InstancedQuadStream.push accepts finite quad");
                    packInstancedQuad32B(expBase + (long) i * 32L, cx, cy, cz, hw, hh, u0, v0, u1, v1, argb, roll);
                }
                check(!stream.push(Float.NaN, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 1f, -1, 0f),
                        "InstancedQuadStream rejects NaN quad");
                check(stream.count() == n, "InstancedQuadStream count == " + n);
                ByteBuffer actual = stream.packedSliceForTest();
                check(actual.remaining() == n * 32, "InstancedQuadStream slice length == " + (n * 32));
                for (int i = 0; i < n; i++) {
                    int off = i * 32;
                    for (int b = 0; b < 28; b++) {
                        if (expected.get(off + b) != actual.get(off + b)) {
                            throw new AssertionError("InstancedQuadStream byte mismatch at instance " + i + " offset " + b);
                        }
                    }
                    // snorm16 cos/sin may differ by at most 1 LSB between Math.cos/sin and JOML cosFromSin/sin
                    int dCos = Math.abs(expected.getShort(off + 28) - actual.getShort(off + 28));
                    int dSin = Math.abs(expected.getShort(off + 30) - actual.getShort(off + 30));
                    check(dCos <= 1 && dSin <= 1, "InstancedQuadStream snorm16 roll within 1 LSB");
                }
            } finally {
                MemoryUtil.memFree(expected);
            }
            stream.end();

            // Verify live camera-basis billboard expansion parity
            Quaternionf camRot = new Quaternionf().rotateY(1.1f).rotateX(-0.45f).rotateZ(0.12f);
            Vector3f right = new Vector3f();
            Vector3f up = new Vector3f();
            com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream.extractCameraBasis(camRot, right, up);
            float[] corners = new float[12];
            com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream.expandBillboardCorners(
                    right, up, 3.5f, -1.2f, 7.8f, 0.75f, 0.5f, 0.85f, corners);
            Vector3f[] ref = {
                    new Vector3f(-0.75f, -0.5f, 0f), new Vector3f(-0.75f, 0.5f, 0f),
                    new Vector3f(0.75f, 0.5f, 0f), new Vector3f(0.75f, -0.5f, 0f)
            };
            for (int c = 0; c < 4; c++) {
                ref[c].rotateZ(0.85f).rotate(camRot).add(3.5f, -1.2f, 7.8f);
                check(Math.abs(ref[c].x - corners[c * 3]) <= 1e-5f
                                && Math.abs(ref[c].y - corners[c * 3 + 1]) <= 1e-5f
                                && Math.abs(ref[c].z - corners[c * 3 + 2]) <= 1e-5f,
                        "Live InstancedQuadStream.expandBillboardCorners parity corner " + c);
            }
        }
    }

    private static void packInstancedQuad32B(long addr,
                                             float cx, float cy, float cz,
                                             float halfW, float halfH,
                                             float u0, float v0, float u1, float v1,
                                             int argb, float roll) {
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
        MemoryUtil.memPutShort(addr + 28L, quantizeSnorm16((float) Math.cos(roll)));
        MemoryUtil.memPutShort(addr + 30L, quantizeSnorm16((float) Math.sin(roll)));
    }

    private static short quantizeUnorm16(float value) {
        float clamped = Math.max(0f, Math.min(1f, value));
        return (short) Math.round(clamped * 65535.0f);
    }

    private static short quantizeSnorm16(float value) {
        float clamped = Math.max(-1f, Math.min(1f, value));
        return (short) Math.round(clamped * 32767.0f);
    }

    /** Java 17 IEEE-754 binary16 round-to-nearest-even encoder (matches GL_HALF_FLOAT). */
    private static short floatToHalf(float value) {
        int bits = Float.floatToRawIntBits(value);
        int sign = (bits >>> 16) & 0x8000;
        int abs = bits & 0x7FFFFFFF;
        if (abs > 0x7F800000) {
            return (short) (sign | 0x7E00 | ((abs >>> 13) & 0x03FF));
        }
        if (abs >= 0x47800000) {
            return (short) (sign | 0x7C00);
        }
        if (abs < 0x33000000) {
            return (short) sign;
        }
        if (abs < 0x38800000) {
            int shift = 126 - (abs >>> 23);
            int fullMant = (abs & 0x007FFFFF) | 0x00800000;
            int mant16 = fullMant >>> shift;
            int rem = fullMant & ((1 << shift) - 1);
            int halfBit = 1 << (shift - 1);
            if (rem > halfBit || (rem == halfBit && (mant16 & 1) != 0)) {
                mant16++;
            }
            return (short) (sign | mant16);
        }
        int rounded = ((abs - 0x38000000) >>> 13);
        int rem = abs & 0x1FFF;
        if (rem > 0x1000 || (rem == 0x1000 && (rounded & 1) != 0)) {
            rounded++;
        }
        return (short) (sign | rounded);
    }

    /** Java 17 IEEE-754 binary16 decoder (matches GL_HALF_FLOAT). */
    private static float halfToFloat(short half) {
        int h = half & 0xFFFF;
        int sign = (h & 0x8000) << 16;
        int exp = (h >>> 10) & 0x1F;
        int mant = h & 0x03FF;
        if (exp == 0) {
            if (mant == 0) {
                return Float.intBitsToFloat(sign);
            }
            int shift = Integer.numberOfLeadingZeros(mant) - 21;
            int normMant = (mant << shift) & 0x03FF;
            return Float.intBitsToFloat(sign | ((113 - shift) << 23) | (normMant << 13));
        }
        if (exp == 31) {
            return Float.intBitsToFloat(sign | (mant == 0 ? 0x7F800000 : (0x7FC00000 | (mant << 13))));
        }
        return Float.intBitsToFloat(sign | ((exp + 112) << 23) | (mant << 13));
    }

    private static final class RingSlotStateMachine {
        record DrawSlice(int slot, int firstQuad, int vertices) { }

        private final int slotCount;
        private final int maxQuadsPerSlice;
        private int cursor;
        private int generation = 1;
        private boolean closed;

        RingSlotStateMachine(int slotCount, int maxVerticesPerSlice) {
            this.slotCount = slotCount;
            this.maxQuadsPerSlice = maxVerticesPerSlice / 4;
        }

        List<DrawSlice> planQuads(int totalQuads) {
            if (closed) throw new IllegalStateException("Ring buffer is closed");
            if (totalQuads <= 0) return List.of();
            List<DrawSlice> out = new ArrayList<>();
            int offset = 0;
            while (offset < totalQuads) {
                int batchQuads = Math.min(maxQuadsPerSlice, totalQuads - offset);
                int slot = cursor;
                cursor = (cursor + 1) % slotCount;
                out.add(new DrawSlice(slot, offset, batchQuads * 4));
                offset += batchQuads;
            }
            return out;
        }

        void onResourceReload() {
            cursor = 0;
            generation++;
        }

        void close() {
            closed = true;
            cursor = 0;
        }

        int nextSlot() { return cursor; }
        int generation() { return generation; }
    }

    // =========================================================================
    // Gate A.4: Conservative Frustum Sphere & Beam-Capsule Culling
    // =========================================================================

    private static void verifyFrustumSphereAndCapsuleConservativeness(List<String> activeHooks) {
        // Null frustum (legacy PostCompositeLayer.Frame callback) must unconditionally remain visible
        check(isSphereVisibleConservative(null, 100.0, 64.0, -200.0, 1.5, 2.0),
                "Null frustum conservatively admits spheres");
        check(isCapsuleVisibleConservative(null, -500.0, 64.0, -500.0, -400.0, 64.0, -400.0, 1.0, 2.0),
                "Null frustum conservatively admits capsules");

        Random rng = new Random(0xA4093822299F31D0L);
        Matrix4f modelView = new Matrix4f();
        Matrix4f projection = new Matrix4f();
        Matrix4f clipMatrix = new Matrix4f();
        Vector4f clip = new Vector4f();

        int culledBehindSpheres = 0;
        int culledBehindCapsules = 0;

        for (int poseIdx = 0; poseIdx < 120; poseIdx++) {
            double camX = (rng.nextDouble() - 0.5) * 2048.0;
            double camY = -192.0 + rng.nextDouble() * 440.0; // spans Ember Y=-248..248
            double camZ = (rng.nextDouble() - 0.5) * 2048.0;
            float yawRad = (rng.nextFloat() - 0.5f) * 6.2831855f;
            float pitchRad = (rng.nextFloat() - 0.5f) * 2.8f;
            float rollRad = (rng.nextFloat() - 0.5f) * 0.35f;
            float fovRad = (float) Math.toRadians(35.0 + rng.nextDouble() * 75.0);
            float aspect = 1.0f + rng.nextFloat() * 1.4f;
            float zNear = 0.05f;
            float zFar = 256.0f;

            modelView.identity().rotateZ(rollRad).rotateX(pitchRad).rotateY(yawRad);
            projection.identity().perspective(fovRad, aspect, zNear, zFar);
            projection.mul(modelView, clipMatrix);

            Frustum frustum = new Frustum(modelView, projection);
            frustum.prepare(camX, camY, camZ);

            // Compute camera forward vector in world space (eye -Z mapped by transpose of pure rotation modelView)
            Vector3f forward = modelView.transpose(new Matrix4f()).transformDirection(0f, 0f, -1f, new Vector3f()).normalize();
            Vector3f right = modelView.transpose(new Matrix4f()).transformDirection(1f, 0f, 0f, new Vector3f()).normalize();

            // 1) Deterministic behind-camera cull verification
            double behindX = camX - forward.x * 28.0;
            double behindY = camY - forward.y * 28.0;
            double behindZ = camZ - forward.z * 28.0;
            if (!isSphereVisibleConservative(frustum, behindX, behindY, behindZ, 2.0, 2.0)) {
                culledBehindSpheres++;
            }
            if (!isCapsuleVisibleConservative(frustum,
                    behindX - right.x * 8.0, behindY - right.y * 8.0, behindZ - right.z * 8.0,
                    behindX + right.x * 8.0, behindY + right.y * 8.0, behindZ + right.z * 8.0,
                    1.5, 2.0)) {
                culledBehindCapsules++;
            }

            // 2) Cross-screen long beam: both endpoints far outside left/right FOV, midpoint directly in front of camera
            double midX = camX + forward.x * 18.0;
            double midY = camY + forward.y * 18.0;
            double midZ = camZ + forward.z * 18.0;
            double beamStartX = midX - right.x * 95.0, beamStartY = midY - right.y * 95.0, beamStartZ = midZ - right.z * 95.0;
            double beamEndX = midX + right.x * 95.0, beamEndY = midY + right.y * 95.0, beamEndZ = midZ + right.z * 95.0;
            check(isCapsuleVisibleConservative(frustum,
                            beamStartX, beamStartY, beamStartZ,
                            beamEndX, beamEndY, beamEndZ, 0.4, 2.0),
                    "Cross-screen beam with off-screen endpoints must NEVER be false-negatively culled");

            // 3) Randomized spheres around camera: zero false negatives against 27-point clip-space oracle
            for (int s = 0; s < 8; s++) {
                double sx = camX + (rng.nextDouble() - 0.5) * 160.0;
                double sy = camY + (rng.nextDouble() - 0.5) * 120.0;
                double sz = camZ + (rng.nextDouble() - 0.5) * 160.0;
                double radius = 0.25 + rng.nextDouble() * 6.0;
                double margin = 2.0;
                boolean oracleVisible = sphereIntersectsClipOracle(clipMatrix, camX, camY, camZ, sx, sy, sz, radius, clip);
                boolean cullerVisible = isSphereVisibleConservative(frustum, sx, sy, sz, radius, margin);
                if (oracleVisible && !cullerVisible) {
                    throw new AssertionError("False-negative sphere cull at pose " + poseIdx);
                }
            }

            // 4) Randomized beam capsules: zero false negatives against 65-sample segment clip-space oracle
            for (int c = 0; c < 6; c++) {
                double ax = camX + (rng.nextDouble() - 0.5) * 180.0;
                double ay = camY + (rng.nextDouble() - 0.5) * 120.0;
                double az = camZ + (rng.nextDouble() - 0.5) * 180.0;
                double bx = ax + (rng.nextDouble() - 0.5) * 90.0;
                double by = ay + (rng.nextDouble() - 0.5) * 60.0;
                double bz = az + (rng.nextDouble() - 0.5) * 90.0;
                double radius = 0.2 + rng.nextDouble() * 3.0;
                boolean oracleVisible = capsuleIntersectsClipOracle(clipMatrix, camX, camY, camZ,
                        ax, ay, az, bx, by, bz, radius, clip);
                boolean cullerVisible = isCapsuleVisibleConservative(frustum, ax, ay, az, bx, by, bz, radius, 2.0);
                if (oracleVisible && !cullerVisible) {
                    throw new AssertionError("False-negative capsule cull at pose " + poseIdx);
                }
            }
        }

        check(culledBehindSpheres == 120 && culledBehindCapsules == 120,
                "All 120 behind-camera spheres and capsules were reliably culled");
        probeOptionalClass("com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling",
                "VisualCulling", activeHooks);
        verifyLiveVisualCulling();
    }

    private static void verifyLiveVisualCulling() {
        check(com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling
                        .isSphereVisible((Frustum) null, 100, 64, -200, 1.5, 2.0),
                "Live VisualCulling null frustum admits sphere");
        check(com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling
                        .isCapsuleVisible((Frustum) null, 0, 0, 0, 10, 10, 10, 1.0, 2.0),
                "Live VisualCulling null frustum admits capsule");
        Matrix4f mv = new Matrix4f();
        Matrix4f proj = new Matrix4f().perspective((float) Math.toRadians(70.0), 16f / 9f, 0.05f, 256.0f);
        Frustum frustum = new Frustum(mv, proj);
        frustum.prepare(0.0, 64.0, 0.0);
        // Camera looks along -Z: behind camera is +Z, in front is -Z
        check(!com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling
                        .isSphereVisible(frustum, 0.0, 64.0, 24.0, 2.0, 2.0),
                "Live VisualCulling culls behind-camera sphere");
        check(com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling
                        .isSphereVisible(frustum, 0.0, 64.0, -18.0, 1.0, 1.0),
                "Live VisualCulling keeps in-front sphere");
        check(com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling
                        .isCapsuleVisible(frustum, -90.0, 64.0, -18.0, 90.0, 64.0, -18.0, 0.5, 2.0),
                "Live VisualCulling preserves cross-screen long beam");
        check(!com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling
                        .isCapsuleVisible(frustum, -10.0, 64.0, 30.0, 10.0, 64.0, 30.0, 1.0, 2.0),
                "Live VisualCulling culls behind-camera beam");
        check(com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling
                        .isSphereVisible(frustum, Double.NaN, 64.0, 30.0, 1.0, 1.0),
                "Live VisualCulling conservatively admits non-finite coordinates");
        check(com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling
                        .isBoxVisible(frustum, -2.0, 62.0, -20.0, 2.0, 66.0, -16.0, 0.5),
                "Live VisualCulling keeps visible AABB");
    }

    private static boolean isSphereVisibleConservative(Frustum frustum,
                                                       double x, double y, double z,
                                                       double radius, double glowMargin) {
        if (frustum == null) return true;
        double pad = Math.max(0.0, radius) + Math.max(0.0, glowMargin);
        return frustum.isVisible(new AABB(x - pad, y - pad, z - pad, x + pad, y + pad, z + pad));
    }

    private static boolean isCapsuleVisibleConservative(Frustum frustum,
                                                        double ax, double ay, double az,
                                                        double bx, double by, double bz,
                                                        double radius, double glowMargin) {
        if (frustum == null) return true;
        double pad = Math.max(0.0, radius) + Math.max(0.0, glowMargin);
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double lenSq = dx * dx + dy * dy + dz * dz;
        // Subdivide long diagonal capsules into up to 4 segments so empty AABB corners are culled tightly with 0 false negatives
        int segments = lenSq > 32.0 * 32.0 ? 4 : (lenSq > 12.0 * 12.0 ? 2 : 1);
        for (int i = 0; i < segments; i++) {
            double t0 = (double) i / segments;
            double t1 = (double) (i + 1) / segments;
            double x0 = ax + dx * t0, y0 = ay + dy * t0, z0 = az + dz * t0;
            double x1 = ax + dx * t1, y1 = ay + dy * t1, z1 = az + dz * t1;
            AABB segBox = new AABB(
                    Math.min(x0, x1) - pad, Math.min(y0, y1) - pad, Math.min(z0, z1) - pad,
                    Math.max(x0, x1) + pad, Math.max(y0, y1) + pad, Math.max(z0, z1) + pad);
            if (frustum.isVisible(segBox)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sphereIntersectsClipOracle(Matrix4f clipMatrix,
                                                      double camX, double camY, double camZ,
                                                      double sx, double sy, double sz, double r,
                                                      Vector4f scratch) {
        for (int ix = -1; ix <= 1; ix++) {
            for (int iy = -1; iy <= 1; iy++) {
                for (int iz = -1; iz <= 1; iz++) {
                    double len = Math.sqrt(ix * ix + iy * iy + iz * iz);
                    double scale = len == 0.0 ? 0.0 : (r / len);
                    float rx = (float) (sx + ix * scale - camX);
                    float ry = (float) (sy + iy * scale - camY);
                    float rz = (float) (sz + iz * scale - camZ);
                    if (pointInsideClipVolume(clipMatrix, rx, ry, rz, scratch)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean capsuleIntersectsClipOracle(Matrix4f clipMatrix,
                                                       double camX, double camY, double camZ,
                                                       double ax, double ay, double az,
                                                       double bx, double by, double bz, double r,
                                                       Vector4f scratch) {
        for (int step = 0; step <= 64; step++) {
            double t = step / 64.0;
            double px = ax + (bx - ax) * t;
            double py = ay + (by - ay) * t;
            double pz = az + (bz - az) * t;
            if (pointInsideClipVolume(clipMatrix, (float) (px - camX), (float) (py - camY), (float) (pz - camZ), scratch)) {
                return true;
            }
            if (step % 8 == 0 && sphereIntersectsClipOracle(clipMatrix, camX, camY, camZ, px, py, pz, r, scratch)) {
                return true;
            }
        }
        return false;
    }

    private static boolean pointInsideClipVolume(Matrix4f clipMatrix, float rx, float ry, float rz, Vector4f scratch) {
        scratch.set(rx, ry, rz, 1.0f).mul(clipMatrix);
        return scratch.w > 0f
                && scratch.x >= -scratch.w && scratch.x <= scratch.w
                && scratch.y >= -scratch.w && scratch.y <= scratch.w
                && scratch.z >= -scratch.w && scratch.z <= scratch.w;
    }

    // =========================================================================
    // Gate A.5: Shared Per-View Snapshot Lifecycle & Existing Visual Graph Gates
    // =========================================================================

    private static void verifySharedFrameSnapshotAndGraphLifecycles(Path engineProbeJson,
                                                                    List<String> activeHooks) throws Exception {
        // 1) Chain existing offline visual render-graph, 6-pass bloom topology, effect asset schema & budget checks
        VisualRenderGraphSelfTest.main(new String[0]);
        VisualBloomProbeGraphSelfTest.main(new String[0]);
        if (Files.isRegularFile(engineProbeJson)) {
            VisualEffectAssetProbeSelfTest.main(new String[]{engineProbeJson.toAbsolutePath().toString()});
        } else {
            throw new IllegalStateException("Missing engine_probe.json for Gate A check: " + engineProbeJson.toAbsolutePath());
        }
        check(ClientVisualBudget.contractCheck(), "ClientVisualBudget.contractCheck()");

        // 2) Per-view lazy shared depth/color snapshot deduplication & invalidation contract
        ViewSnapshotCoordinator coordinator = new ViewSnapshotCoordinator();
        coordinator.beginView(1, 10, 101, 102, 1920, 1080);
        check(coordinator.depthCopyCount() == 0 && coordinator.colorCopyCount() == 0,
                "Idle view performs zero depth or color blits");

        // Three concurrent consumers in the same view (SoftIntersection, DepthTestedLayer, SceneOptics)
        int d1 = coordinator.acquireDepthSnapshot(101);
        int d2 = coordinator.acquireDepthSnapshot(101);
        int d3 = coordinator.acquireDepthSnapshot(101);
        int c1 = coordinator.acquireColorSnapshot(102);
        int c2 = coordinator.acquireColorSnapshot(102);
        check(d1 == d2 && d2 == d3 && coordinator.depthCopyCount() == 1,
                "3 depth consumers in one view share 1 physical depth copy");
        check(c1 == c2 && coordinator.colorCopyCount() == 1,
                "2 color consumers in one view share 1 physical color copy");

        // Feedback-loop guard: host attachment cannot equal private snapshot texture id
        expectException(IllegalStateException.class,
                () -> coordinator.acquireDepthSnapshot(d1),
                "Read/write feedback alias rejected");

        // Next view invalidates snapshot freshness (must re-blit fresh scene depth, reusing physical texture allocation)
        coordinator.beginView(2, 10, 101, 102, 1920, 1080);
        int dNext = coordinator.acquireDepthSnapshot(101);
        check(dNext == d1 && coordinator.depthCopyCount() == 2 && coordinator.allocationCount() == 2,
                "Next view re-copies depth once while reusing pooled texture target");

        // Viewport resize (1920x1080 -> 2560x1440) reallocates and disposes old targets cleanly
        coordinator.beginView(3, 10, 101, 102, 2560, 1440);
        int dResized = coordinator.acquireDepthSnapshot(101);
        check(dResized != d1 && coordinator.depthCopyCount() == 3 && coordinator.disposedCount() == 2,
                "Viewport resize disposes stale targets and allocates matching extent");

        // Host FBO switch (e.g. AFTER_WORLD -> AFTER_SHADER_COMPOSITE target swap within same frame dimensions)
        coordinator.beginView(4, 22, 201, 202, 2560, 1440);
        coordinator.acquireDepthSnapshot(201);
        check(coordinator.depthCopyCount() == 4, "Host FBO/attachment swap triggers fresh snapshot copy");

        // Resource reload flag invalidates immediately even before close
        coordinator.requestReload();
        coordinator.beginView(5, 22, 201, 202, 2560, 1440);
        int dReloaded = coordinator.acquireDepthSnapshot(201);
        check(dReloaded != dResized && coordinator.depthCopyCount() == 5,
                "Resource reload recreates snapshot targets on render thread");

        int disposedBeforeClose = coordinator.disposedCount();
        int liveBeforeClose = coordinator.liveTargets();
        check(liveBeforeClose > 0, "Live targets exist before close");
        coordinator.close();
        coordinator.close(); // idempotent second close
        check(coordinator.liveTargets() == 0 && coordinator.disposedCount() == disposedBeforeClose + liveBeforeClose,
                "Idempotent close disposes every live snapshot target exactly once");

        probeOptionalClass("com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool",
                "FrameSnapshotPool", activeHooks);
        verifyLiveFrameSnapshotPool();
    }

    private static void verifyLiveFrameSnapshotPool() {
        var backend = new com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool.Backend() {
            private int nextId = 8000;
            int deleted;

            @Override public int allocateDepthTarget(int width, int height, int hostDepthTex) { return nextId++; }
            @Override public int allocateColorTarget(int width, int height, int hostColorTex) { return nextId++; }
            @Override public void copyDepth(int hostFbo, int depthTargetHandle, int width, int height) { }
            @Override public void copyColor(int hostFbo, int colorTargetHandle, int width, int height) { }
            @Override public int textureId(int targetHandle) { return targetHandle; }
            @Override public void disposeTarget(int targetHandle) { deleted++; }
        };
        try (var pool = new com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool(backend)) {
            pool.beginView(1, 10, 101, 102, 1920, 1080);
            check(pool.depthCopyCount() == 0 && pool.colorCopyCount() == 0,
                    "Live FrameSnapshotPool idle view performs zero blits");
            int d1 = pool.acquireDepthSnapshot(101);
            int d2 = pool.acquireDepthSnapshot(101);
            int c1 = pool.acquireColorSnapshot(102);
            int c2 = pool.acquireColorSnapshot(102);
            check(d1 == d2 && pool.depthCopyCount() == 1, "Live FrameSnapshotPool deduplicates depth blit");
            check(c1 == c2 && pool.colorCopyCount() == 1, "Live FrameSnapshotPool deduplicates color blit");
            expectException(IllegalStateException.class, () -> pool.acquireDepthSnapshot(d1),
                    "Live FrameSnapshotPool rejects depth feedback alias");
            expectException(IllegalStateException.class, () -> pool.acquireColorSnapshot(c1),
                    "Live FrameSnapshotPool rejects color feedback alias");

            pool.beginView(2, 10, 101, 102, 1920, 1080);
            check(pool.acquireDepthSnapshot(101) == d1 && pool.depthCopyCount() == 2 && pool.allocationCount() == 2,
                    "Live FrameSnapshotPool reuses pooled target across views");
            check(pool.acquireColorSnapshot(102) == c1 && pool.colorCopyCount() == 2,
                    "Live FrameSnapshotPool reuses pooled color target across views");
            pool.invalidateColor();
            check(pool.acquireColorSnapshot(102) == c1 && pool.colorCopyCount() == 3 && pool.allocationCount() == 2,
                    "Live FrameSnapshotPool.invalidateColor forces color re-blit without reallocation");
            check(pool.acquireDepthSnapshot(101) == d1 && pool.depthCopyCount() == 2,
                    "Live FrameSnapshotPool.invalidateColor preserves current view depth snapshot");

            // Independent idle reclamation: keep depth hot while color ages past threshold.
            for (int f = 0; f < 3; f++) {
                check(!pool.tickIdle(3), "Live FrameSnapshotPool retains targets within idle threshold");
                pool.acquireDepthSnapshot(101);
            }
            check(pool.tickIdle(3) && pool.hasDepthTarget() && !pool.hasColorTarget() && pool.liveTargets() == 1,
                    "Live FrameSnapshotPool independently reclaims idle color target while keeping active depth");

            pool.beginView(3, 10, 101, 102, 2560, 1440);
            int dResized = pool.acquireDepthSnapshot(101);
            check(dResized != d1 && pool.disposedCount() == 2 && backend.deleted == 2,
                    "Live FrameSnapshotPool disposes and reallocates on resize");

            pool.requestReload();
            check(pool.tickIdle(3) && pool.liveTargets() == 0,
                    "Live FrameSnapshotPool.tickIdle honors pending reload immediately");
            pool.beginView(4, 22, 201, 202, 2560, 1440);
            int cOnly = pool.acquireColorSnapshot(202);
            check(cOnly > 0 && !pool.hasDepthTarget() && pool.hasColorTarget(),
                    "Live FrameSnapshotPool supports standalone color consumer");
            for (int f = 0; f < 2; f++) {
                check(!pool.tickIdle(2), "Standalone color target stays warm within idle limit");
            }
            check(pool.tickIdle(2) && !pool.hasColorTarget() && pool.liveTargets() == 0,
                    "Standalone color target reclaims independently without depth consumer");

            int dReloaded = pool.acquireDepthSnapshot(201);
            check(dReloaded != dResized && pool.depthCopyCount() == 4,
                    "Live FrameSnapshotPool recreates targets on reload");

            int disposedBeforeClose = pool.disposedCount();
            int liveBeforeClose = pool.liveTargets();
            pool.close();
            pool.close();
            check(pool.liveTargets() == 0 && pool.disposedCount() == disposedBeforeClose + liveBeforeClose,
                    "Live FrameSnapshotPool idempotent close releases all targets");
        }

        // Verify all 6 sized depth formats + unsized GL_DEPTH_COMPONENT / GL_DEPTH_STENCIL resolution
        check(com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool.resolveDepthInternalFormat(
                org.lwjgl.opengl.GL14.GL_DEPTH_COMPONENT16, 0, 0, 0) == org.lwjgl.opengl.GL14.GL_DEPTH_COMPONENT16,
                "Sized DEPTH16 preserved");
        check(com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool.resolveDepthInternalFormat(
                org.lwjgl.opengl.GL14.GL_DEPTH_COMPONENT32, 0, 0, 0) == org.lwjgl.opengl.GL14.GL_DEPTH_COMPONENT32,
                "Sized DEPTH32 preserved");
        check(com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool.resolveDepthInternalFormat(
                org.lwjgl.opengl.GL11.GL_DEPTH_COMPONENT, 16, 0, org.lwjgl.opengl.GL30.GL_UNSIGNED_NORMALIZED)
                == org.lwjgl.opengl.GL14.GL_DEPTH_COMPONENT16,
                "Unsized GL_DEPTH_COMPONENT + 16-bit resolves to DEPTH16");
        check(com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool.resolveDepthInternalFormat(
                org.lwjgl.opengl.GL11.GL_DEPTH_COMPONENT, 24, 0, org.lwjgl.opengl.GL30.GL_UNSIGNED_NORMALIZED)
                == org.lwjgl.opengl.GL14.GL_DEPTH_COMPONENT24,
                "Unsized GL_DEPTH_COMPONENT + 24-bit resolves to DEPTH24");
        check(com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool.resolveDepthInternalFormat(
                org.lwjgl.opengl.GL11.GL_DEPTH_COMPONENT, 32, 0, org.lwjgl.opengl.GL30.GL_UNSIGNED_NORMALIZED)
                == org.lwjgl.opengl.GL14.GL_DEPTH_COMPONENT32,
                "Unsized GL_DEPTH_COMPONENT + 32-bit integer resolves to DEPTH32");
        check(com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool.resolveDepthInternalFormat(
                org.lwjgl.opengl.GL11.GL_DEPTH_COMPONENT, 32, 0, org.lwjgl.opengl.GL11.GL_FLOAT)
                == org.lwjgl.opengl.GL30.GL_DEPTH_COMPONENT32F,
                "Unsized GL_DEPTH_COMPONENT + 32-bit float resolves to DEPTH32F");
        check(com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool.resolveDepthInternalFormat(
                org.lwjgl.opengl.GL11.GL_DEPTH_COMPONENT, 24, 8, org.lwjgl.opengl.GL30.GL_UNSIGNED_NORMALIZED)
                == org.lwjgl.opengl.GL30.GL_DEPTH24_STENCIL8,
                "Unsized depth + 8-bit stencil resolves to DEPTH24_STENCIL8");
        check(com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool.resolveDepthInternalFormat(
                org.lwjgl.opengl.GL30.GL_DEPTH_STENCIL, 32, 8, org.lwjgl.opengl.GL11.GL_FLOAT)
                == org.lwjgl.opengl.GL30.GL_DEPTH32F_STENCIL8,
                "Unsized GL_DEPTH_STENCIL + float resolves to DEPTH32F_STENCIL8");

        // Verify in-place shaderpack hot-swap format change on identical hostDepth texture ID & extent
        int[] currentDepthFormat = {org.lwjgl.opengl.GL14.GL_DEPTH_COMPONENT24};
        var formatSwapBackend = new com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool.Backend() {
            private int nextId = 9000;
            @Override public int probeDepthFormat(int hostDepthTex) { return currentDepthFormat[0]; }
            @Override public int allocateDepthTarget(int width, int height, int hostDepthTex) { return nextId++; }
            @Override public int allocateColorTarget(int width, int height, int hostColorTex) { return nextId++; }
            @Override public void copyDepth(int hostFbo, int depthTargetHandle, int width, int height) { }
            @Override public void copyColor(int hostFbo, int colorTargetHandle, int width, int height) { }
            @Override public int textureId(int targetHandle) { return targetHandle; }
            @Override public void disposeTarget(int targetHandle) { }
        };
        try (var pool = new com.example.akaishi.forbidden.visual.internal.client.FrameSnapshotPool(formatSwapBackend)) {
            pool.beginView(1, 10, 101, 102, 1920, 1080);
            int d24 = pool.acquireDepthSnapshot(101);
            currentDepthFormat[0] = org.lwjgl.opengl.GL30.GL_DEPTH_COMPONENT32F;
            pool.beginView(2, 10, 101, 102, 1920, 1080);
            int d32f = pool.acquireDepthSnapshot(101);
            check(d32f != d24 && pool.disposedCount() == 1 && pool.allocationCount() == 2,
                    "FrameSnapshotPool reallocates depth target when host texture internal format changes in-place");
        }

        // Verify SoftIntersection self-healing target-change predicate
        check(!com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection.shouldRecoverFromFailure(
                true, 5, 12, 1920, 1080, 5, 12, 1920, 1080),
                "SoftIntersection stays guarded while broken target signature is unchanged");
        check(com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection.shouldRecoverFromFailure(
                true, 5, 12, 1920, 1080, 5, 19, 1920, 1080),
                "SoftIntersection self-heals on depth texture ID swap");
        check(com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection.shouldRecoverFromFailure(
                true, 5, 12, 1920, 1080, 5, 12, 2560, 1440),
                "SoftIntersection self-heals on viewport resize");
        check(com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection.shouldRecoverFromFailure(
                true, 5, 12, 1920, 1080, 8, 12, 1920, 1080),
                "SoftIntersection self-heals on host FBO switch");
    }

    private static final class ViewSnapshotCoordinator implements AutoCloseable {
        private int nextTextureId = 5000;
        private long viewId = -1;
        private int hostFbo;
        private int hostDepth;
        private int hostColor;
        private int width;
        private int height;
        private int depthSnapshotTex;
        private int colorSnapshotTex;
        private boolean depthValidForView;
        private boolean colorValidForView;
        private boolean reloadPending;
        private int depthCopies;
        private int colorCopies;
        private int allocations;
        private int disposals;

        void beginView(long viewId, int hostFbo, int hostDepth, int hostColor, int width, int height) {
            if (width < 1 || height < 1) throw new IllegalArgumentException("Invalid viewport");
            boolean extentChanged = (this.width != 0 && (this.width != width || this.height != height));
            if (reloadPending || extentChanged) {
                releaseTargets();
                reloadPending = false;
            }
            if (this.viewId != viewId || this.hostFbo != hostFbo
                    || this.hostDepth != hostDepth || this.hostColor != hostColor || extentChanged) {
                depthValidForView = false;
                colorValidForView = false;
            }
            this.viewId = viewId;
            this.hostFbo = hostFbo;
            this.hostDepth = hostDepth;
            this.hostColor = hostColor;
            this.width = width;
            this.height = height;
        }

        int acquireDepthSnapshot(int activeWriteAttachmentId) {
            if (depthSnapshotTex == 0) {
                depthSnapshotTex = nextTextureId++;
                allocations++;
            }
            if (depthSnapshotTex == activeWriteAttachmentId) {
                throw new IllegalStateException("Depth snapshot feedback loop on texture " + activeWriteAttachmentId);
            }
            if (!depthValidForView) {
                depthCopies++;
                depthValidForView = true;
            }
            return depthSnapshotTex;
        }

        int acquireColorSnapshot(int activeWriteAttachmentId) {
            if (colorSnapshotTex == 0) {
                colorSnapshotTex = nextTextureId++;
                allocations++;
            }
            if (colorSnapshotTex == activeWriteAttachmentId) {
                throw new IllegalStateException("Color snapshot feedback loop on texture " + activeWriteAttachmentId);
            }
            if (!colorValidForView) {
                colorCopies++;
                colorValidForView = true;
            }
            return colorSnapshotTex;
        }

        void requestReload() {
            reloadPending = true;
        }

        private void releaseTargets() {
            if (depthSnapshotTex != 0) {
                depthSnapshotTex = 0;
                disposals++;
            }
            if (colorSnapshotTex != 0) {
                colorSnapshotTex = 0;
                disposals++;
            }
            depthValidForView = false;
            colorValidForView = false;
        }

        @Override
        public void close() {
            releaseTargets();
        }

        int depthCopyCount() { return depthCopies; }
        int colorCopyCount() { return colorCopies; }
        int allocationCount() { return allocations; }
        int disposedCount() { return disposals; }
        int liveTargets() { return (depthSnapshotTex != 0 ? 1 : 0) + (colorSnapshotTex != 0 ? 1 : 0); }
    }

    // =========================================================================
    // Gate A.6: ASM Architecture Boundaries & Dedicated-Server Zero Leakage
    // =========================================================================

    private static int verifyAsmBoundariesAndServerZeroLeakage(Path classesRoot) throws IOException {
        if (!Files.isDirectory(classesRoot)) {
            throw new IllegalStateException("Compiled main classes directory not found: " + classesRoot.toAbsolutePath());
        }

        Path visualDir = classesRoot.resolve("com/example/akaishi/forbidden/visual");
        if (!Files.isDirectory(visualDir)) {
            throw new IllegalStateException("Compiled visual package directory not found: " + visualDir.toAbsolutePath());
        }

        List<String> violations = new ArrayList<>();
        int genericLibraryClasses = 0;
        int commonVisualClasses = 0;

        try (Stream<Path> walk = Files.walk(visualDir)) {
            List<Path> classFiles = walk
                    .filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".class"))
                    .sorted()
                    .toList();

            for (Path classFile : classFiles) {
                ClassScan scan = scanClassFile(classFile);
                String owner = scan.internalName;

                boolean inGenericLib = owner.startsWith(VISUAL_API_PREFIX) || owner.startsWith(VISUAL_INTERNAL_PREFIX);
                boolean isClientPackage = owner.contains("/client/");

                if (inGenericLib) {
                    genericLibraryClasses++;
                    checkGenericLibraryClass(owner, scan, violations);
                }
                if (!isClientPackage && owner.startsWith(VISUAL_ROOT_PREFIX)) {
                    commonVisualClasses++;
                    for (String ref : scan.referencedTypes) {
                        if (startsWithAny(ref, FORBIDDEN_CLIENT_PREFIXES)) {
                            violations.add("Common visual class " + owner + " references client/GL type: " + ref);
                        }
                    }
                }
            }
        }

        if (genericLibraryClasses < 95) {
            throw new AssertionError("Expected >= 95 compiled visual/api + visual/internal classes, found " + genericLibraryClasses);
        }
        if (commonVisualClasses < 20) {
            throw new AssertionError("Expected >= 20 compiled non-client common visual classes, found " + commonVisualClasses);
        }

        // Verify audited server/common entrypoints never touch visual client or future forge/client/visual/accel classes
        for (String target : AUDITED_SERVER_SAFE_CLASSES) {
            List<Path> family = collectClassFamily(classesRoot, target);
            if (family.isEmpty()) {
                violations.add("Missing compiled class for server-safety audit: " + target);
                continue;
            }
            for (Path classFile : family) {
                ClassScan scan = scanClassFile(classFile);
                for (String ref : scan.referencedTypes) {
                    if (ref.startsWith("com/example/akaishi/forbidden/visual/api/client/")
                            || ref.startsWith("com/example/akaishi/forbidden/visual/internal/client/")
                            || ref.startsWith("com/example/akaishi/forbidden/forge/client/visual/")) {
                        violations.add("Server/common class " + scan.internalName
                                + " leaks client visual/acceleration class: " + ref);
                    }
                }
            }
        }

        // If optional client acceleration package forge/client/visual/accel exists, verify it stays strictly client-isolated
        Path accelDir = classesRoot.resolve("com/example/akaishi/forbidden/forge/client/visual/accel");
        if (Files.isDirectory(accelDir)) {
            try (Stream<Path> walk = Files.walk(accelDir)) {
                for (Path p : walk.filter(f -> Files.isRegularFile(f) && f.getFileName().toString().endsWith(".class")).toList()) {
                    ClassScan scan = scanClassFile(p);
                    if (scan.internalName.contains("GameTest") || scan.internalName.endsWith("Probe")) {
                        violations.add("Production client accel class uses stripped dev suffix: " + scan.internalName);
                    }
                }
            }
        }

        if (!violations.isEmpty()) {
            StringBuilder report = new StringBuilder("VisualAccelerationSelfTest ASM boundary audit FAILED (")
                    .append(violations.size()).append(" violation(s)):\n");
            for (int i = 0; i < Math.min(30, violations.size()); i++) {
                report.append("  - ").append(violations.get(i)).append('\n');
            }
            if (violations.size() > 30) {
                report.append("  ... and ").append(violations.size() - 30).append(" more\n");
            }
            throw new AssertionError(report.toString());
        }

        return genericLibraryClasses + commonVisualClasses;
    }

    private static void checkGenericLibraryClass(String owner, ClassScan scan, List<String> violations) {
        String simpleName = owner.substring(owner.lastIndexOf('/') + 1);
        if (FORBIDDEN_DOMAIN_IDENTIFIER.matcher(simpleName).find()) {
            violations.add("UmbralLib generic visual class name contains gameplay domain token: " + owner);
        }
        for (String fieldName : scan.declaredFields) {
            if (!fieldName.startsWith("val$") && !fieldName.startsWith("this$")
                    && FORBIDDEN_DOMAIN_IDENTIFIER.matcher(fieldName).find()) {
                violations.add("UmbralLib generic visual field " + owner + "#" + fieldName + " contains gameplay domain token");
            }
        }
        for (String methodName : scan.declaredMethods) {
            if (!methodName.startsWith("lambda$") && !methodName.startsWith("access$")
                    && FORBIDDEN_DOMAIN_IDENTIFIER.matcher(methodName).find()) {
                violations.add("UmbralLib generic visual method " + owner + "#" + methodName + " contains gameplay domain token");
            }
        }
        for (String ref : scan.referencedTypes) {
            if (!ref.startsWith(MOD_PREFIX)) continue;
            String topRef = stripInnerClass(ref);
            if (ref.startsWith(VISUAL_API_PREFIX) || ref.startsWith(VISUAL_INTERNAL_PREFIX)) {
                continue;
            }
            if (ALLOWED_VISUAL_HOST_ADAPTERS.contains(topRef)) {
                continue;
            }
            violations.add("UmbralLib generic visual class " + owner
                    + " references non-whitelisted gameplay/mod type: " + ref);
        }
    }

    private static String stripInnerClass(String internalName) {
        int dollar = internalName.indexOf('$');
        return dollar >= 0 ? internalName.substring(0, dollar) : internalName;
    }

    private static boolean startsWithAny(String value, List<String> prefixes) {
        for (String prefix : prefixes) {
            if (value.startsWith(prefix)) return true;
        }
        return false;
    }

    private static List<Path> collectClassFamily(Path classesRoot, String internalName) throws IOException {
        Path direct = classesRoot.resolve(internalName + ".class");
        Path parent = direct.getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            return List.of();
        }
        String simple = direct.getFileName().toString();
        String stem = simple.substring(0, simple.length() - ".class".length());
        String innerPrefix = stem + "$";
        List<Path> out = new ArrayList<>();
        try (Stream<Path> stream = Files.list(parent)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return name.equals(simple) || (name.startsWith(innerPrefix) && name.endsWith(".class"));
                    })
                    .sorted()
                    .forEach(out::add);
        }
        return out;
    }

    private static final class ClassScan {
        String internalName = "";
        final Set<String> referencedTypes = new LinkedHashSet<>();
        final List<String> declaredFields = new ArrayList<>();
        final List<String> declaredMethods = new ArrayList<>();
    }

    private static ClassScan scanClassFile(Path classFile) throws IOException {
        ClassScan scan = new ClassScan();
        try (InputStream in = Files.newInputStream(classFile)) {
            ClassReader reader = new ClassReader(in);
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public void visit(int version, int access, String name, String signature,
                                  String superName, String[] interfaces) {
                    scan.internalName = name;
                    recordInternalName(scan.referencedTypes, superName);
                    if (interfaces != null) {
                        for (String iface : interfaces) recordInternalName(scan.referencedTypes, iface);
                    }
                }

                @Override
                public FieldVisitor visitField(int access, String name, String descriptor,
                                               String signature, Object value) {
                    scan.declaredFields.add(name);
                    recordDescriptor(scan.referencedTypes, descriptor);
                    return null;
                }

                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    scan.declaredMethods.add(name);
                    recordMethodDescriptor(scan.referencedTypes, descriptor);
                    if (exceptions != null) {
                        for (String ex : exceptions) recordInternalName(scan.referencedTypes, ex);
                    }
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitTypeInsn(int opcode, String type) {
                            recordTypeOperand(scan.referencedTypes, type);
                        }

                        @Override
                        public void visitFieldInsn(int opcode, String owner, String fieldName, String desc) {
                            recordTypeOperand(scan.referencedTypes, owner);
                            recordDescriptor(scan.referencedTypes, desc);
                        }

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String methodName,
                                                    String desc, boolean isInterface) {
                            recordTypeOperand(scan.referencedTypes, owner);
                            recordMethodDescriptor(scan.referencedTypes, desc);
                        }

                        @Override
                        public void visitInvokeDynamicInsn(String indyName, String indyDesc,
                                                           Handle bsmHandle, Object... bsmArgs) {
                            recordMethodDescriptor(scan.referencedTypes, indyDesc);
                            recordHandle(scan.referencedTypes, bsmHandle);
                            if (bsmArgs != null) {
                                for (Object arg : bsmArgs) {
                                    if (arg instanceof Type t) {
                                        recordAsmType(scan.referencedTypes, t);
                                    } else if (arg instanceof Handle h) {
                                        recordHandle(scan.referencedTypes, h);
                                    }
                                }
                            }
                        }

                        @Override
                        public void visitLdcInsn(Object value) {
                            if (value instanceof Type t) {
                                recordAsmType(scan.referencedTypes, t);
                            } else if (value instanceof Handle h) {
                                recordHandle(scan.referencedTypes, h);
                            }
                        }

                        @Override
                        public void visitMultiANewArrayInsn(String desc, int numDimensions) {
                            recordDescriptor(scan.referencedTypes, desc);
                        }

                        @Override
                        public void visitTryCatchBlock(Label start, Label end, Label handler, String type) {
                            if (type != null) recordInternalName(scan.referencedTypes, type);
                        }

                        @Override
                        public void visitLocalVariable(String varName, String desc, String sig,
                                                       Label start, Label end, int index) {
                            recordDescriptor(scan.referencedTypes, desc);
                        }
                    };
                }
            }, ClassReader.SKIP_FRAMES);
        }
        scan.referencedTypes.remove(scan.internalName);
        return scan;
    }

    private static void recordHandle(Set<String> out, Handle handle) {
        if (handle == null) return;
        recordTypeOperand(out, handle.getOwner());
        String desc = handle.getDesc();
        if (desc != null) {
            if (desc.startsWith("(")) recordMethodDescriptor(out, desc);
            else recordDescriptor(out, desc);
        }
    }

    private static void recordTypeOperand(Set<String> out, String operand) {
        if (operand == null || operand.isEmpty()) return;
        if (operand.charAt(0) == '[') recordDescriptor(out, operand);
        else recordInternalName(out, operand);
    }

    private static void recordMethodDescriptor(Set<String> out, String methodDesc) {
        if (methodDesc == null) return;
        recordAsmType(out, Type.getMethodType(methodDesc));
    }

    private static void recordDescriptor(Set<String> out, String desc) {
        if (desc == null || desc.isEmpty()) return;
        recordAsmType(out, Type.getType(desc));
    }

    private static void recordAsmType(Set<String> out, Type type) {
        if (type == null) return;
        switch (type.getSort()) {
            case Type.OBJECT -> recordInternalName(out, type.getInternalName());
            case Type.ARRAY -> recordAsmType(out, type.getElementType());
            case Type.METHOD -> {
                recordAsmType(out, type.getReturnType());
                for (Type arg : type.getArgumentTypes()) recordAsmType(out, arg);
            }
            default -> { }
        }
    }

    private static void recordInternalName(Set<String> out, String internalName) {
        if (internalName != null && !internalName.isEmpty()) {
            out.add(internalName);
        }
    }

    // =========================================================================
    // Shared Assertion & Dynamic Hook Helpers
    // =========================================================================

    private static void verifyGpuParticleAndVisualV2Contracts(List<String> activeHooks) {
        probeOptionalClass("com.example.akaishi.forbidden.visual.internal.client.GpuParticleRuntime",
                "GpuParticleRuntime", activeHooks);
        probeOptionalClass("com.example.akaishi.forbidden.visual.api.client.geometry.ProceduralMeshGeometry",
                "ProceduralMeshGeometry", activeHooks);
        probeOptionalClass("com.example.akaishi.forbidden.visual.internal.client.DepthProjectedDecalRenderer",
                "DepthProjectedDecalRenderer", activeHooks);

        // 1) Verify std430 16-byte alignment & exact 112B EmitDesc / 32B ForceField binary packing
        check(com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.PARTICLE_STRIDE == 80,
                "GPU particle state stride == 80B (5 x vec4 std430)");
        check(com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.EMIT_DESC_STRIDE == 112,
                "GPU emit desc stride == 112B (7 x vec4 std430)");
        check(com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.FORCE_FIELD_STRIDE == 32,
                "GPU force field stride == 32B (2 x vec4 std430)");
        check(com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.packArgbToRgba8(0x80112233) == 0x80332211,
                "ARGB -> RGBA8 little-endian packing matches unpackUnorm4x8");

        var emitBuf = com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.allocateNative(112);
        long emitAddr = MemoryUtil.memAddress(emitBuf);
        var req = com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles.EmitRequest.vortex(
                105.5, 64.25, -20.75, 256, 2.5f, 1.8f, 0xFFAA5511, 0xCC112233, 2.0f, 0.12f, 4.0f, 1.5f);
        com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.packEmitDesc112B(
                emitAddr, req, 100.0, 60.0, -25.0, 10, 266, 999);
        check(Math.abs(MemoryUtil.memGetFloat(emitAddr) - 5.5f) < 1e-5f
                        && Math.abs(MemoryUtil.memGetFloat(emitAddr + 4L) - 4.25f) < 1e-5f
                        && Math.abs(MemoryUtil.memGetFloat(emitAddr + 8L) - 4.25f) < 1e-5f,
                "EmitDesc anchor-relative origin packing");
        check(MemoryUtil.memGetInt(emitAddr + 12L) == 266 && MemoryUtil.memGetInt(emitAddr + 108L) == 10,
                "EmitDesc prefix range [10, 266)");
        int flags = MemoryUtil.memGetInt(emitAddr + 92L);
        check(com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.unpackShapeCode(flags)
                        == com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles.Shape.RING.code()
                        && com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.unpackModeCode(flags)
                        == com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles.Mode.VELOCITY_STRETCH.code(),
                "EmitDesc shape/mode bitfield round-trip");

        // 2) Verify analytic 3D curl noise is finite and numerically divergence-free (div(curl(psi)) == 0)
        float eps = 1.0e-3f;
        float[] px1 = new float[3], px0 = new float[3];
        float[] py1 = new float[3], py0 = new float[3];
        float[] pz1 = new float[3], pz0 = new float[3];
        com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.curlNoise(1.3f + eps, -0.7f, 2.1f, 3.4f, px1);
        com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.curlNoise(1.3f - eps, -0.7f, 2.1f, 3.4f, px0);
        com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.curlNoise(1.3f, -0.7f + eps, 2.1f, 3.4f, py1);
        com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.curlNoise(1.3f, -0.7f - eps, 2.1f, 3.4f, py0);
        com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.curlNoise(1.3f, -0.7f, 2.1f + eps, 3.4f, pz1);
        com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.curlNoise(1.3f, -0.7f, 2.1f - eps, 3.4f, pz0);
        float divergence = ((px1[0] - px0[0]) + (py1[1] - py0[1]) + (pz1[2] - pz0[2])) / (2f * eps);
        check(Float.isFinite(divergence) && Math.abs(divergence) < 1e-3f,
                "3D curl noise must be divergence-free, got div=" + divergence);

        // 3) Verify deterministic CPU fallback sim emission, force-field push, and lifetime expiry
        var sim = new com.example.akaishi.forbidden.visual.internal.client.GpuParticleLayout.CpuFallbackSim(64);
        var burst = com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles.EmitRequest.burst(
                0, 10, 0, 32, 3.0f, 0.5f, 0xFFFFFFFF, 0xFF88CCFF, 0.25f, 0.1f, 2.0f,
                com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles.Mode.SPARK);
        sim.emit(burst, 32);
        var ff = new com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles.ForceField(
                0, 10, 0, 8f, 12f, 4f, 2f, 1f);
        sim.step(0.04f, 0.04f, new com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles.ForceField[]{ff}, 1);
        check(sim.liveCount() == 32, "CPU fallback sim live count == 32 after 0.04s, got " + sim.liveCount());
        for (int s = 0; s < 10; s++) {
            sim.step(0.04f, 0.08f + s * 0.04f, null, 0);
        }
        check(sim.liveCount() == 0, "CPU fallback sim particles must expire after lifetime, got " + sim.liveCount());

        // 4) Verify GL 4.3 shader sources keep required forbidden_hex_ namespace & entry points
        check(com.example.akaishi.forbidden.visual.internal.client.GpuParticleShaders.EMIT_COMPUTE_GLSL.contains("#version 430 core")
                        && com.example.akaishi.forbidden.visual.internal.client.GpuParticleShaders.SIM_COMPUTE_GLSL.contains("atomicAdd(instanceCount, 1u)")
                        && com.example.akaishi.forbidden.visual.internal.client.GpuParticleShaders.RENDER_VERTEX_GLSL.contains("aliveIndices[gl_InstanceID]")
                        && com.example.akaishi.forbidden.visual.internal.client.GpuParticleShaders.RENDER_FRAGMENT_GLSL.contains("forbidden_hex_softFade"),
                "GPU particle GL 4.3 shader source contract");

        // 5) Verify all 5 ProceduralMeshGeometry 3D primitives emit exact vertex counts with finite coordinates
        Matrix4f identity = new Matrix4f();
        for (var prim : com.example.akaishi.forbidden.visual.api.client.geometry.ProceduralMeshGeometry.Primitive.values()) {
            int expectedVerts = com.example.akaishi.forbidden.visual.api.client.geometry.ProceduralMeshGeometry.vertexCount(prim, 16, 6);
            int[] emitted = {0};
            com.example.akaishi.forbidden.visual.api.client.geometry.ProceduralMeshGeometry.emit(
                    (pose, x, y, z, u, v, r, g, b, a) -> {
                        check(Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z)
                                && Float.isFinite(u) && Float.isFinite(v) && Float.isFinite(a),
                                "Non-finite vertex in procedural mesh " + prim);
                        emitted[0]++;
                    },
                    identity, prim, 2.0f, 3.0f, 0.5f, 16, 6, 160f, 0.9f, 1f, 0.8f, 0.6f);
            check(emitted[0] == expectedVerts && expectedVerts % 4 == 0 && expectedVerts > 0,
                    "ProceduralMeshGeometry vertex count mismatch for " + prim + ": " + emitted[0] + " vs " + expectedVerts);
        }
    }

    private static void probeOptionalClass(String fqcn, String label, List<String> activeHooks) {
        try {
            Class<?> cls = Class.forName(fqcn, false, VisualAccelerationSelfTest.class.getClassLoader());
            if (cls != null) {
                activeHooks.add(label);
                try {
                    Method contract = cls.getDeclaredMethod("contractCheck");
                    contract.setAccessible(true);
                    Object ok = contract.invoke(null);
                    if (ok instanceof Boolean b && !b) {
                        throw new AssertionError(label + ".contractCheck() returned false");
                    }
                } catch (NoSuchMethodException ignored) {
                    // Optional static contractCheck() hook; presence of class is recorded
                } catch (ReflectiveOperationException roe) {
                    throw new AssertionError("Failed invoking " + label + ".contractCheck()", roe);
                }
            }
        } catch (ClassNotFoundException ignored) {
            // Expected prior to the corresponding implementation phase landing
        }
    }

    private static <T extends Throwable> void expectException(Class<T> expectedType, Runnable action, String label) {
        try {
            action.run();
        } catch (Throwable thrown) {
            if (expectedType.isInstance(thrown)) {
                return;
            }
            throw new AssertionError("Expected " + expectedType.getSimpleName() + " for [" + label
                    + "], but caught " + thrown.getClass().getName() + ": " + thrown.getMessage(), thrown);
        }
        throw new AssertionError("Expected " + expectedType.getSimpleName() + " for [" + label + "], but succeeded");
    }

    private static void check(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError("VisualAccelerationSelfTest check failed: " + label);
        }
    }
}
