package com.example.akaishi.forbidden.forge.client.cinematic;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroCueS2C;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroMachine;
import com.example.akaishi.forbidden.cinematic.AgaitolosIntroStage;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.post.GravitySceneLensRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.core.animation.Animation;

public final class CinematicCueDispatcher {
    private CinematicCueDispatcher() {}

    static void register() {
        com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline.registerWorldGraphPass(new ResourceLocation("forbidden_hex", "cinematic_cues"),
                () -> AgaitolosPrelude.active() || CinematicClient.hasPlayback(),
                (frame, pass) -> render(frame.level(), frame.camera(), frame.poseStack(), frame.partialTick(), pass));
    }

    private static void render(ClientLevel level, Camera camera, PoseStack pose, float partialTick,
            com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.PassContext<com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame> pass) {
        if (level == null) return;
        var prelude = AgaitolosPrelude.sample(level, partialTick);
        if (prelude != null) AgaitolosIntroLayers.renderPrelude(level, camera, pose, prelude, pass);
        var frame = CinematicClient.frame(partialTick).orElse(null);
        if (playingIntro(frame) && frame.clipTick() < AgaitolosIntroStage.RETURN_CUT_TICK) {
            AgaitolosIntroLayers.render(level, camera, pose, frame, partialTick, pass);
        }
    }

    public static boolean hasPlayback() {
        return CinematicClient.hasPlayback();
    }

    public static GravitySceneLensRenderer.Field summonLens(Camera camera, float partialTick) {
        var frame = CinematicClient.frame(partialTick).orElse(null);
        return playingIntro(frame) ? AgaitolosIntroLayers.summonLens(camera, frame) : null;
    }

    static double bannerOpacity(CinematicClient.Frame frame) {
        if (!playingIntro(frame) || !ForbiddenVisualConfig.AGAITOLOS_INTRO_BANNER.get()) return 0;
        double tick = frame.clipTick();
        if (tick < AgaitolosIntroMachine.BANNER_TICK || tick >= 428) return 0;
        return Mth.clamp(Math.min((tick - AgaitolosIntroMachine.BANNER_TICK + 1) / 6, (428 - tick) / 6), 0, 1);
    }

    public static boolean replacesLegacyCue(int entityId, int cue) {
        var frame = CinematicClient.frame(0).orElse(null);
        return playsIntroFor(frame, entityId)
                && (cue == AgaitolosIntroCueS2C.CUE_LAND || cue == AgaitolosIntroCueS2C.CUE_BANNER);
    }

    public static boolean playsIntroFor(CinematicClient.Frame frame, int entityId) {
        return playingIntro(frame) && Integer.valueOf(entityId).equals(frame.start().actorIds().get("boss"));
    }

    public static Animation introAnimation(CinematicClient.Frame frame) {
        return CinematicStageCamera.findAnimation(frame.start());
    }

    static boolean playingIntro(CinematicClient.Frame frame) {
        return isIntro(frame) && frame.ready() && !frame.ending()
                && ForbiddenVisualConfig.CINEMATICS_ENABLED.get()
                && frame.clipTick() >= 0 && frame.clipTick() < frame.start().durationTicks();
    }

    static boolean isIntro(CinematicClient.Frame frame) {
        return frame != null && frame.start().definitionId().equals(AgaitolosIntroMachine.CINEMATIC_ID);
    }
}
