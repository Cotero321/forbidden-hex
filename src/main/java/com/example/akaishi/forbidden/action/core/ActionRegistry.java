package com.example.akaishi.forbidden.action.core;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 双端动作表。默认固定规格，保证直接持有规格的服务端和按 ID 查表的客户端使用同一份定义。
 */
public final class ActionRegistry {
    private record Entry(String source, ActionSpec spec, boolean replaceable) {}

    private static final Map<ResourceLocation, Entry> SPECS = new ConcurrentHashMap<>();

    private ActionRegistry() {
    }

    public static ActionSpec register(String source, ActionSpec spec) {
        return register(source, spec, false);
    }

    /** 仅供在双端装配期按 ID 解析最终规格的模块使用。已持有常量引用的内置动作不开放替换。 */
    public static ActionSpec registerReplaceable(String source, ActionSpec spec) {
        return register(source, spec, true);
    }

    private static ActionSpec register(String source, ActionSpec spec, boolean replaceable) {
        Objects.requireNonNull(spec, "spec");
        checkSource(source);
        Entry existing = SPECS.putIfAbsent(spec.id(), new Entry(source, spec, replaceable));
        if (existing == null) return spec;
        if (existing.source().equals(source) && existing.replaceable() == replaceable
                && existing.spec().sameDefinition(spec)) {
            return existing.spec();
        }
        throw conflict(spec.id(), existing, source, "conflicting registration");
    }

    /** 仅原来源可按当前实例替换显式开放的条目，不能借此新增、改 ID 或改同步通道。 */
    public static ActionSpec replace(String source, ActionSpec expected, ActionSpec replacement) {
        checkSource(source);
        Objects.requireNonNull(expected, "expected");
        Objects.requireNonNull(replacement, "replacement");
        return SPECS.compute(expected.id(), (id, existing) -> {
            if (existing == null || !existing.replaceable() || !existing.source().equals(source)
                    || existing.spec() != expected) {
                throw conflict(id, existing, source, "replacement requires the current, replaceable entry and its owner");
            }
            if (!id.equals(replacement.id()) || expected.channel() != replacement.channel()) {
                throw conflict(id, existing, source, "replacement changes ID or channel: "
                        + replacement.id() + "/" + replacement.channel());
            }
            return new Entry(source, replacement, true);
        }).spec();
    }

    private static void checkSource(String source) {
        if (source == null || source.isBlank()) throw new IllegalArgumentException("Missing action source");
    }

    private static IllegalArgumentException conflict(ResourceLocation id, @Nullable Entry existing,
                                                      String source, String reason) {
        return new IllegalArgumentException("Action " + id + ": " + reason + " (existing="
                + (existing == null ? "<unregistered>" : existing.source()) + ", incoming=" + source + ")");
    }

    @Nullable
    public static ActionSpec get(ResourceLocation id) {
        Entry entry = id == null ? null : SPECS.get(id);
        return entry == null ? null : entry.spec();
    }

    public static ActionSpec require(ResourceLocation id) {
        ActionSpec spec = get(id);
        if (spec == null) {
            throw new IllegalArgumentException("Unregistered action spec: " + id);
        }
        return spec;
    }

    public static Collection<ActionSpec> all() {
        return SPECS.values().stream().map(Entry::spec).toList();
    }
}
