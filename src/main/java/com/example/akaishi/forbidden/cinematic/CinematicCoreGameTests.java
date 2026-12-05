package com.example.akaishi.forbidden.cinematic;

import com.example.akaishi.forbidden.boss.agaitolos.arena.ArenaRecord;
import com.example.akaishi.forbidden.boss.agaitolos.arena.ArenaSnapshotStore;
import com.example.akaishi.forbidden.forge.client.cinematic.CinematicClock;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class CinematicCoreGameTests {
    private CinematicCoreGameTests() {}

    @GameTest(template = "brewing_empty")
    public static void mandatoryEventsAreConsumedOnceInTickOrder(GameTestHelper helper) {
        var host = new RecordingHost();
        var session = session(helper, host);
        session.start();
        long start = session.startGameTime();
        helper.assertTrue(!session.advance(start - 1) && host.events.isEmpty()
                && session.state() == CinematicSession.State.PENDING, "Lead-in dispatched a clip event");
        session.advance(start);
        session.advance(start + 1);
        session.advance(start + 1);
        helper.assertTrue(host.events.equals(List.of(0, 1)), "Due events did not execute once in stable order");
        session.end(CinematicResult.SKIPPED);
        helper.assertTrue(host.events.equals(List.of(0, 1, 5, 8))
                && host.result == CinematicResult.SKIPPED && session.state() == CinematicSession.State.DONE,
                "Skip replayed a consumed event or dispatched a remaining optional event");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void naturalCompletionAndAbortHaveDifferentEventSemantics(GameTestHelper helper) {
        var host = new RecordingHost();
        var session = session(helper, host);
        session.start();
        helper.assertTrue(session.advance(session.startGameTime() + 8), "Timeline did not reach its terminal tick");
        session.end(CinematicResult.COMPLETED);
        helper.assertTrue(host.events.equals(List.of(0, 1, 3, 5, 8))
                && host.result == CinematicResult.COMPLETED, "Natural completion did not dispatch the full timeline");

        var abortedHost = new RecordingHost();
        var aborted = session(helper, abortedHost);
        aborted.start();
        aborted.advance(aborted.startGameTime());
        aborted.end(CinematicResult.ABORTED);
        helper.assertTrue(abortedHost.events.equals(List.of(0)) && aborted.state() == CinematicSession.State.ABORTED,
                "Abort executed future events");
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void prisonViewersAreLockedAndReconnectAtCurrentTime(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos center = helper.absolutePos(new BlockPos(1, 2, 1));
        Entity boss = EntityType.ARMOR_STAND.create(level);
        Vec3 origin = Vec3.atBottomCenterOf(center);
        boss.setPos(origin);
        var store = ArenaSnapshotStore.get(level);
        var arena = new ArenaRecord(level.dimension().location(), center, boss.getUUID());
        store.add(arena);
        ServerPlayer inside = player(level, origin, UUID.randomUUID());
        ServerPlayer late = player(level, origin.add(80, 0, 0), UUID.randomUUID());
        var manager = new CinematicManager();
        var host = new RecordingHost();
        try {
            for (CinematicType type : List.of(CinematicType.INTRO, CinematicType.DEFEAT)) {
                var request = CinematicRequest.of(definition(type).id()).actor(CinematicRequest.Role.BOSS, boss)
                        .actor(CinematicRequest.Role.KILLER, late).host(host).anchor(StageAnchor.lockFrom(boss));
                if (type == CinematicType.DEFEAT) request.viewer(late);
                var session = manager.start(request, definition(type)).orElseThrow();
                helper.assertTrue(session.viewers().equals(Set.of(inside.getUUID())),
                        "Opening audience did not match prison membership");
                var initial = manager.viewerSnapshot(inside).orElseThrow();
                helper.assertTrue(initial.clipTick() == -2 && initial.sessionId().equals(session.id()),
                        "Initial packet lost the lead-in or session identity");

                late.setPos(origin);
                helper.assertTrue(manager.viewerSnapshot(late).isEmpty(),
                        "Late arrival or the killer joined the already locked audience");

                session.advance(session.startGameTime() + 3);
                var reconnect = new ServerPlayer(level.getServer(), level, inside.getGameProfile());
                var resumed = manager.viewerSnapshot(reconnect).orElseThrow();
                helper.assertTrue(resumed.clipTick() == 3 && resumed.sessionId().equals(initial.sessionId()),
                        "A new player object with the same UUID did not resume at the current tick");
                manager.finish(session, CinematicResult.ABORTED);
                helper.assertTrue(manager.viewerSnapshot(reconnect).isEmpty(), "Ended session was offered on reconnect");
                late.setPos(origin.add(80, 0, 0));
            }
        } finally {
            store.remove(arena);
            level.removePlayerImmediately(inside, Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(late, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void introUsesRequestedViewersWithoutPrisonRecord(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos center = helper.absolutePos(new BlockPos(1, 2, 1));
        helper.assertTrue(ArenaSnapshotStore.get(level).findFor(level.dimension().location()) == null,
                "Expected a level without a legacy prison record");
        Vec3 origin = Vec3.atBottomCenterOf(center);
        Entity boss = EntityType.ARMOR_STAND.create(level);
        boss.setPos(origin);
        ServerPlayer viewer = player(level, origin, UUID.randomUUID());
        ServerPlayer unlisted = player(level, origin.add(80, 0, 0), UUID.randomUUID());
        var manager = new CinematicManager();
        var definition = definition(CinematicType.INTRO);
        try {
            var request = CinematicRequest.of(definition.id()).actor(CinematicRequest.Role.BOSS, boss)
                    .viewer(viewer).host(new RecordingHost()).anchor(StageAnchor.lockFrom(boss));
            var started = manager.start(request, definition);
            helper.assertTrue(started.isPresent(), "Intro did not start with its requested viewer");
            var session = started.orElseThrow();
            helper.assertTrue(session.viewers().equals(Set.of(viewer.getUUID()))
                            && manager.viewerSnapshot(viewer).isPresent(),
                    "Intro did not lock its requested audience");
            unlisted.setPos(origin);
            helper.assertTrue(manager.viewerSnapshot(unlisted).isEmpty(), "Late viewer joined the intro");
            manager.finish(session, CinematicResult.ABORTED);
        } finally {
            level.removePlayerImmediately(viewer, Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(unlisted, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void introFallsBackToPrisonWhenRequestHasNoViewers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos center = helper.absolutePos(new BlockPos(1, 2, 1));
        Vec3 origin = Vec3.atBottomCenterOf(center);
        Entity boss = EntityType.ARMOR_STAND.create(level);
        boss.setPos(origin);
        var store = ArenaSnapshotStore.get(level);
        var arena = new ArenaRecord(level.dimension().location(), center, boss.getUUID());
        store.add(arena);
        ServerPlayer inside = player(level, origin, UUID.randomUUID());
        ServerPlayer outside = player(level, origin.add(80, 0, 0), UUID.randomUUID());
        var manager = new CinematicManager();
        var definition = definition(CinematicType.INTRO);
        try {
            var request = CinematicRequest.of(definition.id()).actor(CinematicRequest.Role.BOSS, boss)
                    .host(new RecordingHost()).anchor(StageAnchor.lockFrom(boss));
            var started = manager.start(request, definition);
            helper.assertTrue(started.isPresent(), "Intro did not fall back to the legacy prison");
            var session = started.orElseThrow();
            helper.assertTrue(session.viewers().equals(Set.of(inside.getUUID()))
                            && manager.viewerSnapshot(inside).isPresent() && manager.viewerSnapshot(outside).isEmpty(),
                    "Intro fallback audience did not match prison membership");
            manager.finish(session, CinematicResult.ABORTED);

            var requested = manager.start(request.viewer(outside), definition).orElseThrow();
            helper.assertTrue(requested.viewers().equals(Set.of(outside.getUUID())),
                    "Intro with requested viewers fell back to the legacy prison");
            manager.finish(requested, CinematicResult.ABORTED);
        } finally {
            store.remove(arena);
            level.removePlayerImmediately(inside, Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(outside, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void multiplayerSkipWaitsForEveryLockedViewer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        Entity boss = EntityType.ARMOR_STAND.create(level);
        boss.setPos(origin);
        ServerPlayer first = player(level, origin, UUID.randomUUID());
        ServerPlayer second = player(level, origin, UUID.randomUUID());
        var manager = new CinematicManager();
        var host = new RecordingHost();
        var definition = definition(CinematicType.FINISHER);
        try {
            var request = CinematicRequest.of(definition.id()).actor(CinematicRequest.Role.BOSS, boss)
                    .viewer(first).viewer(second).host(host).anchor(StageAnchor.lockFrom(boss));
            var session = manager.start(request, definition).orElseThrow();
            helper.assertTrue(!manager.skip(first, UUID.randomUUID()), "Wrong session ID was accepted");
            helper.assertTrue(manager.skip(first, session.id()) && manager.viewerSnapshot(first).isEmpty(),
                    "First viewer did not leave its own playback");
            helper.assertTrue(host.events.isEmpty() && manager.viewerSnapshot(second).isPresent(),
                    "A single skip affected the remaining viewer or the shared timeline");
            helper.assertTrue(!manager.skip(first, session.id()), "Duplicate skip was accepted");
            helper.assertTrue(manager.skip(second, session.id()) && host.result == CinematicResult.SKIPPED
                    && host.events.equals(List.of(0, 1, 5, 8)) && manager.forActor(boss.getUUID()).isEmpty(),
                    "Last skip did not complete the remaining mandatory events and release the actor index");
        } finally {
            level.removePlayerImmediately(first, Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(second, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void clientClockCorrectsBothDirectionsWithoutReversing(GameTestHelper helper) {
        var clock = new CinematicClock();
        clock.start(-2);
        clock.advance();
        helper.assertTrue(clock.sample(0) == -1, "Lead-in was not included in client time");
        clock.synchronize(40);
        clock.advance();
        helper.assertTrue(clock.sample(1) - clock.sample(0) == 1.25, "Late client did not accelerate softly");
        clock.synchronize(-20);
        double lastFrame = clock.sample(1);
        clock.advance();
        helper.assertTrue(clock.sample(0) == lastFrame && clock.sample(1) - clock.sample(0) == 0.75,
                "Early client reversed or did not slow down");
        clock.start(7);
        helper.assertTrue(clock.sample(0) == 7, "Reconnect did not initialize at its supplied progress");
        helper.succeed();
    }

    private static CinematicSession session(GameTestHelper helper, RecordingHost host) {
        return new CinematicSession(definition(CinematicType.FINISHER), helper.getLevel(), new StageAnchor(Vec3.ZERO, 0),
                Map.of(), Set.of(), host, CinematicDefinition.SkipPolicy.ALWAYS, 1);
    }

    static CinematicDefinition definition(CinematicType type) {
        return CinematicDefinitionLoader.parseDefinition(new ResourceLocation("forbidden_hex", "test/cinematic_core"),
                com.google.gson.JsonParser.parseString("""
                        {
                          "type": "%s",
                          "animation": "forbidden_hex:agaitolos",
                          "clip": "animation.test",
                          "duration_ticks": 8,
                          "lead_in_ticks": 2,
                          "roles": {"boss": {"required": true}},
                          "viewers": ["prison_all"],
                          "skip": {"policy": "always", "hold_ticks": 2},
                          "events": [
                            {"tick": 0, "type": "release", "mandatory": true},
                            {"tick": 1, "type": "release", "mandatory": true},
                            {"tick": 3, "type": "release"},
                            {"tick": 5, "type": "release", "mandatory": true},
                            {"tick": 8, "type": "release", "mandatory": true}
                          ]
                        }
                        """.formatted(type.name().toLowerCase(java.util.Locale.ROOT))).getAsJsonObject());
    }

    static ServerPlayer player(ServerLevel level, Vec3 pos, UUID uuid) {
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(uuid, "cinematic-viewer"));
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), player) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        player.setPos(pos);
        level.addNewPlayer(player);
        return player;
    }

    static final class RecordingHost implements CinematicHost {
        final List<Integer> events = new ArrayList<>();
        CinematicResult result;

        @Override public boolean allowsCinematic(CinematicDefinition definition) { return true; }
        @Override public void onCinematicStart(CinematicSession session) {}
        @Override public void onCinematicEvent(CinematicSession session, CinematicEvent event) { events.add(event.tick()); }
        @Override public void onCinematicEnd(CinematicSession session, CinematicResult result) { this.result = result; }
        @Override public boolean isInCinematic() { return false; }
    }
}
