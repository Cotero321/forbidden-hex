package com.example.akaishi.forbidden.cinematic;

import com.example.akaishi.forbidden.cinematic.net.CinematicNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class CinematicPreviewGameTests {
    private CinematicPreviewGameTests() {}

    @GameTest(template = "brewing_empty")
    public static void previewRequiresNegotiatedProtocol(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        ServerPlayer operator = CinematicCoreGameTests.player(level, origin, UUID.randomUUID());
        var manager = new CinematicManager();
        var definition = CinematicCoreGameTests.definition(CinematicType.FINISHER);
        try {
            helper.assertTrue(!CinematicNetwork.supportsPreview(operator)
                    && !manager.play(operator, operator, definition)
                    && !manager.control(operator, CinematicDebugCommand.Action.STEP, 1),
                    "A player without a negotiated cinematic connection acquired a preview");
        } finally {
            level.removePlayerImmediately(operator, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void previewCompletionDoesNotRecordAViewing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        ServerPlayer operator = CinematicCoreGameTests.player(level, origin, UUID.randomUUID());
        Entity actor = EntityType.ARMOR_STAND.create(level);
        actor.setPos(origin.add(1, 0, 0));
        var manager = new CinematicManager();
        var definition = CinematicCoreGameTests.definition(CinematicType.FINISHER);
        var before = operator.getPersistentData().copy();
        var preview = manager.startPreview(operator, actor, definition).orElseThrow();

        helper.assertTrue(preview.startPacket().clipTick() == -2
                && preview.startPacket().anchor().equals(StageAnchor.lockFrom(actor))
                && preview.startPacket().actorIds().equals(Map.of("boss", actor.getId())),
                "Preview did not start at the selected actor with the authored lead-in");
        helper.assertTrue(manager.control(operator, CinematicDebugCommand.Action.SCRUB, Integer.MAX_VALUE)
                && preview.tick() == definition.durationTicks(), "Seek did not clamp to the final frame");
        helper.runAfterDelay(2, () -> {
            try {
                manager.tick(level);
                helper.assertTrue(preview.tick() == definition.durationTicks()
                        && manager.control(operator, CinematicDebugCommand.Action.TOGGLE_PAUSE, 0),
                        "A paused last frame ended before playback resumed");
                manager.tick(level);
                helper.assertTrue(preview.tick() == definition.durationTicks()
                        && !manager.control(operator, CinematicDebugCommand.Action.TOGGLE_PAUSE, 0),
                        "The preview did not reach the end and release its playback slot");
                helper.assertTrue(operator.getPersistentData().equals(before),
                        "Natural preview completion wrote persistent player data");
                helper.assertTrue(manager.forViewer(operator.getUUID()).isEmpty()
                        && manager.forActor(actor.getUUID()).isEmpty(), "Preview claimed a production slot");
            } finally {
                level.removePlayerImmediately(operator, Entity.RemovalReason.DISCARDED);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "brewing_empty")
    public static void previewControlsDoNotConsumeMandatoryEvents(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        ServerPlayer operator = CinematicCoreGameTests.player(level, origin, UUID.randomUUID());
        ServerPlayer viewer = CinematicCoreGameTests.player(level, origin, UUID.randomUUID());
        Entity actor = EntityType.ARMOR_STAND.create(level);
        actor.setPos(origin);
        var manager = new CinematicManager();
        var definition = CinematicCoreGameTests.definition(CinematicType.FINISHER);
        var host = new CinematicCoreGameTests.RecordingHost();
        var before = operator.getPersistentData().copy();

        try {
            var preview = manager.startPreview(operator, actor, definition).orElseThrow();
            var request = CinematicRequest.of(definition.id()).actor(CinematicRequest.Role.BOSS, actor)
                    .viewer(viewer).anchor(StageAnchor.lockFrom(actor)).host(host);
            var production = manager.start(request, definition).orElseThrow();
            helper.assertTrue(production.viewers().equals(Set.of(viewer.getUUID()))
                    && manager.viewerSnapshot(operator).isEmpty()
                    && manager.startPreview(viewer, actor, definition).isEmpty(),
                    "Preview changed the audience or could replace production playback");
            helper.assertTrue(!manager.skip(viewer, preview.id())
                    && !manager.control(viewer, CinematicDebugCommand.Action.SCRUB, 5),
                    "A different player acted on the operator's preview");

            helper.assertTrue(manager.control(operator, CinematicDebugCommand.Action.TOGGLE_PAUSE, 0)
                    && manager.control(operator, CinematicDebugCommand.Action.SCRUB, 5) && preview.tick() == 5
                    && manager.control(operator, CinematicDebugCommand.Action.SCRUB, 0) && preview.tick() == 0
                    && manager.control(operator, CinematicDebugCommand.Action.STEP, 1) && preview.tick() == 1
                    && manager.skip(operator, preview.id()), "Preview controls failed to seek, step or exit");
            helper.assertTrue(host.events.isEmpty() && host.result == null && production.tick() == -2
                    && operator.getPersistentData().equals(before),
                    "Preview controls advanced gameplay or wrote a viewing record");
            helper.assertTrue(manager.skip(viewer, production.id()) && host.events.equals(List.of(0, 1, 5, 8))
                    && host.result == CinematicResult.SKIPPED, "The real session lost a mandatory event");

            var replaced = manager.startPreview(operator, actor, definition).orElseThrow();
            var handoff = CinematicRequest.of(definition.id()).actor(CinematicRequest.Role.BOSS, actor)
                    .viewer(operator).anchor(StageAnchor.lockFrom(actor)).host(new CinematicCoreGameTests.RecordingHost());
            var replacement = manager.start(handoff, definition).orElseThrow();
            helper.assertTrue(manager.forViewer(operator.getUUID()).orElseThrow() == replacement
                    && !manager.control(operator, CinematicDebugCommand.Action.STEP, 1)
                    && !manager.skip(operator, replaced.id()), "Production did not replace the operator's preview");
            manager.finish(replacement, CinematicResult.ABORTED);
        } finally {
            level.removePlayerImmediately(operator, Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(viewer, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }
}
