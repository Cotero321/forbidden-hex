package com.example.akaishi.forbidden.cinematic.camera;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class AncientExecutionCameraGameTests {
    private static final BlockPos ORIGIN = new BlockPos(6, 3, 6);
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static final Vec3 LEFT = new Vec3(-1, 0, 0);

    @GameTest(template = "brewing_empty")
    public static void ancientExecutionCameraPreservesTimingAndPose(GameTestHelper test) {
        var shoulder = Vec3.atCenterOf(test.absolutePos(ORIGIN));
        var impact = shoulder.add(0, 0, 2);
        var actor = new ArmorStand(EntityType.ARMOR_STAND, test.getLevel());
        var path = new AncientExecutionCameraPath(FORWARD, LEFT);

        assertFrame(test, path.sample(test.getLevel(), actor, shoulder, impact, 0),
                shoulder.add(-2.44, .32, -.84), -52.980114f, 5.327928f, "Initial cut");
        assertFrame(test, path.sample(test.getLevel(), actor, shoulder, impact, 2.5),
                shoulder.add(-2.070859375, .2174609375, -.498203125), -54.115417f, 4.083173f, "Partial-tick push");
        assertFrame(test, path.sample(test.getLevel(), actor, shoulder, impact, 6),
                shoulder.add(-1.90, .17, -.34), -54.80609f, 3.323128f, "Strike");
        var mirrored = new AncientExecutionCameraPath(FORWARD, LEFT.scale(-1));
        assertFrame(test, mirrored.sample(test.getLevel(), actor, shoulder, impact, 0),
                shoulder.add(2.44, .32, -.84), 52.980114f, 5.327928f, "Opposite main hand");
        test.assertTrue(!AncientExecutionCameraPath.isFinished(12.99), "Shot expired before tick 13");
        test.assertTrue(AncientExecutionCameraPath.isFinished(13), "Shot did not expire at tick 13");
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientExecutionCameraPreservesCollisionFallback(GameTestHelper test) {
        var shoulder = Vec3.atCenterOf(test.absolutePos(ORIGIN));
        var impact = shoulder.add(0, 0, 2);
        var actor = new ArmorStand(EntityType.ARMOR_STAND, test.getLevel());
        var path = new AncientExecutionCameraPath(FORWARD, LEFT);
        test.setBlock(ORIGIN.west(), Blocks.STONE);
        assertFrame(test, path.sample(test.getLevel(), actor, shoulder, impact, 0),
                shoulder.add(2.44, .32, -.84), 52.980114f, 5.327928f, "Blocked weapon side");

        test.setBlock(ORIGIN.west(), Blocks.AIR);
        assertFrame(test, path.sample(test.getLevel(), actor, shoulder, impact, 6),
                shoulder.add(1.90, .17, -.34), 54.80609f, 3.323128f, "Retain the chosen side");

        test.setBlock(ORIGIN.east(), Blocks.STONE);
        test.assertTrue(path.sample(test.getLevel(), actor, shoulder, impact, 6) == null,
                "An obstructed shot jumped to the other side mid-shot");
        test.setBlock(ORIGIN.west(), Blocks.STONE);
        var blocked = new AncientExecutionCameraPath(FORWARD, LEFT);
        test.assertTrue(blocked.sample(test.getLevel(), actor, shoulder, impact, 0) == null,
                "A camera frame was returned with both sides blocked");

        test.setBlock(ORIGIN.west(), Blocks.AIR);
        test.setBlock(ORIGIN.east(), Blocks.AIR);
        test.setBlock(ORIGIN.south(2), Blocks.STONE);
        var hiddenImpact = new AncientExecutionCameraPath(FORWARD, LEFT);
        test.assertTrue(hiddenImpact.sample(test.getLevel(), actor, shoulder, impact, 0) == null,
                "A camera frame was returned with the impact hidden behind a block");
        test.succeed();
    }

    private static void assertFrame(GameTestHelper test, CameraFrame frame, Vec3 position, float yaw, float pitch, String phase) {
        test.assertTrue(frame != null, phase + " did not produce a camera frame");
        test.assertTrue(frame.position().distanceToSqr(position) < 1.0e-12, phase + " moved to " + frame.position());
        test.assertTrue(Math.abs(frame.yaw() - yaw) < 1.0e-4f, phase + " yaw changed to " + frame.yaw());
        test.assertTrue(Math.abs(frame.pitch() - pitch) < 1.0e-4f, phase + " pitch changed to " + frame.pitch());
    }
}
