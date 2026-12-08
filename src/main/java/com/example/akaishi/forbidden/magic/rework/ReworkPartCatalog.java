package com.example.akaishi.forbidden.magic.rework;

import java.util.*;

/** Exact v3.2 rows from parts.new/inks original decimal tokens; no legacy table values.
 * Registered part IDs and semantic ink IDs are separate. Behaviors are plan inputs only.
 */
public final class ReworkPartCatalog {
    public enum Kind { TIP, HANDLE, CORE }
    public enum Stat { ATTACK_COOLDOWN, ATTACK_COST, CAST_TIME, COOLDOWN, COST, DEFENSE_COOLDOWN,
        DEFENSE_COST, EFFICACY, EXTRA_POOL, EXTRA_POOL_FLAT, EXTRA_REGEN_INTERVAL, HEAT_DISSIPATION,
        HEAT_THRESHOLD, INK_COST, MAIN_REGEN, POST_CAST_REFUND, POWER, RADIUS, RANGE, REGEN_EFF,
        SOURCE_COOLDOWN, SOURCE_COST, THIRD_COOLDOWN, THIRD_POWER }
    public enum Flag { OVERFLOW_TO_EXTRA, MAIN_REGEN_DOUBLE_WHEN_EXTRA_EMPTY }
    public record Part(String id, Kind kind, String sourceId, String inkId, String powerScope,
                       Set<Flag> flags, Map<Stat, ExactValue> values, String behaviorContract) {
        public Part { flags = Set.copyOf(flags); values = Map.copyOf(values); }
        public boolean has(Stat stat) { return values.containsKey(stat); }
        /** Additive-only properties default to zero; multipliers to one; interval to 5 seconds. */
        public ExactValue value(Stat stat) {
            if (stat == Stat.EXTRA_REGEN_INTERVAL) return values.getOrDefault(stat, ExactValue.of(5));
            return values.getOrDefault(stat, stat == Stat.EXTRA_POOL_FLAT || stat == Stat.POST_CAST_REFUND
                    ? ExactValue.ZERO : ExactValue.ONE);
        }
    }
    public record Ink(String id, String label, ExactValue cost, ExactValue cooldown, String planContract) {
        public boolean supportsSource(String sourceId) { return !"xing".equals(id) || "san".equals(sourceId); }
    }
    private static final Map<String, Part> PARTS = new LinkedHashMap<>();
    private static final Map<String, Ink> INKS = new LinkedHashMap<>();
    static {
        add("forbidden_hex_wand_tip_copper", "tip", "", "", "", "", "EFFICACY=1.06", "无额外行为");
        add("forbidden_hex_wand_tip_iron", "tip", "", "", "", "", "EFFICACY=1.08;COST=0.96", "无额外行为");
        add("forbidden_hex_wand_tip_gold", "tip", "", "", "", "", "EFFICACY=1.1;COOLDOWN=0.94;CAST_TIME=0.92;COST=0.94", "无额外行为");
        add("forbidden_hex_wand_tip_diamond", "tip", "", "", "", "", "EFFICACY=1.13;COST=0.9", "无额外行为");
        add("forbidden_hex_wand_tip_netherite", "tip", "", "", "", "", "EFFICACY=1.16;COOLDOWN=0.92;CAST_TIME=0.9;COST=0.9", "无额外行为");
        add("forbidden_hex_wand_tip_amethyst", "tip", "", "", "", "", "EFFICACY=1.11;COOLDOWN=0.82;CAST_TIME=0.8;COST=1.05", "保留快起手换较高费用的取舍");
        add("forbidden_hex_wand_tip_echo", "tip", "", "", "", "", "EFFICACY=1.14;COOLDOWN=0.8;CAST_TIME=0.8;COST=0.95", "无额外行为");
        add("forbidden_hex_wand_tip_nether_star", "tip", "", "", "", "", "EFFICACY=1.18;COOLDOWN=0.82;CAST_TIME=0.82;COST=0.84", "无额外行为");
        add("forbidden_hex_wand_tip_ink_ember", "tip", "", "chi", "", "", "COOLDOWN=0.86;CAST_TIME=0.86;INK_COST=0.78;EFFICACY=1.1", "仅匹配墨的逐词费用折扣；不把一个匹配词扩成整句折扣");
        add("forbidden_hex_wand_tip_ink_earth", "tip", "", "rang", "", "", "COOLDOWN=0.86;CAST_TIME=0.86;INK_COST=0.78;EFFICACY=1.1", "仅匹配墨的逐词费用折扣；不把一个匹配词扩成整句折扣");
        add("forbidden_hex_wand_tip_ink_gale", "tip", "", "ju", "", "", "COOLDOWN=0.86;CAST_TIME=0.86;INK_COST=0.78;EFFICACY=1.1", "仅匹配墨的逐词费用折扣；不把一个匹配词扩成整句折扣");
        add("forbidden_hex_wand_tip_ink_vine", "tip", "", "man", "", "", "COOLDOWN=0.86;CAST_TIME=0.86;INK_COST=0.78;EFFICACY=1.1", "仅匹配墨的逐词费用折扣；不把一个匹配词扩成整句折扣");
        add("forbidden_hex_wand_tip_ink_blight", "tip", "", "shi", "", "", "COOLDOWN=0.86;CAST_TIME=0.86;INK_COST=0.78;EFFICACY=1.1", "仅匹配墨的逐词费用折扣；不把一个匹配词扩成整句折扣");
        add("forbidden_hex_wand_tip_ink_order", "tip", "", "xu", "", "", "COOLDOWN=0.86;CAST_TIME=0.86;INK_COST=0.78;EFFICACY=1.1", "仅匹配墨的逐词费用折扣；不把一个匹配词扩成整句折扣");
        add("forbidden_hex_wand_tip_ink_chaos", "tip", "", "hun", "", "", "COOLDOWN=0.86;CAST_TIME=0.86;INK_COST=0.78;EFFICACY=1.1", "仅匹配墨的逐词费用折扣；不把一个匹配词扩成整句折扣");
        add("forbidden_hex_wand_tip_ink_abyss", "tip", "", "yuan", "", "", "COOLDOWN=0.86;CAST_TIME=0.86;INK_COST=0.78;EFFICACY=1.1", "仅匹配墨的逐词费用折扣；不把一个匹配词扩成整句折扣");
        add("forbidden_hex_wand_tip_ink_radiance", "tip", "", "yao", "", "", "COOLDOWN=0.86;CAST_TIME=0.86;INK_COST=0.78;EFFICACY=1.1", "仅匹配墨的逐词费用折扣；不把一个匹配词扩成整句折扣");
        add("forbidden_hex_wand_tip_ink_gloom", "tip", "", "an", "", "", "COOLDOWN=0.86;CAST_TIME=0.86;INK_COST=0.78;EFFICACY=1.1", "仅匹配墨的逐词费用折扣；不把一个匹配词扩成整句折扣");
        add("forbidden_hex_wand_tip_ink_astral", "tip", "", "xing", "", "", "COOLDOWN=0.86;CAST_TIME=0.86;INK_COST=0.78;EFFICACY=1.1", "仅匹配墨的逐词费用折扣；不把一个匹配词扩成整句折扣");
        add("forbidden_hex_wand_tip_source_san", "tip", "san", "", "mind", "", "SOURCE_COST=0.76;SOURCE_COOLDOWN=0.8;EFFICACY=1.12;POWER=1.18", "源匹配后才启用源费用/CD，专精威力再验效果作用域");
        add("forbidden_hex_wand_tip_source_life", "tip", "life", "", "heal", "", "SOURCE_COST=0.76;SOURCE_COOLDOWN=0.8;EFFICACY=1.12;POWER=1.2", "源匹配后才启用源费用/CD，专精威力再验效果作用域");
        add("forbidden_hex_wand_tip_source_dark", "tip", "dark", "", "debuff", "", "SOURCE_COST=0.76;SOURCE_COOLDOWN=0.8;EFFICACY=1.12;POWER=1.2", "源匹配后才启用源费用/CD，专精威力再验效果作用域");
        add("forbidden_hex_wand_tip_source_white", "tip", "white", "", "defense", "", "SOURCE_COST=0.76;SOURCE_COOLDOWN=0.8;EFFICACY=1.12;POWER=1.2", "源匹配后才启用源费用/CD，专精威力再验效果作用域");
        add("forbidden_hex_wand_tip_balance", "tip", "", "", "", "", "EFFICACY=1.12;COST=0.8;COOLDOWN=0.86", "无额外行为");
        add("forbidden_hex_wand_tip_swift", "tip", "", "", "", "", "EFFICACY=1.1;COOLDOWN=0.65;CAST_TIME=0.85", "无额外行为");
        add("forbidden_hex_wand_tip_pool", "tip", "", "", "", "", "EFFICACY=1.12;EXTRA_POOL_FLAT=750;COOLDOWN=0.86", "绝对容量仍进入法杖额外池，不加玩家主池");
        add("forbidden_hex_wand_tip_quiet", "tip", "", "", "", "", "EFFICACY=1.1;HEAT_DISSIPATION=1.8;HEAT_THRESHOLD=1.35;COOLDOWN=0.86;COST=0.86", "散热与阈值沿既有热量系统；不免SAN代价");
        add("forbidden_hex_wand_tip_far", "tip", "", "", "", "", "EFFICACY=1.1;RANGE=1.45;COOLDOWN=0.86;COST=0.88", "无额外行为");
        add("forbidden_hex_wand_tip_close", "tip", "", "", "", "", "EFFICACY=1.14;RANGE=0.75;COOLDOWN=0.78;CAST_TIME=0.75;COST=0.74", "无额外行为");
        add("forbidden_hex_wand_tip_wide", "tip", "", "", "", "", "EFFICACY=1.12;RADIUS=1.45;COOLDOWN=0.86;COST=0.9", "置/附+域可显式选半球变体，几何费×1.10，原总额不复制");
        add("forbidden_hex_wand_tip_sharp", "tip", "", "", "", "", "EFFICACY=1.14;RADIUS=0.7;COOLDOWN=0.75;CAST_TIME=0.75;COST=0.75", "投/附/置+域可显式选前向锥变体，几何费×1.10；方向绑定权威锚点");
        add("forbidden_hex_wand_handle_wood", "handle", "", "", "", "", "EXTRA_POOL=1.15;EFFICACY=1.04", "无额外行为");
        add("forbidden_hex_wand_handle_bone", "handle", "", "", "", "", "EXTRA_POOL=1.28;EFFICACY=1.06", "骨柄可把牵/斥脉冲集中到2tick；总位移不变，每段碰撞/抗性重验");
        add("forbidden_hex_wand_handle_iron", "handle", "", "", "", "", "EXTRA_POOL=1.4;EFFICACY=1.08", "无额外行为");
        add("forbidden_hex_wand_handle_gold", "handle", "", "", "", "", "EXTRA_POOL=1.55;EFFICACY=1.09", "无额外行为");
        add("forbidden_hex_wand_handle_diamond", "handle", "", "", "", "", "EXTRA_POOL=1.75;EFFICACY=1.11", "无额外行为");
        add("forbidden_hex_wand_handle_netherite", "handle", "", "", "", "", "EXTRA_POOL=2.0;EFFICACY=1.12", "无额外行为");
        add("forbidden_hex_wand_handle_san_rough", "handle", "san", "", "", "", "EXTRA_POOL=1.4;REGEN_EFF=1.15;EFFICACY=1.06", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_san", "handle", "san", "", "", "", "EXTRA_POOL=1.75;REGEN_EFF=1.3;EFFICACY=1.09", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_san_perfect", "handle", "san", "", "", "", "EXTRA_POOL=2.2;REGEN_EFF=1.5;EFFICACY=1.12", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_life_rough", "handle", "life", "", "", "", "EXTRA_POOL=1.4;REGEN_EFF=1.15;EFFICACY=1.06", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_life", "handle", "life", "", "", "", "EXTRA_POOL=1.75;REGEN_EFF=1.3;EFFICACY=1.09", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_life_perfect", "handle", "life", "", "", "", "EXTRA_POOL=2.2;REGEN_EFF=1.5;EFFICACY=1.12", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_dark_rough", "handle", "dark", "", "", "", "EXTRA_POOL=1.4;REGEN_EFF=1.15;EFFICACY=1.06", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_dark", "handle", "dark", "", "", "", "EXTRA_POOL=1.75;REGEN_EFF=1.3;EFFICACY=1.09", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_dark_perfect", "handle", "dark", "", "", "", "EXTRA_POOL=2.2;REGEN_EFF=1.5;EFFICACY=1.12", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_white_rough", "handle", "white", "", "", "", "EXTRA_POOL=1.4;REGEN_EFF=1.15;EFFICACY=1.06", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_white", "handle", "white", "", "", "", "EXTRA_POOL=1.75;REGEN_EFF=1.3;EFFICACY=1.09", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_white_perfect", "handle", "white", "", "", "", "EXTRA_POOL=2.2;REGEN_EFF=1.5;EFFICACY=1.12", "仅该源容量/恢复；不把san当第四主魔池");
        add("forbidden_hex_wand_handle_store", "handle", "", "", "", "OVERFLOW_TO_EXTRA", "EXTRA_POOL=2.0;EFFICACY=1.12", "保留主池满时溢流入原杖额外池；不产生额外恢复量");
        add("forbidden_hex_wand_handle_cycle", "handle", "", "", "", "", "EXTRA_POOL=1.8;POST_CAST_REFUND=0.25;EFFICACY=1.12", "自然完成后仅返还实际提交池点的25%至原杖；不把HP/SAN代价换成池点");
        add("forbidden_hex_wand_core_rate_rough", "core", "", "", "", "", "EFFICACY=1.12;COST=1.06;COOLDOWN=0.88", "速率仅改善所列冷却数值，不缩短连的10tick伤害间隔");
        add("forbidden_hex_wand_core_rate", "core", "", "", "", "", "EFFICACY=1.2;COST=1.12;COOLDOWN=0.76", "速率仅改善所列冷却数值，不缩短连的10tick伤害间隔");
        add("forbidden_hex_wand_core_rate_perfect", "core", "", "", "", "", "EFFICACY=1.28;COST=1.18;COOLDOWN=0.65", "速率仅改善所列冷却数值，不缩短连的10tick伤害间隔");
        add("forbidden_hex_wand_core_convert_rough", "core", "", "", "", "", "EFFICACY=1.12;COOLDOWN=1.06;COST=0.88", "保留该系列原有取舍");
        add("forbidden_hex_wand_core_convert", "core", "", "", "", "", "EFFICACY=1.2;COOLDOWN=1.12;COST=0.76", "保留该系列原有取舍");
        add("forbidden_hex_wand_core_convert_perfect", "core", "", "", "", "", "EFFICACY=1.28;COOLDOWN=1.18;COST=0.65", "保留该系列原有取舍");
        add("forbidden_hex_wand_core_domain_rough", "core", "", "", "", "", "EFFICACY=1.12;RANGE=0.92;RADIUS=1.18", "保留该系列原有取舍");
        add("forbidden_hex_wand_core_domain", "core", "", "", "", "", "EFFICACY=1.2;RANGE=0.85;RADIUS=1.35", "保留该系列原有取舍");
        add("forbidden_hex_wand_core_domain_perfect", "core", "", "", "", "", "EFFICACY=1.28;RANGE=0.78;RADIUS=1.55", "保留该系列原有取舍");
        add("forbidden_hex_wand_core_san", "core", "san", "", "mind", "", "EXTRA_POOL=0.9;SOURCE_COST=0.84;EFFICACY=1.26;POWER=1.14", "理智散射额外减30%，不删除支付/精神风险");
        add("forbidden_hex_wand_core_life", "core", "life", "", "heal", "", "COOLDOWN=1.06;SOURCE_COST=0.84;EFFICACY=1.24;POWER=1.12", "多目标愈可把同脉冲未用治疗份额转给同区另一合法目标，仍受原总额/目标数限制");
        add("forbidden_hex_wand_core_dark", "core", "dark", "", "debuff", "", "COST=0.92;COOLDOWN=0.82;EFFICACY=1.26;POWER=1.16", "击可选80%即时+20%短侵蚀变体，结构费8U，占第二效果位；不附压疗、不作用治疗");
        add("forbidden_hex_wand_core_white", "core", "white", "", "defense", "", "REGEN_EFF=1.0;EXTRA_POOL=1.35;EFFICACY=1.24;POWER=1.12", "保留防御源专精与额外容量");
        add("forbidden_hex_wand_core_perpetual", "core", "", "", "", "MAIN_REGEN_DOUBLE_WHEN_EXTRA_EMPTY", "MAIN_REGEN=0.75;EXTRA_POOL=2.0;EFFICACY=1.3", "本杖四源额外池全空时主池恢复0.75×2=1.50；双持先算各杖完整被动包再取强，不能借普通杖1倍与本杖flag拼成2倍");
        add("forbidden_hex_wand_core_tidal", "core", "", "", "", "", "EXTRA_POOL=0.8;REGEN_EFF=1.7;EXTRA_REGEN_INTERVAL=2.5;EFFICACY=1.25", "小容量换快恢复；持久恢复时钟，不因换手/重登重置到立即跳点");
        add("forbidden_hex_wand_core_collapse", "core", "", "", "", "", "DEFENSE_COST=1.3;ATTACK_COOLDOWN=0.6;THIRD_COOLDOWN=0.75;EFFICACY=1.36", "30秒内每第三次有效提交触发一次第三发CD；连发/分支不分别计数");
        add("forbidden_hex_wand_core_bulwark", "core", "", "", "", "", "ATTACK_COST=1.3;DEFENSE_COOLDOWN=0.6;THIRD_POWER=1.15;EFFICACY=1.32", "第三发仅防御效能×1.15，仍进最终封顶/费用/共享池；不每脉冲触发");
        ink("chi", "炽", "1.08", "1.0", "粒屑扩散快；仅击/爆的预算内10%可改为短灼烧，绝不附赠总伤害");
        ink("rang", "壤", "0.94", "1.02", "速度×0.92、重力略增；护/屏材质更稳，容量仍按同一预算");
        ink("ju", "飓", "0.92", "0.94", "速度×1.10；牵斥/涛的位移分配更快，不增总位移");
        ink("man", "蔓", "0.96", "1.0", "轨迹曲展；缚可把强度换较长寿命，不超控制积分");
        ink("shi", "蚀", "0.98", "1.0", "缓漂破碎；蚀的脉冲偏后置，不新增压疗层数");
        ink("xu", "序", "1.04", "1.04", "散射更小；断/净按固定优先级选择，不增加解除点");
        ink("hun", "混", "1.0", "1.0", "仅外观种子差异；首版费用/命中确定，不沿用未实现的随机占位承诺");
        ink("yuan", "渊", "1.08", "1.08", "慢速收束的外观；压仍固定各半分配下压/迟滞预算，不改变控制判定");
        ink("yao", "耀", "1.02", "1.0", "轻片上扬；净优先清理许可侵蚀，按同一解除账本");
        ink("an", "黯", "1.02", "0.98", "细丝贴附；蚀可把部分直接分量改为持续，不增总量");
        ink("xing", "星", "1.12", "1.1", "稀疏多层粒簇；仅san源合法，运动变化不获得穿墙能力");
    }
    private ReworkPartCatalog() {}
    private static void add(String path, String kind, String source, String ink, String scope,
                            String flags, String values, String behavior) {
        Map<Stat, ExactValue> parsed = new EnumMap<>(Stat.class);
        for (String entry : values.split(";")) {
            String[] pair = entry.split("=", -1);
            if (parsed.put(Stat.valueOf(pair[0]), ExactValue.decimal(pair[1])) != null)
                throw new IllegalStateException("Duplicate stat " + path);
        }
        Set<Flag> parsedFlags = EnumSet.noneOf(Flag.class);
        if (!flags.isEmpty()) for (String flag : flags.split(",")) parsedFlags.add(Flag.valueOf(flag));
        Part part = new Part("forbidden_hex:" + path, Kind.valueOf(kind.toUpperCase(Locale.ROOT)),
                source, ink, scope, parsedFlags, parsed, behavior);
        if (PARTS.putIfAbsent(part.id(), part) != null) throw new IllegalStateException("Duplicate part " + path);
    }
    private static void ink(String id, String label, String cost, String cooldown, String contract) {
        if (INKS.putIfAbsent(id, new Ink(id, label, ExactValue.decimal(cost), ExactValue.decimal(cooldown), contract)) != null)
            throw new IllegalStateException("Duplicate ink " + id);
    }
    public static Part requirePart(String registeredId) {
        if (registeredId == null) throw new IllegalArgumentException("Missing part ID");
        String canonical = registeredId.contains(":") ? registeredId : "forbidden_hex:" + registeredId;
        Part part = PARTS.get(canonical);
        if (part == null) throw new IllegalArgumentException("Unknown registered v3.2 part " + registeredId);
        return part;
    }

    public static String tipInk(String registeredId) {
        if (registeredId==null) return "";
        var part=PARTS.get(registeredId.contains(":")?registeredId:"forbidden_hex:"+registeredId);
        return part!=null && part.kind()==Kind.TIP?part.inkId():"";
    }
    public static Ink requireInk(String semanticInkId) {
        Ink ink = INKS.get(semanticInkId);
        if (ink == null) throw new IllegalArgumentException("Unknown semantic v3.2 ink " + semanticInkId);
        return ink;
    }
    public static Collection<Part> allParts() { return Collections.unmodifiableCollection(PARTS.values()); }
    public static Collection<Ink> allInks() { return Collections.unmodifiableCollection(INKS.values()); }
    public static List<Part> parts(Kind kind) { return PARTS.values().stream().filter(p -> p.kind() == kind).toList(); }
}

