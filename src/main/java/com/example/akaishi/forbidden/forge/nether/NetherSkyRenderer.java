package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.ssakuracotero.umbralib.api.client.ClientVisualClock;
import com.ssakuracotero.umbralib.api.client.geometry.EnergyGeometry;
import com.ssakuracotero.umbralib.api.client.render.ClientVisualShaders;
import com.ssakuracotero.umbralib.api.client.render.PostComposite;
import com.ssakuracotero.umbralib.api.client.render.PostCompositeLayer;
import com.ssakuracotero.umbralib.api.client.render.VisualMaterials;
import com.ssakuracotero.umbralib.api.client.render.VisualRenderTypes;
import net.minecraft.client.Camera;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The burnt-out firmament above the upper Nether: a charred dome with smoke and ember light along the horizon,
 * dying stars, one huge dying sun on the world clock, distant smoke columns, horizon haze that meets the terrain
 * fog, falling embers at night and sparse ash. Vanilla-style block clouds of ash drift overhead
 * ({@link NetherAshClouds}).
 *
 * <p>Without a shader pack the sky draws in the vanilla sky pass. With one active it is a {@link PostCompositeLayer}
 * and draws after the pack's composite with the same programs.
 */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class NetherSkyRenderer extends DimensionSpecialEffects.NetherEffects implements PostCompositeLayer {
    private static final ResourceLocation LAYER = new ResourceLocation(AkaishiForbiddenMod.MOD_ID, "upper_nether_sky");
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(1 << 19));

    private static final float DOME_RADIUS = 96;
    private static final int LONGITUDES = 64;
    /** Rows per hemisphere. Rows crowd toward the horizon, where the ember band is narrow. */
    private static final int HALF_LATITUDES = 12;
    private static final int LATITUDES = HALF_LATITUDES * 2;
    private static final float[] DOME_X = new float[(LONGITUDES + 1) * (LATITUDES + 1)];
    private static final float[] DOME_Y = new float[DOME_X.length];
    private static final float[] DOME_Z = new float[DOME_X.length];
    private static final float[] DOME_AZIMUTH = new float[DOME_X.length];
    private static final float[] DOME_R = new float[DOME_X.length];
    private static final float[] DOME_G = new float[DOME_X.length];
    private static final float[] DOME_B = new float[DOME_X.length];

    private static final float SUN_DISTANCE = 82;
    private static final float SUN_RADIUS = 15;
    /** Share of the sun quad taken by the body. The rest is corona. Matches nether_ember_sun.fsh. */
    private static final float SUN_BODY = 0.62f;
    private static final double SUN_TILT = Math.toRadians(48);
    private static final double SUN_YAW = Math.toRadians(12);
    /** Rotation axis of the sun's orbit. Stars turn with it. */
    private static final Vector3f ORBIT_AXIS = orbitAxis();

    private static final float STAR_RADIUS = 94;
    private static final int STARS = 220;
    private static final float[] STAR = new float[STARS * 6];

    private static final float HAZE_RADIUS = 86;
    private static final int HAZE_SEGMENTS = 64;

    private static final float PLUME_RADIUS = 92;
    private static final int PLUMES = 7;
    private static final int PLUME_ROWS = 8;
    private static final float[] PLUME = new float[PLUMES * 4];

    private static final float EMBER_RADIUS = 89;
    private static final double EMBER_SLOT = 9;
    private static final double EMBER_LIFE = 1.6;

    private static final float FLAKE_RADIUS = 88;
    private static final int FLAKES = 240;
    private static final float[] FLAKE = new float[FLAKES * 7];

    static {
        for (int latitude = 0; latitude <= LATITUDES; latitude++) {
            double t = (double) (latitude - HALF_LATITUDES) / HALF_LATITUDES;
            double elevation = Math.signum(t) * Math.pow(Math.abs(t), 1.8) * Math.PI / 2;
            for (int longitude = 0; longitude <= LONGITUDES; longitude++) {
                double azimuth = Math.PI * 2 * longitude / LONGITUDES;
                int i = latitude * (LONGITUDES + 1) + longitude;
                DOME_X[i] = (float) (Math.cos(elevation) * Math.sin(azimuth));
                DOME_Y[i] = (float) Math.sin(elevation);
                DOME_Z[i] = (float) (Math.cos(elevation) * Math.cos(azimuth));
                DOME_AZIMUTH[i] = (float) azimuth;
            }
        }
        for (int i = 0; i < STARS; i++) {
            // Uniform over the cap above 14 degrees, so the horizon smoke never shows stars through it.
            double y = Mth.lerp(hash(i, 11), Math.sin(0.25), 1);
            double azimuth = hash(i, 12) * Math.PI * 2;
            double horizontal = Math.sqrt(1 - y * y);
            STAR[i * 6] = (float) (horizontal * Math.sin(azimuth));
            STAR[i * 6 + 1] = (float) y;
            STAR[i * 6 + 2] = (float) (horizontal * Math.cos(azimuth));
            STAR[i * 6 + 3] = (float) (0.10 + 0.16 * hash(i, 13) * hash(i, 13));
            STAR[i * 6 + 4] = (float) (40 + hash(i, 14) * 80);
            STAR[i * 6 + 5] = (float) (hash(i, 15) * 1000);
        }
        for (int i = 0; i < PLUMES; i++) {
            PLUME[i * 4] = (float) ((i + 0.2 + 0.6 * hash(i, 21)) / PLUMES * Math.PI * 2);
            PLUME[i * 4 + 1] = (float) (0.18 + 0.24 * hash(i, 22));
            PLUME[i * 4 + 2] = (float) (0.025 + 0.025 * hash(i, 23));
            PLUME[i * 4 + 3] = (float) (hash(i, 24) * 100);
        }
        for (int i = 0; i < FLAKES; i++) {
            FLAKE[i * 7] = (float) (hash(i, 1) * Math.PI * 2);
            FLAKE[i * 7 + 1] = (float) (0.0015 + hash(i, 2) * 0.0025);
            FLAKE[i * 7 + 2] = (float) hash(i, 3);
            FLAKE[i * 7 + 3] = (float) (0.05 + hash(i, 4) * 0.07);
            FLAKE[i * 7 + 4] = hash(i, 5) < 0.2 ? 1 : 0;
            FLAKE[i * 7 + 5] = (float) (0.6 + hash(i, 6));
            FLAKE[i * 7 + 6] = (float) (0.16 + hash(i, 7) * 0.22);
        }
    }

    private PoseStack renderedSky;

    private NetherSkyRenderer() { }

    @SubscribeEvent
    public static void register(RegisterDimensionSpecialEffectsEvent event) {
        var renderer = new NetherSkyRenderer();
        event.register(BuiltinDimensionTypes.NETHER_EFFECTS, renderer);
        PostComposite.register(LAYER, renderer);
        MinecraftForge.EVENT_BUS.addListener(renderer::afterSky);
        MinecraftForge.EVENT_BUS.addListener(renderer::fogColor);
        MinecraftForge.EVENT_BUS.addListener(renderer::fogDistance);
    }

    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partialTick, PoseStack poses, Camera camera,
                             Matrix4f projection, boolean foggy, Runnable setupFog) {
        boolean rendered = !PostComposite.deferred() && drawSky(level, partialTick, poses, camera);
        renderedSky = rendered ? poses : null;
        return rendered;
    }

    /** Ash clouds in the vanilla cloud pass. Vanilla skips clouds in the Nether, so this always claims the pass. */
    @Override
    public boolean renderClouds(ClientLevel level, int ticks, float partialTick, PoseStack poses,
                                double camX, double camY, double camZ, Matrix4f projection) {
        if (!PostComposite.deferred()) {
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            if (!obscured(camera)) NetherAshClouds.render(level, poses, projection, new Vec3(camX, camY, camZ), partialTick);
        }
        return true;
    }

    /** With a shader pack active, the whole sky and then the clouds draw here, after the composite. */
    @Override
    public void render(PostCompositeLayer.Frame frame) {
        if (frame.level().effects() != this) return;
        PostComposite.atFarPlane(() -> drawSky(frame.level(), frame.partialTick(), frame.poseStack(), frame.camera()));
        // Oculus overrides getCloudsType() with the shader pack's own cloud setting (often OFF for packs with
        // their own clouds), so read the player's option directly.
        if (!obscured(frame.camera()) && Minecraft.getInstance().options.cloudStatus().get() != CloudStatus.OFF) {
            NetherAshClouds.render(frame.level(), frame.poseStack(), frame.projection(),
                    frame.camera().getPosition(), frame.partialTick());
        }
    }

    private void afterSky(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        PoseStack rendered = renderedSky;
        renderedSky = null;
        var level = Minecraft.getInstance().level;
        // Some renderers cancel the vanilla sky method for foggy dimensions before Forge's extension runs.
        if (level != null && level.effects() == this && event.getPoseStack() != rendered && !PostComposite.deferred()) {
            drawSky(level, event.getPartialTick(), event.getPoseStack(), event.getCamera());
        }
    }

    /**
     * Ash hangs in the open air of the upper layer: terrain fog starts a quarter of the way out and closes a little
     * short of the render distance, so far land sinks into the horizon haze.
     */
    private void fogDistance(ViewportEvent.RenderFog event) {
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) return;
        var level = Minecraft.getInstance().level;
        Camera camera = event.getCamera();
        if (level == null || level.effects() != this || obscured(camera)) return;
        float strength = NetherAtmosphere.sample(level, camera.getPosition()).upperStrength();
        if (strength <= 0.001f) return;
        float far = Minecraft.getInstance().gameRenderer.getRenderDistance();
        event.setNearPlaneDistance(Mth.lerp(strength, event.getNearPlaneDistance(), far * 0.25f));
        event.setFarPlaneDistance(Mth.lerp(strength, event.getFarPlaneDistance(), far * 0.90f));
        event.setCanceled(true);
    }

    /** Terrain fog fades into the horizon smoke, so distant land meets the sky instead of a flat wall. */
    private void fogColor(ViewportEvent.ComputeFogColor event) {
        var level = Minecraft.getInstance().level;
        Camera camera = event.getCamera();
        if (level == null || level.effects() != this || obscured(camera)) return;
        var sample = NetherAtmosphere.sample(level, camera.getPosition());
        float strength = sample.upperStrength();
        if (strength <= 0.001f) return;
        var daylight = NetherAtmosphere.daylight(level.getDayTime(), (float) event.getPartialTick());
        Vec3 horizon = NetherAtmosphere.horizonColor(sample, daylight);
        event.setRed(Mth.lerp(strength, event.getRed(), (float) horizon.x));
        event.setGreen(Mth.lerp(strength, event.getGreen(), (float) horizon.y));
        event.setBlue(Mth.lerp(strength, event.getBlue(), (float) horizon.z));
    }

    private static boolean drawSky(ClientLevel level, float partialTick, PoseStack poses, Camera camera) {
        if (obscured(camera)) return false;
        var sample = NetherAtmosphere.sample(level, camera.getPosition());
        float alpha = sample.upperStrength();
        if (alpha <= 0.001f) return false;
        var daylight = NetherAtmosphere.daylight(level.getDayTime(), partialTick);
        var sun = Sun.at(daylight.orbit());
        double seconds = ClientVisualClock.worldSecondsExact();
        float night = 1 - daylight.day();
        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();
        try {
            // Only the sky draw bypasses terrain fog.
            RenderSystem.setShaderFogStart(1000000);
            RenderSystem.setShaderFogEnd(1000001);
            RenderType plain = VisualRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE);
            Matrix4f pose = poses.last().pose();
            VertexConsumer back = BUFFERS.getBuffer(plain);
            dome(back, pose, sample, daylight, sun, seconds, alpha);
            stars(back, new Matrix4f(pose).rotate((float) daylight.orbit(), ORBIT_AXIS), sample, night, seconds, alpha);
            BUFFERS.endBatch();
            emberSun(poses, sample, sun, seconds, alpha);
            VertexConsumer front = BUFFERS.getBuffer(plain);
            plumes(front, pose, sample, daylight, seconds, alpha);
            BUFFERS.endBatch();
            VertexConsumer near = BUFFERS.getBuffer(plain);
            haze(near, pose, sample, daylight, alpha);
            fallingEmbers(near, pose, sample, night, seconds, alpha);
            ash(near, pose, sample, daylight, seconds, alpha);
            BUFFERS.endBatch();
        } finally {
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
        }
        return true;
    }

    static boolean obscured(Camera camera) {
        return camera.getFluidInCamera() != FogType.NONE
                || camera.getEntity() instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS));
    }

    /** Position of the dying sun on a tilted orbit. Directions use the sky pose space. */
    private record Sun(float azimuth, float elevation, Vec3 direction) {
        static Sun at(double orbit) {
            double rise = Math.sin(orbit);
            double elevation = Math.asin(rise * Math.sin(SUN_TILT));
            double azimuth = SUN_YAW + Math.atan2(-Math.cos(orbit), rise * Math.cos(SUN_TILT));
            // Matches Ry(azimuth) * Rx(elevation) applied to (0, 0, -1).
            var direction = new Vec3(-Math.cos(elevation) * Math.sin(azimuth), Math.sin(elevation),
                    -Math.cos(elevation) * Math.cos(azimuth));
            return new Sun((float) Math.toDegrees(azimuth), (float) Math.toDegrees(elevation), direction);
        }

        /** Fades the disc out as it sinks behind the horizon rather than popping. */
        float visibility() {
            float angularRadius = (float) Math.toDegrees(Math.atan2(SUN_RADIUS * SUN_BODY, SUN_DISTANCE));
            return (float) Mth.smoothstep(Mth.clamp((elevation + angularRadius) / (angularRadius * 2.2f), 0, 1));
        }
    }

    /** The orbit is the great circle through the sunrise point and the noon point. */
    private static Vector3f orbitAxis() {
        var rise = new Vector3f((float) -Math.sin(SUN_YAW - Math.PI / 2), 0, (float) -Math.cos(SUN_YAW - Math.PI / 2));
        var noon = new Vector3f((float) (-Math.cos(SUN_TILT) * Math.sin(SUN_YAW)), (float) Math.sin(SUN_TILT),
                (float) (-Math.cos(SUN_TILT) * Math.cos(SUN_YAW)));
        return rise.cross(noon).normalize();
    }

    // ==================== Dome ====================

    private static void dome(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                             NetherAtmosphere.Daylight daylight, Sun sun, double seconds, float alpha) {
        // Ember patches along the horizon drift slowly, about one turn per twenty minutes.
        double drift = seconds % 1200 * (2 * Math.PI / 1200);
        float exposure = daylight.exposure();
        float emberBase = sample.glow() * (0.32f + 0.20f * daylight.twilight());
        float sunVisible = sun.visibility();
        Vec3 zenith = sample.zenith();
        Vec3 horizon = sample.horizon();
        Vec3 ember = sample.ember();
        double sunX = sun.direction().x;
        double sunY = sun.direction().y;
        double sunZ = sun.direction().z;
        // Colors once per shared vertex, then quads index them.
        for (int i = 0; i < DOME_X.length; i++) {
            float height = DOME_Y[i];
            float up = (float) Mth.smoothstep(Mth.clamp(height / 0.55f, 0, 1));
            float shade = height < 0 ? 1 - 0.45f * (float) Mth.smoothstep(Mth.clamp(-height / 0.5f, 0, 1)) : 1;
            // Fire light from the burning land leaks into the lowest smoke in uneven patches.
            float band = (float) Math.exp(-Math.pow((height - 0.02) / 0.13, 2));
            double azimuth = DOME_AZIMUTH[i];
            double flicker = 0.62 + 0.24 * Math.sin(azimuth * 3 + drift) + 0.14 * Math.sin(azimuth * 7 - drift * 2 + 1.3);
            // A dull red bloom around the sun, wider and warmer near the horizon.
            double facing = Math.max(0, DOME_X[i] * sunX + height * sunY + DOME_Z[i] * sunZ);
            double facing2 = facing * facing;
            double facing6 = facing2 * facing2 * facing2;
            float glow = band * emberBase * (float) flicker
                    + (float) (facing6 * 0.42 + Math.pow(facing, 40) * 0.30) * sunVisible;
            DOME_R[i] = (float) ((Mth.lerp(up, horizon.x, zenith.x) * shade + ember.x * glow) * exposure);
            DOME_G[i] = (float) ((Mth.lerp(up, horizon.y, zenith.y) * shade + ember.y * glow) * exposure);
            DOME_B[i] = (float) ((Mth.lerp(up, horizon.z, zenith.z) * shade + ember.z * glow) * exposure);
        }
        for (int latitude = 0; latitude < LATITUDES; latitude++) {
            int row = latitude * (LONGITUDES + 1);
            int next = row + LONGITUDES + 1;
            for (int longitude = 0; longitude < LONGITUDES; longitude++) {
                domeVertex(vertices, matrix, row + longitude, alpha);
                domeVertex(vertices, matrix, row + longitude + 1, alpha);
                domeVertex(vertices, matrix, next + longitude + 1, alpha);
                domeVertex(vertices, matrix, next + longitude, alpha);
            }
        }
    }

    private static void domeVertex(VertexConsumer vertices, Matrix4f matrix, int i, float alpha) {
        EnergyGeometry.vertex(vertices, matrix, DOME_X[i] * DOME_RADIUS, DOME_Y[i] * DOME_RADIUS, DOME_Z[i] * DOME_RADIUS,
                0.5f, 0.5f, DOME_R[i], DOME_G[i], DOME_B[i], alpha);
    }

    // ==================== Dying stars ====================

    /** Few dim stars turn with the sun's orbit. Each one goes out for a while now and then. */
    private static void stars(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample, float night,
                              double seconds, float alpha) {
        float visible = alpha * night * night;
        if (visible <= 0.01f) return;
        Vec3 color = sample.ember().scale(0.45).add(0.42, 0.38, 0.34);
        for (int i = 0; i < STARS; i++) {
            int o = i * 6;
            double period = STAR[o + 4];
            double phase = (seconds + STAR[o + 5]) % period / period;
            // Dark for the last fifth of each cycle, fading out and back in.
            float alive = (float) (Mth.smoothstep(Mth.clamp((0.80 - phase) / 0.08, 0, 1))
                    + Mth.smoothstep(Mth.clamp((phase - 0.96) / 0.04, 0, 1)));
            float twinkle = 0.78f + 0.22f * (float) Math.sin(seconds * 1.3 + STAR[o + 5]);
            float a = visible * Math.min(1, alive) * twinkle * (0.45f + 0.55f * STAR[o + 3] / 0.26f);
            if (a <= 0.02f) continue;
            billboard(vertices, matrix, STAR[o] * STAR_RADIUS, STAR[o + 1] * STAR_RADIUS, STAR[o + 2] * STAR_RADIUS,
                    STAR[o], STAR[o + 1], STAR[o + 2], STAR[o + 3], color, a);
        }
    }

    // ==================== Ember sun ====================

    private static void emberSun(PoseStack poses, NetherAtmosphere.Sample sample, Sun sun, double seconds, float alpha) {
        float visibility = alpha * sun.visibility();
        if (visibility <= 0.001f) return;
        // A slow, uneven breath. The sun is not steady.
        float breath = 0.88f + 0.08f * (float) Math.sin(seconds * 0.21) + 0.04f * (float) Math.sin(seconds * 0.53 + 1.1);
        Vec3 ember = sample.ember().scale(breath);
        poses.pushPose();
        try {
            poses.mulPose(Axis.YP.rotationDegrees(sun.azimuth()));
            poses.mulPose(Axis.XP.rotationDegrees(sun.elevation()));
            poses.translate(0, 0, -SUN_DISTANCE);
            Matrix4f matrix = poses.last().pose();
            if (ClientVisualShaders.available(ForbiddenVisualShaders.NETHER_EMBER_SUN)) {
                // Crust, flowing cracks, limb glow and corona are all drawn by the shader on one quad.
                VertexConsumer vertices = BUFFERS.getBuffer(VisualRenderTypes.material(
                        ForbiddenVisualMaterials.NETHER_EMBER_SUN, EnergyGeometry.WHITE));
                float r = SUN_RADIUS;
                float red = (float) ember.x;
                float green = (float) ember.y;
                float blue = (float) ember.z;
                EnergyGeometry.vertex(vertices, matrix, -r, -r, 0, 0, 1, red, green, blue, visibility);
                EnergyGeometry.vertex(vertices, matrix, r, -r, 0, 1, 1, red, green, blue, visibility);
                EnergyGeometry.vertex(vertices, matrix, r, r, 0, 1, 0, red, green, blue, visibility);
                EnergyGeometry.vertex(vertices, matrix, -r, r, 0, 0, 0, red, green, blue, visibility);
            } else {
                // Forced vanilla rendering or a missing program: the same silhouette from plain geometry.
                VertexConsumer vertices = BUFFERS.getBuffer(
                        VisualRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
                float body = SUN_RADIUS * SUN_BODY;
                EnergyGeometry.disc(vertices, matrix, SUN_RADIUS, 48, visibility * 0.34f, 0,
                        (float) ember.x * 0.8f, (float) ember.y * 0.6f, (float) ember.z * 0.5f);
                EnergyGeometry.disc(vertices, matrix, body, 48, visibility, visibility,
                        (float) ember.x * 0.30f, (float) ember.y * 0.15f, (float) ember.z * 0.11f);
                EnergyGeometry.ringBand(vertices, matrix, body * 0.80f, body, 48, 0, 360, 0, visibility * 0.85f,
                        (float) Math.min(1, ember.x * 1.1), (float) ember.y * 0.75f, (float) ember.z * 0.55f);
            }
            BUFFERS.endBatch();
        } finally {
            poses.popPose();
        }
    }

    // ==================== Horizon haze ====================

    /** Low smoke hangs over the horizon in front of the clouds and plumes, in the same color as the terrain fog. */
    private static void haze(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                             NetherAtmosphere.Daylight daylight, float alpha) {
        Vec3 color = NetherAtmosphere.horizonColor(sample, daylight);
        float thick = alpha * 0.85f;
        for (int s = 0; s < HAZE_SEGMENTS; s++) {
            double a0 = Math.PI * 2 * s / HAZE_SEGMENTS;
            double a1 = Math.PI * 2 * (s + 1) / HAZE_SEGMENTS;
            hazeQuad(vertices, matrix, a0, a1, -0.25, 0.03, color, thick, thick);
            hazeQuad(vertices, matrix, a0, a1, 0.03, 0.26, color, thick, 0);
        }
    }

    private static void hazeQuad(VertexConsumer vertices, Matrix4f matrix, double a0, double a1, double bottom,
                                 double top, Vec3 color, float bottomAlpha, float topAlpha) {
        sphereVertex(vertices, matrix, HAZE_RADIUS, a0, bottom, color, bottomAlpha);
        sphereVertex(vertices, matrix, HAZE_RADIUS, a1, bottom, color, bottomAlpha);
        sphereVertex(vertices, matrix, HAZE_RADIUS, a1, top, color, topAlpha);
        sphereVertex(vertices, matrix, HAZE_RADIUS, a0, top, color, topAlpha);
    }

    // ==================== Smoke columns ====================

    /** Distant smoke rising from fires below the horizon, spreading and leaning with the wind. */
    private static void plumes(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                               NetherAtmosphere.Daylight daylight, double seconds, float alpha) {
        float exposure = daylight.exposure();
        Vec3 smoke = sample.horizon().scale(0.55 * exposure);
        Vec3 base = sample.horizon().scale(0.45).add(sample.ember().scale(0.55 * sample.glow())).scale(exposure);
        for (int p = 0; p < PLUMES; p++) {
            int o = p * 4;
            double azimuth = PLUME[o];
            double height = PLUME[o + 1];
            double width = PLUME[o + 2];
            double phase = PLUME[o + 3];
            for (int row = 0; row < PLUME_ROWS; row++) {
                double t0 = (double) row / PLUME_ROWS;
                double t1 = (double) (row + 1) / PLUME_ROWS;
                plumeRow(vertices, matrix, azimuth, height, width, phase, seconds, t0, t1, smoke, base, alpha);
            }
        }
    }

    private static void plumeRow(VertexConsumer vertices, Matrix4f matrix, double azimuth, double height, double width,
                                 double phase, double seconds, double t0, double t1, Vec3 smoke, Vec3 base, float alpha) {
        double c0 = plumeCenter(azimuth, phase, seconds, t0);
        double c1 = plumeCenter(azimuth, phase, seconds, t1);
        double w0 = width * (1 + 2.2 * t0);
        double w1 = width * (1 + 2.2 * t1);
        double e0 = -0.03 + height * t0;
        double e1 = -0.03 + height * t1;
        float a0 = alpha * plumeAlpha(t0);
        float a1 = alpha * plumeAlpha(t1);
        Vec3 color0 = base.lerp(smoke, Mth.clamp(t0 * 3, 0, 1));
        Vec3 color1 = base.lerp(smoke, Mth.clamp(t1 * 3, 0, 1));
        // A dense core with sides that thin to nothing, so the column reads as smoke rather than a solid shape.
        double core0 = w0 * 0.35;
        double core1 = w1 * 0.35;
        plumeStrip(vertices, matrix, c0 - w0, c0 - core0, c1 - w1, c1 - core1, e0, e1, color0, color1, 0, a0, 0, a1);
        plumeStrip(vertices, matrix, c0 - core0, c0 + core0, c1 - core1, c1 + core1, e0, e1, color0, color1, a0, a0, a1, a1);
        plumeStrip(vertices, matrix, c0 + core0, c0 + w0, c1 + core1, c1 + w1, e0, e1, color0, color1, a0, 0, a1, 0);
    }

    private static void plumeStrip(VertexConsumer vertices, Matrix4f matrix, double left0, double right0,
                                   double left1, double right1, double e0, double e1, Vec3 color0, Vec3 color1,
                                   float leftA0, float rightA0, float leftA1, float rightA1) {
        sphereVertex(vertices, matrix, PLUME_RADIUS, left0, e0, color0, leftA0);
        sphereVertex(vertices, matrix, PLUME_RADIUS, right0, e0, color0, rightA0);
        sphereVertex(vertices, matrix, PLUME_RADIUS, right1, e1, color1, rightA1);
        sphereVertex(vertices, matrix, PLUME_RADIUS, left1, e1, color1, leftA1);
    }

    private static double plumeCenter(double azimuth, double phase, double seconds, double t) {
        return azimuth + t * t * 0.09 + Math.sin(seconds * 0.11 + phase + t * 2.4) * 0.012 * t;
    }

    private static float plumeAlpha(double t) {
        // Thin where it leaves the horizon smoke, densest low down, gone at the top.
        return 0.48f * (float) (Mth.smoothstep(Mth.clamp(t / 0.12, 0, 1))
                * (1 - Mth.smoothstep(Mth.clamp((t - 0.25) / 0.75, 0, 1))));
    }

    // ==================== Falling embers ====================

    /** At night a glowing fragment now and then falls slowly toward the horizon. */
    private static void fallingEmbers(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                                      float night, double seconds, float alpha) {
        float visible = alpha * (0.12f + 0.88f * night);
        long slot = (long) Math.floor(seconds / EMBER_SLOT);
        for (long s = slot - 1; s <= slot; s++) {
            int key = (int) (s ^ (s >>> 32));
            if (hash(key, 31) > 0.45) continue;
            double age = seconds - (s * EMBER_SLOT + hash(key, 32) * (EMBER_SLOT - EMBER_LIFE));
            if (age < 0 || age > EMBER_LIFE) continue;
            double t = age / EMBER_LIFE;
            double azimuth = hash(key, 33) * Math.PI * 2;
            double startElevation = 0.85 + hash(key, 34) * 0.35;
            double sideways = (hash(key, 35) - 0.5) * 0.5;
            double headE = startElevation - 0.40 * t;
            double headA = azimuth + sideways * t;
            double tailT = Math.max(0, t - 0.10);
            double tailE = startElevation - 0.40 * tailT;
            double tailA = azimuth + sideways * tailT;
            float a = visible * (float) (Mth.smoothstep(Mth.clamp(t / 0.15, 0, 1))
                    * (1 - Mth.smoothstep(Mth.clamp((t - 0.7) / 0.3, 0, 1))));
            if (a <= 0.01f) continue;
            streak(vertices, matrix, headA, headE, tailA, tailE, sample.ember().scale(1.2), a);
        }
    }

    private static void streak(VertexConsumer vertices, Matrix4f matrix, double headA, double headE,
                               double tailA, double tailE, Vec3 color, float alpha) {
        var head = direction(headA, headE);
        var tail = direction(tailA, tailE);
        var side = new Vector3f(head).cross(new Vector3f(tail).sub(head));
        if (side.lengthSquared() < 1e-10f) return;
        side.normalize();
        float r = (float) color.x;
        float g = (float) color.y;
        float b = (float) color.z;
        float headWidth = 0.32f;
        float tailWidth = 0.05f;
        vertex(vertices, matrix, tail, side, -tailWidth, EMBER_RADIUS, r, g, b, 0);
        vertex(vertices, matrix, tail, side, tailWidth, EMBER_RADIUS, r, g, b, 0);
        vertex(vertices, matrix, head, side, headWidth, EMBER_RADIUS, r, g, b, alpha);
        vertex(vertices, matrix, head, side, -headWidth, EMBER_RADIUS, r, g, b, alpha);
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix, Vector3f direction, Vector3f side,
                               float offset, float radius, float r, float g, float b, float alpha) {
        EnergyGeometry.vertex(vertices, matrix, direction.x * radius + side.x * offset,
                direction.y * radius + side.y * offset, direction.z * radius + side.z * offset,
                0.5f, 0.5f, r, g, b, alpha);
    }

    // ==================== Falling ash ====================

    /** Sparse flakes fixed to the sky. A fifth still glow and show mostly at night; the rest are grey ash. */
    private static void ash(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                            NetherAtmosphere.Daylight daylight, double seconds, float alpha) {
        float night = 1 - daylight.day();
        Vec3 grey = sample.horizon().scale(1.7).add(0.10, 0.10, 0.10);
        Vec3 glowing = sample.ember().scale(1.15);
        float glowingBase = alpha * (0.20f + 0.70f * night);
        float greyBase = alpha * (0.28f + 0.22f * daylight.day());
        double span = 1.45;
        for (int i = 0; i < FLAKES; i++) {
            int o = i * 7;
            // Falls from near the zenith to just below the horizon, then wraps back up.
            double fall = (FLAKE[o + 2] * span + seconds * FLAKE[o + 1]) % span;
            double elevation = 1.40 - fall;
            double azimuth = FLAKE[o] + 0.05 * Math.sin(seconds * FLAKE[o + 3] + i);
            float fade = (float) (Mth.smoothstep(Mth.clamp((elevation + 0.05) / 0.12, 0, 1))
                    * Mth.smoothstep(Mth.clamp((1.40 - elevation) / 0.12, 0, 1)));
            boolean glow = FLAKE[o + 4] > 0;
            float a = glow
                    ? glowingBase * fade * (0.75f + 0.25f * (float) Math.sin(seconds * FLAKE[o + 5] + i * 1.7))
                    : greyBase * fade;
            if (a <= 0.01f) continue;
            var dir = direction(azimuth, elevation);
            billboard(vertices, matrix, dir.x * FLAKE_RADIUS, dir.y * FLAKE_RADIUS, dir.z * FLAKE_RADIUS,
                    dir.x, dir.y, dir.z, FLAKE[o + 6], glow ? glowing : grey, a);
        }
    }

    // ==================== Shared geometry ====================

    private static Vector3f direction(double azimuth, double elevation) {
        double horizontal = Math.cos(elevation);
        return new Vector3f((float) (horizontal * Math.sin(azimuth)), (float) Math.sin(elevation),
                (float) (horizontal * Math.cos(azimuth)));
    }

    private static void sphereVertex(VertexConsumer vertices, Matrix4f matrix, float radius, double azimuth,
                                     double elevation, Vec3 color, float alpha) {
        double horizontal = Math.cos(elevation);
        EnergyGeometry.vertex(vertices, matrix, (float) (radius * horizontal * Math.sin(azimuth)),
                (float) (radius * Math.sin(elevation)), (float) (radius * horizontal * Math.cos(azimuth)),
                0.5f, 0.5f, (float) color.x, (float) color.y, (float) color.z, alpha);
    }

    /** A small square at {@code (cx, cy, cz)} facing the sky center along unit {@code (dx, dy, dz)}. */
    private static void billboard(VertexConsumer vertices, Matrix4f matrix, float cx, float cy, float cz,
                                  float dx, float dy, float dz, float size, Vec3 color, float alpha) {
        // East tangent from the vertical; near the zenith fall back to the X axis.
        float ex = dz;
        float ez = -dx;
        float length = (float) Math.sqrt(ex * ex + ez * ez);
        if (length < 1e-4f) {
            ex = 1;
            ez = 0;
        } else {
            ex /= length;
            ez /= length;
        }
        // North tangent = direction x east.
        float nx = dy * ez;
        float ny = dz * ex - dx * ez;
        float nz = -dy * ex;
        ex *= size;
        ez *= size;
        nx *= size;
        ny *= size;
        nz *= size;
        float r = (float) color.x;
        float g = (float) color.y;
        float b = (float) color.z;
        EnergyGeometry.vertex(vertices, matrix, cx - ex - nx, cy - ny, cz - ez - nz, 0.5f, 0.5f, r, g, b, alpha);
        EnergyGeometry.vertex(vertices, matrix, cx + ex - nx, cy - ny, cz + ez - nz, 0.5f, 0.5f, r, g, b, alpha);
        EnergyGeometry.vertex(vertices, matrix, cx + ex + nx, cy + ny, cz + ez + nz, 0.5f, 0.5f, r, g, b, alpha);
        EnergyGeometry.vertex(vertices, matrix, cx - ex + nx, cy + ny, cz - ez + nz, 0.5f, 0.5f, r, g, b, alpha);
    }

    /** Stable random in [0, 1). */
    private static double hash(int index, int salt) {
        long h = index * 0x9E3779B97F4A7C15L + salt * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }
}
