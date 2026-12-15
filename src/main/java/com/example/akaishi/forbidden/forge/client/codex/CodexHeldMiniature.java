package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.example.akaishi.forbidden.codex.CodexFamily;
import com.example.akaishi.forbidden.multiblock.AkaishiGoatAltarTiersStructure;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.EntityPreviewRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.StructureProjectionRenderer;
import com.example.akaishi.forbidden.visual.api.client.swing.WeaponSwingAnimation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import com.example.akaishi.forbidden.altar.SourceAltarStructure.Layout;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.goat.Goat;

import java.util.List;

/** View-space previews for the two trial volumes of the handheld codex. */
final class CodexHeldMiniature {
    private static final float REVEAL_DEGREES = 9.0f;
    private static final float TURN_DEGREES_PER_TICK = 1.5f;
    private static final StructureProjectionRenderer.Style ALTAR_STYLE =
            new StructureProjectionRenderer.Style(0xBBBDDBFF, 0xF027799C, 0xC2ED8372);

    private static ClientLevel specimenLevel;
    private static Goat goat;
    private static List<StructureProjectionRenderer.Cell> altar;
    private static List<StructureProjectionRenderer.Cell> sourceAltar;

    private CodexHeldMiniature() {
    }

    static void render(Minecraft minecraft, WeaponSwingAnimation.FirstPerson frame, float aboveBook) {
        ClientLevel level = minecraft.level;
        if (level == null || aboveBook <= 0) {
            return;
        }
        CodexHeldNav.View view = CodexHeldBook.view();
        if (view.level() != CodexHeldNav.Level.VOLUMES
                && !CodexHeldIndex.entry(view.volume(), view.entry()).state().readable()) {
            return;
        }
        String volume = CodexHeldIndex.VOLUMES[view.volume()];
        boolean showGoat = CodexFamily.WORLD.equals(volume);
        boolean showSourceAltar = CodexSourceAltarPage.isOpen(view);
        if (!showGoat && !showSourceAltar && !CodexFamily.WITCHCRAFT.equals(volume)) {
            return;
        }
        float progress = Mth.clamp(aboveBook / REVEAL_DEGREES, 0, 1);
        float amount = progress * progress * (3 - 2 * progress);
        float angle = (level.getGameTime() % 240 + frame.partialTick()) * TURN_DEGREES_PER_TICK;

        PoseStack poses = frame.pose();
        poses.pushPose();
        try {
            poses.translate(0, -0.17, -1.18);
            poses.scale(amount, amount, amount);
            poses.mulPose(Axis.XP.rotationDegrees(20));
            drawBase(frame, showGoat || showSourceAltar ? 0.25f : 0.43f, amount);
            poses.mulPose(Axis.YP.rotationDegrees(32 + angle));
            if (showGoat) {
                renderGoat(level, frame);
            } else if (showSourceAltar) {
                renderSourceAltar(poses);
            } else {
                renderAltar(poses);
            }
        } finally {
            poses.popPose();
        }
    }

    private static void drawBase(WeaponSwingAnimation.FirstPerson frame, float radius, float alpha) {
        PoseStack poses = frame.pose();
        poses.pushPose();
        try {
            poses.mulPose(Axis.XN.rotationDegrees(90));
            SurfaceLayers.layers("codex_miniature", frame.buffers(), layers ->
                    EnergyGeometry.ringBand(layers.energy(), poses.last().pose(), radius - 0.010f, radius,
                            48, 0, 360, alpha * 0.8f, alpha * 0.9f, 0.18f, 0.79f, 1.0f));
        } finally {
            poses.popPose();
        }
    }

    private static void renderGoat(ClientLevel level, WeaponSwingAnimation.FirstPerson frame) {
        if (specimenLevel != level) {
            specimenLevel = level;
            goat = EntityType.GOAT.create(level);
        }
        if (goat != null) {
            PoseStack poses = frame.pose();
            poses.translate(0, 0.045, 0);
            poses.scale(0.28f, 0.28f, 0.28f);
            EntityPreviewRenderer.render(goat, new EntityPreviewRenderer.Context(
                    poses, frame.buffers(), frame.partialTick(), LightTexture.FULL_BRIGHT, 0xCCB1DEFF));
        }
    }

    private static void renderAltar(PoseStack poses) {
        if (altar == null) {
            altar = AkaishiGoatAltarTiersStructure.placementGuide(1).stream()
                    .map(cell -> new StructureProjectionRenderer.Cell(cell.offset(), cell.previewState(), false))
                    .toList();
        }
        poses.scale(0.058f, 0.058f, 0.058f);
        poses.translate(-1, 1.15, -1);
        StructureProjectionRenderer.renderMiniature(poses, altar, ALTAR_STYLE);
    }

    private static void renderSourceAltar(PoseStack poses) {
        if (sourceAltar == null) {
            var state = CodexSourceAltarPage.altarState();
            sourceAltar = CodexSourceAltarPage.members(new Layout(BlockPos.ZERO, Direction.NORTH)).stream()
                    .map(pos -> new StructureProjectionRenderer.Cell(pos, state, false))
                    .toList();
        }
        poses.scale(0.10f, 0.10f, 0.10f);
        poses.translate(-1.5, 0.12, -1.0);
        StructureProjectionRenderer.renderMiniature(poses, sourceAltar, ALTAR_STYLE);
    }

    static void clearSpecimen() {
        specimenLevel = null;
        goat = null;
    }
}
