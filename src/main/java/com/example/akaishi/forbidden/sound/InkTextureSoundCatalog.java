package com.example.akaishi.forbidden.sound;

import com.example.akaishi.forbidden.magic.table.MagicInkTable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * 词魔法 L2 墨质实录纹理层目录（11 墨一一对应，纯 CC0 1.0 实录拟音）。
 * <p>事件名 {@code spell.ink.<inkId>}，资源位于 {@code assets/forbidden_hex/sounds/spell/ink/<inkId>/texture.ogg}。
 * 与 {@link WordSoundCatalog}（67 条词/阶段/反馈音）共用客户端声部预算，并在 {@code word_mix.json} 中按墨挂载。
 */
public final class InkTextureSoundCatalog {
    public static final String PREFIX = "spell.ink.";
    public static final int TOTAL = 11;
    private static final List<String> INKS = MagicInkTable.order();
    private static final Set<String> KNOWN = Set.copyOf(INKS);

    private InkTextureSoundCatalog() { }

    public static List<String> inks() {
        return INKS;
    }

    public static boolean has(String inkId) {
        return inkId != null && KNOWN.contains(inkId);
    }

    public static String event(String inkId) {
        return PREFIX + inkId;
    }

    public static String resourcePath(String inkId) {
        return "spell/ink/" + inkId + "/texture";
    }

    public static List<String> events() {
        List<String> list = new ArrayList<>(INKS.size());
        for (String inkId : INKS) list.add(event(inkId));
        return Collections.unmodifiableList(list);
    }

    /** 自检：确保与 MagicInkTable 中全部 11 种墨一一对应。 */
    public static List<String> inspect() {
        List<String> failures = new ArrayList<>();
        if (INKS.size() != TOTAL) {
            failures.add("Ink texture sound count " + INKS.size() + " != " + TOTAL);
        }
        for (String inkId : MagicInkTable.order()) {
            if (!KNOWN.contains(inkId)) failures.add("Missing ink texture sound: " + inkId);
        }
        return failures;
    }
}
