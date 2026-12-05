package com.example.akaishi.forbidden.cinematic;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroMachine;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Optional;

/** Resolves the authoritative intro contact from the same bundled assets on both sides. */
public final class IntroScytheContact {
    public static final int TICK = AgaitolosIntroStage.CONTACT_TICK;
    public static final String BONE = "cg_scythe_contact";
    public static final String IMPACT_EVENT = "scythe_contact";
    public static final String SOUND_EVENT = "scythe_set_sfx";
    public static final ResourceLocation GEO = new ResourceLocation("forbidden_hex", "geo/cinematic/agaitolos_stage.geo.json");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean warned;

    private IntroScytheContact() {}

    public static Optional<Vec3> load(ResourceLocation animation, String clip) {
        try {
            var model = new BakedModelFactory.Builtin().constructGeoModel(
                    GeometryTree.fromModel(JsonUtil.GEO_GSON.fromJson(readBundled(GEO), Model.class)));
            ResourceLocation file = animation.getPath().startsWith("animations/") ? animation
                    : animation.withPath("animations/" + animation.getPath() + ".animation.json");
            JsonObject clips = readBundled(file).getAsJsonObject("animations");
            if (clips == null || !clips.has(clip)) throw new IllegalArgumentException("Missing clip " + clip);
            JsonObject selected = new JsonObject();
            selected.add(clip, clips.get(clip));
            Animation baked = JsonUtil.GEO_GSON.fromJson(selected, BakedAnimations.class).getAnimation(clip);
            if (baked.length() != AgaitolosIntroMachine.INTRO_DURATION_TICKS) {
                throw new IllegalArgumentException("Bundled intro length does not match the server timeline");
            }
            return Optional.of(sample(model.getBone("cg_root").orElse(null), model.getBone(BONE).orElse(null), baked));
        } catch (IOException | RuntimeException exception) {
            warnOnce(animation, clip, exception);
            return Optional.empty();
        }
    }

    private static synchronized void warnOnce(ResourceLocation animation, String clip, Exception exception) {
        if (warned) return;
        warned = true;
        LOGGER.warn("Intro scythe contact unavailable for {} / {}: {}", animation, clip, exception.toString());
    }

    private static JsonObject readBundled(ResourceLocation id) throws IOException {
        var mod = ModList.get().getModFileById(GEO.getNamespace());
        if (mod == null) throw new IOException("Forbidden Hex mod file unavailable");
        // Use the bundled source on both ends so a local resource pack cannot move the ring away from the sound.
        var path = mod.getFile().findResource("assets", id.getNamespace(), id.getPath());
        try (var reader = Files.newBufferedReader(path)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    public static Vec3 sample(GeoBone root, GeoBone contact, Animation animation) {
        if (root == null || root.getParent() != null || contact == null || contact.getParent() != root) {
            throw new IllegalArgumentException(BONE + " must be a direct child of cg_root");
        }
        if (root.getRotX() != 0 || root.getRotY() != 0 || root.getRotZ() != 0
                || Arrays.stream(animation.boneAnimations()).anyMatch(bone -> bone.boneName().equals("cg_root"))) {
            throw new IllegalArgumentException("cg_root must remain stationary and unrotated");
        }
        if (animation.length() < TICK) throw new IllegalArgumentException("Clip does not reach tick " + TICK);
        var pose = StageTrackEvaluator.sample(StageTrack.fromBaked(contact, animation, false), TICK);
        Vec3 pivot = new Vec3(root.getPivotX(), root.getPivotY(), root.getPivotZ());
        Vec3 local = pose.positionRelativeTo(pivot);
        if (!Double.isFinite(local.lengthSqr())) throw new IllegalArgumentException("Nonfinite " + BONE + " offset");
        return local;
    }

    public static Vec3 worldPoint(StageAnchor anchor, double scale, Optional<Vec3> local) {
        return local.map(offset -> anchor.toWorld(offset.scale(scale))).orElse(anchor.position());
    }
}
