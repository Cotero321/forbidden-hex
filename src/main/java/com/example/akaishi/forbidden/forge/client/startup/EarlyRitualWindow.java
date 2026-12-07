package com.example.akaishi.forbidden.forge.client.startup;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.earlydisplay.ColourScheme;
import net.minecraftforge.fml.earlydisplay.DisplayWindow;
import net.minecraftforge.fml.earlydisplay.EarlyFramebuffer;
import net.minecraftforge.fml.earlydisplay.ElementShader;
import net.minecraftforge.fml.earlydisplay.QuadHelper;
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
    private static EarlyRitualWindow active;
    private final RitualScene scene = new RitualScene();
    private final boolean chinese;
    private final int[] pixels;
    private int texture;
    private SimpleBufferBuilder buffer;

    public static RitualScene sceneOrNew() {
        return active == null ? new RitualScene() : active.scene;
    }

    private EarlyRitualWindow() throws IOException {
        try (InputStream in = EarlyRitualWindow.class.getResourceAsStream(ATLAS)) {
            if (in == null) throw new IOException("Missing " + ATLAS);
            var image = ImageIO.read(in);
            if (image == null || image.getWidth() != 512 || image.getHeight() != 512)
                throw new IOException("Expected a 512 x 512 startup atlas");
            pixels = image.getRGB(0, 0, 512, 512, null, 0, 512);
        }
        var options = FMLPaths.GAMEDIR.get().resolve("options.txt");
        boolean zh = false;
        if (Files.isRegularFile(options)) {
            try (var lines = Files.lines(options)) {
                zh = lines.anyMatch(line -> line.startsWith("lang:zh_"));
            } catch (IOException e) {
                LOGGER.debug("Could not read startup language", e);
            }
        }
        chinese = zh;
    }

    /** Forge 47 has no public element registration hook. Install on its own render scheduler,
     * after initRender and before Main continues into window handoff. */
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
                // The framebuffer clears the letterbox *outside* the scene using its own context.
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
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError e) {
            LOGGER.warn("Could not attach the startup scene to the early window", e);
        }
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private RenderElement createElement() throws ReflectiveOperationException {
        // Both callback interfaces in the public RenderElement constructor are package-private in 47.4.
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
            float sx = context.scaledWidth() / 480f;
            float sy = context.scaledHeight() / 270f;
            scene.draw((x, y, u, v, w, h, alpha) -> QuadHelper.loadQuad(batch,
                    x * sx, (x + w) * sx, y * sy, (y + h) * sy, u / 512f, (u + w) / 512f,
                    v / 512f, (v + h) / 512f, (alpha << 24) | 0xffffff), progress(), chinese);
            batch.draw();
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GL13.glActiveTexture(previousUnit);
        }
    }

    private void upload() {
        ByteBuffer rgba = MemoryUtil.memAlloc(pixels.length * 4);
        try {
            for (int argb : pixels)
                rgba.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >> 24));
            rgba.flip();
            texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 512, 512, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba);
        } finally {
            MemoryUtil.memFree(rgba);
        }
    }

    private static float progress() {
        float value = 0;
        for (var meter : StartupNotificationManager.getCurrentProgress()) {
            if (meter.steps() <= 0) continue;
            float p = Math.max(0, Math.min(1, meter.progress()));
            float phase = switch (meter.name()) {
                case "Mod Gather" -> .24f * p;
                case "Minecraft Progress" -> .24f + .76f * p;
                default -> 0;
            };
            value = Math.max(value, phase);
        }
        return value;
    }

    public static void close() {
        if (active == null) return;
        if (active.texture != 0) GL11.glDeleteTextures(active.texture);
        if (active.buffer != null) active.buffer.close();
        active = null;
    }
}
