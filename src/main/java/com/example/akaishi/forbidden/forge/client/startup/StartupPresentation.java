package com.example.akaishi.forbidden.forge.client.startup;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ReloadInstance;
import org.joml.Matrix4f;

/** The original startup overlay owns the reload, completion, errors and window handoff. */
public final class StartupPresentation {
    private static final ResourceLocation ATLAS = new ResourceLocation("forbidden_hex", "textures/gui/startup/ritual.png");
    private static ReloadInstance reload;
    private static RitualScene scene;
    private static long doneAt;

    public static void begin(ReloadInstance instance) {
        reload = instance;
        scene = EarlyRitualWindow.sceneOrNew();
        doneAt = -1;
    }

    public static boolean running() {
        return reload != null;
    }

    public static void afterOverlay(Overlay rendered, GuiGraphics gui) {
        Minecraft mc = Minecraft.getInstance();
        if (reload == null) return;
        if (mc.getOverlay() == null || mc.level != null) {
            finish();
            return;
        }
        boolean done = reload.isDone();
        if (done && reload.done().isCompletedExceptionally()) {
            finish();
            return;
        }
        if (mc.getOverlay() != rendered) return;
        if (done && doneAt < 0) doneAt = Util.getMillis();
        float progress = done ? 1 : .24f + .76f * reload.getActualProgress();
        gui.flush();
        // Forge's early display changes the projection to physical framebuffer pixels, Y up.
        // A custom provider can also leave its own matrices behind after drawing.
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        var modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
        int w = gui.guiWidth();
        int h = gui.guiHeight();
        gui.pose().pushPose();
        try {
            RenderSystem.getModelViewMatrix().identity();
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, w, h, 0, -1000, 1000),
                    VertexSorting.ORTHOGRAPHIC_Z);
            RenderSystem.disableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            gui.pose().setIdentity();
            gui.setColor(1, 1, 1, 1);
            // Fade into the dark surround so a competing splash cannot bleed through at handoff.
            float alpha = done ? 1 - Math.min(1, Math.max(0, (Util.getMillis() - doneAt - 1500) / 500f)) : 1;
            gui.fill(0, 0, w, h, 0xff130f1a);
            float scale = Math.min(h / 270f, w / 360f);
            gui.pose().translate((w - 480 * scale) * .5f, (h - 270 * scale) * .5f, 0);
            gui.pose().scale(scale, scale, 1);
            scene.draw((x, y, u, v, sw, sh, opacity) -> {
                gui.setColor(1, 1, 1, alpha * opacity / 255f);
                gui.blit(ATLAS, x, y, (float) u, (float) v, sw, sh, 512, 512);
            }, progress, mc.options.languageCode.startsWith("zh_"));
        } finally {
            gui.setColor(1, 1, 1, 1);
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
    }
}
