package com.example.akaishi.forbidden.forge.client.cinematic;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroCueS2C;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroMachine;
import com.example.akaishi.forbidden.cinematic.AgaitolosIntroStage;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.ssakuracotero.umbralib.api.client.post.GravitySceneLensRenderer;
import com.ssakuracotero.umbralib.api.client.render.PostComposite;
import com.ssakuracotero.umbralib.api.client.render.PostCompositeLayer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import software.bernie.geckolib.core.animation.Animation;

public final class CinematicCueDispatcher {
    private CinematicCueDispatcher() {}

    static void register() {
        PostComposite.register(new ResourceLocation("forbidden_hex", "cinematic_cues"), new PostCompositeLayer() {
            @Override
            public void render(Frame frame) {
                CinematicCueDispatcher.render(frame.level(), frame.camera(),
                        CinematicScreenSpace.withCapturedWorldView(frame.poseStack()), frame.partialTick());
            }
        });
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && !PostComposite.deferred()) {
            render(Minecraft.getInstance().level, event.getCamera(), event.getPoseStack(), event.getPartialTick());
        }
    }

    private static void render(ClientLevel level, Camera camera, PoseStack pose, float partialTick) {
        if (level == null) return;
        var prelude = AgaitolosPrelude.sample(level, partialTick);
        if (prelude != null) AgaitolosIntroLayers.renderPrelude(level, camera, pose, prelude);
        var frame = CinematicClient.frame(partialTick).orElse(null);
        if (playingIntro(frame) && frame.clipTick() < AgaitolosIntroStage.RETURN_CUT_TICK) {
            AgaitolosIntroLayers.render(level, camera, pose, frame, partialTick);
        }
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
