package com.example.akaishi.forbidden.wand;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * <b>杖柄表</b>：2026-12-06 重做 v2，由 {@link WandPartCatalog} 生成运行时定义（皮革）。
 * 行序 = 目录序（创造栏与秘典沿用）。
 */
public final class WandHandleTable {

    private static final Map<String, WandPartDef> ALL = new LinkedHashMap<>();

    static {
        for (WandPartCatalog.Entry entry : WandPartCatalog.of(WandPartCatalog.Kind.HANDLE)) {
            ALL.put(entry.id(), toDef(entry));
        }
    }

    private WandHandleTable() {
    }

    static WandPartDef toDef(WandPartCatalog.Entry entry) {
        Map<WandMod, Float> mods = new EnumMap<>(WandMod.class);
        entry.valueMap().forEach((key, value) -> mods.put(WandMod.valueOf(key), Float.parseFloat(value)));
        return new WandPartDef(entry.id(), WandPartDef.Kind.HANDLE, mods, EnumSet.noneOf(WandFlag.class),
                entry.inkId(), entry.sourceId(), "");
    }

    /** 全表（目录序） */
    public static Map<String, WandPartDef> all() {
        return Collections.unmodifiableMap(ALL);
    }

    /** 按 id 取定义；未知 id 返回 {@code null} */
    public static WandPartDef get(String id) {
        return ALL.get(id);
    }

    /** 表内条目数 */
    public static int size() {
        return ALL.size();
    }
}
