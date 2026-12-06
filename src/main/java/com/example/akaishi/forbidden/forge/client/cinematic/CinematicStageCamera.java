package com.example.akaishi.forbidden.forge.client.cinematic;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroMachine;
import com.example.akaishi.forbidden.cinematic.AgaitolosIntroStage;
import com.example.akaishi.forbidden.cinematic.CinematicDefinition;
import com.example.akaishi.forbidden.cinematic.StageTrack;
import com.example.akaishi.forbidden.cinematic.StageTrackEvaluator;
import com.example.akaishi.forbidden.cinematic.camera.CameraFrame;
import com.example.akaishi.forbidden.cinematic.net.CinematicStartS2C;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.core.animation.Animation;

import java.util.EnumMap;
import java.util.Map;

record CinematicStageCamera(StageTrack camera, StageTrack lens, Vec3 root, Map<Marker, StageTrack> markers) {
    enum Marker {
        CROWN("cg_crown_top"), EYES("cg_eye_center"), GRIP("cg_grip_anchor"),
        BLADE("cg_blade_envelope"), CONTACT("cg_scythe_contact"),
        FLIGHT_GRIP("cg_flight_grip"), ACTOR_ORIGIN("cg_actor_origin");

        final String bone;

        Marker(String bone) {
            this.bone = bone;
        }
    }

    static CinematicStageCamera load(CinematicStartS2C start, CinematicDefinition.Presentation definition) {
        var model = GeckoLibCache.getBakedModels().get(definition.geo());
        Animation clip = findAnimation(start);
        if (model == null || clip == null) throw new IllegalArgumentException("Missing stage geometry or clip " + start.clip());
        if (Math.abs(clip.length() - start.durationTicks()) > 1e-6)
            throw new IllegalArgumentException("Clip length differs from server timeline");
        if (start.definitionId().equals(AgaitolosIntroMachine.CINEMATIC_ID)
                && definition.blendOutTicks() != AgaitolosIntroMachine.CAMERA_RETURN_TICKS)
            throw new IllegalArgumentException("Intro camera return must last 10 ticks");
        var stage = model.getBone("cg_root").orElseThrow(() -> new IllegalArgumentException("Missing cg_root"));
        var camera = model.getBone(definition.cameraBone())
                .orElseThrow(() -> new IllegalArgumentException("Missing camera bone " + definition.cameraBone()));
        StageTrack lens = definition.lensBone().map(name -> StageTrack.fromBaked(model.getBone(name)
                .orElseThrow(() -> new IllegalArgumentException("Missing lens bone " + name)), clip, true)).orElse(null);
        var markers = new EnumMap<Marker, StageTrack>(Marker.class);
        for (Marker marker : Marker.values()) {
            model.getBone(marker.bone).filter(bone -> bone.getParent() == stage)
                    .ifPresent(bone -> markers.put(marker, StageTrack.fromBaked(bone, clip, false)));
        }
        if (start.definitionId().equals(AgaitolosIntroMachine.CINEMATIC_ID)
                && !markers.keySet().containsAll(java.util.EnumSet.allOf(Marker.class))) {
            throw new IllegalArgumentException("Incomplete Agaitolos court stage markers");
        }
        return new CinematicStageCamera(StageTrack.fromBaked(camera, clip, true), lens,
                new Vec3(stage.getPivotX(), stage.getPivotY(), stage.getPivotZ()), markers);
    }

    Vec3 marker(CinematicClient.Frame frame, Marker marker) {
        return marker(frame, marker, frame.clipTick());
    }

    Vec3 marker(CinematicClient.Frame frame, Marker marker, double tick) {
        StageTrackEvaluator.Pose pose = markerPose(marker, tick);
        if (pose == null) return null;
        var position = pose.positionRelativeTo(root);
        return frame.start().anchor().toWorld(position.scale(frame.start().stageScale()));
    }

    StageTrackEvaluator.Pose markerPose(Marker marker, double tick) {
        StageTrack track = markers.get(marker);
        return track == null ? null : StageTrackEvaluator.sample(track, tick);
    }

    /** Returns the marker in full-size court coordinates before any compact-stage transform. */
    Vec3 stageMarker(Marker marker, double tick, Vec3 fallback) {
        var pose = markerPose(marker, tick);
        return pose == null ? fallback : pose.positionRelativeTo(root).scale(4);
    }

    static Animation findAnimation(CinematicStartS2C start) {
        var files = GeckoLibCache.getBakedAnimations();
        ResourceLocation id = start.animation();
        var animations = files.get(id);
        if (animations == null && !id.getPath().startsWith("animations/")) {
            animations = files.get(id.withPath("animations/" + id.getPath() + ".animation.json"));
        }
        return animations == null ? null : animations.getAnimation(start.clip());
    }

    Sample sample(CinematicClient.Frame frame) {
        var start = frame.start();
        if (start.definitionId().equals(AgaitolosIntroMachine.CINEMATIC_ID)) {
            Vec3 grip = stageMarker(Marker.FLIGHT_GRIP, AgaitolosIntroStage.CATCH_TICK, AgaitolosIntroStage.GRIP);
            Vec3 eyes = stageMarker(Marker.EYES, 370, new Vec3(0, 7.5, 0));
            var shot = AgaitolosIntroStage.camera(start.anchor(), frame.clipTick(), frame.closeCourt(), grip, eyes);
            return new Sample(shot.view(), 0, shot.fov());
        }
        var pose = StageTrackEvaluator.sample(camera, frame.clipTick());
        Vec3 position = start.anchor().toWorld(pose.positionRelativeTo(root).scale(start.stageScale()));

        // The authored camera faces +Z. Extract look and up after the proven GeckoLib Z/Y/X rotation.
        var rotation = pose.orientation();
        Vector3d forward = rotation.transform(new Vector3d(0, 0, 1));
        Vector3d up = rotation.transform(new Vector3d(0, 1, 0));
        double horizontal = Math.hypot(forward.x, forward.z);
        double yaw = horizontal < 1e-8 ? -pose.rotation().y : Math.atan2(-forward.x, forward.z);
        double pitch = Math.atan2(-forward.y, horizontal);
        Vec3 cameraRight = new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
        Vec3 cameraUp = new Vec3(forward.x, forward.y, forward.z).cross(cameraRight);
        double roll = Math.atan2(-cameraRight.dot(new Vec3(up.x, up.y, up.z)), cameraUp.dot(new Vec3(up.x, up.y, up.z)));
        double baseFov = frame.definition().baseFov();
        double fov = lens == null ? baseFov : StageTrackEvaluator.lensFov(lens, frame.clipTick(), baseFov);

        return new Sample(new CameraFrame(position,
                Mth.wrapDegrees((float) Math.toDegrees(yaw) + start.anchor().yaw()),
                (float) Math.toDegrees(pitch)), (float) Math.toDegrees(roll), fov);
    }

    record Sample(CameraFrame camera, float roll, double fov) {}
}
