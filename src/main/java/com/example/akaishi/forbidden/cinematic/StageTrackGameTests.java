package com.example.akaishi.forbidden.cinematic;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.EasingType;
import software.bernie.geckolib.core.keyframe.AnimationPoint;
import software.bernie.geckolib.core.keyframe.KeyframeStack;
import software.bernie.geckolib.core.object.Axis;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class StageTrackGameTests {
    private static final double EPSILON = 1e-6;
    private static final String GEO = """
            {
              "format_version":"1.12.0",
              "minecraft:geometry":[{
                "description":{"identifier":"geometry.cg_test","texture_width":16,"texture_height":16},
                "bones":[
                  {"name":"cg_root","pivot":[-4,8,16]},
                  {"name":"cg_camera","parent":"cg_root","pivot":[-12,32,-48],"rotation":[-5,7,9]},
                  {"name":"cg_lens","parent":"cg_root","pivot":[0,0,0]},
                  {"name":"cg_scythe_contact","parent":"cg_root","pivot":[-12,8,16]},
                  {"name":"victim_root","parent":"cg_root","pivot":[0,0,0]}
                ]
              }]
            }
            """;
    private static final String ANIMATION = """
            {
              "axis_fixture":{
                "animation_length":2.5,
                "bones":{
                  "cg_camera":{
                    "position":{
                      "0":{"vector":[0,0,0]},
                      "0.5":{"vector":[-16,4,12],"easing":"easeInQuad"},
                      "1":{"vector":[8,12,20]},
                      "2":{"vector":[-32,-12,28]}
                    },
                    "rotation":{
                      "0":{"vector":[-15,-25,35]},
                      "0.5":{"vector":[-25,35,-20],"easing":"easeOutBack","easingArgs":[2.0]},
                      "1":{"vector":[30,-15,42]}
                    },
                    "scale":{
                      "0":{"vector":[1,1,1]},
                      "1":{"vector":[1.2,0.9,1.1],"easing":"step","easingArgs":[4]}
                    }
                  },
                  "cg_lens":{
                    "position":{
                      "0":{"vector":[-70,0,0]},
                      "1":{"vector":[-45,0,0]}
                    }
                  },
                  "cg_scythe_contact":{
                    "position":{"0":[0,0,0],"2":[-24,8,-16],"2.5":[-48,16,-32]}
                  },
                  "victim_root":{
                    "position":{
                      "0":{"vector":[0,0,0]},
                      "1":{"vector":[-20,0,0]}
                    }
                  }
                }
              }
            }
            """;

    private StageTrackGameTests() {
    }

    @GameTest(template = "brewing_empty")
    public static void stage_track_matches_geckolib_keyframes_and_bone_matrix(GameTestHelper helper) throws Exception {
        Animation clip = bake(ANIMATION);
        BakedGeoModel geo = geometry();
        GeoBone camera = geo.getBone("cg_camera").orElseThrow();
        StageTrack track = StageTrack.fromBaked(camera, clip);
        StageTrack lens = StageTrack.fromBaked(geo.getBone("cg_lens").orElseThrow(), clip);
        var cameraKeys = Arrays.stream(clip.boneAnimations()).filter(bone -> bone.boneName().equals("cg_camera"))
                .findFirst().orElseThrow();
        var lensKeys = Arrays.stream(clip.boneAnimations()).filter(bone -> bone.boneName().equals("cg_lens"))
                .findFirst().orElseThrow();
        helper.assertTrue(cameraKeys.positionKeyFrames().xKeyframes().get(1).easingType() == EasingType.EASE_IN_QUAD
                && cameraKeys.rotationKeyFrames().xKeyframes().get(1).easingType() == EasingType.EASE_OUT_BACK
                && cameraKeys.scaleKeyFrames().xKeyframes().get(1).easingArgs().size() == 1, "Fixture did not bake its easing");
        var controller = new AnimationController<GeoAnimatable>(null, state -> PlayState.CONTINUE);
        Method point = AnimationController.class.getDeclaredMethod("getAnimationPointAtTick",
                List.class, double.class, boolean.class, Axis.class);
        point.setAccessible(true);

        Vec3 rootPivot = new Vec3(4, 8, 16);
        assertVector(helper, StageTrackEvaluator.sample(track, 0).positionRelativeTo(rootPivot),
                new Vec3(.5, 1.5, -4), "nonzero root pivot and model-to-block units");
        assertVector(helper, StageTrackEvaluator.sample(track, 0).rotation(),
                new Vec3(Math.toRadians(20), Math.toRadians(18), Math.toRadians(44)), "static and animated XYZ signs");

        for (double tick : new double[]{0, 1.75, 4.5, 9.999, 10, 10.125, 18, 19.999, 20, 40, 49.5, 50}) {
            StageTrackEvaluator.Pose pose = StageTrackEvaluator.sample(track, tick);
            Vec3 position = reference(cameraKeys.positionKeyFrames(), false, tick, controller, point);
            Vec3 rotation = reference(cameraKeys.rotationKeyFrames(), true, tick, controller, point);
            Vec3 scale = reference(cameraKeys.scaleKeyFrames(), false, tick, controller, point);
            assertVector(helper, pose.displacement(), new Vec3(-position.x, position.y, position.z), "position at " + tick);
            assertVector(helper, pose.scale(), scale, "scale at " + tick);
            assertNear(helper, StageTrackEvaluator.lensFov(lens, tick, 71),
                    -reference(lensKeys.positionKeyFrames(), false, tick, controller, point).x, "FOV at " + tick);

            // RenderUtils.rotateMatrixAroundBone multiplies Z, Y, X. Its PoseStack is client-only.
            Matrix3d matrix = new Matrix3d()
                    .rotateZ(camera.getRotZ() + rotation.z)
                    .rotateY(camera.getRotY() + rotation.y)
                    .rotateX(camera.getRotX() + rotation.x);
            for (Vector3d axis : List.of(new Vector3d(0, 0, 1), new Vector3d(0, 1, 0))) {
                Vector3d expected = matrix.transform(new Vector3d(axis));
                Vector3d actual = pose.orientation().transform(new Vector3d(axis));
                assertVector(helper, new Vec3(actual.x, actual.y, actual.z),
                        new Vec3(expected.x, expected.y, expected.z), "GeckoLib ZYX matrix at " + tick);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void stage_track_cuts_only_camera_and_lens(GameTestHelper helper) {
        Animation cut = bake(ANIMATION.replace("\"animation_length\":2.5,",
                "\"animation_length\":2.5,\"timeline\":{\"1.0\":\"event:landing; cam_cut;\"},"));
        BakedGeoModel geo = geometry();
        StageTrack camera = StageTrack.fromBaked(geo.getBone("cg_camera").orElseThrow(), cut);
        StageTrack lens = StageTrack.fromBaked(geo.getBone("cg_lens").orElseThrow(), cut);
        StageTrack actor = StageTrack.fromBaked(geo.getBone("victim_root").orElseThrow(), cut);
        assertNear(helper, StageTrackEvaluator.sample(camera, 19.999).displacement().x, 16, "camera before cut");
        assertNear(helper, StageTrackEvaluator.sample(camera, 20).displacement().x, -8, "camera at cut");
        assertNear(helper, StageTrackEvaluator.sample(camera, 25).displacement().x, 2, "next segment");
        assertNear(helper, StageTrackEvaluator.lensFov(lens, 19.999, 60), 70, "lens before cut");
        assertNear(helper, StageTrackEvaluator.lensFov(lens, 20, 60), 45, "lens at cut");
        assertNear(helper, StageTrackEvaluator.sample(actor, 19.5).displacement().x, 19.5, "actor still interpolates");
        assertVector(helper, StageTrackEvaluator.sample(actor, -10).scale(), new Vec3(1, 1, 1), "default scale");
        assertNear(helper, StageTrackEvaluator.sample(actor, 900).displacement().x, 20, "held clip end");

        var multiCut = bake("""
                {"axis_fixture":{"animation_length":7,"timeline":{"1.4":"cam_cut;","4":"cam_cut;"},
                   "bones":{"cg_camera":{"position":{"0":[0,0,0],"0.013":[-1,0,0],"1.4":[-16,0,0],
                                                     "3":[-20,0,0],"4":[-32,0,0],"7":[-40,0,0]}}}}}
                """);
        StageTrack shots = StageTrack.fromBaked(geo.getBone("cg_camera").orElseThrow(), multiCut);
        assertNear(helper, StageTrackEvaluator.sample(shots, Math.nextDown(28d)).displacement().x, 1, "before rounded cut");
        assertNear(helper, StageTrackEvaluator.sample(shots, 28).displacement().x, 16, "at rounded cut");
        assertNear(helper, StageTrackEvaluator.sample(shots, Math.nextDown(80d)).displacement().x, 20, "before second cut");
        assertNear(helper, StageTrackEvaluator.sample(shots, 80).displacement().x, 32, "at second cut");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void stage_track_rejects_nonfinite_time_and_dynamic_molang(GameTestHelper helper) {
        GeoBone camera = geometry().getBone("cg_camera").orElseThrow();
        StageTrack track = StageTrack.fromBaked(camera, bake(ANIMATION));
        try {
            StageTrackEvaluator.sample(track, Double.NaN);
            helper.fail("Stage evaluator accepted a nonfinite time");
        } catch (IllegalArgumentException expected) {
            helper.assertTrue(expected.getMessage().contains("finite clip tick"), expected.getMessage());
        }
        Animation dynamic = bake(ANIMATION.replace("[-16,4,12]", "[\"query.anim_time\",4,12]"));
        try {
            StageTrack.fromBaked(camera, dynamic);
            helper.fail("Stage evaluator accepted a world-dependent keyframe");
        } catch (IllegalArgumentException expected) {
            helper.assertTrue(expected.getMessage().contains("cg_camera.position.x"), expected.getMessage());
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void intro_contact_samples_tick_290_and_uses_the_locked_world_transform(GameTestHelper helper) {
        var geo = geometry();
        var root = geo.getBone("cg_root").orElseThrow();
        var bone = geo.getBone(IntroScytheContact.BONE).orElseThrow();
        var animation = bake(ANIMATION.replace("\"animation_length\":2.5", "\"animation_length\":22")
                .replace("\"2\":[-24,8,-16],\"2.5\":[-48,16,-32]", "\"14.5\":[-24,8,-16],\"22\":[-48,16,-32]"));
        Vec3 local = IntroScytheContact.sample(root, bone, animation);
        assertVector(helper, local, new Vec3(2, .5, -1), "relative offset at tick 290");
        var anchor = new StageAnchor(new Vec3(100, 64, -30), 90);
        assertVector(helper, IntroScytheContact.worldPoint(anchor, 1.5, Optional.of(local)),
                new Vec3(101.5, 64.75, -27), "90 degree Minecraft yaw and non-unit scale");
        assertVector(helper, IntroScytheContact.worldPoint(anchor, 1.5, Optional.empty()),
                anchor.position(), "missing contact preserves the ground cue");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void intro_contact_accepts_static_markers_and_rejects_invalid_ones(GameTestHelper helper) {
        var geo = geometry();
        var root = geo.getBone("cg_root").orElseThrow();
        var bone = geo.getBone(IntroScytheContact.BONE).orElseThrow();
        var staticClip = bake("{\"axis_fixture\":{\"animation_length\":22,\"bones\":{}}}");
        assertVector(helper, IntroScytheContact.sample(root, bone, staticClip),
                new Vec3(.5, 0, 0), "static contact marker");
        try {
            IntroScytheContact.sample(root, null, staticClip);
            helper.fail("Accepted a missing contact bone");
        } catch (IllegalArgumentException expected) {
            helper.assertTrue(expected.getMessage().contains(IntroScytheContact.BONE), expected.getMessage());
        }
        var dynamic = bake(ANIMATION.replace("\"animation_length\":2.5", "\"animation_length\":22")
                .replace("[-24,8,-16]", "[\"query.anim_time\",8,-16]"));
        try {
            IntroScytheContact.sample(root, bone, dynamic);
            helper.fail("Accepted a contact that depends on a client animation context");
        } catch (IllegalArgumentException expected) {
            helper.assertTrue(expected.getMessage().contains(IntroScytheContact.BONE + ".position"),
                    expected.getMessage());
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void packaged_intro_contact_matches_the_authored_landing_point(GameTestHelper helper) {
        var definition = CinematicDefinitionLoader.get(new net.minecraft.resources.ResourceLocation(
                "forbidden_hex", "agaitolos/intro")).orElseThrow();
        var local = IntroScytheContact.load(definition.animation(), definition.clip()).orElseThrow();
        helper.assertTrue(definition.durationTicks() == 440 && IntroScytheContact.TICK == 290,
                "The cinematic must hold its 440-tick duration and 290-tick contact");
        helper.assertTrue(Double.isFinite(local.lengthSqr()) && local.lengthSqr() < 0.001,
                "The contact marker must meet K at the stage root: " + local);
        helper.assertTrue(IntroScytheContact.load(definition.animation(), "missing_contact_fixture").isEmpty(),
                "Missing clip must use the contact fallback");
        helper.succeed();
    }

    private static Animation bake(String json) {
        return JsonUtil.GEO_GSON.fromJson(json, BakedAnimations.class).getAnimation("axis_fixture");
    }

    private static BakedGeoModel geometry() {
        Model model = JsonUtil.GEO_GSON.fromJson(GEO, Model.class);
        return new BakedModelFactory.Builtin().constructGeoModel(GeometryTree.fromModel(model));
    }

    private static Vec3 reference(KeyframeStack<?> channel, boolean rotation, double tick,
                                  AnimationController<?> controller, Method point) throws ReflectiveOperationException {
        return new Vec3(
                referenceAxis(channel.xKeyframes(), Axis.X, rotation, tick, controller, point),
                referenceAxis(channel.yKeyframes(), Axis.Y, rotation, tick, controller, point),
                referenceAxis(channel.zKeyframes(), Axis.Z, rotation, tick, controller, point));
    }

    private static double referenceAxis(List<?> keys, Axis axis, boolean rotation, double tick,
                                        AnimationController<?> controller, Method point) throws ReflectiveOperationException {
        AnimationPoint result = (AnimationPoint) point.invoke(controller, keys, tick, rotation, axis);
        return EasingType.lerpWithOverride(result, null);
    }

    private static void assertVector(GameTestHelper helper, Vec3 actual, Vec3 expected, String context) {
        helper.assertTrue(actual.distanceTo(expected) <= EPSILON, context + ": expected " + expected + " but got " + actual);
    }

    private static void assertNear(GameTestHelper helper, double actual, double expected, String context) {
        helper.assertTrue(Math.abs(actual - expected) <= EPSILON, context + ": expected " + expected + " but got " + actual);
    }
}
