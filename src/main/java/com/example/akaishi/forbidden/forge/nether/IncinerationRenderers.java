package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.nether.ecology.IncinerationBombEntity;
import com.example.akaishi.forbidden.nether.ecology.IncinerationSkillGeometry;
import com.example.akaishi.forbidden.nether.ecology.IncinerationSpiritEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** Animated masks and transient fire geometry share a single surface submission path. */
public final class IncinerationRenderers {
    private IncinerationRenderers() { }

    public static final class Spirit extends GeoEntityRenderer<IncinerationSpiritEntity> {
        public Spirit(EntityRendererProvider.Context context) {
            super(context, new Model<>("incineration_spirit"));
            shadowRadius = 0.68F;
            addRenderLayer(new Glow<>(this, ForbiddenVisualMaterials.INCINERATION_SPIRIT));
        }

        @Override protected int getBlockLightLevel(IncinerationSpiritEntity mob, net.minecraft.core.BlockPos pos) {
            // Lift the light only on the actor so the obsidian stays readable near its own flame.
            return Math.max(7, super.getBlockLightLevel(mob, pos));
        }

        @Override public void render(IncinerationSpiritEntity mob, float yaw, float partial,
                                    PoseStack pose, MultiBufferSource buffers, int light) {
            super.render(mob, yaw, partial, pose, buffers, light);
            float age = mob.attackAge() + partial;
            if (mob.attack() == IncinerationSpiritEntity.SWEEP && age >= 12.7F && age < 26.8F) {
                flame("swipe", buffers, out -> drawSwipe(mob, age, pose.last().pose(), out));
            } else if (mob.attack() == IncinerationSpiritEntity.BOMB && age >= 5 && age < IncinerationSpiritEntity.BOMB_RELEASE) {
                flame("charge", buffers, out -> drawCharge(mob, age, pose, out));
            }
        }
    }

    public static final class Bomb extends GeoEntityRenderer<IncinerationBombEntity> {
        public Bomb(EntityRendererProvider.Context context) {
            super(context, new Model<>("incineration_bomb"));
            addRenderLayer(new Glow<>(this, ForbiddenVisualMaterials.INCINERATION_BOMB));
            shadowRadius = 0F;
        }

        @Override public void render(IncinerationBombEntity bomb, float yaw, float partial,
                                    PoseStack pose, MultiBufferSource buffers, int light) {
            if (bomb.impacting()) {
                flame("burst", buffers, out -> drawBurst(bomb.impactAge() + partial, pose, out));
                return;
            }
            super.render(bomb, yaw, partial, pose, buffers, light);
            flame("wake", buffers, out -> drawWake(bomb, pose, out));
        }
    }

    private static void flame(String host, MultiBufferSource buffers, java.util.function.Consumer<VertexConsumer> draw) {
        SurfaceLayers.emissive(host, ForbiddenVisualMaterials.INCINERATION_FLAME, EnergyGeometry.WHITE, buffers, draw);
    }

    private static void drawSwipe(IncinerationSpiritEntity mob, float age, Matrix4f pose, VertexConsumer out) {
        float progress = Math.min(IncinerationSkillGeometry.swipePointCount() - 1, (age - 12.7F) / .63F);
        float alpha = Math.max(0, Math.min(1, (26.8F - age) / 5.6F));
        int lastPoint = IncinerationSkillGeometry.swipePointCount() - 1;
        float sweepYaw = mob.attackYaw();
        for (int i = 0; i < progress; i++) {
            float fraction = Math.min(1, progress - i);
            Vec3 from = IncinerationSkillGeometry.swipePoint(i);
            Vec3 to = from.lerp(IncinerationSkillGeometry.swipePoint(i + 1), fraction);
            // Neighboring segments share the same edge position and width at their joint.
            double startWidth = swipeWidth(i / (double) lastPoint);
            double endWidth = swipeWidth((i + fraction) / lastPoint);
            band(out, pose, sweepYaw, from, to, startWidth, endWidth, -.12, .12, 0, .86F, .12F, .09F, alpha);
            band(out, pose, sweepYaw, from, to, startWidth, endWidth, -.06, .14, .022, 1, .32F, .12F, alpha);
            band(out, pose, sweepYaw, from, to, startWidth, endWidth, .08, .16, .040, 1, .77F, .35F, alpha);

            // Carry the hot edge down into a short, tapered flame face for eye-level views.
            Vec3 rimStart = radialOffset(from, .16 * startWidth, .039);
            Vec3 rimEnd = radialOffset(to, .16 * endWidth, .039);
            double startDepth = startWidth * (.133 + .035 * Math.sin(i * 1.57));
            double endDepth = endWidth * (.133 + .035 * Math.sin((i + fraction) * 1.57));
            point(out, pose, IncinerationSpiritEntity.toWorldOffset(rimStart, sweepYaw), 1, .64F, .24F, alpha * .94F);
            point(out, pose, IncinerationSpiritEntity.toWorldOffset(rimStart.add(0, -startDepth, 0), sweepYaw), 1, .19F, .06F, alpha * .16F);
            point(out, pose, IncinerationSpiritEntity.toWorldOffset(rimEnd.add(0, -endDepth, 0), sweepYaw), 1, .19F, .06F, alpha * .16F);
            point(out, pose, IncinerationSpiritEntity.toWorldOffset(rimEnd, sweepYaw), 1, .64F, .24F, alpha * .94F);
        }
    }

    private static double swipeWidth(double progress) {
        return Math.sin(Math.PI * (.075 + .85 * progress));
    }

    private static void band(VertexConsumer out, Matrix4f pose, float yaw, Vec3 a, Vec3 b,
                             double startWidth, double endWidth, double inside, double outside, double rise,
                             float r, float g, float blue, float alpha) {
        Vec3 aa = radialOffset(a, inside * startWidth, rise), bb = radialOffset(a, outside * startWidth, rise);
        Vec3 cc = radialOffset(b, outside * endWidth, rise), dd = radialOffset(b, inside * endWidth, rise);
        point(out, pose, IncinerationSpiritEntity.toWorldOffset(aa, yaw), r, g, blue, alpha);
        point(out, pose, IncinerationSpiritEntity.toWorldOffset(bb, yaw), r, g, blue, alpha);
        point(out, pose, IncinerationSpiritEntity.toWorldOffset(cc, yaw), r, g, blue, alpha);
        point(out, pose, IncinerationSpiritEntity.toWorldOffset(dd, yaw), r, g, blue, alpha);
    }

    private static Vec3 radialOffset(Vec3 p, double radius, double height) {
        Vec3 offset = new Vec3(p.x, 0, p.z).normalize().scale(radius);
        return p.add(offset.x, height, offset.z);
    }

    private static void point(VertexConsumer out, Matrix4f pose, Vec3 p, float r, float g, float b, float a) {
        EnergyGeometry.vertex(out, pose, (float) p.x, (float) p.y, (float) p.z, .5F, .5F, r, g, b, a);
    }

    private static void drawCharge(IncinerationSpiritEntity mob, float age, PoseStack pose, VertexConsumer out) {
        Vec3 anchor = IncinerationSpiritEntity.toWorldOffset(IncinerationSkillGeometry.chargePosition(age), mob.attackYaw());
        float radius = .04F + .15F * (age - 5) / 18;
        pose.pushPose();
        pose.translate(anchor.x, anchor.y, anchor.z);
        pose.mulPose(Axis.YP.rotationDegrees(age * 27));
        EnergyGeometry.crystal(out, pose, radius, radius * 1.1F, .98F, 1, .54F, .22F);
        pose.mulPose(Axis.ZP.rotationDegrees(48));
        EnergyGeometry.crystal(out, pose, radius * .68F, radius * 1.24F, .96F, 1, .82F, .40F);
        pose.mulPose(Axis.XP.rotationDegrees(73));
        EnergyGeometry.ringBand(out, pose.last().pose(), radius * 1.17F, radius * 1.35F, 12, 4, 248, .75F, .88F, 1, .28F, .09F);
        pose.popPose();
    }

    private static void drawWake(IncinerationBombEntity bomb, PoseStack pose, VertexConsumer out) {
        Vec3 back = bomb.getDeltaMovement().normalize().scale(-1);
        if (back.lengthSqr() < .01) return;
        float distance = ClientVisualBudget.detailScale(bomb.distanceToSqr(net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()));
        int count = Math.min(Math.max(0, bomb.tickCount - 1), distance > .7F ? 5 : 3);
        for (int i = 1; i <= count; i++) {
            pose.pushPose();
            pose.translate(back.x * i * .20, back.y * i * .20, back.z * i * .20);
            pose.mulPose(Axis.YP.rotationDegrees(bomb.tickCount * 25 + i * 53));
            float width = .13F - i * .014F;
            EnergyGeometry.crystal(out, pose, width, width * .72F, .91F - i * .13F, 1, .56F - i * .066F, .17F);
            pose.popPose();
        }
    }

    private static void drawBurst(float age, PoseStack pose, VertexConsumer out) {
        float t = Math.max(0, Math.min(1, age / IncinerationBombEntity.BURST_TICKS));
        float alpha = 1 - t;
        float radius = .25F + 1.76F * (1 - alpha * alpha);
        if (age < 4) EnergyGeometry.crystal(out, pose, .27F + age * .1F, .35F + age * .14F, 1 - age / 4, 1, .67F, .24F);
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(90));
        EnergyGeometry.ringBand(out, pose.last().pose(), radius * .82F, radius, 18, 0, 360, alpha * .63F, alpha, 1, .25F, .06F);
        EnergyGeometry.ringBand(out, pose.last().pose(), radius * .93F, radius, 18, 0, 360, alpha, alpha, 1, .73F, .32F);
        pose.popPose();
        for (int i = 0; i < 8; i++) {
            double theta = i * Math.PI / 4 + .24;
            double shell = radius * (.68 + .14 * (i % 3));
            pose.pushPose();
            pose.translate(Math.cos(theta) * shell, .16 + Math.sin(Math.PI * t) * (.45 + .10 * (i % 3)), Math.sin(theta) * shell);
            pose.mulPose(Axis.ZP.rotationDegrees(age * 24 + i * 41));
            EnergyGeometry.crystal(out, pose, .10F * alpha, .15F * alpha, alpha, 1, i % 3 == 0 ? .72F : .37F, .15F);
            pose.popPose();
        }
    }

    private static ResourceLocation texture(String name) {
        return new ResourceLocation(AkaishiMod.MOD_ID, "textures/entity/" + name + ".png");
    }

    private static final class Model<T extends Entity & GeoEntity> extends GeoModel<T> {
        private final ResourceLocation model, texture, animation;
        private Model(String name) {
            model = new ResourceLocation(AkaishiMod.MOD_ID, "geo/entity/" + name + ".geo.json");
            texture = texture(name);
            animation = new ResourceLocation(AkaishiMod.MOD_ID, "animations/entity/" + name + ".animation.json");
        }
        @Override public ResourceLocation getModelResource(T entity) { return model; }
        @Override public ResourceLocation getTextureResource(T entity) { return texture; }
        @Override public ResourceLocation getAnimationResource(T entity) { return animation; }
    }

    private static final class Glow<T extends Entity & GeoEntity> extends GeoRenderLayer<T> {
        private final ResourceLocation material, mask;
        private final RenderType layer;
        private Glow(GeoEntityRenderer<T> renderer, ResourceLocation material) {
            super(renderer);
            this.material = material;
            mask = texture(material.getPath() + "_glow");
            layer = RenderType.entityTranslucentEmissive(mask);
        }
        @Override public void render(PoseStack pose, T entity, BakedGeoModel model, RenderType type,
                                     MultiBufferSource buffers, VertexConsumer consumer, float partial, int light, int overlay) {
            SurfaceLayers.emissive(material.getPath(), material, mask, buffers,
                    out -> getRenderer().reRender(model, pose, buffers, entity, layer, out, partial,
                            LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1));
        }
    }
}