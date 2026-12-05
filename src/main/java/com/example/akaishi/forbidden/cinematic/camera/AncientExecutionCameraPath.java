package com.example.akaishi.forbidden.cinematic.camera;

import com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Geometry and collision for one execution shot. */
public final class AncientExecutionCameraPath {
    private final Vec3 forward;
    private final Vec3 side;
    private int shotSide;

    public AncientExecutionCameraPath(Vec3 forward, Vec3 side) {
        this.forward = forward;
        this.side = side;
    }

    public static boolean isFinished(double age) {
        return age >= AncientStanceBlade.EXECUTION_TICKS;
    }

    public CameraFrame sample(BlockGetter level, Entity player, Vec3 shoulder, Vec3 impact, double age) {
        Vec3 look = shoulder.lerp(impact, .50).add(0, .035, 0);
        if (shoulder.distanceToSqr(look) > 10) return null;

        // Cut to the weapon side, push in on the strike, then ease back before returning control.
        double push = smooth(age / 4) * (1 - smooth((age - 6) / (AncientStanceBlade.EXECUTION_TICKS - 6)));
        Vec3 rear = forward.scale(-.84 + .50 * push).add(0, .32 - .15 * push, 0);
        Vec3 lateral = side.scale(2.44 - .54 * push);
        int preferred = shotSide == 0 ? 1 : shotSide;
        Vec3 position = clearPosition(level, player, shoulder, rear.add(lateral.scale(preferred)), impact);
        if (position == null && shotSide == 0) {
            preferred = -1;
            position = clearPosition(level, player, shoulder, rear.subtract(lateral), impact);
        }
        shotSide = preferred;
        if (position == null) return null;

        Vec3 aim = look.subtract(position);
        float yaw = (float)Math.toDegrees(Math.atan2(-aim.x, aim.z));
        float pitch = (float)-Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance()));
        return new CameraFrame(position, yaw, pitch);
    }

    private static Vec3 clearPosition(BlockGetter level, Entity player, Vec3 shoulder, Vec3 offset, Vec3 impact) {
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
}
