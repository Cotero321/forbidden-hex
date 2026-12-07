package com.example.akaishi.forbidden.cinematic;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Server data. Client presentation is loaded independently under the same resource ID. */
public record CinematicDefinition(ResourceLocation id, CinematicType type, ResourceLocation animation, String clip,
                                  int durationTicks, int leadInTicks, Map<String, RoleSettings> roles,
                                  Eligibility eligibility, List<Viewer> viewers, Skip skip,
                                  List<CinematicEvent> events, Map<String, Branch> branches, Map<String, Vec3> end) {
    public CinematicDefinition {
        roles = Map.copyOf(roles);
        viewers = List.copyOf(viewers);
        events = List.copyOf(events);
        branches = Map.copyOf(branches);
        end = Map.copyOf(end);
    }

    public record RoleSettings(boolean required, boolean decoy, Lock lock, Invulnerability invulnerable) {
    }

    public enum Lock {
        NONE, STAGE
    }

    public enum Invulnerability {
        NONE, SESSION_ONLY
    }

    public record Eligibility(Set<GameType> victimGameModes, Set<Restriction> forbid, Optional<Clearance> clearance) {
        public Eligibility {
            victimGameModes = Set.copyOf(victimGameModes);
            forbid = Set.copyOf(forbid);
        }
    }

    public enum Restriction {
        PASSENGER, FALL_FLYING, SLEEPING
    }

    public record Clearance(double radius, double height) {
    }

    public sealed interface Viewer {
        enum Group implements Viewer {
            PRISON_ALL
        }

        record Actor(String role) implements Viewer {
        }
    }

    public record Skip(SkipPolicy policy, int holdTicks) {
    }

    public enum SkipPolicy {
        AFTER_FIRST_VIEW, ALWAYS, NEVER
    }

    public enum SkipPolicyOverride {
        DEFINITION, AFTER_FIRST_VIEW, ALWAYS, NEVER;

        public SkipPolicy resolve(SkipPolicy definitionPolicy) {
            return switch (this) {
                case DEFINITION -> Objects.requireNonNull(definitionPolicy);
                case AFTER_FIRST_VIEW -> SkipPolicy.AFTER_FIRST_VIEW;
                case ALWAYS -> SkipPolicy.ALWAYS;
                case NEVER -> SkipPolicy.NEVER;
            };
        }
    }

    public record Branch(String fromEvent, String clip, int durationTicks, List<CinematicEvent> events) {
        public Branch {
            events = List.copyOf(events);
        }
    }

    public record Presentation(ResourceLocation id, ResourceLocation geo, String cameraBone, Optional<String> lensBone,
                               double baseFov, Collision collision, Optional<Letterbox> letterbox, Set<Hidden> hide,
                               Optional<Music> music, List<Subtitle> subtitles, int blendOutTicks, Fallback fallback) {
        public Presentation {
            hide = Set.copyOf(hide);
            subtitles = List.copyOf(subtitles);
        }
    }

    public enum Collision {
        NONE, PULL_IN
    }

    public enum Hidden {
        HUD, HAND, NAMEPLATES
    }

    public enum Fallback {
        NONE, LEGACY_INTRO, VANILLA_DEATH
    }

    public record Letterbox(int inTicks, int outTicks, double ratio) {
    }

    public record Music(ResourceLocation sound, int fadeOutTicks) {
    }

    public record Subtitle(int tick, int until, String key) {
    }
}
