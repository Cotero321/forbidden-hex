package com.example.akaishi.forbidden.forge.client.startup;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.earlydisplay.ColourScheme;
import net.minecraftforge.fml.earlydisplay.DisplayWindow;
import net.minecraftforge.fml.earlydisplay.EarlyFramebuffer;
import net.minecraftforge.fml.earlydisplay.ElementShader;
import net.minecraftforge.fml.earlydisplay.RenderElement;
import net.minecraftforge.fml.earlydisplay.SimpleBufferBuilder;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.ImmediateWindowHandler;
import net.minecraftforge.fml.loading.progress.StartupNotificationManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;

public final class EarlyRitualWindow {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ATLAS = "/assets/forbidden_hex/textures/gui/startup/ritual.png";
    private static final int ATLAS_WIDTH = 512;
    private static final int ATLAS_HEIGHT = 1024;
    private static final float WHITE_U = 508.5f / ATLAS_WIDTH;
    private static final float WHITE_V = 4.5f / ATLAS_HEIGHT;

    private static volatile EarlyRitualWindow active;
    private final RitualScene scene = new RitualScene();
    private final boolean chinese;
    private int[] pixels;
    private int texture;
    private SimpleBufferBuilder buffer;

    public static RitualScene sceneOrNew() {
        return active == null ? new RitualScene() : active.scene;
    }

    private EarlyRitualWindow() throws IOException {
        try (InputStream input = EarlyRitualWindow.class.getResourceAsStream(ATLAS)) {
            if (input == null) throw new IOException("Missing " + ATLAS);
            var image = ImageIO.read(input);
            if (image == null || image.getWidth() != ATLAS_WIDTH || image.getHeight() != ATLAS_HEIGHT) {
                throw new IOException("Expected a " + ATLAS_WIDTH + " x " + ATLAS_HEIGHT + " startup atlas");
            }
            pixels = image.getRGB(0, 0, ATLAS_WIDTH, ATLAS_HEIGHT, null, 0, ATLAS_WIDTH);
        }
        var options = FMLPaths.GAMEDIR.get().resolve("options.txt");
        boolean zh = false;
        if (Files.isRegularFile(options)) {
            try (var lines = Files.lines(options)) {
                zh = lines.anyMatch(line -> line.startsWith("lang:zh_"));
            } catch (IOException error) {
                LOGGER.debug("Could not read startup language", error);
            }
        }
        chinese = zh;
    }

    public static void install() {
        try {
            Object provider = field(ImmediateWindowHandler.class, "provider").get(null);
            if (!(provider instanceof DisplayWindow window)) return;
            var scheduler = (ScheduledExecutorService) field(DisplayWindow.class, "renderScheduler").get(window);
            Field elements = field(DisplayWindow.class, "elements");
            var ritual = new EarlyRitualWindow();
            var element = ritual.createElement();
            scheduler.submit(() -> {
                @SuppressWarnings("unchecked")
                var list = (List<RenderElement>) elements.get(window);
                var old = window.context();
                var dark = new RenderElement.DisplayContext(old.width(), old.height(), old.scale(),
                        old.elementShader(), ColourScheme.BLACK, old.performance());
                var framebuffer = field(DisplayWindow.class, "framebuffer").get(window);
                field(EarlyFramebuffer.class, "context").set(framebuffer, dark);
                field(DisplayWindow.class, "context").set(window, dark);
                list.add(element);
                return null;
            }).get();
            active = ritual;
            LOGGER.info("Forbidden Hex startup scene attached to the Forge window");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError error) {
            LOGGER.warn("Could not attach the startup scene to the early window", error);
        }
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field declared = owner.getDeclaredField(name);
        declared.setAccessible(true);
        return declared;
    }

    private RenderElement createElement() throws ReflectiveOperationException {
        Class<?> initializer = Class.forName(RenderElement.class.getName() + "$Initializer");
        Class<?> renderer = Class.forName(RenderElement.class.getName() + "$Renderer");
        Object draw = Proxy.newProxyInstance(renderer.getClassLoader(), new Class<?>[]{renderer},
                (self, method, args) -> {
                    render((SimpleBufferBuilder) args[0], (RenderElement.DisplayContext) args[1]);
                    return null;
                });
        Object init = Proxy.newProxyInstance(initializer.getClassLoader(), new Class<?>[]{initializer},
                (self, method, args) -> draw);
        return RenderElement.class.getConstructor(initializer).newInstance(init);
    }

    private void render(SimpleBufferBuilder batch, RenderElement.DisplayContext context) {
        if (active != this) return;
        buffer = batch;
        int previousUnit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            if (texture == 0) upload();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            context.elementShader().updateTextureUniform(0);
            context.elementShader().updateRenderTypeUniform(ElementShader.RenderType.TEXTURE);
            batch.begin(SimpleBufferBuilder.Format.POS_TEX_COLOR, SimpleBufferBuilder.Mode.QUADS);

            float viewportWidth = context.scaledWidth();
            float viewportHeight = context.scaledHeight();
            float scale = Math.min(viewportWidth / 480.0f, viewportHeight / 270.0f);
            float originX = (viewportWidth - 480.0f * scale) * 0.5f;
            float originY = (viewportHeight - 270.0f * scale) * 0.5f;

            emitQuad(batch, 0.0f, viewportWidth, 0.0f, viewportHeight,
                    WHITE_U, WHITE_U, WHITE_V, WHITE_V, 0, 0, 0, 255);

            RitualScene.Canvas canvas = new RitualScene.Canvas() {
                @Override
                public void blit(int destX, int destY, int texU, int texV, int width, int height, int alpha) {
                    emitQuad(batch,
                            originX + destX * scale, originX + (destX + width) * scale,
                            originY + destY * scale, originY + (destY + height) * scale,
                            texU / (float) ATLAS_WIDTH, (texU + width) / (float) ATLAS_WIDTH,
                            texV / (float) ATLAS_HEIGHT, (texV + height) / (float) ATLAS_HEIGHT,
                            255, 255, 255, alpha);
                }

                @Override
                public void fill(int destX, int destY, int width, int height, int rgb, int alpha) {
                    emitQuad(batch,
                            originX + destX * scale, originX + (destX + width) * scale,
                            originY + destY * scale, originY + (destY + height) * scale,
                            WHITE_U, WHITE_U, WHITE_V, WHITE_V,
                            (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, alpha);
                }
            };

            scene.draw(canvas, progress(), chinese, false);
            batch.draw();
        } catch (Throwable failure) {
            LOGGER.warn("Forbidden Hex startup scene failed; falling back to Forge display", failure);
            close();
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GL13.glActiveTexture(previousUnit);
        }
    }

    private static void emitQuad(SimpleBufferBuilder batch, float x0, float x1, float y0, float y1,
                                 float u0, float u1, float v0, float v1,
                                 int red, int green, int blue, int alpha) {
        byte redByte = (byte) red;
        byte greenByte = (byte) green;
        byte blueByte = (byte) blue;
        byte alphaByte = (byte) alpha;
        batch.pos(x0, y0).tex(u0, v0).colour(redByte, greenByte, blueByte, alphaByte).endVertex();
        batch.pos(x1, y0).tex(u1, v0).colour(redByte, greenByte, blueByte, alphaByte).endVertex();
        batch.pos(x0, y1).tex(u0, v1).colour(redByte, greenByte, blueByte, alphaByte).endVertex();
        batch.pos(x1, y1).tex(u1, v1).colour(redByte, greenByte, blueByte, alphaByte).endVertex();
    }

    private void upload() {
        int[] source = pixels;
        if (source == null) return;
        ByteBuffer rgba = MemoryUtil.memAlloc(source.length * 4);
        try {
            for (int argb : source) {
                rgba.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >> 24));
            }
            rgba.flip();
            texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, ATLAS_WIDTH, ATLAS_HEIGHT,
                    0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba);
            pixels = null;
        } finally {
            MemoryUtil.memFree(rgba);
        }
    }

    private static float progress() {
        float value = 0.0f;
        for (var meter : StartupNotificationManager.getCurrentProgress()) {
            if (meter.steps() <= 0) continue;
            float clamped = Math.max(0.0f, Math.min(1.0f, meter.progress()));
            float phase = switch (meter.name()) {
                case "Mod Gather" -> 0.24f * clamped;
                case "Minecraft Progress" -> 0.24f + 0.76f * clamped;
                default -> 0.0f;
            };
            value = Math.max(value, phase);
        }
        return value;
    }

    public static void close() {
        EarlyRitualWindow current = active;
        if (current == null) return;
        active = null;
        if (current.texture != 0) GL11.glDeleteTextures(current.texture);
        current.texture = 0;
        if (current.buffer != null) current.buffer.close();
        current.buffer = null;
        current.pixels = null;
    }
}