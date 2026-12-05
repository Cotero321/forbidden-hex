package com.example.akaishi.forbidden.cinematic;

import com.eliotlash.mclib.math.Constant;
import com.eliotlash.mclib.math.IValue;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.EasingType;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.core.keyframe.Keyframe;
import software.bernie.geckolib.core.keyframe.KeyframeStack;
import software.bernie.geckolib.core.molang.expressions.MolangValue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The rest transform and numeric GeckoLib channels for one stage bone. */
public final class StageTrack {
    static final String CAMERA = "cg_camera";
    static final String LENS = "cg_lens";

    final double durationTicks;
    final Vec3 pivot;
    final Vec3 restRotation;
    final Channels position;
    final Channels rotation;
    final Channels scale;

    private StageTrack(GeoBone bone, Animation clip, BoneAnimation animation, double[] cameraCuts) {
        String context = clip.name() + " / " + bone.getName();
        durationTicks = clip.length();
        if (!Double.isFinite(durationTicks) || durationTicks <= 0) {
            throw new IllegalArgumentException(context + ": invalid clip length");
        }
        pivot = new Vec3(bone.getPivotX(), bone.getPivotY(), bone.getPivotZ());
        restRotation = new Vec3(bone.getRotX(), bone.getRotY(), bone.getRotZ());
        if (!finite(pivot) || !finite(restRotation)) {
            throw new IllegalArgumentException(context + ": invalid rest transform");
        }
        position = channels(animation == null ? null : animation.positionKeyFrames(), cameraCuts, context + ".position");
        rotation = channels(animation == null ? null : animation.rotationKeyFrames(), cameraCuts, context + ".rotation");
        scale = channels(animation == null ? null : animation.scaleKeyFrames(), cameraCuts, context + ".scale");
    }

    /** Capture a bone from the baked rest geometry before any controller mutates it. */
    public static StageTrack fromBaked(GeoBone restBone, Animation clip) {
        return fromBaked(restBone, clip, CAMERA.equals(restBone.getName()) || LENS.equals(restBone.getName()));
    }

    /** Set cameraTrack for a camera or lens with a custom name in the presentation. */
    public static StageTrack fromBaked(GeoBone restBone, Animation clip, boolean cameraTrack) {
        BoneAnimation animation = Arrays.stream(clip.boneAnimations())
                .filter(track -> track.boneName().equals(restBone.getName()))
                .findFirst().orElse(null);
        double[] cuts = cameraTrack ? Arrays.stream(clip.keyFrames().customInstructions())
                .filter(key -> Arrays.stream(key.getInstructions().split(";"))
                        .anyMatch(instruction -> instruction.strip().equals("cam_cut")))
                .mapToDouble(key -> key.getStartTick()).sorted().toArray() : new double[0];
        for (double cut : cuts) {
            if (!Double.isFinite(cut) || cut < 0 || cut > clip.length()) {
                throw new IllegalArgumentException(clip.name() + ": invalid cam_cut tick " + cut);
            }
        }
        return new StageTrack(restBone, clip, animation, cuts);
    }

    private static boolean finite(Vec3 vector) {
        return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
    }

    private static Channels channels(KeyframeStack<Keyframe<IValue>> stack, double[] cuts, String context) {
        if (stack == null) {
            return new Channels(List.of(), List.of(), List.of());
        }
        return new Channels(segments(stack.xKeyframes(), cuts, context + ".x"),
                segments(stack.yKeyframes(), cuts, context + ".y"),
                segments(stack.zKeyframes(), cuts, context + ".z"));
    }

    private static List<Segment> segments(List<Keyframe<IValue>> keys, double[] cuts, String context) {
        List<Segment> segments = new ArrayList<>(keys.size());
        double end = 0;
        double previousBoundary = 0;
        for (Keyframe<IValue> key : keys) {
            double length = key.length();
            end += length;
            if (length < 0 || !Double.isFinite(end)) {
                throw new IllegalArgumentException(context + ": invalid keyframe length");
            }
            Double easingArgument = key.easingArgs().isEmpty() ? null : numeric(key.easingArgs().get(0), context);
            double cut = findCut(cuts, end);
            double boundary = Double.isNaN(cut) ? end : cut;
            segments.add(new Segment(boundary, boundary - previousBoundary,
                    numeric(key.startValue(), context), numeric(key.endValue(), context),
                    key.easingType(), easingArgument, length > 0 && !Double.isNaN(cut)));
            previousBoundary = boundary;
        }
        return List.copyOf(segments);
    }

    private static double findCut(double[] cuts, double end) {
        // Durations are summed by GeckoLib. An exported decimal tick can land a few ULPs away.
        int next = Arrays.binarySearch(cuts, end - 1e-8);
        int index = next >= 0 ? next : -next - 1;
        return index < cuts.length && cuts[index] <= end + 1e-8 ? cuts[index] : Double.NaN;
    }

    private static double numeric(IValue value, String context) {
        // The adapter wraps position and scale literals in MolangValue. Constant rotations are already radians.
        if (value instanceof Constant || value instanceof MolangValue expression && expression.isConstant()) {
            double number = value.get();
            if (Double.isFinite(number)) {
                return number;
            }
        }
        throw new IllegalArgumentException(context + ": expected a finite baked numeric keyframe");
    }

    record Channels(List<Segment> x, List<Segment> y, List<Segment> z) {
    }

    record Segment(double endTick, double length, double startValue, double endValue, EasingType easing,
                   Double easingArgument, boolean cutAtEnd) {
    }
}
