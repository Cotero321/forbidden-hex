package com.example.akaishi.forbidden.visual.api.client.post;

import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Optional optics for one world view. Submit from a world callback before drawing lit materials.
 * The existing AFTER_LEVEL lens owner consumes the view once. Never advances the effect clock.
 */
@Mod.EventBusSubscriber(modid = VisualLibrary.NAMESPACE, value = Dist.CLIENT)
public final class SceneOptics {
    private static final Matrix4f DARK = new Matrix4f().zero();
    private static Batch current;

    private SceneOptics() { }

    /** World position and radius in blocks, age in ticks, RGB24, then independent unit envelopes. */
    public record Field(Vec3 position, float radius, float age, int rgb,
                        float light, float glow, float volume, float bend, float blur, float dispersion) { }

    public static void submit(PostCompositeLayer.Frame frame, Field field) {
        var settings = VisualLibrary.settings();
        if (field == null || !settings.postEffects() || !GravitySceneLensRenderer.allowed()
                || frame.level() != Minecraft.getInstance().level) return;
        float scale = unit((float) settings.postStrength());
        if (scale == 0) return;
        if (current == null || !current.matches(frame.camera(), frame.level())) {
            current = new Batch(frame.level(), frame.camera(), frame.poseStack().last().pose(), frame.projection());
        }
        current.add(field, scale, settings.gravitySceneLens());
    }

    /** Called at shader bind time. Always clear unused slots, even after a world or material switch. */
    public static void applyLights(ShaderInstance shader) {
        var positions = shader.getUniform("forbidden_hex_LightPosition");
        var colors = shader.getUniform("forbidden_hex_LightColor");
        if (positions == null || colors == null) return;
        Batch batch = current;
        if (batch != null && batch.level == Minecraft.getInstance().level && batch.count > 0
                && batch.projection.equals(RenderSystem.getProjectionMatrix(), 1e-5f)) {
            batch.pack();
            positions.set(batch.positions);
            colors.set(batch.colors);
        } else {
            positions.set(DARK);
            colors.set(DARK);
        }
    }

    public static boolean pending() { return current != null && current.count > 0; }

    // A second view or an interrupted render must never inherit the previous view's lights.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beginView(RenderLevelStageEvent frame) {
        if (frame.getStage() != RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) return;
        if (com.example.akaishi.forbidden.visual.api.client.render.PostComposite.deferred()
                && com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility.shadowPass()) return;
        current = null;
    }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) {
        GravitySceneLensRenderer.requestRelease();
    }

    static void capture(RenderLevelStageEvent frame) {
        var level = Minecraft.getInstance().level;
        if (level != null && (current == null || !current.matches(frame.getCamera(), level))) {
            current = new Batch(level, frame.getCamera(), frame.getPoseStack().last().pose(), frame.getProjectionMatrix());
        }
    }

    static Batch take() {
        Batch batch = current;
        current = null;
        return batch;
    }

    private static float unit(float value) {
        return Float.isFinite(value) ? Math.max(0, Math.min(1, value)) : 0;
    }

    /** Four columns fit Minecraft's matrix uniforms without custom uniform array upload code. */
    static final class Batch {
        private static final int LIMIT = 4;
        private static final float MAX_RADIUS_PX = 767;
        private final ClientLevel level;
        private final Camera camera;
        private final Vec3 eye;
        private final Matrix4f view, projection;
        private final Slot[] slots = new Slot[LIMIT];
        final int width, height, depth;
        final Matrix4f inverse;
        final Matrix4f positions = new Matrix4f().zero(), colors = new Matrix4f().zero();
        final Matrix4f screens = new Matrix4f().zero(), optics = new Matrix4f().zero(), scatter = new Matrix4f().zero();
        int count, left, bottom, right, top;
        private boolean dirty;

        private record Slot(double distance, Vector4f center, Vector4f color, Vector4f screen,
                            Vector4f optics, Vector4f scatter) { }

        Batch(ClientLevel level, Camera camera, Matrix4f view, Matrix4f projection) {
            this.level = level;
            this.camera = camera;
            eye = camera.getPosition();
            this.view = new Matrix4f(view);
            this.projection = new Matrix4f(projection);
            inverse = new Matrix4f(projection).invert();
            RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
            width = main.width;
            height = main.height;
            depth = main.getDepthTextureId();
        }

        boolean matches(Camera camera, ClientLevel level) {
            var main = Minecraft.getInstance().getMainRenderTarget();
            return this.camera == camera && this.level == level && eye.equals(camera.getPosition())
                    && width == main.width && height == main.height && depth == main.getDepthTextureId();
        }

        void add(Field f, float scale, boolean lenses) {
            if (f.position == null || !Float.isFinite(f.radius) || !(f.radius > .01f) || !Float.isFinite(f.age)
                    || width <= 0 || height <= 0 || !inverse.isFinite() || !view.isFinite()) return;
            float light = unit(f.light) * scale, volume = unit(f.volume) * scale;
            float glow = unit((float) (unit(f.glow) * scale * VisualLibrary.settings().glowStrength()));
            float bend = lenses ? unit(f.bend) * scale : 0;
            float blur = unit(f.blur) * scale, dispersion = unit(f.dispersion) * scale;
            if (light + glow + volume + bend + blur + dispersion <= .001f) return;

            Vec3 relative = f.position.subtract(eye);
            double distance = relative.lengthSqr();
            if (!Double.isFinite(distance) || count == LIMIT && distance >= slots[LIMIT - 1].distance) return;
            Vector4f center = view.transform(new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1));
            Vector4f clip = projection.transform(new Vector4f(center));
            if (!clip.isFinite() || clip.w <= .0001f || clip.z < -clip.w || clip.z >= clip.w) return;
            float x = (.5f + .5f * clip.x / clip.w) * width;
            float y = (.5f + .5f * clip.y / clip.w) * height;
            // Length in window pixels keeps circular lenses circular through roll and aspect changes.
            Vector4f edge = projection.transform(new Vector4f(center).add(f.radius, 0, 0, 0));
            if (edge.w <= .0001f) return;
            float radius = (float) Math.hypot((.5f + .5f * edge.x / edge.w) * width - x,
                    (.5f + .5f * edge.y / edge.w) * height - y);
            if (!Float.isFinite(radius) || radius < 1) return;
            radius = Math.min(radius, MAX_RADIUS_PX);
            if (x + radius <= 0 || y + radius <= 0 || x - radius >= width || y - radius >= height) return;
            Vector4f color = new Vector4f((f.rgb >> 16 & 255) / 255f, (f.rgb >> 8 & 255) / 255f,
                    (f.rgb & 255) / 255f, light);
            center.w = f.radius;
            Slot slot = new Slot(distance, center, color, new Vector4f(x, y, radius, f.age),
                    new Vector4f(bend, blur, dispersion, glow), new Vector4f(volume, 0, 0, 0));
            int index = Math.min(count, LIMIT - 1);
            while (index > 0 && slots[index - 1].distance > distance) {
                slots[index] = slots[index - 1];
                index--;
            }
            slots[index] = slot;
            count = Math.min(LIMIT, count + 1);
            dirty = true;
        }

        boolean hasGlow() {
            for (int i = 0; i < count; i++) {
                if (slots[i].optics.w > .001f) return true;
            }
            return false;
        }

        void pack() {
            if (!dirty) return;
            left = width;
            bottom = height;
            right = top = 0;
            for (int i = 0; i < count; i++) {
                Slot slot = slots[i];
                positions.setColumn(i, slot.center);
                colors.setColumn(i, slot.color);
                optics.setColumn(i, slot.optics);
                scatter.setColumn(i, slot.scatter);
                Vector4f s = slot.screen;
                screens.setColumn(i, s);
                left = Math.min(left, Math.max(0, (int) (s.x - s.z)));
                bottom = Math.min(bottom, Math.max(0, (int) (s.y - s.z)));
                right = Math.max(right, Math.min(width, (int) Math.ceil(s.x + s.z)));
                top = Math.max(top, Math.min(height, (int) Math.ceil(s.y + s.z)));
            }
            dirty = false;
        }
    }
}
