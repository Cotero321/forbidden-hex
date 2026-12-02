package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.block.AkaishiMotherAltarBlocks;
import com.example.akaishi.forbidden.forge.CodexProjectionBuild;
import com.example.akaishi.forbidden.multiblock.AkaishiGoatAltarTiersStructure;
import com.example.akaishi.forbidden.multiblock.AkaishiGoatAltarTiersStructure.GuideCell;
import com.ssakuracotero.umbralib.api.client.render.StructureProjectionRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;

import java.util.ArrayList;
import java.util.List;

final class CodexStructureProjection {
    private static final String MESSAGES = "codex.forbidden_hex.projection.";
    private static final double RANGE_SQUARED = 64.0 * 64.0;
    private static final StructureProjectionRenderer.Style STYLE =
            new StructureProjectionRenderer.Style(0x73A6D9FF, 0xE65CD1FF, 0xE6FF4A38);

    private static ClientLevel world;
    private static int pendingTier;
    private static Projection active;
    private static List<StructureProjectionRenderer.Cell> visible = List.of();

    private CodexStructureProjection() {
    }

    static void register(IEventBus forgeBus) {
        forgeBus.addListener(CodexStructureProjection::tick);
        forgeBus.addListener(CodexStructureProjection::place);
        forgeBus.addListener(CodexStructureProjection::render);
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        boolean pressed = CodexBookKeys.drain(CodexBookKeys.PROJECTION) > 0;
        if (world != minecraft.level) {
            clear();
            world = minecraft.level;
        }
        if (player == null || world == null || !player.isAlive() || player.isSpectator()) {
            clear();
            return;
        }
        if (pendingTier != 0 && CodexHeldBook.bookHand(player) == null) {
            pendingTier = 0;
        }
        if (pressed && minecraft.screen == null) {
            updateSelection(player);
        }
        if (active != null) {
            if (player.distanceToSqr(Vec3.atCenterOf(active.anchor())) > RANGE_SQUARED) {
                clear();
            } else if (world.getGameTime() % 5 == 0) {
                refresh(player);
            }
        }
    }

    private static void updateSelection(LocalPlayer player) {
        if (active != null && player.isShiftKeyDown() && CodexHeldBook.bookHand(player) != null) {
            CodexProjectionBuild.send(active.anchor(), active.tier());
            return;
        }
        if (active != null || (pendingTier != 0 && !player.isShiftKeyDown())) {
            clear();
            message(player, "cancelled");
            return;
        }
        if (pendingTier == 0) {
            InteractionHand hand = CodexHeldBook.bookHand(player);
            if (hand == null || !CodexHeldBook.isReading(player)) {
                return;
            }
            CodexHeldBook.toggle(hand);
        }
        pendingTier = pendingTier % 3 + 1;
        message(player, "select", pendingTier, CodexBookKeys.PROJECTION.getTranslatedKeyMessage());
    }

    private static void place(InputEvent.InteractionKeyMappingTriggered event) {
        if (pendingTier == 0 || !event.isUseItem()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || world == null || world != minecraft.level || player.isSpectator()
                || CodexHeldBook.bookHand(player) == null) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
        if (CodexHeldBook.shown() || !(minecraft.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockPos clicked = hit.getBlockPos();
        BlockPos anchor = clicked.relative(hit.getDirection());
        if (world.getBlockState(clicked).is(AkaishiMotherAltarBlocks.CHISHI_MOTHER_ALTAR.get())) {
            BlockPos primary = AkaishiGoatAltarTiersStructure.findPrimary(world, clicked);
            anchor = primary == null ? clicked : primary;
        }
        if (world.isOutsideBuildHeight(anchor) || world.isOutsideBuildHeight(anchor.below(pendingTier))) {
            message(player, "height");
            return;
        }
        List<Placement> placements = new ArrayList<>();
        for (GuideCell cell : AkaishiGoatAltarTiersStructure.placementGuide(pendingTier)) {
            BlockPos position = anchor.offset(cell.offset());
            if (!world.getWorldBorder().isWithinBounds(position)) {
                message(player, "border");
                return;
            }
            placements.add(new Placement(position, cell));
        }
        active = new Projection(anchor, pendingTier, List.copyOf(placements));
        pendingTier = 0;
        message(player, "placed", CodexBookKeys.PROJECTION.getTranslatedKeyMessage());
        refresh(player);
    }

    private static void refresh(LocalPlayer player) {
        List<StructureProjectionRenderer.Cell> missing = new ArrayList<>();
        boolean allLoaded = true;
        for (Placement placement : active.placements()) {
            BlockPos pos = placement.position();
            if (!world.hasChunkAt(pos)) {
                allLoaded = false;
                continue;
            }
            BlockState current = world.getBlockState(pos);
            if (!placement.cell().accepts(current)) {
                missing.add(new StructureProjectionRenderer.Cell(pos, placement.cell().previewState(),
                        !current.canBeReplaced()));
            }
        }
        visible = missing;
        if (allLoaded && missing.isEmpty()) {
            clear();
            message(player, "complete");
        }
    }

    private static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES
                && world == Minecraft.getInstance().level && !visible.isEmpty()) {
            StructureProjectionRenderer.render(new StructureProjectionRenderer.Context(
                    event.getPoseStack(), event.getCamera().getPosition(), event.getFrustum(), visible, STYLE));
        }
    }

    private static void clear() {
        pendingTier = 0;
        active = null;
        visible = List.of();
    }

    private static void message(LocalPlayer player, String key, Object... arguments) {
        player.displayClientMessage(Component.translatable(MESSAGES + key, arguments), true);
    }

    private record Placement(BlockPos position, GuideCell cell) {
    }

    private record Projection(BlockPos anchor, int tier, List<Placement> placements) {
    }
}
