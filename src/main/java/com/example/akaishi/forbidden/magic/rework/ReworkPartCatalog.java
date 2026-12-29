package com.example.akaishi.forbidden.magic.rework;

import java.util.*;

/** Parts come from WandPartCatalog (2026-12-06 material rework v2); inks keep the v3.2 decimal tokens.
 * Registered part IDs and semantic ink IDs are separate. Behaviors are plan inputs only.
 */
public final class ReworkPartCatalog {
    public enum Kind { TIP, HANDLE, CORE }
    public enum Stat { ATTACK_COOLDOWN, ATTACK_COST, CAST_TIME, COOLDOWN, COST, DEFENSE_COOLDOWN,
        DEFENSE_COST, EFFICACY, EXTRA_POOL, EXTRA_POOL_FLAT, EXTRA_REGEN_INTERVAL, HEAT_DISSIPATION,
        HEAT_THRESHOLD, INK_COST, MAIN_REGEN, POWER, RADIUS, RANGE, REGEN_EFF,
        SOURCE_COOLDOWN, SOURCE_COST, THIRD_COOLDOWN, THIRD_POWER, SPELL_POWER }
    public enum Flag { OVERFLOW_TO_EXTRA, MAIN_REGEN_DOUBLE_WHEN_EXTRA_EMPTY }
    public record Part(String id, Kind kind, String sourceId, String inkId, String powerScope,
                       Set<Flag> flags, Map<Stat, ExactValue> values, String behaviorContract) {
        public Part { flags = Set.copyOf(flags); values = Map.copyOf(values); }
        public boolean has(Stat stat) { return values.containsKey(stat); }
        /** Additive-only properties default to zero; multipliers to one; interval to 5 seconds. */
        public ExactValue value(Stat stat) {
            if (stat == Stat.EXTRA_REGEN_INTERVAL) return values.getOrDefault(stat, ExactValue.of(5));
            return values.getOrDefault(stat, stat == Stat.EXTRA_POOL_FLAT || stat == Stat.SPELL_POWER
                    ? ExactValue.ZERO : ExactValue.ONE);
        }
    }
    public record Ink(String id, String label, ExactValue cost, ExactValue cooldown, String planContract) {
        public boolean supportsSource(String sourceId) { return !"xing".equals(id) || "san".equals(sourceId); }
    }
    private static final Map<String, Ink> INKS = new LinkedHashMap<>();
    private static volatile long partsRevision = Long.MIN_VALUE;
    private static volatile Map<String, Part> parts = Map.of();
    static {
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

    /** 按 {@link com.example.akaishi.forbidden.wand.WandPartCatalog#revision()} 惰性重建，确保热重载即时同步且无静态初始化环。 */
    private static Map<String, Part> currentParts() {
        long rev = com.example.akaishi.forbidden.wand.WandPartCatalog.revision();
        if (rev != partsRevision) {
            rebuildParts(rev);
        }
        return parts;
    }

    private static synchronized void rebuildParts(long targetRevision) {
        if (targetRevision == partsRevision) return;
        Map<String, Part> next = new LinkedHashMap<>();
        for (com.example.akaishi.forbidden.wand.WandPartCatalog.Entry entry
                : com.example.akaishi.forbidden.wand.WandPartCatalog.all().values()) {
            add(next, entry.id(), entry.kind().name().toLowerCase(Locale.ROOT), entry.sourceId(), entry.inkId(), "", "",
                    entry.values(), "材料部件 v2：数值由 WandPartCatalog 给出，无额外行为");
        }
        parts = Collections.unmodifiableMap(next);
        partsRevision = targetRevision;
    }

    private static void add(Map<String, Part> target, String path, String kind, String source, String ink, String scope,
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
        if (target.putIfAbsent(part.id(), part) != null) throw new IllegalStateException("Duplicate part " + path);
    }
    private static void ink(String id, String label, String cost, String cooldown, String contract) {
        if (INKS.putIfAbsent(id, new Ink(id, label, ExactValue.decimal(cost), ExactValue.decimal(cooldown), contract)) != null)
            throw new IllegalStateException("Duplicate ink " + id);
    }
    public static Part requirePart(String registeredId) {
        if (registeredId == null) throw new IllegalArgumentException("Missing part ID");
        String canonical = registeredId.contains(":") ? registeredId : "forbidden_hex:" + registeredId;
        Part part = currentParts().get(canonical);
        if (part == null) throw new IllegalArgumentException("Unknown registered v3.2 part " + registeredId);
        return part;
    }

    public static String tipInk(String registeredId) {
        if (registeredId==null) return "";
        var part=currentParts().get(registeredId.contains(":")?registeredId:"forbidden_hex:"+registeredId);
        return part!=null && part.kind()==Kind.TIP?part.inkId():"";
    }
    public static Ink requireInk(String semanticInkId) {
        Ink ink = INKS.get(semanticInkId);
        if (ink == null) throw new IllegalArgumentException("Unknown semantic v3.2 ink " + semanticInkId);
        return ink;
    }
    public static Collection<Part> allParts() { return currentParts().values(); }
    public static Collection<Ink> allInks() { return Collections.unmodifiableCollection(INKS.values()); }
    public static List<Part> parts(Kind kind) { return currentParts().values().stream().filter(p -> p.kind() == kind).toList(); }
}

