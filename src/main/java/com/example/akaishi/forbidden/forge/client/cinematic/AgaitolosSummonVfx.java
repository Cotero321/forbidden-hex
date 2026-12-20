package com.example.akaishi.forbidden.forge.client.cinematic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.post.GravitySceneLensRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AgaitolosSummonVfx {
    public static final double RIFT_START_TICK = 160.0;
    public static final double LENS_START_TICK = 174.0;
    public static final double FLIGHT_START_TICK = 188.0;
    public static final double LENS_END_TICK = 188.0;
    public static final double RIFT_CLOSE_END_TICK = 224.0;
    public static final double WAKE_RETRACT_START_TICK = 232.0;
    public static final double WAKE_RETRACT_END_TICK = 238.5;
    public static final double CATCH_TICK = 240.0;
    public static final double CATCH_FLASH_END_TICK = 247.5;
    public static final double HELD_SHEEN_END_TICK = 289.5;
    public static final double CONTACT_TICK = 290.0;
    public static final double CONTACT_FLASH_END_TICK = 298.0;
    public static final double WAKE_SUBSTEP_TICKS = 0.25;

    public static final float REGALIA_SCALE = 0.87F;
    public static final float STRIKE_GRIP_OFFSET_X = 0.205F / 16.0F;
    public static final float STRIKE_GRIP_OFFSET_Y = -3.8F / 16.0F;

    private static final Vec3 WORLD_UP = new Vec3(0.0, 1.0, 0.0);
    private static final Vec3 WORLD_EAST = new Vec3(1.0, 0.0, 0.0);
    private static final Vec3 LOCAL_HUB = new Vec3(-0.00721, 1.68280, 0.00000);
    private static final Vec3 LOCAL_PALM = new Vec3(-0.0128125, 0.23750, 0.00000);
    private static final Vec3 LOCAL_TAIL = new Vec3(-0.01592, -1.48350, 0.00000);

    private static final Vec3[] LOCAL_CRESCENT = {
            new Vec3(-0.00119, 1.68611, 0.00000),
            new Vec3(-0.22921, 1.61568, 0.05081),
            new Vec3(-0.47259, 1.54464, 0.10924),
            new Vec3(-0.70484, 1.42481, 0.14238),
            new Vec3(-0.91119, 1.27214, 0.15743),
            new Vec3(-1.09284, 1.11735, 0.14803),
            new Vec3(-1.25191, 0.93576, 0.10175),
            new Vec3(-1.38959, 0.75808, 0.05844),
            new Vec3(-1.48781, 0.59425, 0.05500),
            new Vec3(-1.51376, 0.54154, 0.05019),
            new Vec3(-1.53205, 0.49775, 0.04537)
    };

    private static final Vec3[] LOCAL_TALON = {
            new Vec3(0.01477, 1.67135, 0.00688),
            new Vec3(0.41899, 1.72097, -0.03438),
            new Vec3(0.81536, 1.65644, -0.18164),
            new Vec3(0.96714, 1.55160, -0.26788),
            new Vec3(1.11079, 1.41874, -0.31804),
            new Vec3(1.24299, 1.26390, -0.32665),
            new Vec3(1.34566, 1.07714, -0.31038),
            new Vec3(1.40222, 0.73165, -0.22840),
            new Vec3(1.40721, 0.65907, -0.19980)
    };

    private static final double[][] RIFT_DIAMOND = {
            {0.00, 0.95},
            {0.32, 0.56},
            {0.64, 0.14},
            {0.80, -0.08},
            {0.40, -0.48},
            {0.00, -0.83},
            {-0.38, -0.48},
            {-0.68, -0.08},
            {-0.76, 0.14},
            {-0.34, 0.56}
    };

    private static final int COLOR_ABYSS_INNER = 0x05020C;
    private static final int COLOR_ABYSS_MAIN = 0x0B0714;
    private static final int COLOR_VOID_HALO = 0x261248;
    private static final int COLOR_ROYAL_PURPLE = 0x7E4AD9;
    private static final int COLOR_DEEP_VIOLET = 0x452278;
    private static final int COLOR_COURT_PURPLE = 0x5E36A8;
    private static final int COLOR_ROYAL_TEAL = 0x63DCCD;
    private static final int COLOR_RAZOR_CYAN = 0xA6F3FF;
    private static final int COLOR_PURE_FLASH = 0xCCF9FF;
    private static final int COLOR_CATCH_OUTER = 0x9961E5;

    private AgaitolosSummonVfx() {
    }

    @FunctionalInterface
    public interface BladeSampler {
        BladeSpan sample(double clipTick);
    }

    public record BladeSpan(
            List<Vec3> crescentEdge,
            List<Vec3> talonEdge,
            Vec3 hubWorld,
            Vec3 gripWorld,
            Vec3 tailWorld,
            Vec3 bladeNormalWorld
    ) {
        public BladeSpan {
            crescentEdge = List.copyOf(crescentEdge);
            talonEdge = List.copyOf(talonEdge);
        }

        public static BladeSpan fromSocket(Matrix4f socket, Vec3 worldOrigin) {
            Matrix4f weaponMount = new Matrix4f(socket)
                    .scale(REGALIA_SCALE)
                    .translate(STRIKE_GRIP_OFFSET_X, STRIKE_GRIP_OFFSET_Y, 0.0F);
            return fromMount(weaponMount, worldOrigin);
        }

        public static BladeSpan fromMount(Matrix4f weaponMount, Vec3 worldOrigin) {
            Vector3f cursor = new Vector3f();
            List<Vec3> crescent = new ArrayList<>(LOCAL_CRESCENT.length);
            for (Vec3 localPoint : LOCAL_CRESCENT) {
                crescent.add(transformWorld(weaponMount, localPoint, worldOrigin, cursor));
            }
            List<Vec3> talon = new ArrayList<>(LOCAL_TALON.length);
            for (Vec3 localPoint : LOCAL_TALON) {
                talon.add(transformWorld(weaponMount, localPoint, worldOrigin, cursor));
            }
            Vec3 hub = transformWorld(weaponMount, LOCAL_HUB, worldOrigin, cursor);
            Vec3 grip = transformWorld(weaponMount, LOCAL_PALM, worldOrigin, cursor);
            Vec3 tail = transformWorld(weaponMount, LOCAL_TAIL, worldOrigin, cursor);
            Vector3f normalVec = weaponMount.transformDirection(0.0F, 0.0F, 1.0F, cursor);
            Vec3 normal = safeNormalize(new Vec3(normalVec.x, normalVec.y, normalVec.z), new Vec3(0.0, 0.0, 1.0));
            return new BladeSpan(crescent, talon, hub, grip, tail, normal);
        }

        public static BladeSpan fromEdgeEndpoints(Vec3 bladeRootWorld, Vec3 bladeTipWorld, Vec3 gripWorld, Vec3 tailWorld) {
            if (bladeRootWorld == null || bladeTipWorld == null) {
                return null;
            }
            Vec3 resolvedGrip = gripWorld != null ? gripWorld : bladeRootWorld.lerp(bladeTipWorld, 0.5).add(0.0, -1.2, 0.0);
            Vec3 chord = bladeTipWorld.subtract(bladeRootWorld);
            double chordLength = chord.length();
            if (chordLength < 1.0E-4) {
                return null;
            }
            Vec3 midpoint = bladeRootWorld.lerp(bladeTipWorld, 0.5);
            Vec3 outward = safeNormalize(midpoint.subtract(resolvedGrip), WORLD_UP);
            Vec3 planeNormal = safeNormalize(chord.cross(outward), new Vec3(0.0, 0.0, 1.0));
            Vec3 archDir = safeNormalize(planeNormal.cross(chord), outward);
            if (archDir.dot(outward) < 0.0) {
                archDir = archDir.scale(-1.0);
            }
            int sampleCount = 8;
            List<Vec3> crescent = new ArrayList<>(sampleCount);
            for (int stepIndex = 0; stepIndex < sampleCount; stepIndex++) {
                double fraction = stepIndex / (double) (sampleCount - 1);
                double bow = Math.sin(fraction * Math.PI) * chordLength * 0.16;
                crescent.add(bladeRootWorld.lerp(bladeTipWorld, fraction).add(archDir.scale(bow)));
            }
            Vec3 hub = bladeRootWorld.add(resolvedGrip.subtract(bladeTipWorld).scale(0.18));
            Vec3 resolvedTail = tailWorld != null
                    ? tailWorld
                    : resolvedGrip.add(resolvedGrip.subtract(hub).scale(1.15));
            return new BladeSpan(crescent, List.of(), hub, resolvedGrip, resolvedTail, planeNormal);
        }

        public Vec3 bladeRootWorld() {
            if (crescentEdge.isEmpty()) {
                return hubWorld;
            }
            return crescentEdge.size() >= 11 ? crescentEdge.get(3) : crescentEdge.get(0);
        }

        public Vec3 bladeTipWorld() {
            return crescentEdge.isEmpty() ? hubWorld : crescentEdge.get(crescentEdge.size() - 1);
        }

        public Vec3 talonTipWorld() {
            return talonEdge.isEmpty() ? null : talonEdge.get(talonEdge.size() - 1);
        }

        public Vec3 shaftAxis() {
            if (hubWorld != null && tailWorld != null) {
                return safeNormalize(hubWorld.subtract(tailWorld), WORLD_UP);
            }
            if (hubWorld != null && gripWorld != null) {
                return safeNormalize(hubWorld.subtract(gripWorld), WORLD_UP);
            }
            return WORLD_UP;
        }
    }

    public record RiftContext(
            ClientLevel level,
            Camera camera,
            Vec3 riftWorld,
            double spacing,
            double clipTick
    ) {
    }

    public record FlyingContext(
            ClientLevel level,
            Camera camera,
            BladeSpan currentSpan,
            BladeSampler wakeSampler,
            double spacing,
            double clipTick
    ) {
    }

    public record HeldContext(
            ClientLevel level,
            Camera camera,
            BladeSpan currentSpan,
            Vec3 contactWorld,
            double spacing,
            double clipTick
    ) {
    }

    public static double smoothStep(double value) {
        double clamped = Mth.clamp(value, 0.0, 1.0);
        return clamped * clamped * (3.0 - 2.0 * clamped);
    }

    public static double riftOpenRatio(double clipTick) {
        if (clipTick < RIFT_START_TICK || clipTick >= RIFT_CLOSE_END_TICK) {
            return 0.0;
        }
        double openFactor = 0.12 + 0.88 * smoothStep((clipTick - RIFT_START_TICK) / 18.0);
        double closeFactor = 1.0 - smoothStep((clipTick - 198.0) / (RIFT_CLOSE_END_TICK - 198.0));
        return Mth.clamp(openFactor * closeFactor, 0.0, 1.0);
    }

    public static double riftSurgeRatio(double clipTick) {
        if (clipTick <= 184.0 || clipTick >= 194.5) {
            return 0.0;
        }
        if (clipTick <= FLIGHT_START_TICK) {
            return smoothStep((clipTick - 184.0) / (FLIGHT_START_TICK - 184.0));
        }
        return 1.0 - smoothStep((clipTick - FLIGHT_START_TICK) / (194.5 - FLIGHT_START_TICK));
    }

    public static float riftLensStrength(double clipTick) {
        if (clipTick <= LENS_START_TICK || clipTick >= LENS_END_TICK) {
            return 0.0F;
        }
        double fadeIn = smoothStep((clipTick - LENS_START_TICK) / 5.0);
        double fadeOut = 1.0 - smoothStep((clipTick - 182.0) / (LENS_END_TICK - 182.0));
        return (float) (0.20 * fadeIn * fadeOut);
    }

    public static double wakeTailTicks(double clipTick) {
        if (clipTick <= FLIGHT_START_TICK || clipTick >= WAKE_RETRACT_END_TICK) {
            return 0.0;
        }
        double growFactor = smoothStep((clipTick - FLIGHT_START_TICK) / 5.0);
        double retractFactor = 1.0 - smoothStep((clipTick - WAKE_RETRACT_START_TICK)
                / (WAKE_RETRACT_END_TICK - WAKE_RETRACT_START_TICK));
        return 3.5 * growFactor * retractFactor;
    }

    public static float wakeOpacity(double clipTick) {
        if (clipTick <= FLIGHT_START_TICK || clipTick >= WAKE_RETRACT_END_TICK) {
            return 0.0F;
        }
        double fadeIn = smoothStep((clipTick - FLIGHT_START_TICK) / 3.0);
        double retractFade = 1.0 - smoothStep((clipTick - WAKE_RETRACT_START_TICK)
                / (WAKE_RETRACT_END_TICK - WAKE_RETRACT_START_TICK));
        return (float) Mth.clamp(fadeIn * retractFade, 0.0, 1.0);
    }

    public static float catchAccentStrength(double clipTick) {
        if (clipTick < CATCH_TICK || clipTick >= CATCH_FLASH_END_TICK) {
            return 0.0F;
        }
        double elapsed = clipTick - CATCH_TICK;
        double onset = elapsed < 0.8 ? 0.85 + 0.15 * smoothStep(elapsed / 0.8) : 1.0;
        double decay = 1.0 - smoothStep((elapsed - 0.8) / (CATCH_FLASH_END_TICK - CATCH_TICK - 0.8));
        return (float) Mth.clamp(onset * decay, 0.0, 1.0);
    }

    public static float catchSweepProgress(double clipTick) {
        if (clipTick < CATCH_TICK || clipTick >= CATCH_FLASH_END_TICK) {
            return 0.0F;
        }
        double fraction = (clipTick - CATCH_TICK) / (CATCH_FLASH_END_TICK - CATCH_TICK);
        return (float) Mth.clamp(0.05 + 0.95 * smoothStep(fraction), 0.0, 1.0);
    }

    public static float heldSheenOpacity(double clipTick) {
        if (clipTick < CATCH_TICK || clipTick >= HELD_SHEEN_END_TICK) {
            return 0.0F;
        }
        double fadeOut = 1.0 - smoothStep((clipTick - 283.0) / (HELD_SHEEN_END_TICK - 283.0));
        return (float) (0.56 * fadeOut);
    }

    public static float contactRingStrength(double clipTick) {
        if (clipTick < CONTACT_TICK || clipTick >= CONTACT_FLASH_END_TICK) {
            return 0.0F;
        }
        double elapsed = clipTick - CONTACT_TICK;
        double onset = elapsed < 0.8 ? 0.78 + 0.22 * smoothStep(elapsed / 0.8) : 1.0;
        double decay = 1.0 - smoothStep((elapsed - 0.8) / (CONTACT_FLASH_END_TICK - CONTACT_TICK - 0.8));
        return (float) Mth.clamp(onset * decay, 0.0, 1.0);
    }

    public static float contactFlashStrength(double clipTick) {
        if (clipTick < CONTACT_TICK || clipTick >= 295.5) {
            return 0.0F;
        }
        double elapsed = clipTick - CONTACT_TICK;
        double onset = elapsed < 0.6 ? 0.88 + 0.12 * smoothStep(elapsed / 0.6) : 1.0;
        double decay = 1.0 - smoothStep((elapsed - 0.6) / 4.9);
        return (float) Mth.clamp(onset * decay, 0.0, 1.0);
    }

    public static GravitySceneLensRenderer.Field riftLensField(Camera camera, Vec3 riftWorld, double spacing, double clipTick) {
        if (camera == null || riftWorld == null) {
            return null;
        }
        float strength = riftLensStrength(clipTick);
        if (strength <= 0.001F) {
            return null;
        }
        double safeSpacing = Math.max(0.1, spacing);
        double openRatio = riftOpenRatio(clipTick);
        Vec3 viewRay = safeNormalize(riftWorld.subtract(camera.getPosition()), new Vec3(0.0, 0.0, -1.0));
        Vec3 lensCenter = riftWorld.add(viewRay.scale(0.65 * safeSpacing));
        float lensRadius = (float) (3.75 * safeSpacing * (0.42 + 0.58 * openRatio));
        return new GravitySceneLensRenderer.Field(lensCenter, lensRadius, strength, (float) (clipTick - RIFT_START_TICK));
    }

    /** Graph-owned variant for the rift geometry. Entity and weapon models remain on the host path. */
    public static boolean drawRift(PoseStack pose,
            VisualRenderGraph.PassContext<VisualPipelineFrame> pass, RiftContext context) {
        if (pose == null || pass == null || context == null || context.riftWorld() == null || context.camera() == null)
            return false;
        double clipTick = context.clipTick();
        double openRatio = riftOpenRatio(clipTick);
        if (openRatio <= 0.001) return false;
        Vec3 riftWorld = context.riftWorld();
        float detailScale = context.level() != null ? ClientVisualBudget.detailScale(context.level(), riftWorld) : 1.0F;
        if (detailScale <= 0.0F) return false;
        double safeSpacing = Math.max(0.1, context.spacing());
        double surgeRatio = riftSurgeRatio(clipTick);
        Vec3 toCamera = safeNormalize(context.camera().getPosition().subtract(riftWorld), new Vec3(0.0, 0.0, 1.0));
        Vec3 rawRight = safeNormalize(WORLD_UP.cross(toCamera), WORLD_EAST);
        Vec3 rawUp = safeNormalize(toCamera.cross(rawRight), WORLD_UP);
        double tiltCos = Math.cos(-0.12), tiltSin = Math.sin(-0.12);
        Vec3 basisRight = rawRight.scale(tiltCos).subtract(rawUp.scale(tiltSin));
        Vec3 basisUp = rawRight.scale(tiltSin).add(rawUp.scale(tiltCos));
        double heightGrow = smoothStep(Math.min(1.0, (clipTick - RIFT_START_TICK) / 14.0));
        double coreHalfHeight = 4.15 * safeSpacing * (0.68 + 0.32 * heightGrow) * (0.52 + 0.48 * openRatio);
        double coreHalfWidth = 2.05 * safeSpacing * (0.14 + 0.86 * openRatio + 0.12 * surgeRatio);
        float coreAlpha = (float) Mth.clamp(smoothStep(Math.min(1.0, openRatio * 1.42)) * 0.96, 0.0, 1.0);
        Matrix4f matrix = pose.last().pose();
        ResourceLocation voidTex = AgaitolosSummonMaterials.TEX_VOID_CORE;
        ResourceLocation rimMaterial = surgeRatio > 0.35 ? AgaitolosSummonMaterials.RIFT_RIM_SURGE : AgaitolosSummonMaterials.RIFT_RIM;
        boolean needsVortex = detailScale >= .45F && openRatio > .14;
        boolean needsMotes = detailScale >= .60F && openRatio > .16;
        if (!GeometryPass.supportsMaterial(AgaitolosSummonMaterials.VOID_HALO)
                || !GeometryPass.supportsMaterial(AgaitolosSummonMaterials.VOID_CORE)
                || !GeometryPass.supportsMaterial(rimMaterial)
                || (needsVortex && !GeometryPass.supportsMaterial(AgaitolosSummonMaterials.VORTEX_ARM))
                || (needsMotes && !GeometryPass.supportsMaterial(AgaitolosSummonMaterials.CONTACT_FLASH))) {
            return false;
        }
        boolean submitted = GeometryPass.tryEffect(pass, AgaitolosSummonMaterials.VOID_HALO, voidTex, Map.of(), false,
                out -> emitAlignedQuad(new SinkVertexConsumer(out, matrix), matrix,
                        riftWorld.subtract(toCamera.scale(0.06 * safeSpacing)), basisRight.scale(coreHalfWidth * 1.48),
                        basisUp.scale(coreHalfHeight * 1.32), COLOR_VOID_HALO, (float) (0.66 * openRatio)));
        submitted |= GeometryPass.tryEffect(pass, AgaitolosSummonMaterials.VOID_CORE, voidTex, Map.of(), false, out -> {
            VertexConsumer consumer = new SinkVertexConsumer(out, matrix);
            emitFacetedCore(consumer, matrix, riftWorld, basisRight, basisUp, coreHalfWidth, coreHalfHeight,
                    COLOR_ABYSS_INNER, COLOR_ABYSS_MAIN, coreAlpha);
            emitFacetedCore(consumer, matrix, riftWorld.add(toCamera.scale(0.015 * safeSpacing)), basisRight, basisUp,
                    coreHalfWidth * 0.64, coreHalfHeight * 0.66, COLOR_ABYSS_INNER, COLOR_ABYSS_INNER, coreAlpha * .94F);
        });
        ResourceLocation rimTex = AgaitolosSummonMaterials.TEX_RIFT_RIM;
        submitted |= GeometryPass.tryEffect(pass, rimMaterial, rimTex, Map.of(), false, out -> {
            VertexConsumer consumer = new SinkVertexConsumer(out, matrix);
            emitFacetedRiftRim(consumer, matrix, riftWorld.add(toCamera.scale(0.03 * safeSpacing)), basisRight, basisUp,
                    coreHalfWidth, coreHalfHeight, .88, 1.24 + .14 * surgeRatio, COLOR_RAZOR_CYAN, COLOR_ROYAL_PURPLE,
                    (float) Mth.clamp((.84 + .16 * surgeRatio) * openRatio, 0, 1), (float) Mth.clamp(.72 * openRatio, 0, 1), clipTick);
            if (surgeRatio <= .35) emitFacetedRiftRim(consumer, matrix, riftWorld.add(toCamera.scale(.042 * safeSpacing)),
                    basisRight, basisUp, coreHalfWidth, coreHalfHeight, .90, 1.05, COLOR_RAZOR_CYAN, COLOR_ROYAL_TEAL,
                    (float) Mth.clamp(.92 * openRatio, 0, 1), (float) Mth.clamp(.65 * openRatio, 0, 1), clipTick);
        });
        if (detailScale >= .45F && openRatio > .14) {
            ResourceLocation arcTex = AgaitolosSummonMaterials.TEX_VORTEX_ARC;
            submitted |= GeometryPass.tryEffect(pass, AgaitolosSummonMaterials.VORTEX_ARM, arcTex, Map.of(), false,
                    out -> emitVortexArms(new SinkVertexConsumer(out, matrix), matrix, riftWorld.add(toCamera.scale(.045 * safeSpacing)),
                            basisRight, basisUp, coreHalfWidth, coreHalfHeight * .76, 3, clipTick,
                            (float) Mth.clamp(openRatio * (.72 + .22 * surgeRatio), 0, 1)));
        }
        if (detailScale >= .60F && openRatio > .16) {
            ResourceLocation flashTex = AgaitolosSummonMaterials.TEX_FLASH_CORE;
            submitted |= GeometryPass.tryEffect(pass, AgaitolosSummonMaterials.CONTACT_FLASH, flashTex, Map.of(), false,
                    out -> emitInwardRiftMotes(new SinkVertexConsumer(out, matrix), matrix, riftWorld.add(toCamera.scale(.05 * safeSpacing)),
                            basisRight, basisUp, coreHalfWidth, coreHalfHeight, safeSpacing, clipTick, (float) openRatio));
        }
        return submitted;
    }

    /** Graph-owned variant for flying weapon accents. The weapon model itself remains host-rendered. */
    public static boolean drawFlyingScytheFx(PoseStack pose,
            VisualRenderGraph.PassContext<VisualPipelineFrame> pass, FlyingContext context) {
        if (pose == null || pass == null || context == null || context.currentSpan() == null || context.camera() == null)
            return false;
        double clipTick = context.clipTick();
        if (clipTick < FLIGHT_START_TICK || clipTick >= CATCH_TICK) return false;
        BladeSpan currentSpan = context.currentSpan();
        Vec3 focusWorld = currentSpan.hubWorld() != null ? currentSpan.hubWorld() : currentSpan.bladeTipWorld();
        float detailScale = context.level() != null && focusWorld != null
                ? ClientVisualBudget.detailScale(context.level(), focusWorld) : 1.0F;
        if (detailScale <= 0.0F) return false;

        double safeSpacing = Math.max(0.1, context.spacing());
        float emergeFade = (float) (0.50 + 0.50 * smoothStep((clipTick - FLIGHT_START_TICK) / 2.2));
        float edgeOpacity = 0.86F * emergeFade;
        ResourceLocation sheenMaterial = AgaitolosSummonMaterials.bladeSheen(0.0F);
        boolean hasWake = false;
        boolean hasTip = false;
        List<BladeSpan> history = null;
        double tailTicks = wakeTailTicks(clipTick);
        float wakeAlpha = wakeOpacity(clipTick);
        if (tailTicks > 0.12 && wakeAlpha > 0.01F && context.wakeSampler() != null) {
            int rawSteps = Math.max(2, (int) Math.ceil(tailTicks / WAKE_SUBSTEP_TICKS));
            int stepCount = detailScale < 0.75F ? Math.max(2, rawSteps / 2) : rawSteps;
            history = new ArrayList<>(stepCount + 1);
            history.add(currentSpan);
            double stepDelta = tailTicks / stepCount;
            for (int stepIndex = 1; stepIndex <= stepCount; stepIndex++) {
                double sampleTick = Math.max(FLIGHT_START_TICK, clipTick - stepIndex * stepDelta);
                BladeSpan sampledSpan = context.wakeSampler().sample(sampleTick);
                if (sampledSpan == null) break;
                history.add(sampledSpan);
            }
            hasWake = history.size() >= 2;
            hasTip = hasWake && detailScale >= 0.55F;
        }
        if (!GeometryPass.supportsMaterial(sheenMaterial)
                || (hasWake && !GeometryPass.supportsMaterial(AgaitolosSummonMaterials.BLADE_WAKE))
                || (hasTip && !GeometryPass.supportsMaterial(AgaitolosSummonMaterials.BLADE_TIP_THREAD))) return false;

        Matrix4f matrix = pose.last().pose();
        boolean submitted = GeometryPass.tryEffect(pass, sheenMaterial,
                AgaitolosSummonMaterials.TEX_BLADE_SHEEN, Map.of(), false,
                out -> emitBladeEdgeSheen(new SinkVertexConsumer(out, matrix), matrix, context.camera().getPosition(),
                        currentSpan, safeSpacing, 0.0F, edgeOpacity));
        if (hasWake) {
            List<BladeSpan> finalHistory = history;
            submitted &= GeometryPass.tryEffect(pass, AgaitolosSummonMaterials.BLADE_WAKE,
                    AgaitolosSummonMaterials.TEX_BLADE_SHEEN, Map.of(), false,
                    out -> emitSweptBladeWake(new SinkVertexConsumer(out, matrix), matrix, context.camera().getPosition(),
                            finalHistory, safeSpacing, wakeAlpha * 0.78F));
            if (hasTip) {
                submitted &= GeometryPass.tryEffect(pass, AgaitolosSummonMaterials.BLADE_TIP_THREAD,
                        EnergyGeometry.WHITE, Map.of(), false,
                        out -> emitTipThread(new SinkVertexConsumer(out, matrix), matrix, context.camera().getPosition(),
                                finalHistory, safeSpacing, wakeAlpha * 0.88F));
            }
        }
        return submitted;
    }

    /** Graph-owned variant for the held weapon sheen and contact accents. */
    public static boolean drawHeldScytheFx(PoseStack pose,
            VisualRenderGraph.PassContext<VisualPipelineFrame> pass, HeldContext context) {
        if (pose == null || pass == null || context == null || context.camera() == null) return false;
        double clipTick = context.clipTick();
        if (clipTick < CATCH_TICK || clipTick >= CONTACT_FLASH_END_TICK) return false;
        BladeSpan currentSpan = context.currentSpan();
        Vec3 anchorPoint = context.contactWorld() != null ? context.contactWorld()
                : (currentSpan != null ? currentSpan.gripWorld() : null);
        if (anchorPoint == null) return false;
        float detailScale = context.level() != null ? ClientVisualBudget.detailScale(context.level(), anchorPoint) : 1.0F;
        if (detailScale <= 0.0F) return false;

        double safeSpacing = Math.max(0.1, context.spacing());
        float catchStrength = catchAccentStrength(clipTick);
        float sweepProgress = catchSweepProgress(clipTick);
        float heldAlpha = heldSheenOpacity(clipTick);
        float combinedSheen = Mth.clamp(heldAlpha + catchStrength * 0.36F, 0.0F, 0.94F);
        boolean needsSheen = currentSpan != null && (heldAlpha > .005F || catchStrength > .005F);
        boolean needsCatch = catchStrength > .005F && currentSpan != null && currentSpan.gripWorld() != null;
        float ringStrength = contactRingStrength(clipTick);
        float flashStrength = contactFlashStrength(clipTick);
        Vec3 contactPoint = context.contactWorld() != null ? context.contactWorld()
                : (currentSpan != null ? currentSpan.tailWorld() : null);
        boolean needsRing = contactPoint != null && ringStrength > .005F;
        boolean needsFlash = contactPoint != null && flashStrength > .005F;
        ResourceLocation sheenMaterial = AgaitolosSummonMaterials.bladeSheen(catchStrength > .01F ? sweepProgress : 0.0F);
        if ((needsSheen && !GeometryPass.supportsMaterial(sheenMaterial))
                || ((needsCatch || needsRing) && !GeometryPass.supportsMaterial(AgaitolosSummonMaterials.CONTACT_PULSE))
                || ((needsCatch || needsFlash) && !GeometryPass.supportsMaterial(AgaitolosSummonMaterials.CONTACT_FLASH))) return false;

        Matrix4f matrix = pose.last().pose();
        Vec3 cameraPos = context.camera().getPosition();
        boolean submitted = true;
        if (needsSheen) {
            submitted &= GeometryPass.tryEffect(pass, sheenMaterial,
                    AgaitolosSummonMaterials.TEX_BLADE_SHEEN, Map.of(), false,
                    out -> emitBladeEdgeSheen(new SinkVertexConsumer(out, matrix), matrix, cameraPos, currentSpan,
                            safeSpacing, catchStrength > .01F ? sweepProgress : 0.0F, combinedSheen));
        }
        if (needsCatch) {
            submitted &= GeometryPass.tryEffect(pass, AgaitolosSummonMaterials.CONTACT_PULSE,
                    AgaitolosSummonMaterials.TEX_PULSE_RING, Map.of(), false,
                    out -> emitCatchPulse(out, matrix, currentSpan, safeSpacing, catchStrength, sweepProgress));
            submitted &= GeometryPass.tryEffect(pass, AgaitolosSummonMaterials.CONTACT_FLASH,
                    AgaitolosSummonMaterials.TEX_FLASH_CORE, Map.of(), false,
                    out -> emitCatchFlash(out, matrix, cameraPos, currentSpan, safeSpacing, catchStrength));
        }
        if (needsRing) {
            submitted &= GeometryPass.tryEffect(pass, AgaitolosSummonMaterials.CONTACT_PULSE,
                    AgaitolosSummonMaterials.TEX_PULSE_RING, Map.of(), false,
                    out -> emitContactPulse(out, matrix, contactPoint, safeSpacing, clipTick, ringStrength));
        }
        if (needsFlash) {
            submitted &= GeometryPass.tryEffect(pass, AgaitolosSummonMaterials.CONTACT_FLASH,
                    AgaitolosSummonMaterials.TEX_FLASH_CORE, Map.of(), false,
                    out -> emitContactFlash(out, matrix, cameraPos, contactPoint, safeSpacing, flashStrength));
        }
        return submitted;
    }

    private static void emitFacetedCore(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 centerWorld,
            Vec3 basisRight,
            Vec3 basisUp,
            double halfWidth,
            double halfHeight,
            int innerRgb,
            int outerRgb,
            float alpha
    ) {
        if (alpha <= 0.002F) {
            return;
        }
        int vertexCount = RIFT_DIAMOND.length;
        for (int vertexIndex = 0; vertexIndex < vertexCount; vertexIndex++) {
            int nextIndex = (vertexIndex + 1) % vertexCount;
            double currX = RIFT_DIAMOND[vertexIndex][0];
            double currY = RIFT_DIAMOND[vertexIndex][1];
            double nextX = RIFT_DIAMOND[nextIndex][0];
            double nextY = RIFT_DIAMOND[nextIndex][1];

            Vec3 currWorld = centerWorld
                    .add(basisRight.scale(currX * halfWidth))
                    .add(basisUp.scale(currY * halfHeight));
            Vec3 nextWorld = centerWorld
                    .add(basisRight.scale(nextX * halfWidth))
                    .add(basisUp.scale(nextY * halfHeight));

            float currU = (float) (0.5 + 0.46 * currX);
            float currV = (float) (0.5 - 0.46 * currY);
            float nextU = (float) (0.5 + 0.46 * nextX);
            float nextV = (float) (0.5 - 0.46 * nextY);

            emitVertex(consumer, poseMatrix, centerWorld, 0.5F, 0.5F, innerRgb, alpha);
            emitVertex(consumer, poseMatrix, centerWorld, 0.5F, 0.5F, innerRgb, alpha);
            emitVertex(consumer, poseMatrix, currWorld, currU, currV, outerRgb, alpha * 0.94F);
            emitVertex(consumer, poseMatrix, nextWorld, nextU, nextV, outerRgb, alpha * 0.94F);
        }
    }

    private static void emitFacetedRiftRim(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 centerWorld,
            Vec3 basisRight,
            Vec3 basisUp,
            double halfWidth,
            double halfHeight,
            double innerScale,
            double outerScale,
            int innerRgb,
            int outerRgb,
            float innerAlpha,
            float outerAlpha,
            double clipTick
    ) {
        if (innerAlpha <= 0.002F && outerAlpha <= 0.002F) {
            return;
        }
        int vertexCount = RIFT_DIAMOND.length;
        double phase = (clipTick - RIFT_START_TICK) * 0.12;
        for (int vertexIndex = 0; vertexIndex < vertexCount; vertexIndex++) {
            int nextIndex = (vertexIndex + 1) % vertexCount;
            double currX = RIFT_DIAMOND[vertexIndex][0];
            double currY = RIFT_DIAMOND[vertexIndex][1];
            double nextX = RIFT_DIAMOND[nextIndex][0];
            double nextY = RIFT_DIAMOND[nextIndex][1];

            double currJag = 1.0 + 0.07 * Math.sin(vertexIndex * 2.3 + phase);
            double nextJag = 1.0 + 0.07 * Math.sin(nextIndex * 2.3 + phase);

            Vec3 innerCurr = centerWorld
                    .add(basisRight.scale(currX * halfWidth * innerScale))
                    .add(basisUp.scale(currY * halfHeight * innerScale));
            Vec3 innerNext = centerWorld
                    .add(basisRight.scale(nextX * halfWidth * innerScale))
                    .add(basisUp.scale(nextY * halfHeight * innerScale));
            Vec3 outerCurr = centerWorld
                    .add(basisRight.scale(currX * halfWidth * outerScale * currJag))
                    .add(basisUp.scale(currY * halfHeight * outerScale * currJag));
            Vec3 outerNext = centerWorld
                    .add(basisRight.scale(nextX * halfWidth * outerScale * nextJag))
                    .add(basisUp.scale(nextY * halfHeight * outerScale * nextJag));

            float startU = vertexIndex / (float) vertexCount;
            float endU = (vertexIndex + 1) / (float) vertexCount;

            emitVertex(consumer, poseMatrix, outerCurr, startU, 0.0F, outerRgb, outerAlpha);
            emitVertex(consumer, poseMatrix, innerCurr, startU, 1.0F, innerRgb, innerAlpha);
            emitVertex(consumer, poseMatrix, innerNext, endU, 1.0F, innerRgb, innerAlpha);
            emitVertex(consumer, poseMatrix, outerNext, endU, 0.0F, outerRgb, outerAlpha);
        }
    }


    private static void emitVortexArms(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 centerWorld,
            Vec3 basisRight,
            Vec3 basisUp,
            double halfWidth,
            double halfHeight,
            int armCount,
            double clipTick,
            float opacity
    ) {
        if (opacity <= 0.005F || armCount <= 0) return;
        int segmentCount = 12;
        double timeSpin = (clipTick - RIFT_START_TICK) * 0.095;
        double baseWidth = Math.min(halfWidth, halfHeight) * 0.24;

        for (int armIndex = 0; armIndex < armCount; armIndex++) {
            double armBaseAngle = armIndex * (Math.PI * 2.0 / armCount) - timeSpin;
            Vec3 prevOuter = null;
            Vec3 prevInner = null;
            float prevU = 0.0F;
            int prevRgb = COLOR_COURT_PURPLE;
            float prevAlpha = 0.0F;

            for (int stepIndex = 0; stepIndex <= segmentCount; stepIndex++) {
                double fraction = stepIndex / (double) segmentCount;
                double angle = armBaseAngle + fraction * 2.15;
                double radiusScale = Mth.lerp(fraction, 1.78, 0.84);
                double cosAngle = Math.cos(angle);
                double sinAngle = Math.sin(angle);

                Vec3 spineWorld = centerWorld
                        .add(basisRight.scale(cosAngle * halfWidth * radiusScale))
                        .add(basisUp.scale(sinAngle * halfHeight * radiusScale));
                Vec3 radialDir = safeNormalize(
                        basisRight.scale(cosAngle * halfWidth).add(basisUp.scale(sinAngle * halfHeight)),
                        basisRight
                );
                double ribbonHalfWidth = baseWidth * Mth.lerp(fraction, 1.0, 0.34);
                Vec3 currOuter = spineWorld.add(radialDir.scale(ribbonHalfWidth));
                Vec3 currInner = spineWorld.subtract(radialDir.scale(ribbonHalfWidth));

                int currRgb = lerpRgb(COLOR_COURT_PURPLE, COLOR_ROYAL_TEAL, (float) Math.pow(fraction, 0.85));
                float taper = (float) (smoothStep(fraction / 0.18) * (1.0 - smoothStep((fraction - 0.82) / 0.18)));
                float currAlpha = opacity * taper;
                float currU = (float) fraction;

                if (prevOuter != null) {
                    emitVertex(consumer, poseMatrix, prevOuter, prevU, 0.0F, prevRgb, prevAlpha);
                    emitVertex(consumer, poseMatrix, prevInner, prevU, 1.0F, prevRgb, prevAlpha);
                    emitVertex(consumer, poseMatrix, currInner, currU, 1.0F, currRgb, currAlpha);
                    emitVertex(consumer, poseMatrix, currOuter, currU, 0.0F, currRgb, currAlpha);
                }

                prevOuter = currOuter;
                prevInner = currInner;
                prevU = currU;
                prevRgb = currRgb;
                prevAlpha = currAlpha;
            }
        }
    }


    private static void emitInwardRiftMotes(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 centerWorld,
            Vec3 basisRight,
            Vec3 basisUp,
            double halfWidth,
            double halfHeight,
            double safeSpacing,
            double clipTick,
            float openRatio
    ) {
        int moteCount = 14;
        double elapsed = Math.max(0.0, clipTick - RIFT_START_TICK);

        for (int moteIndex = 0; moteIndex < moteCount; moteIndex++) {
            double cyclePeriod = 14.0 + (moteIndex % 5) * 3.2;
            double cyclePhase = ((elapsed + moteIndex * 4.7) % cyclePeriod) / cyclePeriod;
            double angle = moteIndex * 2.3999632 + cyclePhase * 1.45 - elapsed * 0.04;
            double radialScale = Mth.lerp(cyclePhase, 1.92, 0.88);
            Vec3 moteCenter = centerWorld
                    .add(basisRight.scale(Math.cos(angle) * halfWidth * radialScale))
                    .add(basisUp.scale(Math.sin(angle) * halfHeight * radialScale));
            double moteRadius = (0.09 + 0.07 * ((moteIndex + 1) % 3)) * safeSpacing * (1.0 - 0.45 * cyclePhase);
            float moteAlpha = (float) (openRatio * Math.sin(cyclePhase * Math.PI) * 0.72);
            int moteRgb = (moteIndex % 2 == 0) ? COLOR_RAZOR_CYAN : COLOR_ROYAL_PURPLE;
            emitAlignedQuad(
                    consumer,
                    poseMatrix,
                    moteCenter,
                    basisRight.scale(moteRadius),
                    basisUp.scale(moteRadius),
                    moteRgb,
                    moteAlpha
            );
        }
    }

    private static void emitBladeEdgeSheen(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 cameraPos,
            BladeSpan span,
            double safeSpacing,
            float pulseProgress,
            float opacity) {
        if (opacity <= 0.005F) {
            return;
        }
emitSingleEdgeRibbon(
                consumer,
                poseMatrix,
                cameraPos,
                span.crescentEdge(),
                span.hubWorld(),
                span.bladeNormalWorld(),
                0.045 * safeSpacing,
                0.135 * safeSpacing,
                0.045 * safeSpacing,
                opacity,
                pulseProgress
        );
        if (span.talonEdge().size() >= 2) {
            emitSingleEdgeRibbon(
                    consumer,
                    poseMatrix,
                    cameraPos,
                    span.talonEdge(),
                    span.hubWorld(),
                    span.bladeNormalWorld(),
                    0.035 * safeSpacing,
                    0.100 * safeSpacing,
                    0.042 * safeSpacing,
                    opacity * 0.72F,
                    pulseProgress
            );
        }
    }

    private static void emitSingleEdgeRibbon(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 cameraPos,
            List<Vec3> edgePoints,
            Vec3 hubWorld,
            Vec3 planeNormal,
            double innerWidth,
            double outerWidth,
            double cameraBias,
            float opacity,
            float pulseProgress
    ) {
        int pointCount = edgePoints.size();
        if (pointCount < 2) {
            return;
        }
        Vec3 prevInner = null;
        Vec3 prevOuter = null;
        float prevU = 0.0F;
        int prevInnerRgb = COLOR_COURT_PURPLE;
        int prevOuterRgb = COLOR_ROYAL_TEAL;
        float prevAlpha = 0.0F;

        for (int pointIndex = 0; pointIndex < pointCount; pointIndex++) {
            Vec3 currentPoint = edgePoints.get(pointIndex);
            Vec3 prevPoint = edgePoints.get(Math.max(0, pointIndex - 1));
            Vec3 nextPoint = edgePoints.get(Math.min(pointCount - 1, pointIndex + 1));
            Vec3 tangent = safeNormalize(nextPoint.subtract(prevPoint), WORLD_EAST);
            Vec3 refFromHub = hubWorld != null ? currentPoint.subtract(hubWorld) : WORLD_UP;
            Vec3 outward = outwardInPlane(tangent, planeNormal, refFromHub);
            Vec3 toCamera = safeNormalize(cameraPos.subtract(currentPoint), new Vec3(0.0, 0.0, 1.0));
            Vec3 biasedPoint = currentPoint.add(toCamera.scale(cameraBias));

            float arcFraction = pointIndex / (float) (pointCount - 1);
            double widthProfile = 0.58 + 0.52 * Math.sin(arcFraction * Math.PI);
            Vec3 currInner = biasedPoint.subtract(outward.scale(innerWidth * widthProfile));
            Vec3 currOuter = biasedPoint.add(outward.scale(outerWidth * widthProfile));

            float pulseBoost = pulseProgress > 0.01F
                    ? (float) Math.max(0.0, 1.0 - Math.abs(arcFraction - pulseProgress) * 4.5) * 0.35F
                    : 0.0F;
            int currInnerRgb = lerpRgb(COLOR_COURT_PURPLE, COLOR_ROYAL_TEAL, Mth.clamp(arcFraction * 0.72F + pulseBoost, 0.0F, 1.0F));
            int currOuterRgb = lerpRgb(COLOR_ROYAL_TEAL, COLOR_RAZOR_CYAN, Mth.clamp(0.25F + arcFraction * 0.75F + pulseBoost, 0.0F, 1.0F));
            float endFade = (float) (smoothStep(arcFraction / 0.12) * (1.0 - 0.18 * smoothStep((arcFraction - 0.90) / 0.10)));
            float currAlpha = Mth.clamp(opacity * endFade * (1.0F + pulseBoost * 0.45F), 0.0F, 1.0F);

            if (prevInner != null) {
                emitVertex(consumer, poseMatrix, prevInner, prevU, 0.0F, prevInnerRgb, prevAlpha * 0.52F);
                emitVertex(consumer, poseMatrix, prevOuter, prevU, 1.0F, prevOuterRgb, prevAlpha);
                emitVertex(consumer, poseMatrix, currOuter, arcFraction, 1.0F, currOuterRgb, currAlpha);
                emitVertex(consumer, poseMatrix, currInner, arcFraction, 0.0F, currInnerRgb, currAlpha * 0.52F);
            }

            prevInner = currInner;
            prevOuter = currOuter;
            prevU = arcFraction;
            prevInnerRgb = currInnerRgb;
            prevOuterRgb = currOuterRgb;
            prevAlpha = currAlpha;
        }
    }

    private static void emitSweptBladeWake(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 cameraPos,
            List<BladeSpan> history,
            double safeSpacing,
            float opacity
    ) {
        if (history.size() < 2 || opacity <= 0.005F) {
            return;
        }
        BladeSpan headSpan = history.get(0);
        int fullPointCount = headSpan.crescentEdge().size();
        if (fullPointCount < 2) {
            return;
        }
        int startIndex = fullPointCount >= 11 ? 3 : 0;
        int sampleCount = fullPointCount - startIndex;
        if (sampleCount < 2) {
            return;
        }
int sliceCount = history.size();

        for (int sliceIndex = 0; sliceIndex < sliceCount - 1; sliceIndex++) {
            BladeSpan newerSpan = history.get(sliceIndex);
            BladeSpan olderSpan = history.get(sliceIndex + 1);
            if (newerSpan.crescentEdge().size() != fullPointCount || olderSpan.crescentEdge().size() != fullPointCount) {
                continue;
            }
            float freshNew = 1.0F - (sliceIndex / (float) (sliceCount - 1));
            float freshOld = 1.0F - ((sliceIndex + 1) / (float) (sliceCount - 1));
            float alphaNew = opacity * (float) Math.pow(freshNew, 1.25);
            float alphaOld = opacity * (float) Math.pow(freshOld, 1.25);
            double biasNew = sliceIndex == 0 ? 0.032 * safeSpacing : 0.0;

            for (int edgeOffset = 0; edgeOffset < sampleCount - 1; edgeOffset++) {
                int indexA = startIndex + edgeOffset;
                int indexB = indexA + 1;
                float arcA = edgeOffset / (float) (sampleCount - 1);
                float arcB = (edgeOffset + 1) / (float) (sampleCount - 1);

                Vec3 newPointA = newerSpan.crescentEdge().get(indexA);
                Vec3 newPointB = newerSpan.crescentEdge().get(indexB);
                Vec3 oldPointA = olderSpan.crescentEdge().get(indexA);
                Vec3 oldPointB = olderSpan.crescentEdge().get(indexB);

                if (biasNew > 0.0) {
                    newPointA = newPointA.add(safeNormalize(cameraPos.subtract(newPointA), WORLD_UP).scale(biasNew));
                    newPointB = newPointB.add(safeNormalize(cameraPos.subtract(newPointB), WORLD_UP).scale(biasNew));
                }

                int rgbNewA = lerpRgb(COLOR_COURT_PURPLE, COLOR_ROYAL_TEAL, Mth.clamp(freshNew * 0.55F + arcA * 0.45F, 0.0F, 1.0F));
                int rgbNewB = lerpRgb(COLOR_COURT_PURPLE, COLOR_RAZOR_CYAN, Mth.clamp(freshNew * 0.55F + arcB * 0.45F, 0.0F, 1.0F));
                int rgbOldA = lerpRgb(COLOR_DEEP_VIOLET, COLOR_COURT_PURPLE, Mth.clamp(freshOld * 0.70F + arcA * 0.30F, 0.0F, 1.0F));
                int rgbOldB = lerpRgb(COLOR_DEEP_VIOLET, COLOR_ROYAL_TEAL, Mth.clamp(freshOld * 0.65F + arcB * 0.35F, 0.0F, 1.0F));

                emitVertex(consumer, poseMatrix, oldPointA, arcA, freshOld, rgbOldA, alphaOld);
                emitVertex(consumer, poseMatrix, newPointA, arcA, freshNew, rgbNewA, alphaNew);
                emitVertex(consumer, poseMatrix, newPointB, arcB, freshNew, rgbNewB, alphaNew);
                emitVertex(consumer, poseMatrix, oldPointB, arcB, freshOld, rgbOldB, alphaOld);
            }
        }
    }

    private static void emitTipThread(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 cameraPos,
            List<BladeSpan> history,
            double safeSpacing,
            float opacity
    ) {
        if (history.size() < 2 || opacity <= 0.005F) {
            return;
        }
List<Vec3> mainTipTrack = new ArrayList<>(history.size());
        List<Vec3> talonTipTrack = new ArrayList<>(history.size());
        for (BladeSpan sampled : history) {
            if (sampled.bladeTipWorld() != null) {
                mainTipTrack.add(sampled.bladeTipWorld());
            }
            if (sampled.talonTipWorld() != null) {
                talonTipTrack.add(sampled.talonTipWorld());
            }
        }
        emitTrackRibbon(consumer, poseMatrix, cameraPos, mainTipTrack, 0.058 * safeSpacing, 0.008 * safeSpacing, opacity);
        if (talonTipTrack.size() >= 2) {
            emitTrackRibbon(consumer, poseMatrix, cameraPos, talonTipTrack, 0.038 * safeSpacing, 0.006 * safeSpacing, opacity * 0.62F);
        }
    }

    private static void emitTrackRibbon(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 cameraPos,
            List<Vec3> trackPoints,
            double headHalfWidth,
            double tailHalfWidth,
            float opacity
    ) {
        int pointCount = trackPoints.size();
        if (pointCount < 2) {
            return;
        }
        Vec3 prevLeft = null;
        Vec3 prevRight = null;
        float prevAge = 0.0F;
        int prevRgb = COLOR_RAZOR_CYAN;
        float prevAlpha = opacity;

        for (int pointIndex = 0; pointIndex < pointCount; pointIndex++) {
            Vec3 currentPoint = trackPoints.get(pointIndex);
            Vec3 prevPoint = trackPoints.get(Math.max(0, pointIndex - 1));
            Vec3 nextPoint = trackPoints.get(Math.min(pointCount - 1, pointIndex + 1));
            Vec3 tangent = safeNormalize(nextPoint.subtract(prevPoint), WORLD_EAST);
            Vec3 toCamera = safeNormalize(cameraPos.subtract(currentPoint), WORLD_UP);
            Vec3 side = safeNormalize(tangent.cross(toCamera), WORLD_EAST);

            float tipAge = pointIndex / (float) (pointCount - 1);
            double halfWidth = Mth.lerp(tipAge, headHalfWidth, tailHalfWidth);
            Vec3 biasedCenter = pointIndex == 0 ? currentPoint.add(toCamera.scale(0.036 * (headHalfWidth / 0.058))) : currentPoint;
            Vec3 currLeft = biasedCenter.subtract(side.scale(halfWidth));
            Vec3 currRight = biasedCenter.add(side.scale(halfWidth));
            int currRgb = lerpRgb(COLOR_RAZOR_CYAN, COLOR_ROYAL_TEAL, tipAge);
            float currAlpha = opacity * (float) Math.pow(1.0F - tipAge, 1.35);

            if (prevLeft != null) {
                emitVertex(consumer, poseMatrix, prevLeft, prevAge, 0.0F, prevRgb, prevAlpha);
                emitVertex(consumer, poseMatrix, prevRight, prevAge, 1.0F, prevRgb, prevAlpha);
                emitVertex(consumer, poseMatrix, currRight, tipAge, 1.0F, currRgb, currAlpha);
                emitVertex(consumer, poseMatrix, currLeft, tipAge, 0.0F, currRgb, currAlpha);
            }

            prevLeft = currLeft;
            prevRight = currRight;
            prevAge = tipAge;
            prevRgb = currRgb;
            prevAlpha = currAlpha;
        }
    }


    private static void emitCatchPulse(EnergyGeometry.Sink sink, Matrix4f poseMatrix, BladeSpan span,
                                       double safeSpacing, float catchStrength, float sweepProgress) {
        Vec3 gripWorld = span.gripWorld();
        Vec3 shaftDir = span.shaftAxis();
        Vec3 guideAxis = Math.abs(shaftDir.dot(WORLD_UP)) < 0.95 ? WORLD_UP : WORLD_EAST;
        Vec3 ringRight = safeNormalize(shaftDir.cross(guideAxis), WORLD_EAST);
        Vec3 ringForward = safeNormalize(shaftDir.cross(ringRight), WORLD_UP);
        double outerRadius = Mth.lerp(sweepProgress, 0.65, 1.48) * safeSpacing;
        double innerRadius = Mth.lerp(sweepProgress, 0.46, 1.08) * safeSpacing;
        VertexConsumer consumer = new SinkVertexConsumer(sink, poseMatrix);
        emitAlignedQuad(consumer, poseMatrix, gripWorld, ringRight.scale(outerRadius), ringForward.scale(outerRadius),
                COLOR_CATCH_OUTER, catchStrength * .72F);
        emitAlignedQuad(consumer, poseMatrix, gripWorld.add(shaftDir.scale(.05 * safeSpacing)),
                ringRight.scale(innerRadius), ringForward.scale(innerRadius), COLOR_ROYAL_TEAL, catchStrength * .84F);
    }

    private static void emitCatchFlash(EnergyGeometry.Sink sink, Matrix4f poseMatrix, Vec3 cameraPos, BladeSpan span,
                                       double safeSpacing, float catchStrength) {
        Vec3 gripWorld = span.gripWorld();
        Vec3 offsetSparkAnchor = gripWorld.add(span.shaftAxis().scale(.55 * safeSpacing));
        Vec3 toCamera = safeNormalize(cameraPos.subtract(offsetSparkAnchor), WORLD_UP);
        emitBillboardQuad(new SinkVertexConsumer(sink, poseMatrix), poseMatrix, cameraPos,
                offsetSparkAnchor.add(toCamera.scale(.04 * safeSpacing)),
                (.32 + .16 * catchStrength) * safeSpacing, COLOR_RAZOR_CYAN, catchStrength * .60F);
    }


    private static void emitContactPulse(EnergyGeometry.Sink sink, Matrix4f poseMatrix, Vec3 contactWorld,
                                         double safeSpacing, double clipTick, float ringStrength) {
        double expandProgress = smoothStep((clipTick - CONTACT_TICK) / (CONTACT_FLASH_END_TICK - CONTACT_TICK));
        Vec3 groundCenter = contactWorld.add(0.0, 0.06 * safeSpacing, 0.0);
        double outerRadius = Mth.lerp(expandProgress, .72, 2.40) * safeSpacing;
        double innerRadius = Mth.lerp(expandProgress, .46, 1.56) * safeSpacing;
        VertexConsumer consumer = new SinkVertexConsumer(sink, poseMatrix);
        emitAlignedQuad(consumer, poseMatrix, groundCenter, new Vec3(outerRadius, 0, 0),
                new Vec3(0, 0, outerRadius), lerpRgb(COLOR_ROYAL_PURPLE, COLOR_ROYAL_TEAL, (float) expandProgress),
                ringStrength * .78F);
        emitAlignedQuad(consumer, poseMatrix, groundCenter.add(0.0, .02 * safeSpacing, 0.0),
                new Vec3(innerRadius, 0, 0), new Vec3(0, 0, innerRadius),
                lerpRgb(COLOR_ROYAL_TEAL, COLOR_PURE_FLASH, (float) (1.0 - expandProgress * .6)), ringStrength * .88F);
    }

    private static void emitContactFlash(EnergyGeometry.Sink sink, Matrix4f poseMatrix, Vec3 cameraPos,
                                         Vec3 contactWorld, double safeSpacing, float flashStrength) {
        Vec3 flashCenter = contactWorld.add(0.0, .34 * safeSpacing, 0.0);
        double flashRadius = (.58 + .26 * (1.0 - flashStrength)) * safeSpacing;
        emitBillboardQuad(new SinkVertexConsumer(sink, poseMatrix), poseMatrix, cameraPos, flashCenter,
                flashRadius, COLOR_PURE_FLASH, flashStrength * .85F);
    }

    private static void emitBillboardQuad(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 cameraPos,
            Vec3 centerWorld,
            double halfSize,
            int rgb,
            float alpha
    ) {
        if (alpha <= 0.002F || halfSize <= 1.0E-4) {
            return;
        }
        Vec3 toCamera = safeNormalize(cameraPos.subtract(centerWorld), new Vec3(0.0, 0.0, 1.0));
        Vec3 rightDir = safeNormalize(WORLD_UP.cross(toCamera), WORLD_EAST);
        Vec3 upDir = safeNormalize(toCamera.cross(rightDir), WORLD_UP);
        emitAlignedQuad(consumer, poseMatrix, centerWorld, rightDir.scale(halfSize), upDir.scale(halfSize), rgb, alpha);
    }

    private static void emitAlignedQuad(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 centerWorld,
            Vec3 halfRight,
            Vec3 halfUp,
            int rgb,
            float alpha
    ) {
        if (alpha <= 0.002F) {
            return;
        }
        Vec3 bottomLeft = centerWorld.subtract(halfRight).subtract(halfUp);
        Vec3 bottomRight = centerWorld.add(halfRight).subtract(halfUp);
        Vec3 topRight = centerWorld.add(halfRight).add(halfUp);
        Vec3 topLeft = centerWorld.subtract(halfRight).add(halfUp);

        emitVertex(consumer, poseMatrix, bottomLeft, 0.0F, 1.0F, rgb, alpha);
        emitVertex(consumer, poseMatrix, bottomRight, 1.0F, 1.0F, rgb, alpha);
        emitVertex(consumer, poseMatrix, topRight, 1.0F, 0.0F, rgb, alpha);
        emitVertex(consumer, poseMatrix, topLeft, 0.0F, 0.0F, rgb, alpha);
    }

    private static Vec3 outwardInPlane(Vec3 tangent, Vec3 planeNormal, Vec3 outwardHint) {
        Vec3 candidate = tangent.cross(planeNormal);
        if (candidate.lengthSqr() < 1.0E-6) {
            return safeNormalize(outwardHint, WORLD_UP);
        }
        Vec3 normalized = candidate.normalize();
        if (outwardHint != null && normalized.dot(outwardHint) < 0.0) {
            return normalized.scale(-1.0);
        }
        return normalized;
    }

    private static Vec3 transformWorld(Matrix4f mountMatrix, Vec3 localPoint, Vec3 worldOrigin, Vector3f scratch) {
        mountMatrix.transformPosition((float) localPoint.x, (float) localPoint.y, (float) localPoint.z, scratch);
        return worldOrigin.add(scratch.x, scratch.y, scratch.z);
    }

    private static Vec3 safeNormalize(Vec3 vector, Vec3 fallback) {
        if (vector == null) {
            return fallback;
        }
        double lengthSq = vector.lengthSqr();
        if (lengthSq < 1.0E-8) {
            return fallback;
        }
        return vector.scale(1.0 / Math.sqrt(lengthSq));
    }

    private static int lerpRgb(int startRgb, int endRgb, float factor) {
        float clamped = Mth.clamp(factor, 0.0F, 1.0F);
        int startRed = (startRgb >>> 16) & 255;
        int startGreen = (startRgb >>> 8) & 255;
        int startBlue = startRgb & 255;
        int endRed = (endRgb >>> 16) & 255;
        int endGreen = (endRgb >>> 8) & 255;
        int endBlue = endRgb & 255;
        int red = Math.round(Mth.lerp(clamped, startRed, endRed));
        int green = Math.round(Mth.lerp(clamped, startGreen, endGreen));
        int blue = Math.round(Mth.lerp(clamped, startBlue, endBlue));
        return (red << 16) | (green << 8) | blue;
    }

    private static void emitVertex(
            VertexConsumer consumer,
            Matrix4f poseMatrix,
            Vec3 pointWorld,
            float texU,
            float texV,
            int rgb,
            float alpha
    ) {
        float red = ((rgb >>> 16) & 255) / 255.0F;
        float green = ((rgb >>> 8) & 255) / 255.0F;
        float blue = (rgb & 255) / 255.0F;
        EnergyGeometry.vertex(
                consumer,
                poseMatrix,
                (float) pointWorld.x,
                (float) pointWorld.y,
                (float) pointWorld.z,
                texU,
                texV,
                red,
                green,
                blue,
                Mth.clamp(alpha, 0.0F, 1.0F)
        );
    }

    /** Minimal host VertexConsumer facade used to reuse the established VFX geometry recipes in a graph batch. */
    private static final class SinkVertexConsumer implements VertexConsumer {
        private final EnergyGeometry.Sink sink;
        private final Matrix4f poseMatrix;
        private double x, y, z;
        private float u, v;
        private int r = 255, g = 255, b = 255, a = 255;

        private SinkVertexConsumer(EnergyGeometry.Sink sink, Matrix4f poseMatrix) {
            this.sink = sink;
            this.poseMatrix = poseMatrix;
        }

        @Override public VertexConsumer vertex(double x, double y, double z) {
            this.x = x; this.y = y; this.z = z; return this;
        }
        @Override public VertexConsumer color(int r, int g, int b, int a) {
            this.r = r; this.g = g; this.b = b; this.a = a; return this;
        }
        @Override public VertexConsumer uv(float u, float v) { this.u = u; this.v = v; return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public void defaultColor(int r, int g, int b, int a) { }
        @Override public void unsetDefaultColor() { }
        @Override public void endVertex() {
            sink.vertex(poseMatrix, (float) x, (float) y, (float) z, u, v,
                    r / 255f, g / 255f, b / 255f, a / 255f);
        }
    }

}
