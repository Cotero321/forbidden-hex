package com.example.akaishi.forbidden.forge.client.projection;

import com.example.akaishi.forbidden.projection.ProjectionSpecimen;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.EntityPreviewRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import software.bernie.geckolib.animatable.GeoEntity;

import javax.annotation.Nullable;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Draws display-only specimens: a translucent copy of the entity's registered renderer standing on a thin ring,
 * with an optional caption. Specimens are created locally and never join the level's entity list.
 */
public final class SpecimenRenderer {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int TINT = 0xDCE0F5FF;
    private static final PreviewBuffers BUFFERS = new PreviewBuffers();

    private SpecimenRenderer() {
    }

    /** Builds the display entity; NBT is merged over its defaults like {@code /data merge}. */
    @Nullable
    public static Entity create(ClientLevel level, ProjectionSpecimen specimen) {
        Entity entity = specimen.type().create(level);
        if (entity == null) return null;
        if (!specimen.nbt().isEmpty()) {
            CompoundTag merged = entity.saveWithoutId(new CompoundTag());
            merged.merge(specimen.nbt());
            try {
                entity.load(merged);
            } catch (RuntimeException exception) {
                LOGGER.warn("Ignoring unreadable specimen data for {}: {}", specimen.type(), exception.toString());
            }
        }
        entity.moveTo(0, 0, 0, 0, 0);
        if (specimen.pose() != null) entity.setPose(specimen.pose());
        if (specimen.animation() != null && entity instanceof GeoEntity geo) {
            int split = specimen.animation().indexOf('/');
            if (split > 0) geo.triggerAnim(specimen.animation().substring(0, split), specimen.animation().substring(split + 1));
        }
        return entity;
    }

    /** Advances idle animation; walking specimens also swing their limbs. */
    public static void animate(Entity entity, ProjectionSpecimen specimen, long age) {
        entity.tickCount = (int) Math.min(age, Integer.MAX_VALUE);
        if (specimen.walking() && entity instanceof LivingEntity living) living.walkAnimation.update(0.55f, 0.4f);
    }

    /** World specimen with its feet at {@code feet}. */
    public static void drawAt(PoseStack poses, Vec3 camera, Vec3 feet, float yaw, float scale, Entity entity,
                              @Nullable Component caption, float partialTick,
                              VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        face(entity, yaw);
        poses.pushPose();
        try {
            poses.translate(feet.x - camera.x, feet.y - camera.y, feet.z - camera.z);
            poses.scale(scale, scale, scale);
            ring(poses, Math.max(0.35f, entity.getBbWidth() * 0.75f), pass);
            EntityPreviewRenderer.render(entity, new EntityPreviewRenderer.Context(
                    poses, BUFFERS, partialTick, LightTexture.FULL_BRIGHT, TINT));
            if (caption != null) {
                poses.translate(0, entity.getBbHeight() + 0.35, 0);
                poses.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
                poses.scale(-0.025f, -0.025f, 0.025f);
                caption(Minecraft.getInstance().font, poses, caption, 0, 0xFFE0F5FF);
            }
        } finally {
            poses.popPose();
            flush();
        }
    }

    /** Entity and ring at the pose origin; the caller places and orients the pose and calls {@link #flush}. */
    public static void drawEntity(PoseStack poses, Entity entity, float partialTick, float ringRadius,
                                  VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        ring(poses, ringRadius, pass);
        EntityPreviewRenderer.render(entity, new EntityPreviewRenderer.Context(
                poses, BUFFERS, partialTick, LightTexture.FULL_BRIGHT, TINT));
    }

    public static void face(Entity entity, float yaw) {
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        if (entity instanceof LivingEntity living) {
            living.yBodyRot = living.yBodyRotO = yaw;
            living.yHeadRot = living.yHeadRotO = yaw;
        }
    }

    private static void ring(PoseStack poses, float radius,
                             @Nullable VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        if (pass == null) return;
        poses.pushPose();
        try {
            poses.mulPose(Axis.XN.rotationDegrees(90));
            GeometryPass.tryEffect(pass, VisualMaterials.EMISSIVE, EnergyGeometry.WHITE, Map.of(), false, out ->
                    EnergyGeometry.ringBand(out, poses.last().pose(), radius, radius + 0.02f, 48, 0, 360,
                            0.62f, 0.75f, 0.45f, 0.82f, 1f));
        } finally {
            poses.popPose();
        }
    }

    /** Centered caption lines in the current pose; returns the y below the last line. */
    public static int caption(Font font, PoseStack poses, @Nullable Component text, int y, int color) {
        if (text == null) return y;
        for (FormattedCharSequence line : font.split(text, 124)) {
            font.drawInBatch(line, -font.width(line) * 0.5f, y, color, false, poses.last().pose(),
                    BUFFERS, Font.DisplayMode.NORMAL, 0x900C1420, LightTexture.FULL_BRIGHT);
            y += font.lineHeight + 1;
        }
        return y;
    }

    public static MultiBufferSource buffers() {
        return BUFFERS;
    }

    public static void flush() {
        BUFFERS.endBatch();
    }

    /** A foil item can write to both its material and its glint in the same vertex call. */
    private static final class PreviewBuffers implements MultiBufferSource {
        private static final Set<RenderType> GLINTS = Set.of(RenderType.glint(), RenderType.glintDirect(),
                RenderType.glintTranslucent(), RenderType.entityGlint(), RenderType.entityGlintDirect(),
                RenderType.armorGlint(), RenderType.armorEntityGlint());
        private final BufferSource models = MultiBufferSource.immediate(new BufferBuilder(16384));
        private final BufferSource glint = MultiBufferSource.immediate(new BufferBuilder(1024));
        private final Map<RenderType, RenderType> colorLayers = new IdentityHashMap<>();

        @Override
        public VertexConsumer getBuffer(RenderType layer) {
            RenderType target = PostComposite.inScope() ? colorLayers.computeIfAbsent(layer, ColorLayer::new) : layer;
            return (GLINTS.contains(layer) ? glint : models).getBuffer(target);
        }

        void endBatch() {
            try {
                models.endBatch();
                glint.endBatch();
            } finally {
                // Animated material renderers can request a new layer on every frame.
                colorLayers.clear();
            }
        }
    }

    /** Keep the registered renderer's shader and texture while preserving the composited world's depth. */
    private static final class ColorLayer extends RenderType {
        ColorLayer(RenderType layer) {
            super("forbidden_hex_projection_specimen", layer.format(), layer.mode(), layer.bufferSize(), false,
                    layer.mode() == VertexFormat.Mode.QUADS, () -> {
                        layer.setupRenderState();
                        COLOR_WRITE.setupRenderState();
                        // The base model did not write depth; the foil must also test against the scene.
                        if (PreviewBuffers.GLINTS.contains(layer)) LEQUAL_DEPTH_TEST.setupRenderState();
                    }, () -> {
                        COLOR_WRITE.clearRenderState();
                        layer.clearRenderState();
                    });
        }
    }
}
