package com.example.akaishi.forbidden.codex;

/**
 * 秘典知识网络的「分册」（画布分簇 + 配色分组 + 书签单位）。
 *
 * <p><b>为什么分册与三级分类（{@link CodexTier}）分开</b>：分类回答"这一页有多危险"
 * （叙事分级），分册回答"这些知识属于哪一门"（画布聚在一起、同色系、装订成同一册）。
 * 两者是正交的：同一册里可以既有简单的想法也有禁忌的知识，反之亦然。
 *
 * <p><b>五个分册</b>按锁清单 v1 定稿（QL2，2026-11-26）：世界 / 咒法 / 源能 / 炼金 / 巫术。
 * 原试做版的三族（静与暗 / 名与视 / 疼与血）经用户判定不通过，已删除。
 *
 * <p>分册 id 是数据（节点自带），故这里只放几个常量与语言键派生规则，
 * 不在枚举里穷举——将来新增一册只需在表里写新字符串 + 补一条语言键（界面书签顺序另见
 * {@code AkaishiCodexScreen#FAMILY_ORDER}）。
 */
public final class CodexFamily {

    /** 世界册：世界里见到、遇到的东西（含日记页） */
    public static final String WORLD = "world";
    /** 咒法册：法杖、杖端与咒法 */
    public static final String SPELLCRAFT = "spellcraft";
    /** 源能册：源能、源能祭坛与源能工作台（原"祭坛"册，QL2） */
    public static final String SOURCE = "source";
    /** 炼金册：粉碎、蒸馏、源能机器与嬗变 */
    public static final String ALCHEMY = "alchemy";
    /** 巫术册：坩埚、烤炉、熏气与仪式 */
    public static final String WITCHCRAFT = "witchcraft";

    private CodexFamily() {
    }

    /** 分册显示名语言键 */
    public static String nameKey(String family) {
        return "codex.forbidden_hex.family." + family;
    }

    /**
     * 分册题词语言键：一句短题词（目录行与章节扉页共用同一条）。
     *
     * <p>与 {@link #nameKey} 同口径（数据侧只派生键，不硬编码文案）；没有题词时界面按空串回落、不显示。
     */
    public static String mottoKey(String family) {
        return "codex.forbidden_hex.family." + family + ".motto";
    }
}
