package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.pipeline.DepthTestedLayer;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.VisualFxRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.LevelEvent;
import org.joml.Matrix4f;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The primary soul traces a tapered, flowing ribbon around its familiar. */
public final class FamiliarSoulAura {
    private static final ResourceLocation LAYER = ResourceLocation.tryBuild(AkaishiMod.MOD_ID, "familiar_soul_aura");
    private static final String CHANNEL = LAYER.toString();
    private static final Set<FamiliarEntity> HOSTS = new HashSet<>();
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(8192));

    // The fourteen DYES values from the familiar art palette. A missing soul has no identity colour.
    private static final Map<String, Integer> COLORS = Map.ofEntries(
            Map.entry("pride", 0x9a324a), Map.entry("envy", 0x419e56), Map.entry("wrath", 0xbe3526),
            Map.entry("sloth", 0x59527d), Map.entry("greed", 0xd6a42b), Map.entry("gluttony", 0x824b2a),
            Map.entry("lust", 0xab4988), Map.entry("humility", 0x616f81), Map.entry("charity", 0xe0bc66),
            Map.entry("diligence", 0x428e9d), Map.entry("temperance", 0x5caab6), Map.entry("chastity", 0xdce4ef),
            Map.entry("patience", 0x7a95b9), Map.entry("kindness", 0x63b771));

    // Radii and heights in blocks, measured from the feet of each species.
    private enum Orbit {
        WOLF(.47, .43), CAT(.38, .34), BAT(.43, .55),
        FROG(.48, .19), PARROT(.30, .31), DRAGON(.55, .32);

        final double radius;
        final double height;

        Orbit(double radius, double height) {
            this.radius = radius;
            this.height = height;
        }

        static Orbit forTemplate(FamiliarTemplateId template) {
            return switch (template) {
                case WOLF -> WOLF;
                case CAT -> CAT;
                case BAT -> BAT;
                case FROG -> FROG;
                case PARROT -> PARROT;
                case DRAGON -> DRAGON;
                case NONE -> null;
            };
        }
    }

    private FamiliarSoulAura() { }

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(FamiliarSoulAura::track);
        MinecraftForge.EVENT_BUS.addListener(FamiliarSoulAura::prune);
        MinecraftForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ClientLevel) clear();
        });
        if (Boolean.getBoolean("forbidden_hex.legacySoulAura")) {
            PostComposite.registerWorld(LAYER, () -> !HOSTS.isEmpty(), frame -> {
                if (frame.frustum() != null) draw(frame.level(), frame.poseStack().last().pose(),
                        frame.camera(), frame.frustum(), frame.partialTick(), frame.projection(), true);
            });
        } else {
            DepthTestedLayer.registerGeometry(LAYER, () -> !HOSTS.isEmpty(), ForbiddenVisualMaterials.FAMILIAR_SOUL,
                    ForbiddenVisualShaders.SOUL_THREAD, .18f, FamiliarSoulAura::needsDepth,
                    FamiliarSoulAura::drawNativeOrFallback, frame -> draw(frame, true));
        }
    }

    private static boolean needsDepth(VisualPipelineFrame frame) {
        if (!ForbiddenVisualConfig.SOFT_SOUL_RIBBONS.get() || frame.frustum() == null) return false;
        for (FamiliarEntity host : HOSTS) {
            if (!visible(host, frame.level()) || !frame.frustum().isVisible(host.getBoundingBox().inflate(.65))) continue;
            double distance = host.getPosition(frame.partialTick()).distanceToSqr(frame.camera().getPosition());
            if (distance <= 16 * 16 && ClientVisualBudget.detailScale(distance) >= .85f
                    && host.shouldRenderAtSqrDistance(distance) && Orbit.forTemplate(host.template()) != null
                    && color(host) >= 0) return true;
        }
        return false;
    }

    private static void draw(VisualPipelineFrame frame, boolean legacy) {
        if (frame.frustum() != null) draw(frame.level(), frame.poseStack().last().pose(),
                frame.camera(), frame.frustum(), frame.partialTick(), frame.projection(), legacy);
    }

    private static void drawNativeOrFallback(
            com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.PassContext<VisualPipelineFrame> pass,
            VisualPipelineFrame frame) {
        if (frame.frustum() == null) return;
        if (GeometryPass.supportsMaterial(ForbiddenVisualMaterials.FAMILIAR_SOUL)) {
            boolean drawn = GeometryPass.tryEffect(pass, ForbiddenVisualMaterials.FAMILIAR_SOUL,
                    EnergyGeometry.WHITE, Map.of(), false, out -> emit(frame, out));
            if (drawn) return;
        }
        draw(frame, false);
    }

    public static void clear() {
        HOSTS.clear();
        ClientVisualBudget.reportActive(CHANNEL, 0);
    }

    private static boolean visible(FamiliarEntity host, ClientLevel level) {
        var observer = Minecraft.getInstance().player;
        return observer != null && host.level() == level && host.isAlive() && !host.isRemoved()
                && !host.isInvisibleTo(observer);
    }

    private static int color(FamiliarEntity host) {
        return COLORS.getOrDefault(host.affinity().toLowerCase(Locale.ROOT), -1);
    }

    private static boolean eligible(FamiliarEntity host, ClientLevel level) {
        return visible(host, level) && host.template().isConfigured() && color(host) >= 0
                && ClientVisualBudget.detailScale(level, host.position()) > 0;
    }

    private static void track(LivingEvent.LivingTickEvent event) {
        if (event.getEntity() instanceof FamiliarEntity host && host.level() instanceof ClientLevel level
                && !HOSTS.contains(host) && eligible(host, level) && ClientVisualBudget.admitEffect(CHANNEL)) {
            HOSTS.add(host);
        }
    }

    private static void prune(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || HOSTS.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        HOSTS.removeIf(host -> !eligible(host, level));
        ClientVisualBudget.reportActive(CHANNEL, HOSTS.size());
    }

    private static void draw(ClientLevel level, Matrix4f view, Camera camera, Frustum frustum, float partial,
                             Matrix4f projection, boolean legacy) {
        RenderType type = null;
        boolean close = false;
        try {
            for (FamiliarEntity host : HOSTS) {
                if (!visible(host, level) || !frustum.isVisible(host.getBoundingBox().inflate(.65))) continue;
                Vec3 anchor = host.getPosition(partial).subtract(camera.getPosition());
                float detail = ClientVisualBudget.detailScale(anchor.lengthSqr());
                if (detail <= 0 || !host.shouldRenderAtSqrDistance(anchor.lengthSqr())) continue;
                Orbit orbit = Orbit.forTemplate(host.template());
                int rgb = color(host);
                if (orbit == null || rgb < 0) continue;
                double phase = (host.tickCount + (double) partial) * .044
                        + (host.getUUID().hashCode() & 255) * (Math.PI / 128);
                Matrix4f model = new Matrix4f(view).translate((float) anchor.x, (float) anchor.y, (float) anchor.z);
                if (type == null) type = VisualFxRenderer.material(ForbiddenVisualMaterials.FAMILIAR_SOUL, EnergyGeometry.WHITE);
                close |= detail >= .85f && anchor.lengthSqr() <= 16 * 16;
                ribbon(BUFFERS.getBuffer(type), model, orbit, phase, rgb, Math.round(32 * detail));
                PostComposite.sample("soul-ribbon", Math.round(32 * detail) * 4);
            }
        } finally {
            if (legacy && close && ForbiddenVisualConfig.SOFT_SOUL_RIBBONS.get()) {
                SoftIntersection.flush(ForbiddenVisualMaterials.FAMILIAR_SOUL, ForbiddenVisualShaders.SOUL_THREAD,
                        projection, .18f, BUFFERS::endBatch);
            } else if (type != null) BUFFERS.endBatch();
        }
    }

    private static void emit(VisualPipelineFrame frame, EnergyGeometry.Sink out) {
        for (FamiliarEntity host : HOSTS) {
            if (!visible(host, frame.level()) || !frame.frustum().isVisible(host.getBoundingBox().inflate(.65))) continue;
            Vec3 anchor = host.getPosition(frame.partialTick()).subtract(frame.camera().getPosition());
            float detail = ClientVisualBudget.detailScale(anchor.lengthSqr());
            if (detail <= 0 || !host.shouldRenderAtSqrDistance(anchor.lengthSqr())) continue;
            Orbit orbit = Orbit.forTemplate(host.template());
            int rgb = color(host);
            if (orbit == null || rgb < 0) continue;
            double phase = (host.tickCount + (double) frame.partialTick()) * .044
                    + (host.getUUID().hashCode() & 255) * (Math.PI / 128);
            Matrix4f model = new Matrix4f(frame.poseStack().last().pose()).translate((float) anchor.x, (float) anchor.y, (float) anchor.z);
            ribbon(out, model, orbit, phase, rgb, Math.round(32 * detail));
            PostComposite.sample("soul-ribbon", Math.round(32 * detail) * 4);
        }
    }

    private static void ribbon(EnergyGeometry.Sink out, Matrix4f model, Orbit orbit, double phase, int rgb, int segments) {
        PathRibbon.emit(out, model, segments, 1, 1, t -> section(orbit, phase, rgb, t));
    }

    private static void ribbon(VertexConsumer out, Matrix4f model, Orbit orbit, double phase, int rgb, int segments) {
        PathRibbon.emit(out, model, segments, 1, 1, t -> section(orbit, phase, rgb, t));
    }

    private static PathRibbon.Section section(Orbit orbit, double phase, int rgb, double t) {
            // Leave a gap between the two tips. The back half rises while the front half dips.
            double angle = phase + t * Math.PI * 1.78;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double taper = Math.sin(Math.PI * t);
            double radius = orbit.radius * (1 + .055 * Math.sin(2 * angle - phase));
            double height = orbit.height + orbit.radius * (.21 * Math.sin(angle - phase * .35)
                    + .10 * (t - .5));
            // Radial and vertical width keep the band readable in profile and from overhead.
            double halfWidth = orbit.radius * .117 * taper;
            Vec3 center = new Vec3(radius * cos, height, radius * sin);
            Vec3 side = new Vec3(halfWidth * .56 * cos, halfWidth, halfWidth * .56 * sin);
            float alpha = (float) Math.min(1, taper * 3) * .92f;
            return new PathRibbon.Section(new PathRibbon.Edge(center.subtract(side), rgb, alpha),
                    new PathRibbon.Edge(center.add(side), rgb, alpha));
    }

}
