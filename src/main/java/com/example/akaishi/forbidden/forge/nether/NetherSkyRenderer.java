package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.survival.UpperSettlementClock;
import com.example.akaishi.forbidden.ember.EmberGate;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualClock;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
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
 * The post-cataclysmic open twilight firmament above the upper Nether:
 * airy regional day/twilight/night dome gradients, a shattered-ring cinder sun by day,
 * a fractured pale soul moon by night, crisp multi-tint starlight with a subtle regional aurora veil,
 * distant horizon smoke plumes, horizon haze seamlessly matching terrain fog, sparse falling embers,
 * and two-layer volumetric pixel clouds ({@link NetherAshClouds}).
 *
 * <p>Without a shader pack the sky draws in the vanilla sky pass. With one active it is a {@link PostCompositeLayer}
 * and draws after the pack's composite at the far plane with the exact same programs.
 */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class NetherSkyRenderer extends DimensionSpecialEffects.NetherEffects implements PostCompositeLayer {
    private static final ResourceLocation LAYER = new ResourceLocation(AkaishiForbiddenMod.MOD_ID, "upper_nether_sky");
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(1 << 19));

    private static final float DOME_RADIUS = 96;
    private static final int LONGITUDES = 64;
    /** Rows per hemisphere. Rows crowd toward the horizon, where twilight and ember bands change fastest. */
    private static final int HALF_LATITUDES = 14;
    private static final int LATITUDES = HALF_LATITUDES * 2;
    private static final float[] DOME_X = new float[(LONGITUDES + 1) * (LATITUDES + 1)];
    private static final float[] DOME_Y = new float[DOME_X.length];
    private static final float[] DOME_Z = new float[DOME_X.length];
    private static final float[] DOME_AZIMUTH = new float[DOME_X.length];
    private static final float[] DOME_R = new float[DOME_X.length];
    private static final float[] DOME_G = new float[DOME_X.length];
    private static final float[] DOME_B = new float[DOME_X.length];

    private static final float SUN_DISTANCE = 82;
    private static final float SUN_RADIUS = 19.5f;
    private static final float SUN_BODY = 0.42f;
    private static final float MOON_DISTANCE = 84;
    private static final float MOON_RADIUS = 13.5f;
    private static final float MOON_BODY = 0.36f;

    private static final double SUN_TILT = Math.toRadians(52);
    private static final double SUN_YAW = Math.toRadians(14);
    /** Rotation axis of the celestial orbit. Stars turn with it. */
    private static final Vector3f ORBIT_AXIS = orbitAxis();

    private static final float STAR_RADIUS = 94;
    private static final int STARS = 320;
    private static final float[] STAR = new float[STARS * 7];

    private static final float AURORA_RADIUS = 92.5f;
    private static final int AURORA_SEGMENTS = 48;

    private static final float HAZE_RADIUS = 86;
    private static final int HAZE_SEGMENTS = 64;

    private static final float PLUME_RADIUS = 91;
    private static final int PLUMES = 5;
    private static final int PLUME_ROWS = 8;
    private static final float[] PLUME = new float[PLUMES * 4];

    private static final float EMBER_RADIUS = 89;
    private static final double EMBER_SLOT = 8;
    private static final double EMBER_LIFE = 1.5;

    private static final float FLAKE_RADIUS = 88;
    private static final int FLAKES = 72;
    private static final float[] FLAKE = new float[FLAKES * 7];

    static {
        for (int latitude = 0; latitude <= LATITUDES; latitude++) {
            double t = (double) (latitude - HALF_LATITUDES) / HALF_LATITUDES;
            double elevation = Math.signum(t) * Math.pow(Math.abs(t), 1.75) * Math.PI / 2;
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
            // Concentrate a gentle third of the stars along a tilted diagonal band to suggest an ashen milky belt.
            double y;
            double azimuth;
            if (i < STARS / 3) {
                azimuth = hash(i, 12) * Math.PI * 2;
                double belt = 0.56 + 0.24 * Math.sin(azimuth + 0.7) + (hash(i, 11) - 0.5) * 0.22;
                y = Mth.clamp(belt, 0.24, 0.99);
            } else {
                y = Mth.lerp(hash(i, 11), Math.sin(0.24), 1);
                azimuth = hash(i, 12) * Math.PI * 2;
            }
            double horizontal = Math.sqrt(Math.max(0, 1 - y * y));
            STAR[i * 7] = (float) (horizontal * Math.sin(azimuth));
            STAR[i * 7 + 1] = (float) y;
            STAR[i * 7 + 2] = (float) (horizontal * Math.cos(azimuth));
            STAR[i * 7 + 3] = (float) (0.10 + 0.18 * hash(i, 13) * hash(i, 13));
            STAR[i * 7 + 4] = (float) (50 + hash(i, 14) * 90);
            STAR[i * 7 + 5] = (float) (hash(i, 15) * 1000);
            STAR[i * 7 + 6] = (float) hash(i, 16); // tint selector: warm / white / cool moon-tint
        }
        for (int i = 0; i < PLUMES; i++) {
            PLUME[i * 4] = (float) ((i + 0.2 + 0.6 * hash(i, 21)) / PLUMES * Math.PI * 2);
            PLUME[i * 4 + 1] = (float) (0.14 + 0.18 * hash(i, 22));
            PLUME[i * 4 + 2] = (float) (0.022 + 0.022 * hash(i, 23));
            PLUME[i * 4 + 3] = (float) (hash(i, 24) * 100);
        }
        for (int i = 0; i < FLAKES; i++) {
            FLAKE[i * 7] = (float) (hash(i, 1) * Math.PI * 2);
            FLAKE[i * 7 + 1] = (float) (0.0014 + hash(i, 2) * 0.0022);
            FLAKE[i * 7 + 2] = (float) hash(i, 3);
            FLAKE[i * 7 + 3] = (float) (0.05 + hash(i, 4) * 0.07);
            FLAKE[i * 7 + 4] = hash(i, 5) < 0.45 ? 1 : 0;
            FLAKE[i * 7 + 5] = (float) (0.6 + hash(i, 6));
            FLAKE[i * 7 + 6] = (float) (0.13 + hash(i, 7) * 0.16);
        }
    }

    private PoseStack renderedSky;
    // Ember shares the sky geometry but retains normal skylight, beds and surface lighting.
    private final DimensionSpecialEffects emberEffects = new DimensionSpecialEffects.OverworldEffects() {
        @Override public boolean renderSky(ClientLevel level, int ticks, float partialTick, PoseStack poses,
                Camera camera, Matrix4f projection, boolean foggy, Runnable setupFog) {
            NetherSkyRenderer.this.renderSky(level, ticks, partialTick, poses, camera, projection, foggy, setupFog);
            return true;
        }

        @Override public boolean renderClouds(ClientLevel level, int ticks, float partialTick, PoseStack poses,
                double x, double y, double z, Matrix4f projection) {
            return NetherSkyRenderer.this.renderClouds(level, ticks, partialTick, poses, x, y, z, projection);
        }
    };

    private boolean supports(ClientLevel level) {
        return level != null && (level.effects() == this || level.effects() == emberEffects);
    }

    private NetherSkyRenderer() { }

    @SubscribeEvent
    public static void register(RegisterDimensionSpecialEffectsEvent event) {
        var renderer = new NetherSkyRenderer();
        event.register(BuiltinDimensionTypes.NETHER_EFFECTS, renderer);
        event.register(EmberGate.EMBER.location(), renderer.emberEffects);
        PostComposite.register(LAYER, PostComposite.Phase.SKY, renderer);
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

    /** Two-layer volumetric dusk clouds in the vanilla cloud pass. Vanilla skips clouds in the Nether. */
    @Override
    public boolean renderClouds(ClientLevel level, int ticks, float partialTick, PoseStack poses,
                                double camX, double camY, double camZ, Matrix4f projection) {
        if (!PostComposite.deferred()) {
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            if (surfaceEffectsVisible(level, camera))
                NetherAshClouds.render(level, poses, projection, new Vec3(camX, camY, camZ), partialTick);
        }
        return true;
    }

    /** With a shader pack active, the whole sky and then the two-layer clouds draw here, after the composite. */
    @Override
    public boolean ready(PostCompositeLayer.Frame frame) { return supports(frame.level()); }

    @Override
    public void render(PostCompositeLayer.Frame frame) {
        if (!supports(frame.level()) || !surfaceEffectsVisible(frame.level(), frame.camera())) return;
        PostComposite.atFarPlane(() -> drawSky(frame.level(), frame.partialTick(), frame.poseStack(), frame.camera()));
        if (Minecraft.getInstance().options.cloudStatus().get() != CloudStatus.OFF) {
            NetherAshClouds.render(frame.level(), frame.poseStack(), frame.projection(),
                    frame.camera().getPosition(), frame.partialTick());
        }
    }

    private void afterSky(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        PoseStack rendered = renderedSky;
        renderedSky = null;
        var level = Minecraft.getInstance().level;
        if (supports(level) && event.getPoseStack() != rendered && !PostComposite.deferred()) {
            drawSky(level, event.getPartialTick(), event.getPoseStack(), event.getCamera());
        }
    }

    /** Open post-cataclysmic wasteland visibility: terrain fog starts gently and meets the horizon haze cleanly. */
    private void fogDistance(ViewportEvent.RenderFog event) {
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) return;
        var level = Minecraft.getInstance().level;
        Camera camera = event.getCamera();
        if (!supports(level) || !surfaceEffectsVisible(level, camera)) return;
        float strength = NetherAtmosphere.sample(level, camera.getPosition()).upperStrength();
        if (strength <= 0.001f) return;
        float far = Minecraft.getInstance().gameRenderer.getRenderDistance();
        float ash = level.dimension() == EmberGate.EMBER ? UpperWeatherClient.emberAshfall(level) : 0;
        event.setNearPlaneDistance(Mth.lerp(strength, event.getNearPlaneDistance(), far * Mth.lerp(ash, .30f, .16f)));
        event.setFarPlaneDistance(Mth.lerp(strength, event.getFarPlaneDistance(), far * Mth.lerp(ash, .94f, .68f)));
        event.setCanceled(true);
    }

    /** Terrain fog blends seamlessly into the regional horizon tone. */
    private void fogColor(ViewportEvent.ComputeFogColor event) {
        var level = Minecraft.getInstance().level;
        Camera camera = event.getCamera();
        if (!supports(level) || obscured(camera)) return;
        var eye = camera.getPosition();
        if (level.dimension() == EmberGate.EMBER && !UpperWeatherClient.emberSkyExposed(level, eye)) {
            // Ground-level shelters retain the normal biome fog. Deep chambers fade into rock-colored haze.
            float depth = (float) Mth.smoothstep(Mth.clamp((24 - eye.y) / 52, 0, 1));
            event.setRed(event.getRed() * (1 - .71f * depth));
            event.setGreen(event.getGreen() * (1 - .65f * depth));
            event.setBlue(event.getBlue() * (1 - .58f * depth));
            return;
        }
        var sample = NetherAtmosphere.sample(level, eye);
        float strength = sample.upperStrength();
        if (strength <= 0.001f) return;
        var daylight = NetherAtmosphere.daylight(UpperSettlementClock.time(level), (float) event.getPartialTick());
        Vec3 horizon = NetherAtmosphere.horizonColor(sample, daylight);
        event.setRed(Mth.lerp(strength, event.getRed(), (float) horizon.x));
        event.setGreen(Mth.lerp(strength, event.getGreen(), (float) horizon.y));
        event.setBlue(Mth.lerp(strength, event.getBlue(), (float) horizon.z));
    }

    private static boolean drawSky(ClientLevel level, float partialTick, PoseStack poses, Camera camera) {
        if (!surfaceEffectsVisible(level, camera)) return false;
        var sample = NetherAtmosphere.sample(level, camera.getPosition());
        float alpha = sample.upperStrength();
        if (alpha <= 0.001f) return false;
        var daylight = NetherAtmosphere.daylight(UpperSettlementClock.time(level), partialTick);
        var sun = Celestial.at(daylight.orbit(), SUN_RADIUS, SUN_BODY, SUN_DISTANCE);
        var moon = Celestial.at(daylight.orbit() + Math.PI, MOON_RADIUS, MOON_BODY, MOON_DISTANCE);
        double seconds = ClientVisualClock.worldSecondsExact();
        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();
        try {
            RenderSystem.setShaderFogStart(1000000);
            RenderSystem.setShaderFogEnd(1000001);
            RenderType plain = VisualRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE);
            Matrix4f pose = poses.last().pose();
            boolean ember = level.dimension() == EmberGate.EMBER;
            float ash = ember ? UpperWeatherClient.emberAshfall(level) : 0;
            float celestialAlpha = alpha * (1 - ash * .37f);

            VertexConsumer back = BUFFERS.getBuffer(plain);
            dome(back, pose, sample, daylight, sun, moon, seconds, alpha);
            auroraVeil(back, pose, sample, daylight, seconds, celestialAlpha);
            stars(back, new Matrix4f(pose).rotate((float) daylight.orbit(), ORBIT_AXIS), sample, daylight, seconds, celestialAlpha);
            BUFFERS.endBatch();

            ringedSun(poses, sample, daylight, sun, seconds, celestialAlpha, ember);
            fracturedMoon(poses, sample, moon, celestialAlpha, ember ? UpperWeatherClient.redMoon(level) : 0);

            if (!ember) {
                VertexConsumer front = BUFFERS.getBuffer(plain);
                plumes(front, pose, sample, daylight, seconds, alpha);
                BUFFERS.endBatch();
            }

            VertexConsumer near = BUFFERS.getBuffer(plain);
            haze(near, pose, sample, daylight, alpha);
            fallingEmbers(near, pose, sample, daylight, seconds, alpha);
            if (!ember) ash(near, pose, sample, daylight, seconds, alpha);
            BUFFERS.endBatch();
        } finally {
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
        }
        return true;
    }

    private static boolean surfaceEffectsVisible(ClientLevel level, Camera camera) {
        return !obscured(camera) && (level.dimension() != EmberGate.EMBER
                || UpperWeatherClient.emberSkyExposed(level, camera.getPosition()));
    }

    static boolean obscured(Camera camera) {
        return camera.getFluidInCamera() != FogType.NONE
                || camera.getEntity() instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS));
    }

    /** Position of a celestial body on the tilted upper-Nether sky orbit. */
    private record Celestial(float azimuth, float elevation, Vec3 direction, float radius, float bodyShare, float distance) {
        static Celestial at(double orbit, float radius, float bodyShare, float distance) {
            double rise = Math.sin(orbit);
            double elevation = Math.asin(rise * Math.sin(SUN_TILT));
            double azimuth = SUN_YAW + Math.atan2(-Math.cos(orbit), rise * Math.cos(SUN_TILT));
            var direction = new Vec3(-Math.cos(elevation) * Math.sin(azimuth), Math.sin(elevation),
                    -Math.cos(elevation) * Math.cos(azimuth));
            return new Celestial((float) Math.toDegrees(azimuth), (float) Math.toDegrees(elevation),
                    direction, radius, bodyShare, distance);
        }

        float visibility() {
            float angularRadius = (float) Math.toDegrees(Math.atan2(radius * bodyShare, distance));
            return (float) Mth.smoothstep(Mth.clamp((elevation + angularRadius) / (angularRadius * 2.2f), 0, 1));
        }
    }

    private static Vector3f orbitAxis() {
        var rise = new Vector3f((float) -Math.sin(SUN_YAW - Math.PI / 2), 0, (float) -Math.cos(SUN_YAW - Math.PI / 2));
        var noon = new Vector3f((float) (-Math.cos(SUN_TILT) * Math.sin(SUN_YAW)), (float) Math.sin(SUN_TILT),
                (float) (-Math.cos(SUN_TILT) * Math.cos(SUN_YAW)));
        return rise.cross(noon).normalize();
    }

    // ==================== Airy 3-Stop Twilight Dome ====================

    private static void dome(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                             NetherAtmosphere.Daylight daylight, Celestial sun, Celestial moon,
                             double seconds, float alpha) {
        double drift = seconds % 1200 * (2 * Math.PI / 1200);
        Vec3 zenith = sample.zenith(daylight);
        Vec3 horizon = sample.horizon(daylight);
        // Mid-sky bridge lifts the vault so the upper sky reads airy and expansive instead of charred black.
        Vec3 mid = horizon.lerp(zenith, 0.48).add(sample.ember().scale(0.05 * daylight.twilight()));
        Vec3 ember = sample.ember();
        Vec3 moonTint = sample.moonVeil();

        float emberBase = sample.glow() * (0.14f + 0.24f * daylight.twilight() + 0.06f * daylight.night());
        float sunVis = sun.visibility();
        float moonVis = moon.visibility() * (0.30f + 0.70f * daylight.night());

        for (int i = 0; i < DOME_X.length; i++) {
            float height = DOME_Y[i];
            float shade = height < 0 ? 1 - 0.35f * (float) Mth.smoothstep(Mth.clamp(-height / 0.55f, 0, 1)) : 1;
            Vec3 base;
            if (height <= 0.32f) {
                float t = (float) Mth.smoothstep(Mth.clamp(height / 0.32f, 0, 1));
                base = horizon.lerp(mid, t);
            } else {
                float t = (float) Mth.smoothstep(Mth.clamp((height - 0.32f) / 0.62f, 0, 1));
                base = mid.lerp(zenith, t);
            }

            // Warm undulating horizon firelight & twilight afterglow band.
            float band = (float) Math.exp(-Math.pow((height - 0.025) / 0.14, 2));
            double azimuth = DOME_AZIMUTH[i];
            double flicker = 0.72 + 0.18 * Math.sin(azimuth * 3 + drift) + 0.10 * Math.sin(azimuth * 7 - drift * 2 + 1.3);

            // Directional sun scatter bloom (richer and wider during twilight) + cool moonlight scatter at night.
            double facingSun = Math.max(0, DOME_X[i] * sun.direction().x + height * sun.direction().y + DOME_Z[i] * sun.direction().z);
            double f2 = facingSun * facingSun;
            double f6 = f2 * f2 * f2;
            float sunBloom = (float) (f6 * (0.28 + 0.22 * daylight.twilight()) + Math.pow(facingSun, 30) * 0.28) * sunVis;

            double facingMoon = Math.max(0, DOME_X[i] * moon.direction().x + height * moon.direction().y + DOME_Z[i] * moon.direction().z);
            double m4 = facingMoon * facingMoon * facingMoon * facingMoon;
            float moonBloom = (float) (m4 * m4 * 0.22) * moonVis;

            float glow = band * emberBase * (float) flicker + sunBloom;
            DOME_R[i] = Mth.clamp((float) (base.x * shade + ember.x * glow + moonTint.x * moonBloom), 0, 1);
            DOME_G[i] = Mth.clamp((float) (base.y * shade + ember.y * glow + moonTint.y * moonBloom), 0, 1);
            DOME_B[i] = Mth.clamp((float) (base.z * shade + ember.z * glow + moonTint.z * moonBloom), 0, 1);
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

    // ==================== Subtle Night Aurora / Starlight Veil ====================

    /** Delicate undulating veil across the high night sky, tinted by each region's nocturnal atmosphere. */
    private static void auroraVeil(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                                   NetherAtmosphere.Daylight daylight, double seconds, float alpha) {
        float nightPresence = alpha * (daylight.night() * 0.85f + daylight.twilight() * 0.22f);
        if (nightPresence <= 0.02f) return;
        Vec3 primary = sample.moonVeil();
        Vec3 accent = sample.moonVeil().lerp(sample.ember(), 0.28);
        double wave = seconds * 0.06;
        for (int s = 0; s < AURORA_SEGMENTS; s++) {
            double a0 = Math.PI * 2 * s / AURORA_SEGMENTS;
            double a1 = Math.PI * 2 * (s + 1) / AURORA_SEGMENTS;
            double eBase0 = 0.44 + 0.16 * Math.sin(a0 * 2.0 + 0.6) + 0.05 * Math.sin(a0 * 5.0 + wave);
            double eBase1 = 0.44 + 0.16 * Math.sin(a1 * 2.0 + 0.6) + 0.05 * Math.sin(a1 * 5.0 + wave);
            double bandH0 = 0.14 + 0.06 * Math.cos(a0 * 3.0 - wave * 0.7);
            double bandH1 = 0.14 + 0.06 * Math.cos(a1 * 3.0 - wave * 0.7);
            float curtain0 = (float) (0.5 + 0.5 * Math.sin(a0 * 3.0 + wave * 0.8)) * nightPresence * 0.16f;
            float curtain1 = (float) (0.5 + 0.5 * Math.sin(a1 * 3.0 + wave * 0.8)) * nightPresence * 0.16f;
            // Lower ribbon edge -> glowing spine -> faded upper veil
            sphereVertex(vertices, matrix, AURORA_RADIUS, a0, eBase0, primary, 0);
            sphereVertex(vertices, matrix, AURORA_RADIUS, a1, eBase1, primary, 0);
            sphereVertex(vertices, matrix, AURORA_RADIUS, a1, eBase1 + bandH1 * 0.45, primary, curtain1);
            sphereVertex(vertices, matrix, AURORA_RADIUS, a0, eBase0 + bandH0 * 0.45, primary, curtain0);

            sphereVertex(vertices, matrix, AURORA_RADIUS, a0, eBase0 + bandH0 * 0.45, primary, curtain0);
            sphereVertex(vertices, matrix, AURORA_RADIUS, a1, eBase1 + bandH1 * 0.45, primary, curtain1);
            sphereVertex(vertices, matrix, AURORA_RADIUS, a1, eBase1 + bandH1, accent, 0);
            sphereVertex(vertices, matrix, AURORA_RADIUS, a0, eBase0 + bandH0, accent, 0);
        }
    }

    // ==================== Multi-Tint Crisp Stars ====================

    private static void stars(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                              NetherAtmosphere.Daylight daylight, double seconds, float alpha) {
        float visible = alpha * Mth.clamp(daylight.night() * 0.95f + daylight.twilight() * 0.35f, 0, 1);
        if (visible <= 0.01f) return;
        Vec3 warmStar = sample.ember().lerp(new Vec3(1.0, 0.92, 0.78), 0.65);
        Vec3 coolStar = sample.moonVeil().lerp(new Vec3(0.92, 0.97, 1.0), 0.55);
        Vec3 pureStar = new Vec3(0.96, 0.96, 0.98);
        for (int i = 0; i < STARS; i++) {
            int o = i * 7;
            double period = STAR[o + 4];
            double phase = (seconds + STAR[o + 5]) % period / period;
            float alive = (float) (Mth.smoothstep(Mth.clamp((0.88 - phase) / 0.06, 0, 1))
                    + Mth.smoothstep(Mth.clamp((phase - 0.96) / 0.04, 0, 1)));
            float twinkle = 0.74f + 0.26f * (float) Math.sin(seconds * 1.6 + STAR[o + 5]);
            float a = visible * Math.min(1, alive) * twinkle * (0.42f + 0.58f * STAR[o + 3] / 0.28f);
            if (a <= 0.02f) continue;
            float tintSel = STAR[o + 6];
            Vec3 color = tintSel < 0.28f ? warmStar : (tintSel < 0.68f ? pureStar : coolStar);
            billboard(vertices, matrix, STAR[o] * STAR_RADIUS, STAR[o + 1] * STAR_RADIUS, STAR[o + 2] * STAR_RADIUS,
                    STAR[o], STAR[o + 1], STAR[o + 2], STAR[o + 3], color, a);
        }
    }

    // ==================== Celestial 1: Shattered-Ring Cinder Sun ====================

    private static void ringedSun(PoseStack poses, NetherAtmosphere.Sample sample, NetherAtmosphere.Daylight daylight,
                                  Celestial sun, double seconds, float alpha, boolean ember) {
        float visibility = alpha * sun.visibility();
        if (visibility <= 0.001f) return;
        float breath = 0.94f + 0.04f * (float) Math.sin(seconds * 0.24) + 0.02f * (float) Math.sin(seconds * 0.61 + 1.1);
        // Sun glows warm golden-ivory at noon and deepens into fiery copper-ember at twilight.
        Vec3 sunColor = sample.ember().lerp(new Vec3(1.0, 0.88, 0.68), 0.38 * daylight.day()).scale(breath);
        poses.pushPose();
        try {
            poses.mulPose(Axis.YP.rotationDegrees(sun.azimuth()));
            poses.mulPose(Axis.XP.rotationDegrees(sun.elevation()));
            poses.translate(0, 0, -SUN_DISTANCE);
            Matrix4f matrix = poses.last().pose();
            if (ClientVisualShaders.available(ForbiddenVisualShaders.NETHER_EMBER_SUN)) {
                VertexConsumer vertices = BUFFERS.getBuffer(VisualRenderTypes.material(
                        ForbiddenVisualMaterials.NETHER_EMBER_SUN, EnergyGeometry.WHITE));
                emitCelestialQuad(vertices, matrix, SUN_RADIUS, sunColor, visibility);
            } else {
                // Forced vanilla / missing-program fallback: crisp ringed sun geometry.
                VertexConsumer vertices = BUFFERS.getBuffer(
                        VisualRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
                float body = SUN_RADIUS * SUN_BODY;
                EnergyGeometry.disc(vertices, matrix, SUN_RADIUS, 48, visibility * 0.32f, 0,
                        (float) sunColor.x, (float) sunColor.y * 0.82f, (float) sunColor.z * 0.62f);
                EnergyGeometry.disc(vertices, matrix, body, 48, visibility, visibility,
                        (float) sunColor.x, (float) sunColor.y * 0.85f, (float) sunColor.z * 0.65f);
                EnergyGeometry.ringBand(vertices, matrix, body * 1.32f, body * 1.72f, 48, 0, 360,
                        visibility * 0.55f, visibility * 0.20f,
                        (float) sunColor.x * 0.85f, (float) sunColor.y * 0.55f, (float) sunColor.z * 0.42f);
            }
            BUFFERS.endBatch();
            if (ember) {
                // A displaced dark core leaves a crescent of exposed magma inside the debris ring.
                var rim = BUFFERS.getBuffer(VisualRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
                float radius = SUN_RADIUS * SUN_BODY;
                Matrix4f eclipse = new Matrix4f(matrix).translate(-radius*.14f, radius*.1f, .02f);
                EnergyGeometry.disc(rim, eclipse, radius*.77f, 64, visibility*.96f, visibility*.89f,
                        .105f, .044f, .093f);
                EnergyGeometry.ringBand(rim, eclipse, radius*.74f, radius*.80f, 64, 0, 360,
                        visibility*.16f, visibility*.93f, 1f, .56f, .19f);
                BUFFERS.endBatch();
            }
        } finally {
            poses.popPose();
        }
    }

    // ==================== Celestial 2: Fractured Pale Soul Moon ====================

    private static void fracturedMoon(PoseStack poses, NetherAtmosphere.Sample sample, Celestial moon, float alpha, float red) {
        float visibility = alpha * moon.visibility();
        if (visibility <= 0.001f) return;
        Vec3 moonColor = sample.moonVeil().lerp(new Vec3(0.95, 0.98, 1.0), 0.35 * (1-red));
        poses.pushPose();
        try {
            poses.mulPose(Axis.YP.rotationDegrees(moon.azimuth()));
            poses.mulPose(Axis.XP.rotationDegrees(moon.elevation()));
            poses.translate(0, 0, -MOON_DISTANCE);
            Matrix4f matrix = poses.last().pose();
            if (ClientVisualShaders.available(ForbiddenVisualShaders.NETHER_EMBER_SUN)) {
                VertexConsumer vertices = BUFFERS.getBuffer(VisualRenderTypes.material(
                        ForbiddenVisualMaterials.NETHER_SOUL_MOON, EnergyGeometry.WHITE));
                emitCelestialQuad(vertices, matrix, MOON_RADIUS, moonColor, visibility);
            } else {
                VertexConsumer vertices = BUFFERS.getBuffer(
                        VisualRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
                float body = MOON_RADIUS * MOON_BODY;
                EnergyGeometry.disc(vertices, matrix, MOON_RADIUS, 40, visibility * 0.26f, 0,
                        (float) moonColor.x, (float) moonColor.y, (float) moonColor.z);
                EnergyGeometry.disc(vertices, matrix, body, 40, visibility, visibility,
                        (float) moonColor.x, (float) moonColor.y, (float) moonColor.z);
            }
            BUFFERS.endBatch();
        } finally {
            poses.popPose();
        }
    }

    private static void emitCelestialQuad(VertexConsumer vertices, Matrix4f matrix, float r, Vec3 color, float alpha) {
        float red = Mth.clamp((float) color.x, 0, 1);
        float green = Mth.clamp((float) color.y, 0, 1);
        float blue = Mth.clamp((float) color.z, 0, 1);
        EnergyGeometry.vertex(vertices, matrix, -r, -r, 0, 0, 1, red, green, blue, alpha);
        EnergyGeometry.vertex(vertices, matrix, r, -r, 0, 1, 1, red, green, blue, alpha);
        EnergyGeometry.vertex(vertices, matrix, r, r, 0, 1, 0, red, green, blue, alpha);
        EnergyGeometry.vertex(vertices, matrix, -r, r, 0, 0, 0, red, green, blue, alpha);
    }

    // ==================== Horizon Haze ====================

    private static void haze(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                             NetherAtmosphere.Daylight daylight, float alpha) {
        Vec3 color = NetherAtmosphere.horizonColor(sample, daylight);
        float thick = alpha * 0.78f;
        for (int s = 0; s < HAZE_SEGMENTS; s++) {
            double a0 = Math.PI * 2 * s / HAZE_SEGMENTS;
            double a1 = Math.PI * 2 * (s + 1) / HAZE_SEGMENTS;
            hazeQuad(vertices, matrix, a0, a1, -0.26, 0.02, color, thick, thick);
            hazeQuad(vertices, matrix, a0, a1, 0.02, 0.22, color, thick, 0);
        }
    }

    private static void hazeQuad(VertexConsumer vertices, Matrix4f matrix, double a0, double a1, double bottom,
                                 double top, Vec3 color, float bottomAlpha, float topAlpha) {
        sphereVertex(vertices, matrix, HAZE_RADIUS, a0, bottom, color, bottomAlpha);
        sphereVertex(vertices, matrix, HAZE_RADIUS, a1, bottom, color, bottomAlpha);
        sphereVertex(vertices, matrix, HAZE_RADIUS, a1, top, color, topAlpha);
        sphereVertex(vertices, matrix, HAZE_RADIUS, a0, top, color, topAlpha);
    }

    // ==================== Restrained Distant Horizon Plumes ====================

    private static void plumes(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                               NetherAtmosphere.Daylight daylight, double seconds, float alpha) {
        Vec3 hor = sample.horizon(daylight);
        Vec3 smoke = hor.scale(0.68);
        Vec3 base = hor.lerp(sample.ember(), 0.38 * sample.glow());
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
        double w0 = width * (1 + 2.4 * t0);
        double w1 = width * (1 + 2.4 * t1);
        double e0 = -0.02 + height * t0;
        double e1 = -0.02 + height * t1;
        float a0 = alpha * plumeAlpha(t0);
        float a1 = alpha * plumeAlpha(t1);
        Vec3 color0 = base.lerp(smoke, Mth.clamp(t0 * 2.5, 0, 1));
        Vec3 color1 = base.lerp(smoke, Mth.clamp(t1 * 2.5, 0, 1));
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
        return azimuth + t * t * 0.08 + Math.sin(seconds * 0.11 + phase + t * 2.2) * 0.010 * t;
    }

    private static float plumeAlpha(double t) {
        return 0.30f * (float) (Mth.smoothstep(Mth.clamp(t / 0.14, 0, 1))
                * (1 - Mth.smoothstep(Mth.clamp((t - 0.25) / 0.75, 0, 1))));
    }

    // ==================== Falling Night Embers / Meteors ====================

    private static void fallingEmbers(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                                      NetherAtmosphere.Daylight daylight, double seconds, float alpha) {
        float visible = alpha * (0.14f + 0.86f * daylight.night());
        long slot = (long) Math.floor(seconds / EMBER_SLOT);
        for (long s = slot - 1; s <= slot; s++) {
            int key = (int) (s ^ (s >>> 32));
            if (hash(key, 31) > 0.42) continue;
            double age = seconds - (s * EMBER_SLOT + hash(key, 32) * (EMBER_SLOT - EMBER_LIFE));
            if (age < 0 || age > EMBER_LIFE) continue;
            double t = age / EMBER_LIFE;
            double azimuth = hash(key, 33) * Math.PI * 2;
            double startElevation = 0.85 + hash(key, 34) * 0.35;
            double sideways = (hash(key, 35) - 0.5) * 0.55;
            double headE = startElevation - 0.42 * t;
            double headA = azimuth + sideways * t;
            double tailT = Math.max(0, t - 0.11);
            double tailE = startElevation - 0.42 * tailT;
            double tailA = azimuth + sideways * tailT;
            float a = visible * (float) (Mth.smoothstep(Mth.clamp(t / 0.14, 0, 1))
                    * (1 - Mth.smoothstep(Mth.clamp((t - 0.7) / 0.3, 0, 1))));
            if (a <= 0.01f) continue;
            Vec3 meteorCol = hash(key, 36) < 0.5 ? sample.ember().lerp(new Vec3(1, 0.92, 0.72), 0.45) : sample.moonVeil();
            streak(vertices, matrix, headA, headE, tailA, tailE, meteorCol, a);
        }
    }

    private static void streak(VertexConsumer vertices, Matrix4f matrix, double headA, double headE,
                               double tailA, double tailE, Vec3 color, float alpha) {
        var head = direction(headA, headE);
        var tail = direction(tailA, tailE);
        var side = new Vector3f(head).cross(new Vector3f(tail).sub(head));
        if (side.lengthSquared() < 1e-10f) return;
        side.normalize();
        float r = Mth.clamp((float) color.x, 0, 1);
        float g = Mth.clamp((float) color.y, 0, 1);
        float b = Mth.clamp((float) color.z, 0, 1);
        float headWidth = 0.28f;
        float tailWidth = 0.04f;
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

    // ==================== Sparse Delicate Ash & Ember Motes ====================

    /** Kept sparse (72 motes) so the upper sky stays crisp and breathable rather than noisy. */
    private static void ash(VertexConsumer vertices, Matrix4f matrix, NetherAtmosphere.Sample sample,
                            NetherAtmosphere.Daylight daylight, double seconds, float alpha) {
        Vec3 grey = sample.horizon(daylight).lerp(new Vec3(0.85, 0.82, 0.80), 0.35);
        Vec3 glowing = sample.ember().lerp(new Vec3(1.0, 0.85, 0.58), 0.35);
        float glowingBase = alpha * (0.25f + 0.55f * daylight.night() + 0.25f * daylight.twilight());
        float greyBase = alpha * (0.16f + 0.16f * daylight.day());
        double span = 1.45;
        for (int i = 0; i < FLAKES; i++) {
            int o = i * 7;
            double fall = (FLAKE[o + 2] * span + seconds * FLAKE[o + 1]) % span;
            double elevation = 1.38 - fall;
            double azimuth = FLAKE[o] + 0.05 * Math.sin(seconds * FLAKE[o + 3] + i);
            float fade = (float) (Mth.smoothstep(Mth.clamp((elevation + 0.04) / 0.12, 0, 1))
                    * Mth.smoothstep(Mth.clamp((1.38 - elevation) / 0.12, 0, 1)));
            boolean glow = FLAKE[o + 4] > 0;
            float a = glow
                    ? glowingBase * fade * (0.72f + 0.28f * (float) Math.sin(seconds * FLAKE[o + 5] + i * 1.7))
                    : greyBase * fade;
            if (a <= 0.01f) continue;
            var dir = direction(azimuth, elevation);
            billboard(vertices, matrix, dir.x * FLAKE_RADIUS, dir.y * FLAKE_RADIUS, dir.z * FLAKE_RADIUS,
                    dir.x, dir.y, dir.z, FLAKE[o + 6], glow ? glowing : grey, a);
        }
    }

    // ==================== Shared Geometry ====================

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
                0.5f, 0.5f, Mth.clamp((float) color.x, 0, 1), Mth.clamp((float) color.y, 0, 1),
                Mth.clamp((float) color.z, 0, 1), alpha);
    }

    private static void billboard(VertexConsumer vertices, Matrix4f matrix, float cx, float cy, float cz,
                                  float dx, float dy, float dz, float size, Vec3 color, float alpha) {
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
        float nx = dy * ez;
        float ny = dz * ex - dx * ez;
        float nz = -dy * ex;
        ex *= size;
        ez *= size;
        nx *= size;
        ny *= size;
        nz *= size;
        float r = Mth.clamp((float) color.x, 0, 1);
        float g = Mth.clamp((float) color.y, 0, 1);
        float b = Mth.clamp((float) color.z, 0, 1);
        EnergyGeometry.vertex(vertices, matrix, cx - ex - nx, cy - ny, cz - ez - nz, 0.5f, 0.5f, r, g, b, alpha);
        EnergyGeometry.vertex(vertices, matrix, cx + ex - nx, cy - ny, cz + ez - nz, 0.5f, 0.5f, r, g, b, alpha);
        EnergyGeometry.vertex(vertices, matrix, cx + ex + nx, cy + ny, cz + ez + nz, 0.5f, 0.5f, r, g, b, alpha);
        EnergyGeometry.vertex(vertices, matrix, cx - ex + nx, cy + ny, cz - ez + nz, 0.5f, 0.5f, r, g, b, alpha);
    }

    private static double hash(int index, int salt) {
        long h = index * 0x9E3779B97F4A7C15L + salt * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }
}
