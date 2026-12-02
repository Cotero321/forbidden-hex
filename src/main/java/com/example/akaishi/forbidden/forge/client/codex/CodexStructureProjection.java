package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.altar.SourceAltarBlock;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceAltarStructure.Layout;
import com.example.akaishi.forbidden.block.AkaishiMotherAltarBlocks;
import com.example.akaishi.forbidden.forge.CodexProjectionBuild;
import com.example.akaishi.forbidden.multiblock.AkaishiGoatAltarTiersStructure;
import com.example.akaishi.forbidden.multiblock.AkaishiGoatAltarTiersStructure.GuideCell;
import com.ssakuracotero.umbralib.api.client.render.PostComposite;
import com.ssakuracotero.umbralib.api.client.render.PostCompositeLayer;
import com.ssakuracotero.umbralib.api.client.render.StructureProjectionRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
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
import java.util.function.Predicate;

final class CodexStructureProjection {
    private static final String MESSAGES = "codex.forbidden_hex.projection.";
    private static final double RANGE_SQUARED = 64.0 * 64.0;
    private static final StructureProjectionRenderer.Style STYLE =
            new StructureProjectionRenderer.Style(0x73A6D9FF, 0xE65CD1FF, 0xE6FF4A38);

    private static ClientLevel world;
    private static int pendingTier;
    private static boolean pendingSource;
    private static Projection active;
    private static List<StructureProjectionRenderer.Cell> visible = List.of();

    private CodexStructureProjection() {
    }

    static void register(IEventBus forgeBus) {
        forgeBus.addListener(CodexStructureProjection::tick);
        forgeBus.addListener(CodexStructureProjection::place);
        forgeBus.addListener(CodexStructureProjection::render);
        PostComposite.register(new ResourceLocation(AkaishiMod.MOD_ID, "codex_structure_projection"),
                new PostCompositeLayer() {
                    @Override
                    public void render(Frame frame) {
                        if (world == frame.level() && !visible.isEmpty()) {
                            StructureProjectionRenderer.render(new StructureProjectionRenderer.Context(
                                    frame.poseStack(), frame.camera().getPosition(), null, visible, STYLE));
                        }
                    }
                });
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
        if (selecting() && CodexHeldBook.bookHand(player) == null) {
            clear();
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
        if (active != null && active.tier() > 0 && player.isShiftKeyDown()
                && CodexHeldBook.bookHand(player) != null) {
            CodexProjectionBuild.send(active.anchor(), active.tier());
            return;
        }
        if (active != null || pendingSource || (pendingTier != 0 && !player.isShiftKeyDown())) {
            clear();
            message(player, "cancelled");
            return;
        }
        if (pendingTier == 0) {
            InteractionHand hand = CodexHeldBook.bookHand(player);
            if (hand == null || !CodexHeldBook.isReading(player)) {
                return;
            }
            pendingSource = CodexSourceAltarPage.isOpen(CodexHeldBook.view());
            CodexHeldBook.toggle(hand);
            if (pendingSource) {
                message(player, "source_select");
                return;
            }
        }
        pendingTier = pendingTier % 3 + 1;
        message(player, "select", pendingTier, CodexBookKeys.PROJECTION.getTranslatedKeyMessage());
    }

    private static boolean selecting() {
        return pendingSource || pendingTier != 0;
    }

    private static void place(InputEvent.InteractionKeyMappingTriggered event) {
        if (!selecting() || !event.isUseItem()) {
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
        if (pendingSource) {
            placeSource(player, anchor);
            return;
        }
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
            placements.add(new Placement(position, cell.previewState(), cell::accepts));
        }
        active = new Projection(anchor, pendingTier, List.copyOf(placements));
        pendingTier = 0;
        message(player, "placed", CodexBookKeys.PROJECTION.getTranslatedKeyMessage());
        refresh(player);
    }

    private static void placeSource(LocalPlayer player, BlockPos anchor) {
        // Layout extends clockwise along the long edge, so rotate its facing to align that edge with the player.
        Layout layout = new Layout(anchor, player.getDirection().getCounterClockWise());
        if (world.isOutsideBuildHeight(anchor)) {
            message(player, "height");
            return;
        }
        List<BlockPos> members = CodexSourceAltarPage.members(layout);
        if (members.stream().anyMatch(pos -> !world.getWorldBorder().isWithinBounds(pos))) {
            message(player, "border");
            return;
        }
        BlockState preview = CodexSourceAltarPage.altarState();
        List<Placement> placements = members.stream().map(pos -> new Placement(pos, preview, current ->
                current.is(preview.getBlock()) && (!current.getValue(SourceAltarBlock.FORMED)
                        || members.containsAll(CodexSourceAltarPage.members(SourceAltarStructure.layout(pos, current))))))
                .toList();
        active = new Projection(anchor, 0, placements);
        pendingSource = false;
        message(player, "source_placed", CodexBookKeys.PROJECTION.getTranslatedKeyMessage());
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
            if (!placement.matches().test(current)) {
                missing.add(new StructureProjectionRenderer.Cell(pos, placement.previewState(),
                        !current.canBeReplaced()));
            } else if (active.tier() == 0 && !current.getValue(SourceAltarBlock.FORMED)) {
                allLoaded = false;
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
                && !PostComposite.deferred() && world == Minecraft.getInstance().level && !visible.isEmpty()) {
            StructureProjectionRenderer.render(new StructureProjectionRenderer.Context(
                    event.getPoseStack(), event.getCamera().getPosition(), event.getFrustum(), visible, STYLE));
        }
    }

    private static void clear() {
        pendingTier = 0;
        pendingSource = false;
        active = null;
        visible = List.of();
    }

    private static void message(LocalPlayer player, String key, Object... arguments) {
        player.displayClientMessage(Component.translatable(MESSAGES + key, arguments), true);
    }

    private record Placement(BlockPos position, BlockState previewState, Predicate<BlockState> matches) {
    }

    private record Projection(BlockPos anchor, int tier, List<Placement> placements) {
    }
}
