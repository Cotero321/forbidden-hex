package com.example.akaishi.forbidden.cinematic;

import com.google.gson.JsonObject;

/** An authoritative event on the clip timeline. Event-type-specific fields retain their JSON names. */
public record CinematicEvent(int tick, Type type, boolean mandatory, JsonObject parameters) {
    public CinematicEvent {
        parameters = parameters.deepCopy();
    }

    @Override
    public JsonObject parameters() {
        return parameters.deepCopy();
    }

    public enum Type {
        DAMAGE, KILL, COMMIT_DEATH, SOUND, FX, SET_ACTOR_POSE, RELEASE, BRANCH, CUSTOM
    }

    public enum Audience {
        VIEWERS, NEARBY, TRACKING
    }
}
