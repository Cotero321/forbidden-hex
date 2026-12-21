package com.example.akaishi.forbidden.forge.client.startup;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraftforge.client.loading.ForgeLoadingOverlay;
import org.joml.Matrix4f;

/** The original startup overlay owns the reload, completion, errors and window handoff. */
public final class StartupPresentation {
    private static final ResourceLocation ATLAS = new ResourceLocation("forbidden_hex", "textures/gui/startup/ritual.png");
    private static final int ATLAS_WIDTH = 512;
    private static final int ATLAS_HEIGHT = 1024;
    private static final long CLIMAX_HOLD_MS = 1250L;
    private static final float FADE_DURATION_MS = 700.0f;

    private static ReloadInstance reload;
    private static RitualScene scene;
    private static long doneAt;

    public static void begin(ReloadInstance instance) {
        reload = instance;
        scene = EarlyRitualWindow.sceneOrNew();
        doneAt = -1L;
    }

    public static boolean running() {
        return reload != null;
    }

    public static void afterOverlay(Overlay rendered, GuiGraphics gui) {
        Minecraft minecraft = Minecraft.getInstance();
        if (reload == null) return;
        if (minecraft.getOverlay() == null || minecraft.level != null || minecraft.screen != null
                || !(rendered instanceof ForgeLoadingOverlay)) {
            finish();
            return;
        }
        boolean done = reload.isDone();
        if (done && reload.done().isCompletedExceptionally()) {
            finish();
            return;
        }
        if (minecraft.getOverlay() != rendered) return;
        if (done && doneAt < 0L) doneAt = Util.getMillis();

        float alpha = 1.0f;
        if (done) {
            float fadeProgress = Math.max(0.0f, Math.min(1.0f, (Util.getMillis() - doneAt - CLIMAX_HOLD_MS) / FADE_DURATION_MS));
            alpha = 1.0f - fadeProgress * fadeProgress * (3.0f - 2.0f * fadeProgress);
        }
        if (alpha <= 0.001f) {
            finish();
            return;
        }

        float progress = done ? 1.0f : 0.24f + 0.76f * reload.getActualProgress();
        gui.flush();
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        var modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
        int guiWidth = gui.guiWidth();
        int guiHeight = gui.guiHeight();
        gui.pose().pushPose();
        try {
            RenderSystem.getModelViewMatrix().identity();
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, guiWidth, guiHeight, 0, -1000, 1000),
                    VertexSorting.ORTHOGRAPHIC_Z);
            RenderSystem.disableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            gui.pose().setIdentity();
            gui.setColor(1.0f, 1.0f, 1.0f, 1.0f);

            int backdropColor = (Math.round(alpha * 255.0f) & 255) << 24;
            gui.fill(0, 0, guiWidth, guiHeight, backdropColor);
            gui.flush();
            RenderSystem.disableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();

            float scale = Math.min(guiWidth / 480.0f, guiHeight / 270.0f);
            gui.pose().translate((guiWidth - 480.0f * scale) * 0.5f, (guiHeight - 270.0f * scale) * 0.5f, 0.0f);
            gui.pose().scale(scale, scale, 1.0f);

            final float masterAlpha = alpha;
            RitualScene.Canvas canvas = new RitualScene.Canvas() {
                @Override
                public void blit(int destX, int destY, int texU, int texV, int width, int height, int opacity) {
                    gui.setColor(1.0f, 1.0f, 1.0f, masterAlpha * opacity / 255.0f);
                    gui.blit(ATLAS, destX, destY, (float) texU, (float) texV, width, height, ATLAS_WIDTH, ATLAS_HEIGHT);
                }

                @Override
                public void fill(int destX, int destY, int width, int height, int rgb, int opacity) {
                    float red = ((rgb >> 16) & 255) / 255.0f;
                    float green = ((rgb >> 8) & 255) / 255.0f;
                    float blue = (rgb & 255) / 255.0f;
                    gui.setColor(red, green, blue, masterAlpha * opacity / 255.0f);
                    gui.blit(ATLAS, destX, destY, width, height, 508.0f, 4.0f, 1, 1, ATLAS_WIDTH, ATLAS_HEIGHT);
                }
            };

            scene.draw(canvas, progress, minecraft.options.languageCode.startsWith("zh_"), done);
        } catch (Throwable failure) {
            LogUtils.getLogger().warn("Forbidden Hex startup presentation failed; falling back to native overlay", failure);
            finish();
        } finally {
            gui.setColor(1.0f, 1.0f, 1.0f, 1.0f);
            gui.pose().popPose();
            RenderSystem.getModelViewMatrix().set(modelView);
            RenderSystem.setProjectionMatrix(projection, sorting);
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
        }
    }

    public static void finish() {
        reload = null;
        scene = null;
        EarlyRitualWindow.close();
    }
}