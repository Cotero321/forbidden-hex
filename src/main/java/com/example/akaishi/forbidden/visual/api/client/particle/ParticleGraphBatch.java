package com.example.akaishi.forbidden.visual.api.client.particle;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Collects the mod's sprite particles during host simulation and submits them in its world graph. */
public final class ParticleGraphBatch {
    public interface Emitter {
        void emit(GeometryPass.Writer out, Matrix4f viewPose, Camera camera, float partialTick);

        default void emitBillboard(GeometryPass.Writer out, Matrix4f viewPose, Camera camera,
                                   Frustum frustum, Vector3f camRight, Vector3f camUp,
                                   float[] corners12, float partialTick) {
            emit(out, viewPose, camera, partialTick);
        }

        default void emitEyeBillboard(GeometryPass.Writer out, EyeBasis basis, float partialTick) {
            emitBillboard(out, basis.viewPose, basis.camera, basis.frustum,
                    basis.worldRight, basis.worldUp, basis.corners12, partialTick);
        }
    }

    /**
     * Per-pass pre-transformed eye-space billboard basis.
     *
     * <p>Transforms the camera basis and planar normal into eye space once per pass so each visible
     * particle requires only 1 center position transform, 1 ARGB byte pack, and 4 direct eye-space
     * vertex writes (zero per-vertex matrix multiplies or normal square-roots).</p>
     */
    public static final class EyeBasis {
        Matrix4f viewPose = new Matrix4f();
        Camera camera;
        Frustum frustum;
        double camX;
        double camY;
        double camZ;
        final Vector3f worldRight = new Vector3f(1f, 0f, 0f);
        final Vector3f worldUp = new Vector3f(0f, 1f, 0f);
        final float[] corners12 = new float[12];
        private final Vector3f tmpEyeRight = new Vector3f();
        private final Vector3f tmpEyeUp = new Vector3f();
        private final Vector3f tmpEyeNormal = new Vector3f();
        float erx, ery, erz;
        float eux, euy, euz;
        float enx, eny, enz;

        public void setup(Matrix4f viewPose, Camera camera, Frustum frustum) {
            this.viewPose = viewPose;
            this.camera = camera;
            this.frustum = frustum;
            if (camera == null) {
                worldRight.set(1f, 0f, 0f);
                worldUp.set(0f, 1f, 0f);
                setupRaw(viewPose, 0.0, 0.0, 0.0, worldRight, worldUp, frustum);
                return;
            }
            var camPos = camera.getPosition();
            this.camX = camPos.x;
            this.camY = camPos.y;
            this.camZ = camPos.z;
            InstancedQuadStream.extractCameraBasis(camera.rotation(), worldRight, worldUp);
            setupRaw(viewPose, camPos.x, camPos.y, camPos.z, worldRight, worldUp, frustum);
        }

        /** Headless/unit-test entry point taking explicit camera position and world-space basis vectors. */
        public void setupRaw(Matrix4f viewPose, double camX, double camY, double camZ,
                             Vector3f camRight, Vector3f camUp, Frustum frustum) {
            this.viewPose = viewPose;
            this.frustum = frustum;
            this.camX = camX;
            this.camY = camY;
            this.camZ = camZ;
            if (camRight != worldRight) worldRight.set(camRight);
            if (camUp != worldUp) worldUp.set(camUp);
            viewPose.transformDirection(worldRight.x, worldRight.y, worldRight.z, tmpEyeRight);
            viewPose.transformDirection(worldUp.x, worldUp.y, worldUp.z, tmpEyeUp);
            viewPose.transformDirection(0f, 0f, 1f, tmpEyeNormal);
            float lenSq = tmpEyeNormal.lengthSquared();
            if (Float.isFinite(lenSq) && lenSq > 1.0e-12f) {
                tmpEyeNormal.mul((float) (1.0 / Math.sqrt(lenSq)));
            } else {
                tmpEyeNormal.set(0f, 0f, 1f);
            }
            this.erx = tmpEyeRight.x;
            this.ery = tmpEyeRight.y;
            this.erz = tmpEyeRight.z;
            this.eux = tmpEyeUp.x;
            this.euy = tmpEyeUp.y;
            this.euz = tmpEyeUp.z;
            this.enx = tmpEyeNormal.x;
            this.eny = tmpEyeNormal.y;
            this.enz = tmpEyeNormal.z;
        }

        public Frustum frustum() {
            return frustum;
        }

        public void writeQuad(GeometryPass.Writer out,
                              double wx, double wy, double wz,
                              float halfW, float halfH, float spinRadians,
                              float u0, float v0, float u1, float v1,
                              float r, float g, float b, float a) {
            if (out.remainingVertices() < 4) return;
            float cx = (float) (wx - camX);
            float cy = (float) (wy - camY);
            float cz = (float) (wz - camZ);
            float ecx = viewPose.m00() * cx + viewPose.m10() * cy + viewPose.m20() * cz + viewPose.m30();
            float ecy = viewPose.m01() * cx + viewPose.m11() * cy + viewPose.m21() * cz + viewPose.m31();
            float ecz = viewPose.m02() * cx + viewPose.m12() * cy + viewPose.m22() * cz + viewPose.m32();
            if (!Float.isFinite(ecx) || !Float.isFinite(ecy) || !Float.isFinite(ecz)
                    || !Float.isFinite(u0) || !Float.isFinite(v0)
                    || !Float.isFinite(u1) || !Float.isFinite(v1)) {
                return;
            }
            float sin = spinRadians == 0f ? 0f : org.joml.Math.sin(spinRadians);
            float cos = spinRadians == 0f ? 1f : org.joml.Math.cosFromSin(sin, spinRadians);
            float axX = (erx * cos + eux * sin) * halfW;
            float axY = (ery * cos + euy * sin) * halfW;
            float axZ = (erz * cos + euz * sin) * halfW;
            float ayX = (eux * cos - erx * sin) * halfH;
            float ayY = (euy * cos - ery * sin) * halfH;
            float ayZ = (euz * cos - erz * sin) * halfH;
            if (!Float.isFinite(axX) || !Float.isFinite(axY) || !Float.isFinite(axZ)
                    || !Float.isFinite(ayX) || !Float.isFinite(ayY) || !Float.isFinite(ayZ)) {
                return;
            }
            int argb = GeometryPass.Writer.packArgb(r, g, b, a);
            out.vertexEyeSpace(ecx - axX - ayX, ecy - axY - ayY, ecz - axZ - ayZ, u0, v1, argb, enx, eny, enz);
            out.vertexEyeSpace(ecx - axX + ayX, ecy - axY + ayY, ecz - axZ + ayZ, u0, v0, argb, enx, eny, enz);
            out.vertexEyeSpace(ecx + axX + ayX, ecy + axY + ayY, ecz + axZ + ayZ, u1, v0, argb, enx, eny, enz);
            out.vertexEyeSpace(ecx + axX - ayX, ecy + axY - ayY, ecz + axZ - ayZ, u1, v1, argb, enx, eny, enz);
        }
    }

    private static final List<Emitter> PENDING = new ArrayList<>();
    private static final Set<Emitter> QUEUED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final List<Emitter> PENDING_ADDITIVE = new ArrayList<>();
    private static final Set<Emitter> QUEUED_ADDITIVE = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final EyeBasis EYE_BASIS = new EyeBasis();
    /** Exact single-batch quad capacity (16,383 quads = 65,532 vertices == GeometryPass.MAX_VERTICES). */
    public static final int MAX_PARTICLES = GeometryPass.MAX_VERTICES / 4;
    private static final ResourceLocation ID = new ResourceLocation(AkaishiMod.MOD_ID, "particle_graph_batch");
    private static boolean registered;

    private ParticleGraphBatch() { }

    public static void register() {
        if (registered) return;
        registered = true;
        MinecraftForge.EVENT_BUS.addListener((TickEvent.RenderTickEvent event) -> {
            if (event.phase == TickEvent.Phase.START) clear();
        });
        MinecraftForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS
                    && !ClientShaderCompatibility.shadowPass()) clear();
        });
        MinecraftForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ClientLevel) clear();
        });
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> clear());
        var graph = VisualRenderGraph.<VisualPipelineFrame>builder()
                .resource(VisualRenderGraph.HOST_OUTPUT, VisualRenderGraph.ResourceKind.EXTERNAL)
                .pass("particle_sprites", ParticleGraphBatch::flush,
                        VisualRenderGraph.ResourceUse.write(VisualRenderGraph.HOST_OUTPUT))
                .compile();
        VisualPipeline.registerWorld(ID, () -> !PENDING.isEmpty() || !PENDING_ADDITIVE.isEmpty(), frame -> graph);
    }

    public static void enqueue(Emitter particle) {
        if (ClientShaderCompatibility.shadowPass()) return;
        if (PENDING.size() < MAX_PARTICLES && QUEUED.add(particle)) PENDING.add(particle);
    }

    public static void enqueueAdditive(Emitter particle) {
        if (ClientShaderCompatibility.shadowPass()) return;
        if (PENDING_ADDITIVE.size() < MAX_PARTICLES && QUEUED_ADDITIVE.add(particle)) PENDING_ADDITIVE.add(particle);
    }

    public static boolean flush(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        if (PENDING.isEmpty() && PENDING_ADDITIVE.isEmpty()) return false;
        try {
            if (pass.frame().level() != null && Minecraft.getInstance().level != null
                    && pass.frame().level() != Minecraft.getInstance().level) {
                return false;
            }
            boolean drew = false;
            Matrix4f viewPose = pass.frame().poseStack().last().pose();
            Camera camera = pass.frame().camera();
            Frustum frustum = pass.frame().frustum();
            float partialTick = pass.frame().partialTick();
            EYE_BASIS.setup(viewPose, camera, frustum);
            if (!PENDING.isEmpty()) {
                drew |= GeometryPass.tryEffect(pass, VisualMaterials.GLOW_ALPHA, TextureAtlas.LOCATION_PARTICLES,
                        Map.of(), false, out -> {
                            for (Emitter particle : PENDING) {
                                particle.emitEyeBillboard(out, EYE_BASIS, partialTick);
                            }
                        });
            }
            if (!PENDING_ADDITIVE.isEmpty()) {
                drew |= GeometryPass.tryEffect(pass, VisualMaterials.GLOW, TextureAtlas.LOCATION_PARTICLES,
                        Map.of(), false, out -> {
                            for (Emitter particle : PENDING_ADDITIVE) {
                                particle.emitEyeBillboard(out, EYE_BASIS, partialTick);
                            }
                        });
            }
            return drew;
        } finally {
            clear();
        }
    }

    public static void clear() {
        PENDING.clear();
        QUEUED.clear();
        PENDING_ADDITIVE.clear();
        QUEUED_ADDITIVE.clear();
    }
}
