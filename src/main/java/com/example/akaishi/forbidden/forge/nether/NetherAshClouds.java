package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.nether.survival.UpperSettlementClock;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Two-layer volumetric pixel clouds above the upper Nether, keeping Minecraft's signature blocky silhouette:
 * <ul>
 *   <li><b>Upper thin dusk cirrus deck</b> ({@link #HIGH_Y}, 2 blocks thick, wider cells, slow counter-drifting offset):
 *       catches high daylight ivory, sunset rose-gold and nocturnal moon-silver.</li>
 *   <li><b>Lower thick ember-underlit dusk deck</b> ({@link #LOW_Y}, 6 blocks thick, 12-block cells):
 *       sunlit/sky-lit tops, warm dusk-tinted sides, and glowing undersides lit by the Nether's embers below.</li>
 * </ul>
 *
 * <p>Uses vanilla's cloud program so baked face shading behaves consistently both in the vanilla cloud pass and
 * after a shader pack's composite pass.
 */
final class NetherAshClouds {
    private static final ResourceLocation TEXTURE = new ResourceLocation("minecraft", "textures/environment/clouds.png");

    /** Main volumetric lower cloud deck (thick, catching ember under-glow from the Nether floor). */
    static final float BASE_Y = 278;
    private static final float LOW_Y = BASE_Y;
    private static final float LOW_CELL = 12;
    private static final float LOW_THICKNESS = 6;
    private static final double LOW_WIND_X = 0.024;
    private static final double LOW_WIND_Z = 0.005;
    private static final float LOW_ALPHA = 0.88f;

    /** High thin dusk cirrus veil drifting gently at a contrasting offset & speed. */
    private static final float HIGH_Y = 334;
    private static final float HIGH_CELL = 18;
    private static final float HIGH_THICKNESS = 2;
    private static final double HIGH_WIND_X = -0.011;
    private static final double HIGH_WIND_Z = 0.014;
    private static final float HIGH_ALPHA = 0.56f;

    private static final float TEXEL = 1 / 256f;
    private static final float EPSILON = 9.765625E-4f;

    private static final BufferBuilder BUILDER = new BufferBuilder(1 << 18);
    // Flash coordinates in the same camera-relative cell space as the current deck's vertices.
    private static double flashCellX, flashCellZ;
    private static float flashStrength;
    private static Matrix4f matrix = new Matrix4f();

    private NetherAshClouds() { }

    static void render(ClientLevel level, PoseStack poses, Matrix4f projection, Vec3 camera, float partialTick) {
        var sample = NetherAtmosphere.sample(level, camera);
        float strength = sample.upperStrength();
        if (strength <= 0.001f) return;
        var daylight = NetherAtmosphere.daylight(UpperSettlementClock.time(level), partialTick);
        Vec3 zenith = sample.zenith(daylight);
        Vec3 horizon = sample.horizon(daylight);
        Vec3 ember = sample.ember();
        Vec3 moon = sample.moonVeil();
        if (level.dimension() != EmberGate.EMBER && UpperWeatherClient.wet(level, camera)) {
            horizon = horizon.lerp(new Vec3(0.22, 0.29, 0.32), 0.62);
            zenith = zenith.scale(0.72);
            ember = ember.scale(0.6);
        }

        // Lower thick dusk deck: airy sunlit/sky-lit top, warm sunset sides, fiery ember-lit underside!
        Vec3 lowTop = NetherAtmosphere.clampColor(
                horizon.lerp(new Vec3(0.96, 0.91, 0.86), 0.24 * daylight.day() + 0.14 * daylight.twilight())
                        .lerp(moon, 0.14 * daylight.night()));
        Vec3 lowSideX = NetherAtmosphere.clampColor(
                lowTop.scale(0.86).add(ember.scale(0.14 * daylight.twilight() + 0.06 * sample.glow())));
        Vec3 lowSideZ = NetherAtmosphere.clampColor(
                lowTop.scale(0.76).add(ember.scale(0.10 * daylight.twilight() + 0.05 * sample.glow())));
        Vec3 lowUnder = NetherAtmosphere.clampColor(
                horizon.scale(0.58).add(ember.scale(sample.glow() * (0.28 + 0.22 * daylight.twilight() + 0.10 * daylight.night()))));

        // High thin cirrus veil: catches upper twilight gold/rose by day/dusk and silver-aqua moonlight by night.
        Vec3 highTop = NetherAtmosphere.clampColor(
                zenith.lerp(horizon, 0.55)
                        .lerp(new Vec3(1.0, 0.94, 0.88), 0.30 * daylight.day() + 0.22 * daylight.twilight())
                        .lerp(moon, 0.28 * daylight.night()));
        Vec3 highSideX = NetherAtmosphere.clampColor(highTop.scale(0.92).add(ember.scale(0.10 * daylight.twilight())));
        Vec3 highSideZ = NetherAtmosphere.clampColor(highTop.scale(0.86).add(ember.scale(0.08 * daylight.twilight())));
        Vec3 highUnder = NetherAtmosphere.clampColor(
                highTop.scale(0.78).add(ember.scale(0.18 * daylight.twilight() + 0.06 * sample.glow())));

        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();
        float[] fogColor = RenderSystem.getShaderFogColor().clone();
        FogShape fogShape = RenderSystem.getShaderFogShape();
        Matrix4f oldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();

        Vec3 haze = NetherAtmosphere.horizonColor(sample, daylight);
        float far = Minecraft.getInstance().gameRenderer.getRenderDistance();
        RenderSystem.setShaderFogStart(far * 0.60f);
        RenderSystem.setShaderFogEnd(far * 2.65f);
        RenderSystem.setShaderFogColor((float) haze.x, (float) haze.y, (float) haze.z, 1);
        RenderSystem.setShaderFogShape(FogShape.SPHERE);

        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        try {
            modelView.setIdentity();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            RenderSystem.setShader(GameRenderer::getPositionTexColorNormalShader);
            RenderSystem.setShaderTexture(0, TEXTURE);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);

            double time = level.getGameTime() + partialTick;
            Vec3 flash = UpperWeatherClient.litCloud(level, camera);
            // Draw farther deck first depending on camera height so translucency sorts cleanly.
            boolean aboveMid = camera.y > (LOW_Y + HIGH_Y) * 0.5f;
            if (aboveMid) {
                renderDeck(poses, camera, time, LOW_Y, LOW_CELL, LOW_THICKNESS, LOW_WIND_X, LOW_WIND_Z, 0, 0,
                        lowTop, lowSideX, lowSideZ, lowUnder, LOW_ALPHA * strength, flash);
                renderDeck(poses, camera, time, HIGH_Y, HIGH_CELL, HIGH_THICKNESS, HIGH_WIND_X, HIGH_WIND_Z, 73, 149,
                        highTop, highSideX, highSideZ, highUnder, HIGH_ALPHA * strength, null);
            } else {
                renderDeck(poses, camera, time, HIGH_Y, HIGH_CELL, HIGH_THICKNESS, HIGH_WIND_X, HIGH_WIND_Z, 73, 149,
                        highTop, highSideX, highSideZ, highUnder, HIGH_ALPHA * strength, null);
                renderDeck(poses, camera, time, LOW_Y, LOW_CELL, LOW_THICKNESS, LOW_WIND_X, LOW_WIND_Z, 0, 0,
                        lowTop, lowSideX, lowSideZ, lowUnder, LOW_ALPHA * strength, flash);
            }
        } finally {
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(oldProjection, sorting);
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
            RenderSystem.setShaderFogColor(fogColor[0], fogColor[1], fogColor[2], fogColor[3]);
            RenderSystem.setShaderFogShape(fogShape);
        }
    }

    private static void renderDeck(PoseStack poses, Vec3 camera, double time, float deckY, float cell, float thickness,
                                   double windX, double windZ, int offsetU, int offsetV,
                                   Vec3 top, Vec3 sideX, Vec3 sideZ, Vec3 under, float alpha, Vec3 flash) {
        if (alpha <= 0.01f) return;
        double cx = (camera.x + time * windX) / cell;
        double cy = deckY - camera.y + 0.33;
        double cz = (camera.z + time * windZ) / cell + 0.33;
        cx -= Math.floor(cx / 2048) * 2048;
        cz -= Math.floor(cz / 2048) * 2048;
        int ix = Mth.floor(cx);
        int iy = Mth.floor(cy / thickness);
        int iz = Mth.floor(cz);
        float fx = (float) (cx - ix);
        float fy = (float) (cy / thickness - iy) * thickness;
        float fz = (float) (cz - iz);
        matrix = new Matrix4f(poses.last().pose()).scale(cell, 1, cell).translate(-fx, fy, -fz);

        flashStrength = flash == null ? 0 : (float) ((5 - time % 223) / 5);
        if (flash != null) {
            flashCellX = (flash.x - camera.x) / cell + fx;
            flashCellZ = (flash.z - camera.z) / cell + fz;
        }

        BUILDER.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
        build(ix + offsetU, iy * thickness, iz + offsetV, thickness, top, sideX, sideZ, under, alpha);
        var mesh = DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL.getImmediateDrawVertexBuffer();
        mesh.bind();
        mesh.upload(BUILDER.end());
        var modelView = RenderSystem.getModelViewMatrix();
        var projection = RenderSystem.getProjectionMatrix();
        var shader = RenderSystem.getShader();

        // The depth and color passes use the same vertices. Keep the depth pre-fill for translucent clouds.
        // After shader composition the depth attachment belongs to the scene, not the cloud deck.
        if (!PostComposite.inScope()) {
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(false, false, false, false);
            mesh.drawWithShader(modelView, projection, shader);
            RenderSystem.colorMask(true, true, true, true);
        }
        RenderSystem.depthMask(false);
        mesh.drawWithShader(modelView, projection, shader);
    }

    private static void build(int cellX, float baseY, int cellZ, float thickness,
                              Vec3 top, Vec3 sideXCol, Vec3 sideZCol, Vec3 under, float alpha) {
        float u0 = cellX * TEXEL;
        float v0 = cellZ * TEXEL;
        for (int chunkX = -3; chunkX <= 4; chunkX++) {
            for (int chunkZ = -3; chunkZ <= 4; chunkZ++) {
                float x = chunkX * 8;
                float z = chunkZ * 8;
                if (baseY > -thickness - 1) {
                    quad(x, baseY, z + 8, x + 8, baseY, z + 8, x + 8, baseY, z, x, baseY, z,
                            u0, v0, under, alpha, 0, -1, 0);
                }
                if (baseY <= thickness + 1) {
                    float y = baseY + thickness - EPSILON;
                    quad(x, y, z + 8, x + 8, y, z + 8, x + 8, y, z, x, y, z, u0, v0, top, alpha, 0, 1, 0);
                }
                if (chunkX > -1) {
                    for (int i = 0; i < 8; i++) {
                        sideX(x + i, x + i + 0.5f, baseY, thickness, z, u0, v0, sideXCol, alpha, -1);
                    }
                }
                if (chunkX <= 1) {
                    for (int i = 0; i < 8; i++) {
                        sideX(x + i + 1 - EPSILON, x + i + 0.5f, baseY, thickness, z, u0, v0, sideXCol, alpha, 1);
                    }
                }
                if (chunkZ > -1) {
                    for (int i = 0; i < 8; i++) {
                        sideZ(z + i, z + i + 0.5f, baseY, thickness, x, u0, v0, sideZCol, alpha, -1);
                    }
                }
                if (chunkZ <= 1) {
                    for (int i = 0; i < 8; i++) {
                        sideZ(z + i + 1 - EPSILON, z + i + 0.5f, baseY, thickness, x, u0, v0, sideZCol, alpha, 1);
                    }
                }
            }
        }
    }

    private static void sideX(float planeX, float texelX, float baseY, float thickness, float z, float u0, float v0,
                              Vec3 color, float alpha, int normal) {
        float u = texelX * TEXEL + u0;
        vertex(planeX, baseY, z + 8, u, (z + 8) * TEXEL + v0, color, alpha, normal, 0, 0);
        vertex(planeX, baseY + thickness, z + 8, u, (z + 8) * TEXEL + v0, color, alpha, normal, 0, 0);
        vertex(planeX, baseY + thickness, z, u, z * TEXEL + v0, color, alpha, normal, 0, 0);
        vertex(planeX, baseY, z, u, z * TEXEL + v0, color, alpha, normal, 0, 0);
    }

    private static void sideZ(float planeZ, float texelZ, float baseY, float thickness, float x, float u0, float v0,
                              Vec3 color, float alpha, int normal) {
        float v = texelZ * TEXEL + v0;
        vertex(x, baseY + thickness, planeZ, x * TEXEL + u0, v, color, alpha, 0, 0, normal);
        vertex(x + 8, baseY + thickness, planeZ, (x + 8) * TEXEL + u0, v, color, alpha, 0, 0, normal);
        vertex(x + 8, baseY, planeZ, (x + 8) * TEXEL + u0, v, color, alpha, 0, 0, normal);
        vertex(x, baseY, planeZ, x * TEXEL + u0, v, color, alpha, 0, 0, normal);
    }

    private static void quad(float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float u0, float v0, Vec3 color, float alpha, int nx, int ny, int nz) {
        vertex(x0, y0, z0, x0 * TEXEL + u0, z0 * TEXEL + v0, color, alpha, nx, ny, nz);
        vertex(x1, y1, z1, x1 * TEXEL + u0, z1 * TEXEL + v0, color, alpha, nx, ny, nz);
        vertex(x2, y2, z2, x2 * TEXEL + u0, z2 * TEXEL + v0, color, alpha, nx, ny, nz);
        vertex(x3, y3, z3, x3 * TEXEL + u0, z3 * TEXEL + v0, color, alpha, nx, ny, nz);
    }

    private static void vertex(float x, float y, float z, float u, float v, Vec3 color, float alpha,
                               int nx, int ny, int nz) {
        float light = 0;
        if (flashStrength > 0) {
            double dx = x - flashCellX, dz = z - flashCellZ;
            light = flashStrength * (float) Math.max(0, 1 - (dx * dx + dz * dz) / 55);
        }
        BUILDER.vertex(matrix, x, y, z)
                .uv(u, v)
                .color(Mth.lerp(light, (float)color.x, .88f), Mth.lerp(light, (float)color.y, .94f),
                        Mth.lerp(light, (float)color.z, 1f), alpha)
                .normal(nx, ny, nz)
                .endVertex();
    }
}
