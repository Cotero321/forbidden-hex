package com.example.akaishi.forbidden.forge.nether;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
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
 * Ash clouds above the upper Nether, built the way vanilla builds fancy clouds: 12-block cells read from the
 * vanilla cloud map, 4 blocks thick, fixed in the world at {@link #BASE_Y} and drifting with the wind. The tops
 * are dull ash; the undersides catch the fire light from the land below.
 *
 * <p>Drawn with vanilla's own cloud program, which applies fog but no directional light, so faces keep the shading
 * baked into their colors in the vanilla cloud pass and after a shader pack's composite alike.
 *
 * <p>Render thread only. Geometry is written straight to the immediate buffer each frame, with the camera matrix
 * baked into the vertices.
 */
final class NetherAshClouds {
    private static final ResourceLocation TEXTURE = new ResourceLocation("minecraft", "textures/environment/clouds.png");
    /**
     * Underside of the cloud deck. Vanilla clouds are seen from about a hundred blocks below; the upper layer's
     * surface sits near Y190, so the deck goes above the build limit. It is only geometry and needs no blocks.
     */
    static final float BASE_Y = 300;
    private static final float CELL = 12;
    private static final float THICKNESS = 4;
    private static final float TEXEL = 1 / 256f;
    private static final float EPSILON = 9.765625E-4f;
    /** Blocks per tick. Vanilla clouds use 0.03; ash drifts a little slower. */
    private static final double WIND = 0.022;
    private static final float ALPHA = 0.86f;

    private static final BufferBuilder BUILDER = new BufferBuilder(1 << 18);
    private static Matrix4f matrix = new Matrix4f();

    private NetherAshClouds() { }

    static void render(ClientLevel level, PoseStack poses, Matrix4f projection, Vec3 camera, float partialTick) {
        var sample = NetherAtmosphere.sample(level, camera);
        float strength = sample.upperStrength();
        if (strength <= 0.001f) return;
        var daylight = NetherAtmosphere.daylight(level.getDayTime(), partialTick);
        float exposure = daylight.exposure();
        // Close to the horizon haze, so the deck reads as ash in the same air rather than dark holes in the sky.
        // Tops face the dark sky; undersides are lit by the burning land.
        // Face shading is baked into the colors with vanilla's ratios (top 1.0, sides 0.9 / 0.8, underside 0.7);
        // the underside also picks up the fire light from below.
        Vec3 base = sample.horizon().scale(1.10).add(0.045, 0.040, 0.036).scale(exposure);
        Vec3 top = base;
        Vec3 under = base.scale(0.70).add(sample.ember().scale(0.10 * sample.glow() * exposure));
        float alpha = ALPHA * strength;

        double drift = (level.getGameTime() + partialTick) * WIND;
        double cx = (camera.x + drift) / CELL;
        double cy = BASE_Y - camera.y + 0.33;
        double cz = camera.z / CELL + 0.33;
        cx -= Math.floor(cx / 2048) * 2048;
        cz -= Math.floor(cz / 2048) * 2048;
        int ix = Mth.floor(cx);
        int iy = Mth.floor(cy / THICKNESS);
        int iz = Mth.floor(cz);
        float fx = (float) (cx - ix);
        float fy = (float) (cy / THICKNESS - iy) * THICKNESS;
        float fz = (float) (cz - iz);
        matrix = new Matrix4f(poses.last().pose()).scale(CELL, 1, CELL).translate(-fx, fy, -fz);

        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();
        float[] fogColor = RenderSystem.getShaderFogColor().clone();
        FogShape fogShape = RenderSystem.getShaderFogShape();
        Matrix4f oldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        // The vanilla cloud pass and the post-composite layer leave different fog behind, so set our own:
        // the overhead deck is lightly hazed and distant cells sink into the horizon color.
        Vec3 haze = NetherAtmosphere.horizonColor(sample, daylight);
        float far = Minecraft.getInstance().gameRenderer.getRenderDistance();
        RenderSystem.setShaderFogStart(far * 0.55f);
        RenderSystem.setShaderFogEnd(far * 2.4f);
        RenderSystem.setShaderFogColor((float) haze.x, (float) haze.y, (float) haze.z, 1);
        RenderSystem.setShaderFogShape(FogShape.SPHERE);
        // The camera rotation is baked into the vertices, so the model-view must not add it again.
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        try {
            modelView.setIdentity();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            // Same state as vanilla's cloud pass.
            RenderSystem.setShader(GameRenderer::getPositionTexColorNormalShader);
            RenderSystem.setShaderTexture(0, TEXTURE);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            // Like vanilla fancy clouds: fill depth first, then color only the nearest faces, so the
            // translucent boxes never show their own back faces.
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(false, false, false, false);
            draw(ix, iy * THICKNESS, iz, top, under, alpha);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(false);
            draw(ix, iy * THICKNESS, iz, top, under, alpha);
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

    private static void draw(int cellX, float baseY, int cellZ, Vec3 top, Vec3 under, float alpha) {
        BUILDER.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
        build(cellX, baseY, cellZ, top, under, alpha);
        BufferUploader.drawWithShader(BUILDER.end());
    }

    /** Vanilla's fancy cloud layout: 8 x 8 chunks of 8 x 8 cells around the camera cell. */
    private static void build(int cellX, float baseY, int cellZ, Vec3 top, Vec3 under, float alpha) {
        float u0 = cellX * TEXEL;
        float v0 = cellZ * TEXEL;
        Vec3 sideX = top.scale(0.90);
        Vec3 sideZ = top.scale(0.80);
        for (int chunkX = -3; chunkX <= 4; chunkX++) {
            for (int chunkZ = -3; chunkZ <= 4; chunkZ++) {
                float x = chunkX * 8;
                float z = chunkZ * 8;
                if (baseY > -5) {
                    quad(x, baseY, z + 8, x + 8, baseY, z + 8, x + 8, baseY, z, x, baseY, z,
                            u0, v0, under, alpha, 0, -1, 0);
                }
                if (baseY <= 5) {
                    float y = baseY + THICKNESS - EPSILON;
                    quad(x, y, z + 8, x + 8, y, z + 8, x + 8, y, z, x, y, z, u0, v0, top, alpha, 0, 1, 0);
                }
                if (chunkX > -1) {
                    for (int i = 0; i < 8; i++) {
                        sideX(x + i, x + i + 0.5f, baseY, z, u0, v0, sideX, alpha, -1);
                    }
                }
                if (chunkX <= 1) {
                    for (int i = 0; i < 8; i++) {
                        sideX(x + i + 1 - EPSILON, x + i + 0.5f, baseY, z, u0, v0, sideX, alpha, 1);
                    }
                }
                if (chunkZ > -1) {
                    for (int i = 0; i < 8; i++) {
                        sideZ(z + i, z + i + 0.5f, baseY, x, u0, v0, sideZ, alpha, -1);
                    }
                }
                if (chunkZ <= 1) {
                    for (int i = 0; i < 8; i++) {
                        sideZ(z + i + 1 - EPSILON, z + i + 0.5f, baseY, x, u0, v0, sideZ, alpha, 1);
                    }
                }
            }
        }
    }

    /** A face across X at {@code planeX}, sampling the texel column at {@code texelX}. */
    private static void sideX(float planeX, float texelX, float baseY, float z, float u0, float v0,
                              Vec3 color, float alpha, int normal) {
        float u = texelX * TEXEL + u0;
        vertex(planeX, baseY, z + 8, u, (z + 8) * TEXEL + v0, color, alpha, normal, 0, 0);
        vertex(planeX, baseY + THICKNESS, z + 8, u, (z + 8) * TEXEL + v0, color, alpha, normal, 0, 0);
        vertex(planeX, baseY + THICKNESS, z, u, z * TEXEL + v0, color, alpha, normal, 0, 0);
        vertex(planeX, baseY, z, u, z * TEXEL + v0, color, alpha, normal, 0, 0);
    }

    /** A face across Z at {@code planeZ}, sampling the texel row at {@code texelZ}. */
    private static void sideZ(float planeZ, float texelZ, float baseY, float x, float u0, float v0,
                              Vec3 color, float alpha, int normal) {
        float v = texelZ * TEXEL + v0;
        vertex(x, baseY + THICKNESS, planeZ, x * TEXEL + u0, v, color, alpha, 0, 0, normal);
        vertex(x + 8, baseY + THICKNESS, planeZ, (x + 8) * TEXEL + u0, v, color, alpha, 0, 0, normal);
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
        // Element order must follow POSITION_TEX_COLOR_NORMAL. The cloud program ignores the normal for light.
        BUILDER.vertex(matrix, x, y, z)
                .uv(u, v)
                .color((float) color.x, (float) color.y, (float) color.z, alpha)
                .normal(nx, ny, nz)
                .endVertex();
    }
}
