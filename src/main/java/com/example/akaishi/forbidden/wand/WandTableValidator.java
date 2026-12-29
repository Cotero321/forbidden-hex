package com.example.akaishi.forbidden.wand;

import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.magic.rework.ReworkPartCatalog;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 法杖部件表自检（2026-12-06 材料部件 v2）。
 *
 * <p>检查三张运行时表与 {@link WandPartCatalog}、{@link ReworkPartCatalog} 三方一致；
 * 数值落在设计上限内；每种模组材料都有普通与活化两件；额外池容量与恢复包络合法。
 */
public final class WandTableValidator {
    /** 目录规模：杖端 40、杖柄 36、杖芯 53 */
    public static final int TIPS = 40, HANDLES = 36, CORES = 53;
    private static final float SPELL_POWER_MAX = 0.25f;
    private static final float FACTOR_MIN = 0.70f, FACTOR_MAX = 1.80f;

    private WandTableValidator() {
    }

    /** 候选快照事务校验（无静态回环，供 {@link WandPartCatalog} 在热重载提交前原子拦错）。 */
    static List<String> validateCandidate(Map<String, WandPartCatalog.Entry> entries,
                                          Map<String, WandPartDef> tips,
                                          Map<String, WandPartDef> handles,
                                          Map<String, WandPartDef> cores) {
        List<String> failures = new ArrayList<>();
        validate("tip", tips.values(), failures);
        validate("handle", handles.values(), failures);
        validate("core", cores.values(), failures);
        if (tips.size() != TIPS || handles.size() != HANDLES || cores.size() != CORES) {
            failures.add("expected " + TIPS + "/" + HANDLES + "/" + CORES + " tables, got "
                    + tips.size() + "/" + handles.size() + "/" + cores.size());
            return failures;
        }
        Set<String> actual = new HashSet<>(tips.keySet());
        actual.addAll(handles.keySet());
        actual.addAll(cores.keySet());
        if (!actual.equals(entries.keySet())) {
            failures.add("runtime tables do not match WandPartCatalog");
        }
        for (WandPartCatalog.Entry entry : entries.values()) {
            boolean modMaterial = !entry.materialItem().startsWith("minecraft:");
            if (modMaterial && !entry.activated() && !entries.containsKey(entry.id() + "_active"))
                failures.add("missing activated sibling " + entry.id());
            if (entry.activated() && (!modMaterial || !entry.id().endsWith("_active")))
                failures.add("activated part must come from a mod material " + entry.id());
            if (!entry.inkId().isEmpty() && !MagicInkTable.order().contains(entry.inkId()))
                failures.add("unknown ink " + entry.id() + ":" + entry.inkId());
            for (var kv : entry.valueMap().entrySet()) {
                try {
                    ReworkPartCatalog.Stat.valueOf(kv.getKey());
                    com.example.akaishi.forbidden.magic.rework.ExactValue.decimal(kv.getValue());
                } catch (RuntimeException invalid) {
                    failures.add("invalid rework stat " + entry.id() + ":" + kv.getKey() + "=" + kv.getValue());
                }
            }
        }
        validateResources(tips, handles, cores, failures);
        return failures;
    }

    public static List<String> inspect() {
        List<String> failures = validateCandidate(WandPartCatalog.all(),
                WandTipTable.all(), WandHandleTable.all(), WandCoreTable.all());
        Set<String> actual = new HashSet<>(WandTipTable.all().keySet());
        actual.addAll(WandHandleTable.all().keySet());
        actual.addAll(WandCoreTable.all().keySet());
        Set<String> reworkIds = new HashSet<>();
        for (var part : ReworkPartCatalog.allParts()) {
            String path = part.id().substring("forbidden_hex:".length());
            reworkIds.add(path);
            WandPartCatalog.Entry entry = WandPartCatalog.get(path);
            if (entry == null || !entry.kind().name().equals(part.kind().name()))
                failures.add("rework part kind/ID does not match catalog " + part.id());
        }
        if (!actual.equals(reworkIds)) failures.add("rework part IDs do not match catalog");
        return failures;
    }

    private static void validateResources(Map<String, WandPartDef> tips, Map<String, WandPartDef> handles,
                                          Map<String, WandPartDef> cores, List<String> failures) {
        for (WandPartDef handle : handles.values())
            for (WandPartDef core : cores.values())
                for (MagicSource source : MagicSource.values()) {
                    for (WandPartDef tip : List.of(first(tips), last(tips))) {
                        List<WandPartDef> parts = List.of(tip, handle, core);
                        float cap = WandModifiers.extraPoolCapacity(parts, 1000, source);
                        float highLevel = WandModifiers.extraPoolCapacity(parts, 2000, source);
                        float regen = WandModifiers.extraRegenAmount(parts, source);
                        float interval = WandModifiers.extraRegenIntervalSeconds(parts, source);
                        if (!Float.isFinite(cap) || cap < 1000 || cap > 6000 || cap != highLevel)
                            failures.add("invalid source-independent capacity " + handle.id() + "+" + core.id() + ":" + source);
                        if (!Float.isFinite(regen) || regen < 100 || regen > 250 || interval < 2.5f || interval > 5f)
                            failures.add("invalid extra recovery " + handle.id() + "+" + core.id() + ":" + source);
                    }
                }
        if (WandModifiers.extraPoolCapacity(List.of(), 1000, MagicSource.LIFE) != 1000f
                || WandModifiers.extraRegenAmount(List.of(), MagicSource.LIFE) != 100f)
            failures.add("base extra capacity/recovery must be 1000/100");
    }

    private static WandPartDef first(Map<String, WandPartDef> table) {
        return table.values().iterator().next();
    }

    private static WandPartDef last(Map<String, WandPartDef> table) {
        WandPartDef last = null;
        for (WandPartDef part : table.values()) last = part;
        return last;
    }

    private static void validate(String table, Iterable<WandPartDef> parts, List<String> failures) {
        Set<String> ids = new HashSet<>();
        for (WandPartDef part : parts) {
            if (!ids.add(part.id())) failures.add(table + " duplicate id " + part.id());
            if (!part.sourceId().isEmpty() && java.util.Arrays.stream(MagicSource.values())
                    .noneMatch(source -> source.id().equals(part.sourceId())))
                failures.add(table + " unknown source " + part.id() + ":" + part.sourceId());
            float spellPower = part.mod(WandMod.SPELL_POWER);
            if (!Float.isFinite(spellPower) || spellPower < 0f || spellPower > SPELL_POWER_MAX)
                failures.add(table + " spell power outside 0.." + SPELL_POWER_MAX + " " + part.id());
            if (part.mod(WandMod.EFFICACY) != 1f || part.mod(WandMod.POWER) != 1f)
                failures.add(table + " v2 parts must not use EFFICACY/POWER " + part.id());
            for (var entry : part.mods().entrySet()) {
                if (!entry.getKey().multiplicative()) continue;
                float value = entry.getValue();
                if (!Float.isFinite(value) || value < FACTOR_MIN || value > FACTOR_MAX)
                    failures.add(table + " factor outside safe range " + part.id() + ":" + entry.getKey() + "=" + value);
            }
        }
    }
}
