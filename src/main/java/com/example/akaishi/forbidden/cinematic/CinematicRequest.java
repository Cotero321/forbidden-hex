package com.example.akaishi.forbidden.cinematic;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;

/** Builder used on the server thread. Sessions copy the supplied bindings at start. */
public final class CinematicRequest {
    public enum Role {
        BOSS("boss"), VICTIM("victim"), KILLER("killer");

        private final String id;

        Role(String id) { this.id = id; }
        public String id() { return id; }
    }

    private final ResourceLocation id;
    private final Map<String, Entity> actors = new LinkedHashMap<>();
    private final Set<UUID> viewers = new LinkedHashSet<>();
    private StageAnchor anchor;
    private CinematicHost host;
    private CinematicDefinition.SkipPolicyOverride skipPolicyOverride = CinematicDefinition.SkipPolicyOverride.DEFINITION;
    private OptionalDouble stageScale = OptionalDouble.empty();

    private CinematicRequest(ResourceLocation id) { this.id = Objects.requireNonNull(id); }

    public static CinematicRequest of(ResourceLocation id) { return new CinematicRequest(id); }

    public CinematicRequest actor(Role role, Entity actor) { return actor(role.id(), actor); }

    public CinematicRequest actor(String role, Entity actor) {
        actors.put(Objects.requireNonNull(role), Objects.requireNonNull(actor));
        return this;
    }

    public CinematicRequest viewer(ServerPlayer viewer) {
        viewers.add(viewer.getUUID());
        return this;
    }

    public CinematicRequest anchor(StageAnchor anchor) {
        this.anchor = Objects.requireNonNull(anchor);
        return this;
    }

    public CinematicRequest host(CinematicHost host) {
        this.host = Objects.requireNonNull(host);
        return this;
    }

    public CinematicRequest skipPolicy(CinematicDefinition.SkipPolicyOverride policy) {
        skipPolicyOverride = Objects.requireNonNull(policy);
        return this;
    }

    public CinematicRequest stageScale(double scale) {
        if (!Double.isFinite(scale) || scale <= 0) throw new IllegalArgumentException("Expected a positive stage scale");
        stageScale = OptionalDouble.of(scale);
        return this;
    }

    CinematicDefinition.SkipPolicyOverride skipPolicyOverride() { return skipPolicyOverride; }
    OptionalDouble stageScale() { return stageScale; }

    public ResourceLocation id() { return id; }
    public Map<String, Entity> actors() { return Map.copyOf(actors); }
    public Set<UUID> viewers() { return Set.copyOf(viewers); }
    public StageAnchor anchor() { return anchor; }
    public CinematicHost host() { return host; }
}
