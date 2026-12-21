package com.example.akaishi.forbidden.action.core;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 动作规格全局只读注册表（Common 双端可用）。
 */
public final class ActionRegistry {
    private static final Map<ResourceLocation, ActionSpec> SPECS = new ConcurrentHashMap<>();

    private ActionRegistry() {
    }

    public static ActionSpec register(ActionSpec spec) {
        Objects.requireNonNull(spec, "spec");
        SPECS.put(spec.id(), spec);
        return spec;
    }

    @Nullable
    public static ActionSpec get(ResourceLocation id) {
        return id == null ? null : SPECS.get(id);
    }

    public static ActionSpec require(ResourceLocation id) {
        ActionSpec spec = get(id);
        if (spec == null) {
            throw new IllegalArgumentException("Unregistered action spec: " + id);
        }
        return spec;
    }

    public static Collection<ActionSpec> all() {
        return Collections.unmodifiableCollection(SPECS.values());
    }
}
