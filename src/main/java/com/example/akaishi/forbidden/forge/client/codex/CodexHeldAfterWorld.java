package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.cinematic.CinematicOverlay;
import com.example.akaishi.forbidden.mixin.WandHandPoseAccess;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.post.AfterWorldOverlay;
import com.example.akaishi.forbidden.visual.api.client.swing.WeaponSwingAnimation.FirstPerson;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** Captures the hand view and draws the book and its previews after the world shader pack has composed. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
final class CodexHeldAfterWorld {
    private static final AfterWorldOverlay.Layer LAYER = new AfterWorldOverlay.Layer();
    private static Frame pending;

    private CodexHeldAfterWorld() {
    }

    private record Frame(FirstPerson hand, boolean open, AfterWorldOverlay.Context context) {
    }

    static boolean capture(FirstPerson hand, boolean open) {
        if (!LAYER.available() || Minecraft.getInstance().options.hideGui) {
            return false;
        }
        PoseStack pose = new PoseStack();
        pose.last().pose().set(hand.pose().last().pose());
        pose.last().normal().set(hand.pose().last().normal());
        // Keep the recorded pose and parameters. Draw into the overlay's own buffers at the GUI stage.
        FirstPerson snapshot = new FirstPerson(hand.player(), hand.hand(), hand.stack(), hand.swingProgress(),
                hand.equipProgress(), hand.partialTick(), pose, hand.buffers(), hand.packedLight());
        pending = new Frame(snapshot, open, new AfterWorldOverlay.Context(new Matrix4f(RenderSystem.getProjectionMatrix()),
                new Matrix4f(RenderSystem.getModelViewMatrix()), 1.0f, 1.0f, 1.0f));
        return true;
    }

    @SubscribeEvent
    public static void beginFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            pending = null;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void renderBeforeHud(RenderGuiEvent.Pre event) {
        Frame frame = pending;
        pending = null;
        Minecraft minecraft = Minecraft.getInstance();
        if (frame == null || CinematicOverlay.hidesHand(event.getPartialTick())
                || frame.hand().player() != minecraft.player
                || frame.open() != CodexHeldBook.shown()) {
            return;
        }
        FirstPerson hand = frame.hand();
        minecraft.gameRenderer.lightTexture().turnOnLightLayer();
        try {
            LAYER.render(frame.context(), buffers -> {
                if (frame.open()) {
                    CodexHeldBookRenderer.drawFirstPerson(new FirstPerson(hand.player(), hand.hand(), hand.stack(),
                            hand.swingProgress(), hand.equipProgress(), hand.partialTick(), hand.pose(), buffers,
                            hand.packedLight()));
                } else {
                    var renderer = (WandHandPoseAccess) minecraft.gameRenderer.itemInHandRenderer;
                    renderer.forbiddenHex$sampleArm(hand.player(), hand.partialTick(),
                            hand.player().getViewXRot(hand.partialTick()), hand.hand(), hand.swingProgress(),
                            hand.stack(), hand.equipProgress(), hand.pose(), buffers, hand.packedLight());
                }
            });
        } finally {
            minecraft.gameRenderer.lightTexture().turnOffLightLayer();
        }
    }

    static void clear() {
        pending = null;
        LAYER.close();
    }
}
