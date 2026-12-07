package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.forge.client.visual.SpellLightNodes;
import com.example.akaishi.forbidden.nether.ecology.UpperHostileEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public final class UpperHostileRenderers {
    private UpperHostileRenderers() {}

    public static void register() {
        EntityRenderers.register(AkaishiForbiddenEntities.REMNANT_WALKER.get(), context ->
                new Renderer(context, UpperHostileModel.Form.WALKER, "remnant_walker", 0.39F));
        EntityRenderers.register(AkaishiForbiddenEntities.REMNANT_SKELETON.get(), context ->
                new Renderer(context, UpperHostileModel.Form.SKELETON, "remnant_skeleton", 0.36F));
        EntityRenderers.register(AkaishiForbiddenEntities.OBSIDIAN_COLOSSUS.get(), context ->
                new Renderer(context, UpperHostileModel.Form.COLOSSUS, "obsidian_colossus", 0.85F));
        EntityRenderers.register(AkaishiForbiddenEntities.WARPED_FIEND.get(), context ->
                new Renderer(context, UpperHostileModel.Form.FIEND, "warped_fiend", 0.52F));
        EntityRenderers.register(AkaishiForbiddenEntities.INCINERATION_THRALL.get(), context ->
                new Renderer(context, UpperHostileModel.Form.THRALL, "incineration_thrall", 0.35F));
    }

    private static final class Renderer extends MobRenderer<UpperHostileEntity, UpperHostileModel> {
        private final ResourceLocation texture;

        private Renderer(EntityRendererProvider.Context context, UpperHostileModel.Form form, String id, float shadow) {
            super(context, new UpperHostileModel(form), shadow);
            this.texture = new ResourceLocation(AkaishiMod.MOD_ID, "textures/entity/" + id + ".png");
            if (form == UpperHostileModel.Form.SKELETON) {
                addLayer(new ItemInHandLayer<>(this, context.getItemInHandRenderer()));
            } else if (form == UpperHostileModel.Form.THRALL) {
                addLayer(new FurnaceCore(this));
            }
        }

        @Override
        public ResourceLocation getTextureLocation(UpperHostileEntity mob) {
            return texture;
        }
    }

    /** The core lies just in front of the 7 × 6 firebox face and shares its animated body transform. */
    private static final class FurnaceCore extends RenderLayer<UpperHostileEntity, UpperHostileModel> {
        private static final Vec3 CENTER = new Vec3(0, 2.0 / 16, -3.5 / 16 - 0.001);
        private static final Quaternionf FRONT = new Quaternionf().rotationX((float) Math.PI);

        FurnaceCore(Renderer parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, UpperHostileEntity mob,
                           float stride, float amount, float partialTick, float age, float yaw, float pitch) {
            if (mob.isInvisible() || mob.isSpectator()) return;
            pose.pushPose();
            try {
                getParentModel().translateToBody(pose);
                // Recover the camera in body-local space so the furnace's solid back can never emit.
                if (new Matrix4f(pose.last().pose()).invertAffine().m32() < CENTER.z) {
                    SpellLightNodes.paint(mob, SpellLightNodes.Style.FURNACE_CORE, pose, buffers,
                            CENTER, FRONT, 3.5F / 16, 6F / 7, 1F, 0xffffff);
                }
            } finally {
                pose.popPose();
            }
        }
    }
}
