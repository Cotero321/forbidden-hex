package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.altar.SourceAltarBlock;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceAltarStructure.Layout;
import com.example.akaishi.forbidden.block.AkaishiMotherAltarBlocks;
import com.example.akaishi.forbidden.forge.CodexProjectionBuild;
import com.example.akaishi.forbidden.forge.client.codex.CodexProjectionPlans.Plan;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.ritual.RitualProperties;
import com.example.akaishi.forbidden.ritual.RitualStabilizerBlock;
import com.example.akaishi.forbidden.ritual.RitualStabilizerKind;
import com.example.akaishi.forbidden.transmutation.LifeFurnaceRules;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import com.example.akaishi.forbidden.multiblock.AkaishiGoatAltarTiersStructure;
import com.example.akaishi.forbidden.multiblock.AkaishiGoatAltarTiersStructure.GuideCell;
import com.mojang.blaze3d.vertex.PoseStack;
import com.ssakuracotero.umbralib.api.client.render.PostComposite;
import com.ssakuracotero.umbralib.api.client.render.PostCompositeLayer;
import com.ssakuracotero.umbralib.api.client.render.StructureProjectionRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.culling.Frustum;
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
import net.minecraftforge.event.level.LevelEvent;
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
    private static final StructureProjectionRenderer.Style SELECTED =
            new StructureProjectionRenderer.Style(0x73FFCA60, 0xFFFAC268, 0xFFFAC268);

    private static Plan pending = Plan.NONE;
    private static int pendingTier;
    private static RitualCategory chalk;
    private static int ritualLayer;
    private static boolean offeringsKnown;
    private static Projection active;
    private static CodexMobDropProjection mobDrops;
    private static List<StructureProjectionRenderer.Cell> visible = List.of();
    private static List<StructureProjectionRenderer.Cell> highlighted = List.of();

    private CodexStructureProjection() {
    }

    static void register(IEventBus forgeBus) {
        forgeBus.addListener(CodexStructureProjection::tick);
        forgeBus.addListener(CodexStructureProjection::place);
        forgeBus.addListener(CodexStructureProjection::render);
        forgeBus.addListener(CodexStructureProjection::unload);
        PostComposite.register(new ResourceLocation(AkaishiMod.MOD_ID, "codex_structure_projection"),
                new PostCompositeLayer() {
                    @Override
                    public void render(Frame frame) {
                        if (world == frame.level()) {
                            draw(frame.poseStack(), frame.camera().getPosition(), null, frame.partialTick());
                        }
                    }
                });
    }

    private static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide() && event.getLevel() == world) {
            clear();
            world = null;
        }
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
        if (mobDrops != null && (!mobDrops.stillReading(player)
                || !mobDrops.refresh(world, CodexHeldReferencePages.currentMobDrops()))) {
            mobDrops = null;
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
        InteractionHand hand = CodexHeldBook.bookHand(player);
        boolean cycle = hand != null && player.isShiftKeyDown();
        if (mobDrops != null) {
            clear();
            message(player, "cancelled");
            return;
        }
        var view = CodexHeldBook.view();
        boolean reading = hand != null && CodexHeldBook.isReading(player) && view.level() == CodexHeldNav.Level.BODY;
        if (reading && CodexHeldBook.INSTANCE.turning(0)) return;
        if (reading) {
            var sources = CodexHeldReferencePages.currentMobDrops();
            if (!sources.isEmpty()) {
                // A former structure preview must not consume this page's key (or send a creative build).
                clear();
                var entry = CodexHeldIndex.entry(view.volume(), view.entry());
                if (!cycle || CodexProjectionPlans.structureOn(view, entry) == Plan.NONE) {
                    var preview = new CodexMobDropProjection(player, hand);
                    if (preview.refresh(world, sources)) mobDrops = preview;
                    return;
                }
            }
        }
        if (active != null) {
            if (cycle && changeActiveLayer(player)) return;
            clear();
            message(player, "cancelled");
            return;
        }
        if (selecting()) {
            if (cycle && pending == Plan.MOTHER) {
                pendingTier = pendingTier % 3 + 1;
                message(player, "select", pendingTier, button());
            } else if (cycle && pending == Plan.RITUAL) {
                RitualCategory[] colors = RitualCategory.values();
                chalk = colors[(chalk.ordinal() + 1) % colors.length];
                message(player, "ritual_select_general", chalkName(), button());
            } else {
                clear();
                message(player, "cancelled");
            }
            return;
        }
        if (!reading) return;
        var entry = CodexHeldIndex.entry(view.volume(), view.entry());
        if (!entry.state().readable() || entry.progress().visibleStages() < 1) return;
        pending = CodexProjectionPlans.structureOn(view, entry);
        if (!selecting()) return;
        offeringsKnown = pending == Plan.LIGHTS && entry.progress().visibleStages() >= 3;
        CodexHeldBook.toggle(hand);
        switch (pending) {
            case SOURCE -> message(player, "source_select");
            case MOTHER -> {
                pendingTier = 1;
                message(player, "select", pendingTier, button());
            }
            case FURNACE -> message(player, "furnace_select");
            case LIGHTS -> message(player, "lights_select");
            default -> {
                chalk = pending.chalk();
                if (pending == Plan.RITUAL) message(player, "ritual_select_general", chalkName(), button());
                else message(player, "ritual_select", chalkName());
            }
        }
    }

    private static boolean changeActiveLayer(LocalPlayer player) {
        if (active.plan() == Plan.MOTHER) {
            CodexProjectionBuild.send(active.anchor(), active.tier());
            return true;
        }
        if (active.plan().ritual()) {
            ritualLayer = (ritualLayer + 1) % (2 + RitualLayout.STABILIZER_TIERS.size());
            active = new Projection(active.anchor(), active.plan(), 0, ritualPlacements(active.anchor()));
            message(player, "ritual_layer", Component.translatable(MESSAGES + "ritual_layer." + ritualLayer), button());
        } else if (offeringsKnown && (active.plan() == Plan.LIGHTS || active.plan() == Plan.OFFERINGS)) {
            Plan plan = active.plan() == Plan.LIGHTS ? Plan.OFFERINGS : Plan.LIGHTS;
            active = new Projection(active.anchor(), plan, 0, List.of());
            message(player, plan == Plan.LIGHTS ? "lights_active" : "offerings_active", button());
        } else {
            return false;
        }
        refresh(player);
        return true;
    }

    private static Component chalkName() {
        return RitualContent.chalkItem(chalk).getDescription();
    }

    private static Component button() {
        return CodexBookKeys.PROJECTION.getTranslatedKeyMessage();
    }

    private static boolean selecting() {
        return pending != Plan.NONE;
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
        switch (pending) {
            case SOURCE -> placeSource(player, anchor);
            case MOTHER -> placeMother(player, clicked, anchor);
            case FURNACE -> placeFurnace(player, clicked, anchor);
            case LIGHTS -> placeLights(player, clicked);
            default -> placeRitual(player, clicked, anchor);
        }
    }

    private static void placeMother(LocalPlayer player, BlockPos clicked, BlockPos anchor) {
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
        active = new Projection(anchor, Plan.MOTHER, pendingTier, List.copyOf(placements));
        pending = Plan.NONE;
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
        active = new Projection(anchor, Plan.SOURCE, 0, placements);
        pending = Plan.NONE;
        message(player, "source_placed", CodexBookKeys.PROJECTION.getTranslatedKeyMessage());
        refresh(player);
    }

    private static void placeLights(LocalPlayer player, BlockPos clicked) {
        BlockState state = world.getBlockState(clicked);
        if (!(state.getBlock() instanceof SourceAltarBlock) || !state.getValue(SourceAltarBlock.FORMED)) {
            message(player, "lights_select");
            return;
        }
        BlockPos anchor = SourceAltarStructure.layout(clicked, state).origin();
        active = new Projection(anchor, pending, 0, List.of());
        pending = Plan.NONE;
        message(player, offeringsKnown ? "lights_active" : "area_placed", button());
        refresh(player);
    }

    private static void placeFurnace(LocalPlayer player, BlockPos clicked, BlockPos anchor) {
        if (world.getBlockState(clicked).is(LifeFurnaceContent.BLOCK.get())) anchor = clicked;
        BlockPos opposite = anchor.offset(LifeFurnaceRules.STRUCTURE_WIDTH - 1,
                LifeFurnaceRules.STRUCTURE_HEIGHT - 1, LifeFurnaceRules.STRUCTURE_DEPTH - 1);
        if (world.isOutsideBuildHeight(anchor) || world.isOutsideBuildHeight(opposite)) {
            message(player, "height");
            return;
        }
        if (!world.getWorldBorder().isWithinBounds(anchor) || !world.getWorldBorder().isWithinBounds(opposite)) {
            message(player, "border");
            return;
        }
        active = new Projection(anchor, pending, 0, List.of());
        pending = Plan.NONE;
        message(player, "area_placed", button());
        refresh(player);
    }

    private static void placeRitual(LocalPlayer player, BlockPos clicked, BlockPos anchor) {
        if (world.getBlockState(clicked).is(RitualContent.CORE.get())) anchor = clicked;
        if (world.isOutsideBuildHeight(anchor)) {
            message(player, "height");
            return;
        }
        int reach = RitualLayout.REACH;
        if (!world.getWorldBorder().isWithinBounds(anchor.offset(-reach, 0, -reach))
                || !world.getWorldBorder().isWithinBounds(anchor.offset(reach, 0, reach))) {
            message(player, "border");
            return;
        }
        active = new Projection(anchor, pending, 0, ritualPlacements(anchor));
        pending = Plan.NONE;
        message(player, "ritual_layer", Component.translatable(MESSAGES + "ritual_layer.0"), button());
        refresh(player);
    }

    private static List<Placement> ritualPlacements(BlockPos anchor) {
        List<Placement> placements = new ArrayList<>();
        var core = RitualContent.CORE.get();
        var chalkBlock = RitualContent.chalkBlock(chalk);
        placements.add(new Placement(anchor, core.defaultBlockState(), state -> state.is(core)));
        addRitualSlots(placements, anchor, RitualLayout.CHALK,
                chalkBlock.defaultBlockState().setValue(RitualProperties.CATEGORY, chalk),
                state -> state.is(chalkBlock) && state.getValue(RitualProperties.CATEGORY) == chalk);
        if (ritualLayer > 0) {
            var pedestal = RitualContent.PEDESTAL.get();
            addRitualSlots(placements, anchor, RitualLayout.PEDESTALS, pedestal.defaultBlockState(), state -> state.is(pedestal));
        }
        for (int i = 0; i < ritualLayer - 1; i++) {
            var sample = switch (chalk) {
                case OVERWORLD -> RitualStabilizerKind.BONE_BELL;
                case NETHER -> RitualStabilizerKind.SOUL_CANDLE_CLUSTER;
                case END -> RitualStabilizerKind.STARSAND_HOURGLASS;
            };
            addRitualSlots(placements, anchor, RitualLayout.STABILIZER_TIERS.get(i),
                    RitualContent.stabilizer(sample).defaultBlockState(),
                    state -> state.getBlock() instanceof RitualStabilizerBlock block && block.kind().category() == chalk);
        }
        return List.copyOf(placements);
    }

    private static void addRitualSlots(List<Placement> placements, BlockPos anchor, List<int[]> offsets,
                                       BlockState preview, Predicate<BlockState> matches) {
        for (int[] offset : offsets) {
            placements.add(new Placement(anchor.offset(offset[0], 0, offset[1]), preview, matches));
        }
    }

    private static void refresh(LocalPlayer player) {
        switch (active.plan()) {
            case LIGHTS -> {
                visible = CodexAuxiliaryProjection.lights(world, active.anchor());
                highlighted = List.of();
                return;
            }
            case OFFERINGS -> {
                visible = CodexAuxiliaryProjection.offerings(world, active.anchor());
                highlighted = CodexAuxiliaryProjection.selectedOfferings(world, active.anchor());
                return;
            }
            case FURNACE -> {
                visible = CodexAuxiliaryProjection.furnace(world, active.anchor());
                return;
            }
            default -> { }
        }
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
            } else if (active.plan() == Plan.SOURCE && !current.getValue(SourceAltarBlock.FORMED)) {
                allLoaded = false;
            }
        }
        visible = missing;
        if (allLoaded && missing.isEmpty() && !active.plan().ritual()) {
            clear();
            message(player, "complete");
        }
    }

    private static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES
                && !PostComposite.deferred() && world == Minecraft.getInstance().level) {
            draw(event.getPoseStack(), event.getCamera().getPosition(), event.getFrustum(), event.getPartialTick());
        }
    }

    private static void draw(PoseStack poses, Vec3 camera, Frustum frustum, float partialTick) {
        if (mobDrops != null && mobDrops.stillReading(Minecraft.getInstance().player)) {
            mobDrops.draw(poses, camera, partialTick);
        }
        if (!visible.isEmpty()) {
            StructureProjectionRenderer.render(new StructureProjectionRenderer.Context(poses, camera, frustum, visible, STYLE));
        }
        if (!highlighted.isEmpty()) {
            StructureProjectionRenderer.render(new StructureProjectionRenderer.Context(poses, camera, frustum, highlighted, SELECTED));
        }
    }

    private static void clear() {
        pending = Plan.NONE;
        pendingTier = 0;
        ritualLayer = 0;
        offeringsKnown = false;
        active = null;
        mobDrops = null;
        visible = List.of();
        highlighted = List.of();
    }

    private static void message(LocalPlayer player, String key, Object... arguments) {
        player.displayClientMessage(Component.translatable(MESSAGES + key, arguments), true);
    }

    private record Placement(BlockPos position, BlockState previewState, Predicate<BlockState> matches) {
    }

    private record Projection(BlockPos anchor, Plan plan, int tier, List<Placement> placements) {
    }
}
