package com.example.akaishi.forbidden.cinematic;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.boss.agaitolos.arena.NetherPrisonArena;
import com.example.akaishi.forbidden.cinematic.net.CinematicEndS2C;
import com.example.akaishi.forbidden.cinematic.net.CinematicNetwork;
import com.example.akaishi.forbidden.cinematic.net.CinematicStartS2C;
import com.example.akaishi.forbidden.cinematic.net.CinematicSyncS2C;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Service for server-thread cinematic requests. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID)
public final class CinematicManager implements CinematicDebugCommand.Preview {
    static final CinematicManager INSTANCE = new CinematicManager();

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String HISTORY = "forbidden_hex_cinematics";
    private final Map<UUID, CinematicSession> sessions = new LinkedHashMap<>();
    private final Map<UUID, CinematicSession> actors = new HashMap<>();
    private final Map<UUID, CinematicSession> viewers = new HashMap<>();
    private final Map<UUID, CinematicPreviewSession> previews = new HashMap<>();
    private boolean stopping;

    CinematicManager() {}

    public Optional<CinematicSession> start(CinematicRequest request) {
        return CinematicDefinitionLoader.get(request.id()).flatMap(definition -> start(request, definition));
    }

    Optional<CinematicSession> start(CinematicRequest request, CinematicDefinition definition) {
        Map<String, Entity> bindings = request.actors();
        Entity boss = bindings.get(CinematicRequest.Role.BOSS.id());
        if (stopping || request.host() == null || request.anchor() == null || boss == null
                || !(boss.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
            return Optional.empty();
        }
        if (level.getDifficulty() == Difficulty.PEACEFUL || !finite(request.anchor())
                || !request.host().allowsCinematic(definition)
                || definition.roles().entrySet().stream().anyMatch(role -> role.getValue().required()
                        && !bindings.containsKey(role.getKey()))
                || bindings.values().stream().anyMatch(actor -> actor.level() != level || actor.isRemoved()
                        || occupied(actor.getUUID()))) {
            return Optional.empty();
        }

        Set<UUID> audience = selectViewers(definition, level, bindings, request.viewers());
        if (audience.isEmpty() || audience.stream().anyMatch(this::occupied)) return Optional.empty();

        double scale = request.stageScale().orElse(boss instanceof LivingEntity living ? living.getScale() : 1);
        var policy = request.skipPolicyOverride().resolve(definition.skip().policy());
        var session = new CinematicSession(definition, level, request.anchor(), bindings, audience,
                request.host(), policy, scale);

        sessions.put(session.id(), session);
        bindings.values().forEach(actor -> actors.put(actor.getUUID(), session));
        audience.forEach(viewer -> viewers.put(viewer, session));
        try {
            session.start();
        } catch (RuntimeException exception) {
            fail(session, exception);
            return Optional.empty();
        }
        for (UUID viewer : audience) {
            stopPreview(viewer);
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(viewer);
            if (player != null && player.level() == level) sendStart(session, player);
        }
        return Optional.of(session);
    }

    public Optional<CinematicSession> forActor(UUID actor) {
        return Optional.ofNullable(actors.get(actor));
    }

    public Optional<CinematicSession> forViewer(UUID viewer) {
        return Optional.ofNullable(viewers.get(viewer));
    }

    @Override
    public boolean play(ServerPlayer operator, Entity actor, CinematicDefinition definition) {
        if (!CinematicNetwork.supportsPreview(operator)) {
            LOGGER.debug("Cinematic preview {} declined: the operator's connection did not negotiate the cinematic protocol",
                    definition.id());
            return false;
        }
        var preview = startPreview(operator, actor, definition);
        if (preview.isEmpty()) return false;
        CinematicNetwork.sendPreviewStart(operator, preview.get().startPacket());
        return true;
    }

    Optional<CinematicPreviewSession> startPreview(ServerPlayer operator, Entity actor,
                                                   CinematicDefinition definition) {
        ServerLevel level = operator.serverLevel();
        if (stopping || !level.getServer().isSameThread() || viewers.containsKey(operator.getUUID())
                || !operator.isAlive() || !actor.isAlive() || actor.isRemoved() || actor.level() != level) {
            return Optional.empty();
        }
        StageAnchor anchor = StageAnchor.lockFrom(actor);
        if (!finite(anchor)) return Optional.empty();

        var preview = new CinematicPreviewSession(operator, actor, definition, anchor);
        stopPreview(operator.getUUID());
        previews.put(operator.getUUID(), preview);
        return Optional.of(preview);
    }

    @Override
    public boolean control(ServerPlayer operator, CinematicDebugCommand.Action action, int tick) {
        if (stopping || !operator.serverLevel().getServer().isSameThread()) return false;
        var preview = previews.get(operator.getUUID());
        if (preview == null || preview.operator() != operator || !preview.isValid()) {
            return false;
        }
        CinematicNetwork.send(operator, preview.control(action, tick));
        return true;
    }

    public boolean skip(ServerPlayer viewer, UUID sessionId) {
        if (stopping || !viewer.serverLevel().getServer().isSameThread()) return false;
        CinematicSession session = viewers.get(viewer.getUUID());
        if (session == null) {
            var preview = previews.get(viewer.getUUID());
            if (preview == null || preview.operator() != viewer || !preview.isValid()
                    || !preview.id().equals(sessionId)) {
                return false;
            }
            finishPreview(preview, CinematicResult.SKIPPED);
            return true;
        }
        if (session.level() != viewer.level()
                || !session.id().equals(sessionId) || !session.acceptsSkip() || !canSkip(session, viewer)) {
            return false;
        }
        boolean allSkipped = session.skipViewer(viewer.getUUID());
        viewers.remove(viewer.getUUID(), session);
        CinematicResult result = allSkipped ? finish(session, CinematicResult.SKIPPED) : CinematicResult.SKIPPED;
        CinematicNetwork.send(viewer, new CinematicEndS2C(sessionId, result));
        return true;
    }

    private boolean occupied(UUID playerOrActor) {
        return actors.containsKey(playerOrActor) || viewers.containsKey(playerOrActor);
    }

    void viewerFallback(ServerPlayer viewer, UUID sessionId) {
        CinematicSession session = viewers.get(viewer.getUUID());
        if (session == null || session.level() != viewer.level() || !session.id().equals(sessionId)
                || session.definition().type() != CinematicType.INTRO || !session.isActive()) return;
        interrupt(viewer);
    }

    static Set<UUID> selectViewers(CinematicDefinition definition, ServerLevel level, Map<String, Entity> bindings,
                                   Set<UUID> requested) {
        Set<UUID> audience = new HashSet<>();
        if (definition.type() == CinematicType.DEFEAT
                || (definition.type() == CinematicType.INTRO && requested.isEmpty())) {
            addPrisonViewers(level, audience);
            return audience;
        }
        if (definition.type() != CinematicType.INTRO) {
            for (CinematicDefinition.Viewer selector : definition.viewers()) {
                if (selector == CinematicDefinition.Viewer.Group.PRISON_ALL) {
                    addPrisonViewers(level, audience);
                } else if (selector instanceof CinematicDefinition.Viewer.Actor actor
                        && bindings.get(actor.role()) instanceof ServerPlayer player) {
                    audience.add(player.getUUID());
                }
            }
        }
        for (ServerPlayer player : level.players()) {
            if (requested.contains(player.getUUID())) audience.add(player.getUUID());
        }
        return audience;
    }

    private static void addPrisonViewers(ServerLevel level, Set<UUID> audience) {
        for (ServerPlayer player : level.players()) {
            if (NetherPrisonArena.isProtected(level, player.blockPosition())) audience.add(player.getUUID());
        }
    }

    private static boolean finite(StageAnchor anchor) {
        var p = anchor.position();
        return Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z) && Float.isFinite(anchor.yaw());
    }

    void tick(ServerLevel level) {
        for (CinematicSession session : List.copyOf(sessions.values())) {
            if (session.level() != level || !session.isActive()) continue;
            if (session.actors().values().stream().anyMatch(actor -> !actor.isAlive() || actor.isRemoved() || actor.level() != level)) {
                finish(session, CinematicResult.ABORTED);
                continue;
            }
            for (ServerPlayer player : level.players()) {
                if (session.isWatching(player.getUUID()) && (!player.isAlive() || !session.containsViewer(player))) interrupt(player);
            }
            int previousTick = session.tick();
            try {
                if (session.advance(level.getGameTime())) {
                    finish(session, CinematicResult.COMPLETED);
                } else if (session.tick() != previousTick && session.tick() % 10 == 0) {
                    var packet = new CinematicSyncS2C(session.id(), session.tick());
                    for (ServerPlayer player : level.players()) {
                        if (session.isWatching(player.getUUID())) CinematicNetwork.send(player, packet);
                    }
                }
            } catch (RuntimeException exception) {
                fail(session, exception);
            }
        }
        for (CinematicPreviewSession preview : List.copyOf(previews.values())) {
            if (preview.level() != level) continue;
            int previousTick = preview.tick();
            if (!preview.isValid()) {
                finishPreview(preview, CinematicResult.ABORTED);
            } else if (preview.advance()) {
                finishPreview(preview, CinematicResult.COMPLETED);
            } else if (preview.tick() != previousTick && preview.tick() % 10 == 0) {
                CinematicNetwork.send(preview.operator(), new CinematicSyncS2C(preview.id(), preview.tick()));
            }
        }
    }

    Optional<CinematicStartS2C> viewerSnapshot(ServerPlayer player) {
        CinematicSession session = viewers.get(player.getUUID());
        if (session == null || !session.isActive() || player.level() != session.level()) return Optional.empty();
        Map<String, Integer> actorIds = new HashMap<>();
        session.actors().forEach((role, actor) -> actorIds.put(role, actor.getId()));
        return Optional.of(new CinematicStartS2C(session.id(), session.definition().id(), session.startGameTime(),
                Math.max(session.tick(), session.tickAt(session.level().getGameTime())), session.anchor(), actorIds, canSkip(session, player),
                session.definition().skip().holdTicks(), session.definition().animation(), session.definition().clip(),
                session.definition().durationTicks(), session.stageScale()));
    }

    private void sendStart(CinematicSession session, ServerPlayer player) {
        viewerSnapshot(player).filter(packet -> packet.sessionId().equals(session.id())).ifPresent(packet -> {
            CinematicNetwork.send(player, packet);
            session.afterViewerStart(player);
        });
    }

    private static boolean canSkip(CinematicSession session, ServerPlayer player) {
        return switch (session.skipPolicy()) {
            case ALWAYS -> true;
            case NEVER -> false;
            case AFTER_FIRST_VIEW -> history(player).getBoolean(session.definition().id().toString());
        };
    }

    private static CompoundTag history(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(HISTORY);
    }

    private static void markWatched(ServerPlayer player, CinematicSession session) {
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag history = persisted.getCompound(HISTORY);
        history.putBoolean(session.definition().id().toString(), true);
        persisted.put(HISTORY, history);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }

    CinematicResult finish(CinematicSession session, CinematicResult result) {
        if (!session.isActive()) return result;
        try {
            session.end(result);
        } catch (RuntimeException exception) {
            LOGGER.error("Cinematic {} failed during {}", session.definition().id(), result, exception);
            result = CinematicResult.ABORTED;
        } finally {
            remove(session);
        }
        notifyEnd(session, result);
        return result;
    }

    private void fail(CinematicSession session, RuntimeException exception) {
        LOGGER.error("Cinematic {} failed at tick {}", session.definition().id(), session.tick(), exception);
        try {
            session.abortAfterFailure();
        } catch (RuntimeException cleanup) {
            LOGGER.error("Cinematic {} failed to notify its host of the abort", session.definition().id(), cleanup);
        } finally {
            remove(session);
        }
        notifyEnd(session, CinematicResult.ABORTED);
    }

    private void remove(CinematicSession session) {
        sessions.remove(session.id(), session);
        session.actors().values().forEach(actor -> actors.remove(actor.getUUID(), session));
        session.viewers().forEach(viewer -> viewers.remove(viewer, session));
    }

    private static void notifyEnd(CinematicSession session, CinematicResult result) {
        var packet = new CinematicEndS2C(session.id(), result);
        for (ServerPlayer player : session.level().players()) {
            UUID id = player.getUUID();
            if (!session.isWatching(id)) continue;
            if (result == CinematicResult.COMPLETED && session.watchedFully(id)) markWatched(player, session);
            CinematicNetwork.send(player, packet);
        }
    }

    private void interrupt(ServerPlayer player) {
        CinematicSession session = viewers.get(player.getUUID());
        if (session != null && session.isWatching(player.getUUID())) {
            session.interrupt(player.getUUID());
            viewers.remove(player.getUUID(), session);
            CinematicNetwork.send(player, new CinematicEndS2C(session.id(), CinematicResult.ABORTED));
        }
        var preview = previews.get(player.getUUID());
        if (preview != null && preview.operator() == player) finishPreview(preview, CinematicResult.ABORTED);
    }

    private void finishPreview(CinematicPreviewSession preview, CinematicResult result) {
        previews.remove(preview.operator().getUUID(), preview);
        CinematicNetwork.send(preview.operator(), new CinematicEndS2C(preview.id(), result));
    }

    private void stopPreview(UUID operator) {
        var preview = previews.get(operator);
        if (preview != null) finishPreview(preview, CinematicResult.ABORTED);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) INSTANCE.tick(level);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            INSTANCE.viewerSnapshot(player).ifPresent(packet -> CinematicNetwork.send(player, packet));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) INSTANCE.interrupt(player);
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) INSTANCE.interrupt(player);
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        MinecraftServer server = event.getServer();
        INSTANCE.stopping = true;
        try {
            for (CinematicSession session : List.copyOf(INSTANCE.sessions.values())) {
                if (session.level().getServer() == server) INSTANCE.finish(session, CinematicResult.ABORTED);
            }
            for (CinematicPreviewSession preview : List.copyOf(INSTANCE.previews.values())) {
                if (preview.level().getServer() == server) INSTANCE.finishPreview(preview, CinematicResult.ABORTED);
            }
        } finally {
            INSTANCE.stopping = false;
        }
    }
}
