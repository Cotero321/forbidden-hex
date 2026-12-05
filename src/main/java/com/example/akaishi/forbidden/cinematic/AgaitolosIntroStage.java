package com.example.akaishi.forbidden.cinematic;

import com.example.akaishi.forbidden.cinematic.camera.CameraFrame;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Director's stage in blocks relative to the scythe contact K. */
public final class AgaitolosIntroStage {
    public static final int RIFT_TICK = 160;
    public static final int FLIGHT_TICK = 188;
    public static final int CATCH_TICK = 240;
    public static final int CONTACT_TICK = 290;
    public static final int WAVE_TICK = 292;
    public static final int RETURN_TICK = 430;
    public static final int RETURN_CUT_TICK = 434;
    public static final Vec3 GRIP = new Vec3(-2.5, 6.35, -.5);
    public static final Vec3 RIFT = GRIP.add(-18, 1.5, 10);

    private static final Vec3 SEAT = new Vec3(0, 4.0625, -19);
    private static final Vec3 DIAGONAL = new Vec3(-Math.sin(Math.toRadians(35)), 0, Math.cos(Math.toRadians(35)));
    private static final Vec3 COURT_FINAL_DIAGONAL = new Vec3(-Math.sin(Math.toRadians(25)), 0, Math.cos(Math.toRadians(25)));
    private static final double HEIGHT = 8.635;
    private static final Vec3 STEP_104 = new Vec3(-.4, 2, -13.25);
    private static final Vec3 STEP_118 = STEP_104.add(0, -1, 3);
    private static final Vec3 STEP_150 = new Vec3(.4, .0625, -7);

    private AgaitolosIntroStage() {}

    public record Shot(CameraFrame view, double fov) {}

    public static Shot camera(StageAnchor anchor, double tick, boolean closeCourt, Vec3 grip, Vec3 eyes) {
        Vec3 position;
        Vec3 target;
        double fov;
        if (tick < 80) {
            double distance = (closeCourt ? 41 : 54) - (closeCourt ? 4 : 6) * ease((tick - 8) / 63);
            position = SEAT.add(0, 0, distance);
            target = new Vec3(0, 7.5, -18);
            fov = 52;
        } else if (tick < RIFT_TICK) {
            Vec3 feet = tick < 118 ? STEP_104.lerp(STEP_118, ease((tick - 104) / 14))
                    : STEP_118.lerp(STEP_150, ease((tick - 118) / 32));
            position = feet.add(DIAGONAL.scale(2.1 * HEIGHT)).add(0, .75 * HEIGHT, 0);
            target = feet.add(0, .3 * HEIGHT, 0);
            fov = 50;
        } else if (tick < CATCH_TICK) {
            // Finish the compact shot on the same screen direction as the full track before the cut.
            Vec3 rift = rift(grip, closeCourt).lerp(rift(grip, false), closeCourt ? ease((tick - 218) / 21) : 0);
            Vec3 near = rift.add(1, 1, 13.85);
            Vec3 nearAim = rift.add(1, 1, 0);
            double travel = ease((tick - RIFT_TICK) / 27);
            Vec3 start = grip.add(10, 1, 18);
            Vec3 handRay = grip.add(0, 0, -8).subtract(start).normalize();
            Vec3 riftRay = rift.subtract(start).normalize();
            position = start.lerp(near, travel);
            Vec3 aim = handRay.add(riftRay).normalize().lerp(nearAim.subtract(near).normalize(), travel);
            target = position.add(aim);
            if (tick > 195) {
                double flight = Math.max(0, ease((tick - FLIGHT_TICK) / 52) - ease(7 / 52.0));
                double follow = flight <= .1 ? flight * flight / .2 : flight - .05;
                target = nearAim.add(grip.subtract(rift).multiply(.75, 1.93, 1).scale(follow))
                        .add(0, -.5 * ease((tick - 195) / 10), 0);
                position = new Vec3(target.x, target.y, rift.z + 13.85 + .8 * ease((tick - 195) / 25));
            }
            fov = 54;
        } else if (tick < CONTACT_TICK) {
            double retreat = ease((tick - 248) / 41);
            position = grip.add(-4 - 1.5 * retreat, .35 + 2 * retreat, 20.5 + 4 * retreat);
            target = grip.add(-3.95 + 2.2 * retreat, -.47 + retreat, 0);
            fov = Mth.lerp(retreat, 52, 48);
        } else if (tick < 350) {
            double retreat = ease((tick - 294) / 40);
            position = DIAGONAL.scale((2.2 + .5 * retreat) * HEIGHT).add(0, .25 * HEIGHT, 0);
            target = new Vec3(-5, -1.5, 4).scale(retreat);
            fov = 68;
        } else {
            double approach = ease((tick - 350) / 20);
            double retreat = .25 * HEIGHT * (1 - approach);
            if (anchor.throneHall()) {
                position = eyes.add(COURT_FINAL_DIAGONAL.scale(27 + retreat));
                target = eyes.add(-1.1, Mth.lerp(approach, -3, -1.25), 0);
            } else {
                position = eyes.add(DIAGONAL.scale(18 + retreat));
                target = eyes.add(-1.1, -.75, 0);
            }
            fov = Mth.lerp(approach, 58, 54);
        }
        if (!anchor.throneHall() && tick < 80) {
            double distance = Mth.lerp(ease((tick - 8) / 63), 24, 18) / anchor.spacing();
            position = SEAT.add(0, 0, distance);
        }
        Vec3 worldPosition = anchor.stagePoint(position);
        Vec3 look = anchor.stagePoint(target).subtract(worldPosition);
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(look.y, look.horizontalDistance()));
        return new Shot(new CameraFrame(worldPosition, yaw, pitch), fov);
    }

    public static Vec3 rift(Vec3 grip, boolean closeCourt) {
        return grip.add(closeCourt ? -12 : -18, 1.5, 10);
    }

    public static double ease(double value) {
        double p = Mth.clamp(value, 0, 1);
        return p * p * (3 - 2 * p);
    }

    public static Vec3 soundOrigin(StageAnchor anchor, int tick) {
        Vec3 point = switch (tick) {
            case 0 -> SEAT;
            case 118 -> STEP_118;
            case 150 -> STEP_150;
            case 182 -> new Vec3(-.4, .0625, -4.75);
            case 214 -> new Vec3(.4, .0625, -2.5);
            case 238 -> new Vec3(-.4, .0625, -1);
            case CATCH_TICK -> GRIP;
            default -> Vec3.ZERO;
        };
        return anchor.stagePoint(point);
    }
}
