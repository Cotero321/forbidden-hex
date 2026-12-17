package com.example.akaishi.forbidden.visual.api.client.pipeline;

import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;

import java.util.Objects;

/**
 * Immutable view of one Forbidden Hex visual-pipeline invocation.
 *
 * <p>The Minecraft framebuffer and matrices are supplied by the host adapter. Passes should not
 * retain this frame or its camera beyond the callback.</p>
 */
public final class VisualPipelineFrame {
    public enum RenderMoment {
        /** The ordinary world path, after its translucent and particle submissions. */
        AFTER_WORLD,
        /** The shader-pack path, after the host has completed its scene composite. */
        AFTER_SHADER_COMPOSITE
    }

    /** Host-owned target metadata. The pipeline may sample color only after validating its attachment. */
    public record HostOutput(int framebuffer, int colorTexture, int depthTexture, int width, int height) {
        public HostOutput {
            if (width < 0 || height < 0) throw new IllegalArgumentException("Negative host target dimensions");
        }
    }

    private final ClientLevel level;
    private final Camera camera;
    private final PoseStack poseStack;
    private final Matrix4f projection;
    private final float partialTick;
    private final Frustum frustum;
    private final RenderMoment renderMoment;
    private final HostOutput output;

    private VisualPipelineFrame(PostCompositeLayer.Frame hostFrame, RenderMoment renderMoment, RenderTarget target) {
        Objects.requireNonNull(hostFrame, "hostFrame");
        this.level = hostFrame.level();
        this.camera = hostFrame.camera();
        this.poseStack = copyPose(hostFrame.poseStack());
        this.projection = new Matrix4f(hostFrame.projection());
        this.partialTick = hostFrame.partialTick();
        this.frustum = hostFrame.frustum();
        this.renderMoment = Objects.requireNonNull(renderMoment, "renderMoment");
        this.output = new HostOutput(target.frameBufferId, target.getColorTextureId(), target.getDepthTextureId(),
                target.width, target.height);
    }

    /** Called only by the Forge host adapter during a valid world-render callback. */
    public static VisualPipelineFrame fromHost(PostCompositeLayer.Frame hostFrame, RenderMoment renderMoment) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != hostFrame.level()) {
            throw new IllegalStateException("Visual pipeline frame does not belong to the current client level");
        }
        return new VisualPipelineFrame(hostFrame, renderMoment, minecraft.getMainRenderTarget());
    }

    public ClientLevel level() { return level; }
    public Camera camera() { return camera; }
    public PoseStack poseStack() { return copyPose(poseStack); }
    public Matrix4f projection() { return new Matrix4f(projection); }
    public float partialTick() { return partialTick; }
    public Frustum frustum() { return frustum; }
    public RenderMoment renderMoment() { return renderMoment; }
    public HostOutput output() { return output; }

    /** Transitional adapter for existing Forbidden Hex draw functions during staged migration. */
    public PostCompositeLayer.Frame legacyFrame() {
        return new PostCompositeLayer.Frame(level, camera, copyPose(poseStack), new Matrix4f(projection), partialTick, frustum);
    }

    private static PoseStack copyPose(PoseStack source) {
        PoseStack copy = new PoseStack();
        copy.last().pose().set(source.last().pose());
        copy.last().normal().set(source.last().normal());
        return copy;
    }
}
