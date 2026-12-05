package com.example.akaishi.forbidden.cinematic;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The server-owned snapshot of one cinematic and its participants. */
public final class CinematicSession {
    public enum State { PENDING, PLAYING, ENDING, DONE, ABORTED }

    private final UUID id = UUID.randomUUID();
    private final CinematicDefinition definition;
    private final ServerLevel level;
    private final StageAnchor anchor;
    private final Map<String, Entity> actors;
    private final Set<UUID> viewers;
    private final long startGameTime;
    private final CinematicHost host;
    private final CinematicDefinition.SkipPolicy skipPolicy;
    private final double stageScale;
    private final Set<UUID> skippedViewers = new HashSet<>();
    private final Set<UUID> interruptedViewers = new HashSet<>();
    private State state = State.PENDING;
    private int tick;
    private int eventCursor;
    private boolean dispatching;

    CinematicSession(CinematicDefinition definition, ServerLevel level, StageAnchor anchor,
                     Map<String, Entity> actors, Set<UUID> viewers, CinematicHost host,
                     CinematicDefinition.SkipPolicy skipPolicy, double stageScale) {
        this.definition = definition;
        this.level = level;
        this.anchor = anchor;
        this.actors = Map.copyOf(actors);
        this.viewers = Set.copyOf(viewers);
        this.startGameTime = level.getGameTime() + definition.leadInTicks();
        this.host = host;
        this.skipPolicy = skipPolicy;
        this.stageScale = stageScale;
        this.tick = -definition.leadInTicks();
    }

    public UUID id() { return id; }
    public CinematicDefinition definition() { return definition; }
    public ServerLevel level() { return level; }
    public StageAnchor anchor() { return anchor; }
    public Map<String, Entity> actors() { return actors; }
    public Entity actor(CinematicRequest.Role role) { return actors.get(role.id()); }
    public Set<UUID> viewers() { return viewers; }
    public long startGameTime() { return startGameTime; }
    public State state() { return state; }
    public int tick() { return tick; }

    CinematicDefinition.SkipPolicy skipPolicy() { return skipPolicy; }
    double stageScale() { return stageScale; }
    boolean isActive() { return state == State.PENDING || state == State.PLAYING; }
    boolean acceptsSkip() { return isActive() && !dispatching; }
    public boolean isWatching(UUID viewer) {
        return viewers.contains(viewer) && !skippedViewers.contains(viewer) && !interruptedViewers.contains(viewer);
    }

    boolean containsViewer(net.minecraft.server.level.ServerPlayer player) { return host.containsViewer(player); }
    void afterViewerStart(net.minecraft.server.level.ServerPlayer player) { host.afterViewerStart(this, player); }
    boolean watchedFully(UUID viewer) { return isWatching(viewer) && !interruptedViewers.contains(viewer); }

    void interrupt(UUID viewer) { interruptedViewers.add(viewer); }

    boolean skipViewer(UUID viewer) {
        skippedViewers.add(viewer);
        return skippedViewers.size() == viewers.size();
    }

    int tickAt(long gameTime) {
        return (int) Math.max(-definition.leadInTicks(), Math.min(definition.durationTicks(), gameTime - startGameTime));
    }

    /** Returns true at the end of the authored timeline. The cursor is consumed before the callback. */
    boolean advance(long gameTime) {
        tick = Math.max(tick, tickAt(gameTime));
        if (tick < 0) return false;
        state = State.PLAYING;
        dispatching = true;
        try {
            var events = definition.events();
            while (eventCursor < events.size() && events.get(eventCursor).tick() <= tick) {
                host.onCinematicEvent(this, events.get(eventCursor++));
            }
        } finally {
            dispatching = false;
        }
        return tick == definition.durationTicks();
    }

    void start() {
        dispatching = true;
        try {
            host.onCinematicStart(this);
        } finally {
            dispatching = false;
        }
    }

    void end(CinematicResult result) {
        state = State.ENDING;
        try {
            if (result == CinematicResult.SKIPPED) {
                var events = definition.events();
                while (eventCursor < events.size()) {
                    CinematicEvent event = events.get(eventCursor++);
                    if (event.mandatory()) {
                        tick = event.tick();
                        host.onCinematicEvent(this, event);
                    }
                }
                tick = definition.durationTicks();
            }
        } catch (RuntimeException exception) {
            abortAfterFailure();
            throw exception;
        }
        try {
            host.onCinematicEnd(this, result);
        } finally {
            state = result == CinematicResult.ABORTED ? State.ABORTED : State.DONE;
        }
    }

    void abortAfterFailure() {
        if (!isActive() && state != State.ENDING) return;
        state = State.ABORTED;
        host.onCinematicEnd(this, CinematicResult.ABORTED);
    }
}
