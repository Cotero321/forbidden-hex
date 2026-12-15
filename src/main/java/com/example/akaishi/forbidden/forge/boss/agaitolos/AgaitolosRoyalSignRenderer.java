package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRoyalSign;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public final class AgaitolosRoyalSignRenderer extends EntityRenderer<AgaitolosRoyalSign> {
    public AgaitolosRoyalSignRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override public void render(AgaitolosRoyalSign sign, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        double remaining = sign.remaining() - partial;
        if (remaining <= 0) return;
        float time = sign.tickCount + partial;
        float detail = ClientVisualBudget.detailScale(sign.distanceToSqr(entityRenderDispatcher.camera.getPosition()));
        SurfaceLayers.layers("royal_sign", buffers, layers -> {
            switch (sign.kind()) {
                case AgaitolosRoyalSign.ORB -> orb(sign, pose, layers, time, detail);
                case AgaitolosRoyalSign.SEAL -> seal(sign, pose, layers, remaining, time, detail);
                case AgaitolosRoyalSign.CROWN -> crown(pose, layers, remaining, time, detail);
                default -> { }
            }
        });
    }

    private void orb(AgaitolosRoyalSign sign, PoseStack pose, SurfaceLayers.Layers buffers, float time, float detail) {
        boolean reflected = sign.isReflected();
        int color = reflected ? AgaitolosRoyalVfx.RETURN : AgaitolosRoyalVfx.VIOLET;
        var ink = AgaitolosRoyalVfx.regalia(buffers, detail);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(time * (reflected ? -18f : 9f)));
        pose.mulPose(Axis.ZP.rotationDegrees(reflected ? 12f : -8f));
        crystal(ink, pose, .205f, .335f, color, .97f);
        pose.popPose();
        ink = buffers.energy();
        // A twin halo is reserved for the server-confirmed return; silhouette and hue both change.
        pose.pushPose();
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        for (int i = 0; i < (reflected ? 2 : 1); i++) {
            float radius = .36f + .11f * i;
            float width = i == 1 ? .035f : .065f;
            float sweep = reflected ? 75 : 106;
            for (int arc = 0; arc < 2; arc++) {
                float angle = time * (reflected ? -9f : 6f) + arc * 180 + i * 24;
                int rim = i == 1 ? AgaitolosRoyalVfx.SILVER : color;
                AgaitolosRoyalVfx.band(ink, pose, radius, width, 32, angle, sweep, rim, i == 1 ? .71f : .84f);
            }
        }
        pose.popPose();
    }

    private static void seal(AgaitolosRoyalSign sign, PoseStack pose, SurfaceLayers.Layers buffers, double remaining, float time, float detail) {
        float alert = AgaitolosRoyalChoreography.sealCharge(remaining);
        Vec3 up = new Vec3(0, .055, 0);
        Vec3 from = up, to = sign.line().add(up);
        Vec3 flat = new Vec3(to.x, 0, to.z).normalize();
        Vec3 side = new Vec3(-flat.z, 0, flat.x);
        if (flat.lengthSqr() > .9) {
            final double width = AgaitolosRoyalSign.SEAL_HALF_WIDTH;
            Vec3 left = side.scale(width);
            for (int direction : new int[]{-1, 1}) {
                Vec3 offset = left.scale(direction);
                AgaitolosRoyalVfx.boundary(pose, buffers.energy(), from.add(offset), to.add(offset), Vec3.ZERO,
                        .018f, AgaitolosRoyalVfx.VIOLET, .60f + alert * .32f);
                endCap(pose, buffers, direction < 0 ? from : to, flat.scale(direction), left, alert);
            }
            AgaitolosRoyalVfx.ribbon(pose, buffers, from.add(0, .013, 0), to.add(0, .013, 0),
                    .025f, AgaitolosRoyalVfx.SILVER, .49f + alert * .40f, false);
            if (detail > .5f) engrave(pose, buffers, from, to, flat, side, alert);
        }
        for (int i = 0; i < 4; i++) AgaitolosRoyalVfx.ring(pose, buffers, .096, .28f, .032f,
                5, i * 90 + 14, 55, AgaitolosRoyalVfx.VIOLET, .70f);
        AgaitolosRoyalVfx.coronet(pose, buffers, time * 7, .48f, .22f, .42f,
                .52f + .40f * alert, detail, AgaitolosRoyalVfx.VIOLET);
        pose.pushPose();
        pose.translate(0, .43, 0);
        pose.mulPose(Axis.YP.rotationDegrees(time * 4f));
        var ink = AgaitolosRoyalVfx.regalia(buffers, detail);
        crystal(ink, pose, .25f, .39f, AgaitolosRoyalVfx.VIOLET, .76f + alert * .21f);
        pose.translate(0, .50, 0);
        crystal(ink, pose, .10f, .16f, AgaitolosRoyalVfx.SILVER, .59f + alert * .24f);
        pose.popPose();
        if (detail >= 1f) AgaitolosRoyalVfx.ribbon(pose, buffers, from.add(0, .029, 0), to.add(0, .029, 0),
                .146f, AgaitolosRoyalVfx.VIOLET, .25f + alert * .32f, true);
    }

    private static void engrave(PoseStack pose, SurfaceLayers.Layers buffers, Vec3 from, Vec3 to,
                                Vec3 forward, Vec3 side, float alert) {
        // Three paired interior inlays; their shape and reach remain fixed as the seal charges.
        for (int i = 0; i < 3; i++) {
            Vec3 center = from.lerp(to, (i + 1) * .25).add(0, .007, 0);
            float shine = .28f + .48f * alert;
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 foot = center.add(side.scale(sign * .29)).subtract(forward.scale(.095));
                Vec3 point = center.add(side.scale(sign * .19));
                AgaitolosRoyalVfx.ribbon(pose, buffers, foot, point, .014f, AgaitolosRoyalVfx.AMETHYST, shine, false);
            }
        }
    }

    private static void endCap(PoseStack pose, SurfaceLayers.Layers buffers, Vec3 center, Vec3 axis, Vec3 side, float alert) {
        Vec3 last = center.add(side);
        for (int i = 1; i <= 6; i++) {
            double angle = i * Math.PI / 6;
            Vec3 next = center.add(side.scale(Math.cos(angle))).add(axis.scale(Math.sin(angle) * side.length()));
            AgaitolosRoyalVfx.boundary(pose, buffers.energy(), last, next, Vec3.ZERO,
                    .018f, AgaitolosRoyalVfx.VIOLET, .60f + alert * .32f);
            last = next;
        }
    }

    private static void crown(PoseStack pose, SurfaceLayers.Layers buffers, double remaining, float time, float detail) {
        float age = (float) (1 - Math.max(0, Math.min(1, remaining / 16)));
        // Four detached inward brackets with a center hole: never the closed outline of a hurt area.
        float radius = .42f + .055f * (1 - age);
        AgaitolosRoyalVfx.coronet(pose, buffers, time * 8, .82f - .19f * age, .22f,
                .71f - .26f * age, .47f + .32f * age, detail, AgaitolosRoyalVfx.VIOLET);
        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI / 2 + Math.PI / 4;
            Vec3 axis = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            Vec3 side = new Vec3(-axis.z, 0, axis.x);
            Vec3 tip = axis.scale(radius - .12f);
            for (int direction : new int[]{-1, 1}) AgaitolosRoyalVfx.ribbon(pose, buffers,
                    axis.scale(radius).add(side.scale(.15 * direction)), tip, .023f,
                    AgaitolosRoyalVfx.SILVER, .55f + .35f * age, false);
            pose.pushPose();
            pose.translate(axis.x * radius, .16 + .05 * age, axis.z * radius);
            crystal(buffers.energy(), pose, .050f, .128f, AgaitolosRoyalVfx.SILVER, .8f);
            pose.popPose();
        }
    }

    private static void crystal(com.mojang.blaze3d.vertex.VertexConsumer ink, PoseStack pose, float width,
                                float height, int color, float alpha) {
        EnergyGeometry.crystal(ink, pose, width, height, alpha, AgaitolosRoyalVfx.red(color),
                AgaitolosRoyalVfx.green(color), AgaitolosRoyalVfx.blue(color));
    }

    @Override public boolean shouldRender(AgaitolosRoyalSign sign, Frustum frustum, double x, double y, double z) {
        return frustum.isVisible(sign.getBoundingBox().expandTowards(sign.kind() == AgaitolosRoyalSign.SEAL ? sign.line() : Vec3.ZERO).inflate(1.2));
    }

    @Override public ResourceLocation getTextureLocation(AgaitolosRoyalSign sign) { return SpellVfx.RUNE; }
}
