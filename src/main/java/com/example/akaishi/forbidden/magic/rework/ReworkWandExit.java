package com.example.akaishi.forbidden.magic.rework;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.properties.Property;
import com.example.akaishi.forbidden.magic.projectile.WandProjectileLaunch;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Authoritative wand outlet on the server (2026-11-25). Replays the vanilla 1.20.1 third-person held-item chain
 * that {@code WandTipEffects} samples on clients, without loading client model classes. Every constant below was
 * read from the mapped 1.20.1 bytecode (LivingEntityRenderer.render/setupRotations, PlayerRenderer.scale and
 * getRenderOffset, HumanoidModel.setupAnim/createMesh, PlayerModel.translateToHand, ModelPart.translateAndRotate,
 * AnimationUtils.bobModelPart, ItemInHandLayer.renderArmWithItem, ItemTransform.apply and its deserializer,
 * ItemRenderer.render) and from {@code WandRenderer.CASTING_POSE} and {@code forbidden_hex_wand.json}.
 *
 * <p>The eye only chooses the aim point; carriers start at the outlet. When the eye-to-outlet segment crosses a
 * collider the outlet is pulled back to just before that face (a shortened pose), never moved behind the wall.
 * Known approximations: the server's yBodyRot and walk phase can differ slightly from a remote client's
 * interpolated values, and an attack swing during release is not replayed. Sleeping, swimming, elytra and
 * riptide poses use different vanilla chains and are rejected rather than guessed.
 */
public final class ReworkWandExit {
    /** Top of the assembled crystal. The casting model and the client hand projection use the same height. */
    public static final float CRYSTAL_Y = 15.85f / 16f;
    private static final float DEG = (float) (Math.PI / 180);
    // forbidden_hex_wand.json display.thirdperson_{right,left}hand; the deserializer multiplies translation by 1/16.
    private static final float DISPLAY_RX = 4f, DISPLAY_RY = 0f, DISPLAY_RZ = -12f, DISPLAY_SCALE = .85f;
    private static final float DISPLAY_TX = -0.930175f * .0625f, DISPLAY_TY = 0.4882f * .0625f, DISPLAY_TZ = 0.523992f * .0625f;
    /** Pull-back from a blocking face, along the eye ray. */
    private static final double WALL_CLEARANCE = .05;

    public enum Rejection { NONE, POSE, NOT_FINITE }

    /**
     * @param outlet     where a carrier starts
     * @param direction  unit launch direction from the outlet toward the aim point
     * @param aim        what the eye ray chose (block face, entity box or the range end)
     * @param shortened  true when the outlet was pulled back from a collider between eye and tip
     */
    public record Exit(Vec3 outlet, Vec3 direction, Vec3 aim, boolean shortened) {}

    private ReworkWandExit() {}

    public static Rejection supported(Player player) {
        if (player.isSleeping() || player.hasPose(Pose.SLEEPING) || player.isFallFlying() || player.isAutoSpinAttack()
                || player.isVisuallySwimming() || player.getSwimAmount(1f) > 0) return Rejection.POSE;
        return Rejection.NONE;
    }

    /** World position of a point at model height {@code y} on the held wand (centre column x=z=0.5). */
    public static Vec3 tip(Player player, InteractionHand hand, float y) {
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean right = arm == HumanoidArm.RIGHT, crouching = player.isCrouching();
        Matrix4f m = new Matrix4f();
        Vec3 base = player.position();
        // PlayerRenderer.getRenderOffset: crouching lowers the whole render by 0.125.
        // Keep the hand transform local so large world coordinates do not round off the tip.
        if (crouching) m.translate(0f, -.125f, 0f);

        // LivingEntityRenderer.render: body/head yaw as passed to setupRotations and setupAnim (vehicle clamp).
        float headYaw = player.yHeadRot, bodyYaw = player.yBodyRot;
        if (player.getVehicle() instanceof LivingEntity vehicle) {
            bodyYaw = vehicle.yBodyRot;
            float clamped = Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -85f, 85f);
            bodyYaw = headYaw - clamped;
            if (clamped * clamped > 2500f) bodyYaw += clamped * .2f;
        }
        float netHeadYaw = headYaw - bodyYaw;
        float rotationYaw = bodyYaw;
        if (player.isFullyFrozen()) rotationYaw += (float) (Math.cos(player.tickCount * 3.25) * Math.PI * .4f);
        m.rotateY((180f - rotationYaw) * DEG);
        m.scale(-1f, -1f, 1f);
        m.scale(.9375f);
        m.translate(0f, -1.501f, 0f);

        // HumanoidModel.setupAnim for the holding arm.
        float headX = player.getXRot() * DEG, headY = netHeadYaw * DEG;
        float xRot, yRot, zRot = 0f;
        if (player.isUsingItem() && player.getUsedItemHand() == hand) {
            // WandRenderer.CASTING_POSE (Forge custom arm pose)
            float progress = Math.min(1f, player.getTicksUsingItem() / 6f);
            float resting = -(float) Math.PI / 10f, aiming = (float) Math.toRadians(-28) + headX;
            xRot = resting + (aiming - resting) * progress;
            yRot = headY * progress;
        } else {
            // ArmPose.ITEM over the walk swing: xRot = swing * 0.5 - PI/10, yRot = 0.
            float position = player.walkAnimation.position(), speed = player.walkAnimation.speed();
            float swing = Mth.cos(position * .6662f + (right ? (float) Math.PI : 0f)) * 2f * speed * .5f;
            xRot = swing * .5f - (float) Math.PI / 10f;
            yRot = 0f;
        }
        if (crouching) xRot += .4f;
        float age = player.tickCount, sign = right ? 1f : -1f;
        zRot += sign * (Mth.cos(age * .09f) * .05f + .05f);
        xRot += sign * Mth.sin(age * .067f) * .05f;

        // PlayerModel.translateToHand (slim arms shift 0.5 toward the body) + ModelPart.translateAndRotate (ZYX).
        float armX = right ? -5f : 5f;
        if (slim(player)) armX += right ? .5f : -.5f;
        float armY = crouching ? 5.2f : 2f;
        m.translate(armX / 16f, armY / 16f, 0f);
        m.rotate(new Quaternionf().rotationZYX(zRot, yRot, xRot));

        // ItemInHandLayer.renderArmWithItem
        m.rotateX(-90f * DEG);
        m.rotateY(180f * DEG);
        m.translate((right ? 1f : -1f) / 16f, .125f, -.625f);

        // ItemTransform.apply (left hand mirrors x translation and the y/z rotations), then the builtin -0.5 shift.
        m.translate(right ? DISPLAY_TX : -DISPLAY_TX, DISPLAY_TY, DISPLAY_TZ);
        m.rotate(new Quaternionf().rotationXYZ(DISPLAY_RX * DEG, (right ? DISPLAY_RY : -DISPLAY_RY) * DEG,
                (right ? DISPLAY_RZ : -DISPLAY_RZ) * DEG));
        m.scale(DISPLAY_SCALE);
        m.translate(-.5f, -.5f, -.5f);

        Vector3f point = m.transformPosition(.5f, y, .5f, new Vector3f());
        return base.add(point.x, point.y, point.z);
    }

    private record Outlet(Vec3 point, boolean shortened) {}

    /** Sample before a detached launch stops item use. An unsupported pose must not cancel a paid cue. */
    static Vec3 castPoint(Player player, InteractionHand hand) {
        Outlet outlet = origin(player, hand);
        return outlet != null ? outlet.point() : player.getEyePosition();
    }

    private static Outlet origin(Player player, InteractionHand hand) {
        if (supported(player) != Rejection.NONE) return null;
        var level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 tip = tip(player, hand, CRYSTAL_Y);
        if (!finite(tip) || tip.distanceToSqr(eye) > 9) return null;
        var wall = level.clip(new ClipContext(eye, tip, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (wall.getType() != HitResult.Type.MISS) {
            Vec3 back = eye.subtract(wall.getLocation());
            double length = back.length();
            Vec3 outlet = length < 1e-6 ? eye : wall.getLocation().add(back.scale(Math.min(length, WALL_CLEARANCE) / length));
            return new Outlet(outlet, true);
        }
        return new Outlet(tip, false);
    }

    /**
     * The launch for one carrier: outlet from the real tip, direction toward what the eye ray chose within
     * {@code range}. Returns null when the pose is unsupported or the result is not finite.
     */
    public static Exit exit(Player player, InteractionHand hand, double range) {
        if (!(range > 0) || !Double.isFinite(range)) return null;
        var mouth = origin(player, hand);
        if (mouth == null) return null;
        Vec3 outlet = mouth.point();
        var level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1f);
        Vec3 far = eye.add(look.scale(range));
        var ray = new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player);
        Vec3 aim = level instanceof ServerLevel server ? WandProjectileLaunch.clipLoadedBlocks(server, ray)
                : level.clip(ray).getLocation();
        AABB sweep = player.getBoundingBox().expandTowards(aim.subtract(eye)).inflate(1);
        var entity = ProjectileUtil.getEntityHitResult(player, eye, aim, sweep,
                e -> !e.isSpectator() && e.isPickable() && e != player, eye.distanceToSqr(aim));
        if (entity != null) aim = entity.getLocation();
        Vec3 delta = aim.subtract(outlet);
        Vec3 direction = delta.lengthSqr() < .25 ? look : delta.normalize();
        if (!finite(outlet) || !finite(direction)) return null;
        return new Exit(outlet, direction, aim, mouth.shortened());
    }

    /**
     * Same rule as the client: the skin texture's metadata model when present (missing metadata = wide), otherwise
     * DefaultPlayerSkin's floorMod(uuid.hashCode(), 18) over 9 slim then 9 wide defaults.
     */
    static boolean slim(Player player) {
        for (Property property : player.getGameProfile().getProperties().get("textures")) {
            try {
                JsonObject root = JsonParser.parseString(new String(Base64.getDecoder().decode(property.getValue()),
                        StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject textures = root.getAsJsonObject("textures");
                JsonObject skin = textures == null ? null : textures.getAsJsonObject("SKIN");
                if (skin == null) continue;
                JsonObject metadata = skin.getAsJsonObject("metadata");
                return metadata != null && metadata.has("model") && "slim".equals(metadata.get("model").getAsString());
            } catch (RuntimeException malformed) {
                // Malformed or foreign texture data: fall through to the UUID default, as the client would.
            }
        }
        return Math.floorMod(player.getUUID().hashCode(), 18) < 9;
    }

    private static boolean finite(Vec3 v) { return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z); }
}
