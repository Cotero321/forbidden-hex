package com.example.akaishi.forbidden.forge.client.codex;

/**
 * 手持秘典的逐层导航：五册 → 小类 → 篇目 → 正文。
 *
 * <p><b>用户 2026-11-27 定</b>：翻开先选大标题，选完进小标题，再进正文；正文读完继续往后翻，回到大标题页。
 * 正文首末返回本类篇目，逐级返回小类和五册；总目录键直达五册。
 *
 * <p><b>输入</b>（由 {@link CodexHeldBook} 映射）：
 * <ul>
 * <li>{@link #move}：滚轮 / 上下方向键。目录里移动选框；正文里翻页；</li>
 * <li>{@link #page}：左右方向键。目录里 = 确认 / 返回；正文里翻页；</li>
 * <li>{@link #confirm}：左键。目录里进入选中项；正文里下一页；</li>
 * <li>{@link #back}：潜行左键。回上一级。</li>
 * </ul>
 * 未解锁 / 将解锁 / 隐藏篇不能进入，确认时返回 {@link Outcome#REFUSE}（书页一抖）。
 */
final class CodexHeldNav {

    enum Level { VOLUMES, SECTIONS, ENTRIES, BODY, SPECIMEN }

    /** 一次导航的结果：不动 / 选框移动（不翻页）/ 往后翻 / 往前翻 / 拒绝进入 */
    enum Outcome { NONE, MOVE, FLIP_NEXT, FLIP_PREV, REFUSE, OPEN_READING_LIST }

    // The two utility rows follow the volumes. Keep volume/entry anchored to a real chapter.
    static final int INDEX_ROW = 1;
    static final int BOOKMARKS_ROW = 2;

    /**
     * 书此刻摊开的内容：{@code volume} 册目录选中 / 当前册，{@code entry} 篇目录选中 / 当前篇，{@code page} 正文跨页（0 起）
     */
    record View(Level level, int volume, int entry, int page, String material) {
        View(Level level, int volume, int entry, int page) {
            this(level, volume, entry, page, "");
        }

        static final View START = new View(Level.VOLUMES, 0, 0, 0);

        /** 目录页上的选中行 */
        int selection() {
            if (level == Level.SECTIONS) return CodexSections.index(volume, entry);
            if (level == Level.ENTRIES) return CodexSections.row(volume, entry);
            if (level != Level.VOLUMES) return entry;
            return page == 0 ? volume : CodexHeldIndex.volumes() + page - 1;
        }
    }

    record Step(View view, Outcome outcome) {
        static Step none(View view) {
            return new Step(view, Outcome.NONE);
        }
    }

    private CodexHeldNav() {
    }

    /** 选框上下移（{@code dir} = +1 往下 / -1 往上）；正文里等同翻页。{@code spreads} = 当前篇正文跨页数 */
    static Step move(View v, int dir, int spreads) {
        return switch (v.level()) {
            case VOLUMES -> {
                int volumes = CodexHeldIndex.volumes();
                int to = clamp(v.selection() + dir, volumes + 2);
                if (to == v.selection()) yield Step.none(v);
                if (to >= volumes) {
                    yield new Step(new View(Level.VOLUMES, v.volume(), v.entry(), to - volumes + 1), Outcome.MOVE);
                }
                // 换册时篇目选择回到第一篇；同一册来回进出保留原选
                yield new Step(new View(Level.VOLUMES, to, 0, 0), Outcome.MOVE);
            }
            case ENTRIES -> {
                var entries = CodexSections.at(v.volume(), v.entry()).entries();
                int row = entries.indexOf(v.entry());
                int to = clamp(row + dir, entries.size());
                yield to == row ? Step.none(v) : new Step(new View(Level.ENTRIES, v.volume(), entries.get(to), 0), Outcome.MOVE);
            }
            case SECTIONS -> {
                var sections = CodexSections.all(v.volume());
                int row = CodexSections.index(v.volume(), v.entry());
                int to = clamp(row + dir, sections.size());
                yield to == row ? Step.none(v) : new Step(new View(Level.SECTIONS, v.volume(), sections.get(to).first(), 0), Outcome.MOVE);
            }
            case BODY, SPECIMEN -> page(v, dir > 0, spreads);
        };
    }

    /** 左右翻：正文首末回本类篇目；目录里 = 确认 / 返回。 */
    static Step page(View v, boolean forward, int spreads) {
        if (v.level() == Level.SPECIMEN) return forward ? contents(v, Outcome.FLIP_NEXT) : back(v);
        if (v.level() != Level.BODY) {
            return forward ? confirm(v, spreads) : back(v);
        }
        if (forward) {
            if (v.page() + 1 < Math.max(1, spreads)) {
                return new Step(new View(Level.BODY, v.volume(), v.entry(), v.page() + 1), Outcome.FLIP_NEXT);
            }
            return new Step(new View(Level.ENTRIES, v.volume(), v.entry(), 0), Outcome.FLIP_NEXT);
        }
        if (v.page() > 0) {
            return new Step(new View(Level.BODY, v.volume(), v.entry(), v.page() - 1), Outcome.FLIP_PREV);
        }
        return new Step(new View(Level.ENTRIES, v.volume(), v.entry(), 0), Outcome.FLIP_PREV);
    }

    static Step confirm(View v, int spreads) {
        return switch (v.level()) {
            case VOLUMES -> v.page() > 0 ? new Step(v, Outcome.OPEN_READING_LIST)
                    : new Step(new View(Level.SECTIONS, v.volume(), v.entry(), 0), Outcome.FLIP_NEXT);
            case SECTIONS -> new Step(new View(Level.ENTRIES, v.volume(), v.entry(), 0), Outcome.FLIP_NEXT);
            case ENTRIES -> CodexHeldIndex.size(v.volume()) > 0
                    && CodexHeldIndex.entry(v.volume(), v.entry()).state().readable()
                    ? new Step(new View(Level.BODY, v.volume(), v.entry(), 0), Outcome.FLIP_NEXT)
                    : new Step(v, Outcome.REFUSE);
            case BODY, SPECIMEN -> page(v, true, spreads);
        };
    }

    static Step back(View v) {
        return switch (v.level()) {
            case VOLUMES -> Step.none(v);
            case SECTIONS -> new Step(new View(Level.VOLUMES, v.volume(), v.entry(), 0), Outcome.FLIP_PREV);
            case ENTRIES -> new Step(new View(Level.SECTIONS, v.volume(), v.entry(), 0), Outcome.FLIP_PREV);
            case BODY, SPECIMEN -> new Step(new View(Level.ENTRIES, v.volume(), v.entry(), 0), Outcome.FLIP_PREV);
        };
    }

    static Step contents(View v) {
        return contents(v, Outcome.FLIP_PREV);
    }

    private static Step contents(View v, Outcome turn) {
        return v.level() == Level.VOLUMES ? Step.none(v)
                : new Step(new View(Level.VOLUMES, v.volume(), v.entry(), 0), turn);
    }

    private static int clamp(int value, int size) {
        return Math.max(0, Math.min(value, size - 1));
    }
}
