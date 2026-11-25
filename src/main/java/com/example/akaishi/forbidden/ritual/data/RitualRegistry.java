package com.example.akaishi.forbidden.ritual.data;

import com.example.akaishi.forbidden.ritual.RitualCategory;
import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * 当前生效的仪式定义。数据包重载时整体替换（原子的不可变快照），读取方永远看到完整的一版。
 */
public final class RitualRegistry {
    private static volatile Map<ResourceLocation, RitualDefinition> active = Map.of();

    private RitualRegistry() {
    }

    public static void replace(Map<ResourceLocation, RitualDefinition> next) {
        active = Collections.unmodifiableMap(new TreeMap<>(next));
    }

    public static void clear() {
        active = Map.of();
    }

    public static Optional<RitualDefinition> get(ResourceLocation id) {
        return Optional.ofNullable(active.get(id));
    }

    public static Collection<RitualDefinition> all() {
        return active.values();
    }

    public static List<RitualDefinition> forCategory(RitualCategory category) {
        return active.values().stream().filter(def -> def.category() == category).toList();
    }

    public static int size() {
        return active.size();
    }
}