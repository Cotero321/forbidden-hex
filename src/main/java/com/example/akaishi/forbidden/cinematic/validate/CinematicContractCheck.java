package com.example.akaishi.forbidden.cinematic.validate;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroMachine;
import com.example.akaishi.forbidden.cinematic.AgaitolosIntroStage;
import com.example.akaishi.forbidden.cinematic.CinematicDefinition;
import com.example.akaishi.forbidden.cinematic.CinematicDefinitionLoader;
import com.example.akaishi.forbidden.cinematic.CinematicEvent;
import com.example.akaishi.forbidden.cinematic.IntroScytheContact;
import com.example.akaishi.forbidden.cinematic.StageTrack;
import com.example.akaishi.forbidden.cinematic.StageTrackEvaluator;
import com.google.gson.JsonElement;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Shared by the source-resource QA command and dedicated-server GameTests. */
public final class CinematicContractCheck {
    private static final BigDecimal TICKS_PER_SECOND = BigDecimal.valueOf(20);
    private static final String GEO_MODEL = "software/bernie/geckolib/model/GeoModel";
    private static final List<String> CHANNELS = List.of("position", "rotation", "scale");
    private static final double EPSILON = 1e-5;

    private CinematicContractCheck() {
    }

    public static List<String> check(ResourceLocation id, JsonObject definitionJson, JsonObject presentationJson,
                                     JsonObject stageGeo, JsonObject animations, Map<String, JsonObject> renderGeos) {
        List<String> errors = new ArrayList<>();
        try {
            CinematicDefinition definition = CinematicDefinitionLoader.parseDefinition(id, definitionJson);
            var presentation = CinematicDefinitionLoader.parsePresentation(id, presentationJson);
            Map<String, String> stageBones = bones(stageGeo);
            String camera = presentation.cameraBone();
            String lens = presentation.lensBone().orElse("");
            List<String> cameraBones = lens.isEmpty() ? List.of(camera) : List.of(camera, lens);

            if (!stageBones.containsKey("cg_root") || stageBones.get("cg_root") != null) {
                errors.add("stage geo: cg_root must be a root bone");
            }
            for (String name : cameraBones) {
                if (!"cg_root".equals(stageBones.get(name))) {
                    errors.add("stage geo: " + name + " must be a direct child of cg_root");
                }
            }
            for (var bone : stageBones.entrySet()) {
                String name = bone.getKey();
                if (!name.equals("cg_root") && (name.startsWith("cg_") || name.equals("victim_root")
                        || name.equals("mount_target")) && !"cg_root".equals(bone.getValue())) {
                    errors.add("stage geo: " + name + " must be a direct child of cg_root");
                }
            }
            var bakedGeo = new BakedModelFactory.Builtin().constructGeoModel(
                    GeometryTree.fromModel(JsonUtil.GEO_GSON.fromJson(stageGeo, Model.class)));
            Map<String, GeoBone> tracks = new HashMap<>();
            for (String name : stageBones.keySet()) {
                tracks.put(name, bakedGeo.getBone(name).orElseThrow(() ->
                        new IllegalArgumentException("stage geo: GeckoLib did not bake bone " + name)));
            }

            for (var renderGeo : renderGeos.entrySet()) {
                for (String name : bones(renderGeo.getValue()).keySet()) {
                    if (name.startsWith("cg_") || name.startsWith("victim_") || name.startsWith("mount_")
                            || cameraBones.contains(name)) {
                        errors.add(renderGeo.getKey() + ": BOSS render geo contains stage bone " + name);
                    } else {
                        tracks.putIfAbsent(name, new GeoBone(null, name, null, null, null, null));
                    }
                }
            }

            boolean intro = id.equals(new ResourceLocation("forbidden_hex", "agaitolos/intro"));
            checkClip(definition.clip(), definition.durationTicks(), definition.events(), tracks, cameraBones,
                    definition.end().get("victim"), animations, intro, errors);
            for (CinematicDefinition.Branch branch : definition.branches().values()) {
                checkClip(branch.clip(), branch.durationTicks(), branch.events(), tracks, cameraBones,
                        definition.end().get("victim"), animations, false, errors);
            }
            if (intro) {
                checkIntro(definition, presentation, errors);
            }
        } catch (RuntimeException ex) {
            errors.add(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        }
        return withContext(id, errors);
    }

    private static List<String> withContext(ResourceLocation id, List<String> errors) {
        return errors.stream().map(error -> id + " / " + error).toList();
    }

    private static void checkIntro(CinematicDefinition definition, CinematicDefinition.Presentation presentation,
                                   List<String> errors) {
        if (!IntroScytheContact.GEO.equals(presentation.geo())) {
            errors.add("intro: geo must match bundled scythe contact geometry " + IntroScytheContact.GEO);
        }
        var bossRole = definition.roles().get("boss");
        if (bossRole == null || !bossRole.required()) errors.add("intro: roles.boss.required must be true");
        int duration = AgaitolosIntroMachine.INTRO_DURATION_TICKS;
        if (definition.durationTicks() != duration) {
            errors.add("intro: duration_ticks must be " + duration);
        }
        checkIntroEvent(definition, "respawn_begin", CinematicEvent.Type.CUSTOM, 0, true, errors);
        checkIntroEvent(definition, "court_ignite_sfx", CinematicEvent.Type.SOUND, 0, false, errors);
        checkIntroEvent(definition, IntroScytheContact.IMPACT_EVENT, CinematicEvent.Type.CUSTOM,
                IntroScytheContact.TICK, false, errors);
        checkIntroEvent(definition, IntroScytheContact.SOUND_EVENT, CinematicEvent.Type.SOUND,
                IntroScytheContact.TICK, false, errors);
        checkIntroEvent(definition, "rift_open", CinematicEvent.Type.CUSTOM, 160, false, errors);
        checkIntroEvent(definition, "scythe_flight", CinematicEvent.Type.CUSTOM, 188, false, errors);
        checkIntroEvent(definition, "scythe_catch", CinematicEvent.Type.SOUND, 240, false, errors);
        checkIntroEvent(definition, "court_wave", CinematicEvent.Type.CUSTOM, 292, false, errors);
        checkIntroEvent(definition, "right_step_1", CinematicEvent.Type.SOUND, 118, false, errors);
        checkIntroEvent(definition, "left_step_1", CinematicEvent.Type.SOUND, 150, false, errors);
        checkIntroEvent(definition, "right_step_2", CinematicEvent.Type.SOUND, 182, false, errors);
        checkIntroEvent(definition, "left_step_2", CinematicEvent.Type.SOUND, 214, false, errors);
        checkIntroEvent(definition, "right_step_3", CinematicEvent.Type.SOUND, 238, false, errors);
        checkIntroEvent(definition, "banner_cue", CinematicEvent.Type.CUSTOM, AgaitolosIntroMachine.BANNER_TICK, false, errors);
        checkIntroEvent(definition, "release", CinematicEvent.Type.RELEASE, duration, true, errors);
        if (presentation.blendOutTicks() != AgaitolosIntroMachine.CAMERA_RETURN_TICKS) {
            errors.add("intro: blend_out_ticks must be " + AgaitolosIntroMachine.CAMERA_RETURN_TICKS);
        }

        var subtitles = presentation.subtitles();
        if (subtitles.size() != 3) {
            errors.add("intro: expected three subtitle lines");
            return;
        }
        int[][] captionWindows = {{16, 78}, {86, 158}, {312, 364}};
        for (int index = 0; index < subtitles.size(); index++) {
            var line = subtitles.get(index);
            int number = index + 1;
            int[] window = captionWindows[index];
            if (!line.key().equals("cinematic.forbidden_hex.agaitolos.intro.line" + number)
                    || line.tick() != window[0] || line.until() != window[1]) {
                errors.add("intro: subtitle " + number + " must use its key and span " + window[0] + "–" + window[1]);
            }
        }
    }

    private static void checkIntroEvent(CinematicDefinition definition, String name, CinematicEvent.Type type,
                                        int tick, boolean mandatory, List<String> errors) {
        var events = definition.events().stream().filter(event -> eventName(event).equals(name)
                || type == CinematicEvent.Type.RELEASE && event.type() == type).toList();
        if (events.size() != 1 || events.get(0).tick() != tick || !eventName(events.get(0)).equals(name)
                || events.get(0).type() != type || events.get(0).mandatory() != mandatory) {
            errors.add("intro: expected one " + (mandatory ? "mandatory " : "optional ") + name + " at tick " + tick);
        } else if (type == CinematicEvent.Type.SOUND) {
            JsonElement audience = events.get(0).parameters().get("audience");
            if (audience == null || !"nearby".equals(audience.getAsString())) {
                errors.add("intro: " + name + " must retain nearby audience");
            }
        }
    }

    private static Map<String, String> bones(JsonObject geo) {
        Map<String, String> bones = new LinkedHashMap<>();
        for (JsonElement geometry : geo.getAsJsonArray("minecraft:geometry")) {
            for (JsonElement element : geometry.getAsJsonObject().getAsJsonArray("bones")) {
                JsonObject bone = element.getAsJsonObject();
                String name = bone.get("name").getAsString();
                if (bones.containsKey(name)) {
                    throw new IllegalArgumentException("geo: duplicate bone " + name);
                }
                bones.put(name, bone.has("parent") ? bone.get("parent").getAsString() : null);
            }
        }
        return bones;
    }

    private static void checkClip(String name, int duration, List<CinematicEvent> events, Map<String, GeoBone> bones,
                                  List<String> cameraBones, Vec3 victimOffset, JsonObject animationFile,
                                  boolean intro, List<String> errors) {
        try {
            JsonObject clip = animationFile.getAsJsonObject("animations").getAsJsonObject(name);
            if (clip == null) {
                errors.add(name + ": clip is missing");
                return;
            }
            if (!clip.has("animation_length") || toTicks(clip.get("animation_length").getAsString())
                    .compareTo(BigDecimal.valueOf(duration)) != 0) {
                errors.add(name + ": animation_length × 20 must equal duration_ticks " + duration);
            }
            JsonObject animatedBones = clip.has("bones") ? clip.getAsJsonObject("bones") : new JsonObject();
            if (animatedBones.has("cg_root")) {
                errors.add(name + ": cg_root must stay static");
            }

            Set<BigDecimal> cameraKeys = new TreeSet<>();
            for (String bone : cameraBones) {
                cameraKeys.addAll(transformTicks(animatedBones.getAsJsonObject(bone)));
            }
            checkTimeline(name, clip.getAsJsonObject("timeline"), events, cameraKeys, duration, errors);

            // Bake just the referenced clip since this file can include non-cinematic BOSS animations.
            JsonObject selected = new JsonObject();
            selected.add(name, clip);
            Animation animation = JsonUtil.GEO_GSON.fromJson(selected, BakedAnimations.class).getAnimation(name);
            Map<String, StageTrack> stageTracks = new HashMap<>();
            for (var entry : animatedBones.entrySet()) {
                String bone = entry.getKey();
                JsonObject channels = entry.getValue().getAsJsonObject();
                if (channels.has("timeline") || channels.has("instructions")) {
                    errors.add(name + " / " + bone + ": put instructions in the clip timeline");
                }
                for (BigDecimal tick : transformTicks(channels)) {
                    if (tick.signum() < 0 || tick.compareTo(BigDecimal.valueOf(duration)) > 0) {
                        errors.add(name + " / " + bone + ": transform key outside clip at tick " + tick.toPlainString());
                    }
                }
                GeoBone rest = bones.get(bone);
                if (rest == null) {
                    errors.add(name + ": unknown animated bone " + bone);
                    // Validate Molang even when the referenced bone is missing.
                    rest = new GeoBone(null, bone, null, null, null, null);
                }
                stageTracks.put(bone, StageTrack.fromBaked(rest, animation, cameraBones.contains(bone)));
            }
            if (intro) checkCourtTracks(bones, animation, errors);
            else checkPositions(name, duration, animation, bones, stageTracks, cameraBones.get(0),
                        victimOffset, cameraKeys, errors);
        } catch (RuntimeException ex) {
            errors.add(name + ": " + (ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage()));
        }
    }

    private static void checkCourtTracks(Map<String, GeoBone> bones, Animation animation, List<String> errors) {
        var root = bones.get("cg_root");
        var contact = IntroScytheContact.sample(root, bones.get(IntroScytheContact.BONE), animation);
        if (contact.lengthSqr() > .001) errors.add("intro: cg_scythe_contact must meet K at tick 290");
        for (String name : List.of("cg_actor_origin", "cg_flight_grip", "cg_crown_top", "cg_eye_center",
                "cg_grip_anchor", "cg_blade_envelope")) {
            var marker = bones.get(name);
            if (marker == null || marker.getParent() != root) errors.add("intro: missing stage marker " + name);
        }
        var shortStage = new com.example.akaishi.forbidden.cinematic.StageAnchor(Vec3.ZERO, 0);
        for (int step = 0; step < 430 * 4; step++) {
            var shot = AgaitolosIntroStage.camera(shortStage, step / 4.0, false, AgaitolosIntroStage.GRIP,
                    new Vec3(0, 7.5, 0));
            if (shot.view().position().lengthSqr() > 32 * 32) {
                errors.add("intro: short-track camera must stay within 32 blocks of K");
                break;
            }
        }
    }

    private static Set<BigDecimal> transformTicks(JsonObject channels) {
        Set<BigDecimal> ticks = new TreeSet<>();
        if (channels == null) {
            return ticks;
        }
        for (String channel : CHANNELS) {
            JsonElement keys = channels.get(channel);
            if (keys == null) {
                continue;
            }
            if (!keys.isJsonObject() || keys.getAsJsonObject().has("vector")
                    || keys.getAsJsonObject().has("pre") || keys.getAsJsonObject().has("post")) {
                ticks.add(BigDecimal.ZERO);
            } else {
                keys.getAsJsonObject().keySet().forEach(time -> ticks.add(toTicks(time)));
            }
        }
        return ticks;
    }

    private static BigDecimal toTicks(String seconds) {
        return new BigDecimal(seconds).multiply(TICKS_PER_SECOND).stripTrailingZeros();
    }

    private static void checkTimeline(String clip, JsonObject timeline, List<CinematicEvent> events,
                                      Set<BigDecimal> cameraKeys, int duration, List<String> errors) {
        Map<Marker, Integer> unmatched = new LinkedHashMap<>();
        for (CinematicEvent event : events) {
            BigDecimal tick = BigDecimal.valueOf(event.tick()).stripTrailingZeros();
            unmatched.merge(new Marker(eventName(event), tick), 1, Integer::sum);
        }
        if (timeline != null) {
            Set<BigDecimal> cuts = new TreeSet<>();
            for (var frame : timeline.entrySet()) {
                BigDecimal tick = toTicks(frame.getKey());
                if (tick.signum() < 0 || tick.compareTo(BigDecimal.valueOf(duration)) > 0) {
                    errors.add(clip + ": instruction outside clip at tick " + tick.toPlainString());
                }
                JsonElement value = frame.getValue();
                JsonArray scripts = value.isJsonArray() ? value.getAsJsonArray() : new JsonArray();
                if (!value.isJsonArray()) {
                    scripts.add(value);
                }
                for (JsonElement script : scripts) {
                    for (String token : script.getAsString().split(";", -1)) {
                        String instruction = token.strip();
                        if (instruction.equals("cam_cut")) {
                            if (!cuts.add(tick)) {
                                errors.add(clip + ": duplicate cam_cut at tick " + tick.toPlainString());
                            }
                            if (!cameraKeys.contains(tick)) {
                                errors.add(clip + ": cam_cut at tick " + tick.toPlainString() + " needs a camera or lens keyframe");
                            }
                        }
                        if (instruction.startsWith("event:")) {
                            Marker marker = new Marker(instruction.substring("event:".length()), tick);
                            if (unmatched.computeIfPresent(marker, (key, count) -> count - 1) == null) {
                                errors.add(clip + ": unexpected " + marker);
                            }
                        }
                    }
                }
            }
        }
        unmatched.forEach((marker, count) -> {
            if (count > 0) {
                errors.add(clip + ": missing " + marker + " (" + count + ")");
            } else if (count < 0) {
                errors.add(clip + ": duplicate " + marker);
            }
        });
    }

    private static String eventName(CinematicEvent event) {
        JsonElement name = event.parameters().get("name");
        return name == null ? event.type().name().toLowerCase(Locale.ROOT) : name.getAsString();
    }

    private static void checkPositions(String clip, int duration, Animation animation, Map<String, GeoBone> bones,
                                       Map<String, StageTrack> tracks, String cameraName, Vec3 victimOffset,
                                       Set<BigDecimal> cameraKeys, List<String> errors) {
        GeoBone root = bones.get("cg_root");
        GeoBone camera = bones.get(cameraName);
        if (root == null || camera == null || camera.getParent() != root) {
            return; // The geometry diagnostics already identify this pair.
        }
        Vec3 pivot = new Vec3(root.getPivotX(), root.getPivotY(), root.getPivotZ());
        StageTrack cameraTrack = tracks.computeIfAbsent(cameraName, ignored -> StageTrack.fromBaked(camera, animation, true));
        Set<Double> samples = new TreeSet<>();
        int steps = (int) Math.min(40_000L, duration * 4L);
        for (int step = 0; step <= steps; step++) {
            samples.add((double) step * duration / steps);
        }
        for (BigDecimal key : cameraKeys) {
            double tick = key.doubleValue();
            samples.add(tick);
            samples.add(Math.nextDown(tick));
        }
        for (double tick : samples) {
            double distance = StageTrackEvaluator.sample(cameraTrack, tick).positionRelativeTo(pivot).length();
            if (!Double.isFinite(distance) || distance > 32 + EPSILON) {
                errors.add(clip + ": camera exceeds 32 blocks from cg_root at tick " + tick + " (" + distance + ")");
                break;
            }
        }
        if (victimOffset != null) {
            GeoBone victim = bones.get("victim_root");
            if (victim == null || victim.getParent() != root) {
                errors.add(clip + ": end.victim_offset needs victim_root directly under cg_root");
                return;
            }
            StageTrack track = tracks.computeIfAbsent("victim_root", ignored -> StageTrack.fromBaked(victim, animation));
            Vec3 end = StageTrackEvaluator.sample(track, duration).positionRelativeTo(pivot);
            if (end.distanceTo(victimOffset) > EPSILON) {
                errors.add(clip + ": end.victim_offset " + victimOffset + " differs from final victim_root " + end);
            }
        }
    }

    /** Inspect bytecode without linking client model classes on a dedicated server. */
    public static void checkBossModel(ClassLoader classes, String modelClass) throws IOException {
        String current = modelClass.replace('.', '/');
        while (!current.equals(GEO_MODEL)) {
            if (current.equals("java/lang/Object")) {
                throw new IllegalArgumentException(modelClass + ": expected a GeckoLib GeoModel");
            }
            current = inspectModelClass(classes, current);
        }
    }

    static String inspectModelClass(ClassLoader classes, String name) throws IOException {
        try (InputStream input = classes.getResourceAsStream(name + ".class")) {
            if (input == null) {
                throw new IOException("Missing model class " + name.replace('/', '.'));
            }
            ClassReader model = new ClassReader(input);
            model.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String method, String descriptor, String signature,
                                                 String[] exceptions) {
                    if (method.equals("crashIfBoneMissing") && descriptor.equals("()Z")
                            && (access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) == 0) {
                        throw new IllegalArgumentException(name.replace('/', '.') + ": overrides crashIfBoneMissing()");
                    }
                    return null;
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return model.getSuperName();
        }
    }

    private record Marker(String name, BigDecimal tick) {
        @Override
        public String toString() {
            return "event:" + name + "; at tick " + tick.toPlainString();
        }
    }
}
