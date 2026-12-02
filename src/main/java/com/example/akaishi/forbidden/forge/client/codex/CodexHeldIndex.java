package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.codex.CodexFamily;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 手持秘典的目录数据：五册（大标题）与每册的篇目（小标题）及各篇在本地玩家眼中的可读程度。
 *
 * <p><b>占位</b>：试做期 {@code CodexTable} 为空，客户端也还没有解锁状态同步（S2C 已解锁键 = P2 范围），
 * 这里每册先放同一组样稿篇目，五种状态各占一篇，供排版、选框与模糊字迹调试。接上真数据时只换本类，
 * 导航与排版不动。
 *
 * <p><b>状态</b>（用户 2026-11-27 决定，修订设计文档 §3"隐藏节点不绘制"）：
 * <ul>
 * <li>{@link State#KNOWN} 已读透：标题与正文全清晰；</li>
 * <li>{@link State#PARTIAL} 已解锁、领悟不足：标题清晰，正文按 {@code understood} 比例清晰，其后为模糊字迹；</li>
 * <li>{@link State#NEAR} 将要解锁：较深的模糊字迹，选中给较具体的提示；</li>
 * <li>{@link State#LOCKED} 前置未满足：与标题等长的模糊字迹，选中给提示，确认时书页一抖、不进入；</li>
 * <li>{@link State#HIDDEN} 隐藏：只留几笔淡淡的模糊字迹，选中给一条线索。</li>
 * </ul>
 */
final class CodexHeldIndex {

    enum State {
        KNOWN, PARTIAL, NEAR, LOCKED, HIDDEN;

        /** 可以翻进正文 */
        boolean readable() {
            return this == KNOWN || this == PARTIAL;
        }
    }

    /**
     * 一篇：{@code key} 为语言键前缀（{@code <key>.title / .body / .hint / .clue}），{@code understood} 为正文清晰比例
     */
    record Entry(String key, State state, float understood) {
    }

    static final String[] VOLUMES = {
            CodexFamily.WORLD, CodexFamily.SPELLCRAFT, CodexFamily.SOURCE, CodexFamily.ALCHEMY, CodexFamily.WITCHCRAFT};

    private static final String SAMPLE = "gui.forbidden_hex.codex.held.sample.";
    private static final State[] SAMPLE_STATES = {
            State.KNOWN, State.KNOWN, State.PARTIAL, State.NEAR, State.LOCKED, State.HIDDEN};
    private static final float[] SAMPLE_UNDERSTOOD = {1f, 1f, 0.45f, 0f, 0f, 0f};

    private static final List<Entry> SAMPLE_ENTRIES;

    static {
        List<Entry> list = new ArrayList<>();
        for (int i = 0; i < SAMPLE_STATES.length; i++) {
            list.add(new Entry(SAMPLE + (i + 1), SAMPLE_STATES[i], SAMPLE_UNDERSTOOD[i]));
        }
        SAMPLE_ENTRIES = Collections.unmodifiableList(list);
    }

    private CodexHeldIndex() {
    }

    static int volumes() {
        return VOLUMES.length;
    }

    /** 第 {@code volume} 册（0 起）的篇目，按目录顺序 */
    static List<Entry> entries(int volume) {
        return SAMPLE_ENTRIES;
    }

    static Entry entry(int volume, int index) {
        List<Entry> list = entries(volume);
        return list.get(Math.max(0, Math.min(index, list.size() - 1)));
    }

    /** 本册能翻进正文的篇数（目录右侧的 "已读 / 总数"） */
    static int readable(int volume) {
        int n = 0;
        for (Entry e : entries(volume)) {
            if (e.state().readable()) {
                n++;
            }
        }
        return n;
    }
}
