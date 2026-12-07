package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Local shot only: the player's view options, aim and camera entity never change. */
public final class AncientExecutionCamera {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final double DURATION = AncientStanceBlade.EXECUTION_TICKS;
    private static Shot shot;
    private static boolean activeFrame;
    private static int lastCue;
    private static int shotSide;

    private record Shot(ClientLevel level, int playerId, int victimId, CameraType view,
                        double start, Vec3 contact, Vec3 forward, Vec3 side) {}

    public record Frame(Vec3 position, float yaw, float pitch) {}

    private AncientExecutionCamera() {}

    static void begin(ClientLevel level, AncientSpellFx packet) {
        var client = Minecraft.getInstance();
        var player = client.player;
        if (player == null || player.getId() != packet.casterId() || packet.targetId() == player.getId()
                || client.getCameraEntity() != player || client.screen != null || !player.isAlive()
                || player.isSpectator() || !ForbiddenVisualConfig.BLADE_EXECUTION_CAMERA.get()
                || packet.instance() == lastCue || level.getGameTime() - packet.worldTick() >= DURATION) return;
        var aim = packet.b().subtract(packet.a());
        var forward = new Vec3(aim.x, 0, aim.z).normalize();
        if (forward.lengthSqr() < .5) forward = Vec3.directionFromRotation(0, player.getYRot());
        var side = forward.cross(UP).scale(player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1);
        lastCue = packet.instance();
        shotSide = 0;
        shot = new Shot(level, player.getId(), packet.targetId(), client.options.getCameraType(),
                Math.min(level.getGameTime(), packet.worldTick()) + (double)client.getFrameTime(), packet.b(), forward, side);
    }

    /** Called after vanilla establishes the main world camera, once per rendered frame. */
    public static Frame sample(Camera camera, float partial) {
        var client = Minecraft.getInstance();
        if (camera != client.gameRenderer.getMainCamera()) return null;
        activeFrame = false;
        var active = shot;
        if (active == null) return null;
        var player = client.player;
        if (player == null || client.level != active.level || camera.getEntity() != player || player.getId() != active.playerId
                || !player.isAlive() || player.isSpectator() || client.screen != null || client.options.getCameraType() != active.view
                || AncientStanceBlade.heldBlade(player).isEmpty() || !ForbiddenVisualConfig.BLADE_EXECUTION_CAMERA.get()) {
            shot = null;
            return null;
        }
        double age = Math.max(0, active.level.getGameTime() + (double)partial - active.start);
        if (age >= DURATION) {
            shot = null;
            return null;
        }
        Vec3 feet = player.getPosition(partial);
        Vec3 shoulder = feet.add(0, player.getEyeHeight() * .86, 0);
        Vec3 impact = active.contact;
        if (active.level.getEntity(active.victimId) instanceof LivingEntity target && target.isAlive()) {
            Vec3 live = target.getPosition(partial).add(0, target.getBbHeight() * .5, 0);
            if (live.distanceToSqr(impact) < 1) impact = impact.lerp(live, .40);
        }
        Vec3 look = shoulder.lerp(impact, .50).add(0, .035, 0);
        if (shoulder.distanceToSqr(look) > 10) { shot = null; return null; }
        // Cut to the weapon side, push in on the strike, then ease back before returning control.
        double push = smooth(age / 4) * (1 - smooth((age - 6) / (DURATION - 6)));
        Vec3 rear = active.forward.scale(-.84 + .50 * push).add(0, .32 - .15 * push, 0);
        Vec3 lateral = active.side.scale(2.44 - .54 * push);
        int preferred = shotSide == 0 ? 1 : shotSide;
        Vec3 position = clearPosition(active.level, player, shoulder, rear.add(lateral.scale(preferred)), impact);
        if (position == null && shotSide == 0) {
            preferred = -1;
            position = clearPosition(active.level, player, shoulder, rear.subtract(lateral), impact);
        }
        shotSide = preferred;
        if (position == null) { shot = null; return null; }
        Vec3 aim = look.subtract(position);
        float yaw = (float)Math.toDegrees(Math.atan2(-aim.x, aim.z));
        float pitch = (float)-Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance()));
        activeFrame = true;
        return new Frame(position, yaw, pitch);
    }

    private static Vec3 clearPosition(ClientLevel level, LivingEntity player, Vec3 shoulder, Vec3 offset, Vec3 impact) {
        Vec3 desired = shoulder.add(offset);
        double travel = offset.length();
        for (int i = 0; i < 8; i++) {
            Vec3 padding = new Vec3((i & 1) == 0 ? -.12 : .12, (i & 2) == 0 ? -.12 : .12, (i & 4) == 0 ? -.12 : .12);
            Vec3 origin = shoulder.add(padding);
            var hit = level.clip(new ClipContext(origin, desired.add(padding), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() != HitResult.Type.MISS) travel = Math.min(travel, origin.distanceTo(hit.getLocation()) - .20);
        }
        if (travel < 1.25) return null;
        Vec3 camera = shoulder.add(offset.normalize().scale(travel));
        return level.clip(new ClipContext(camera, impact, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player))
                .getType() == HitResult.Type.MISS ? camera : null;
    }

    private static double smooth(double time) {
        double t = Mth.clamp(time, 0, 1);
        return t * t * (3 - 2 * t);
    }

    public static boolean activeFrame() { return activeFrame; }

    public static void suppress() {
        shot = null;
        activeFrame = false;
        shotSide = 0;
    }

    static void clear() {
        suppress();
        lastCue = 0;
    }
}
