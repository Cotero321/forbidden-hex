package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.forbidden.visual.api.timeline.FxCurve;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Draw only the portion already travelled. The ritual job owns the clock, item and lifetime. */
final class RitualOfferingFlight {
    static final int TICKS = 20;

    private static final FxCurve TRAVEL = FxCurve.of(
            new FxCurve.Key(0, 0, FxCurve.Ease.IN), new FxCurve.Key(TICKS, 1));
    private static final FxCurve TAIL = FxCurve.of(new FxCurve.Key(0, 0), new FxCurve.Key(5, 1),
            new FxCurve.Key(TICKS - 2, 1), new FxCurve.Key(TICKS, 0));

    private RitualOfferingFlight() { }

    static Vec3 point(Vec3 from, Vec3 to, float age) {
        double t = TRAVEL.value(age);
        return from.lerp(to, t).add(0d, 1.2d * t * (1d - t), 0d);
    }

    static void draw(ClientLevel level, MultiBufferSource.BufferSource buffers, PoseStack pose, Vec3 camera,
                     ItemStack item, Vec3 from, Vec3 to, float age, boolean accent) {
        draw(level, buffers, pose, camera, item, from, to, age, accent, 1f, null);
    }

    static void draw(ClientLevel level, MultiBufferSource.BufferSource buffers, PoseStack pose, Vec3 camera,
                     ItemStack item, Vec3 from, Vec3 to, float age, boolean accent, float scaleMultiplier) {
        draw(level, buffers, pose, camera, item, from, to, age, accent, scaleMultiplier, null);
    }

    static void draw(ClientLevel level, MultiBufferSource.BufferSource buffers, PoseStack pose, Vec3 camera,
                     ItemStack item, Vec3 from, Vec3 to, float age, boolean accent, VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        draw(level, buffers, pose, camera, item, from, to, age, accent, 1f, pass);
    }

    private static void draw(ClientLevel level, MultiBufferSource.BufferSource buffers, PoseStack pose, Vec3 camera,
                     ItemStack item, Vec3 from, Vec3 to, float age, boolean accent, float scaleMultiplier,
                     VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        if (age < 0 || age >= TICKS || item.isEmpty()) return;
        float scale = (.45f - .33f * TRAVEL.value(age)) * scaleMultiplier;
        Vec3 at = point(from, to, age);
        Vec3 offset = at.subtract(camera);
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(at));
        boolean composite = PostComposite.inScope();
        boolean depthWrite = composite && GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        pose.pushPose();
        try {
            pose.translate(offset.x, offset.y, offset.z);
            if (accent && age > 1f && ClientVisualBudget.detailScale(level, at) > .5f) {
                tail(buffers, pose, offset, at, from, to, age, scaleMultiplier, pass);
            }
            // Preserve scene depth in PostComposite; vanilla item RenderTypes otherwise re-enable glDepthMask(true).
            if (composite) RenderSystem.depthMask(false);
            pose.mulPose(Axis.YP.rotationDegrees(age * 18f));
            pose.scale(scale, scale, scale);
            MultiBufferSource itemBuffers = composite
                    ? layer -> buffers.getBuffer(VisualRenderTypes.compositedEntity(layer))
                    : buffers;
            Minecraft.getInstance().getItemRenderer().renderStatic(item, ItemDisplayContext.FIXED, light,
                    OverlayTexture.NO_OVERLAY, pose, itemBuffers, level, 0);
            PostComposite.sample("absorb-item", 0);
        } finally {
            pose.popPose();
            try {
                if (composite) RenderSystem.depthMask(false);
                buffers.endBatch();
            } finally {
                if (composite) RenderSystem.depthMask(depthWrite);
            }
        }
    }

    private static void tail(MultiBufferSource.BufferSource buffers, PoseStack pose, Vec3 offset,
                             Vec3 at, Vec3 from, Vec3 to, float age, float scaleMultiplier,
                             VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        var id = ForbiddenVisualMaterials.OFFERING_TRACE;
        var material = VisualMaterials.get(id);
        if (!ClientVisualShaders.available(material.shader())) return;
        float duration = Math.min(age, 3.5f);
        Vec3 span = point(from, to, age - duration).subtract(at);
        Vec3 axis = span.cross(offset);
        if (axis.lengthSqr() < 1e-8 || span.lengthSqr() < .0025) return;
        Vec3 side = axis.normalize();
        float strength = TAIL.value(age);
        java.util.function.DoubleFunction<PathRibbon.Section> path = u -> {
            float fraction = (float) u;
            Vec3 center = point(from, to, age - duration * fraction).subtract(at);
            Vec3 width = side.scale(.026 * scaleMultiplier * (1d - .92 * u));
            int rgb = VisualMath.mixRgb(0xFFE2C0, 0x9B7CEB, FxEnvelope.smooth(fraction * 1.6f));
            float alpha = strength * .72f * (1f - FxEnvelope.smooth(fraction));
            return new PathRibbon.Section(new PathRibbon.Edge(center.subtract(width), rgb, alpha),
                    new PathRibbon.Edge(center.add(width), rgb, alpha));
        };
        boolean submitted = pass != null && GeometryPass.tryEffect(pass, id, EnergyGeometry.WHITE, java.util.Map.of(), false,
                out -> PathRibbon.emit((com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink) out,
                        pose.last().pose(), 6, 1, 1, path));
        if (!submitted) {
            var vertices = buffers.getBuffer(VisualRenderTypes.material(id, EnergyGeometry.WHITE));
            PathRibbon.emit(vertices, pose.last().pose(), 6, 1, 1, path);
            buffers.endBatch();
        }
        PostComposite.sample("absorb-tail", 24);
    }
}
