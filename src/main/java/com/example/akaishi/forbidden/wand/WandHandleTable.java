package com.example.akaishi.forbidden.wand;

import java.util.Map;

/**
 * <b>杖柄表</b>：2026-12-06 重做 v2，由 {@link WandPartCatalog} 实时快照提供运行时定义（皮革）。
 * 行序 = 目录序（创造栏与秘典沿用）。
 */
public final class WandHandleTable {

    private WandHandleTable() {
    }

    /** 全表（目录序） */
    public static Map<String, WandPartDef> all() {
        return WandPartCatalog.handles();
    }

    /** 按 id 取定义；未知 id 返回 {@code null} */
    public static WandPartDef get(String id) {
        return WandPartCatalog.handles().get(id);
    }

    /** 表内条目数 */
    public static int size() {
        return WandPartCatalog.handles().size();
    }
}
