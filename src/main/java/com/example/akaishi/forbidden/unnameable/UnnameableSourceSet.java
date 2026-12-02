package com.example.akaishi.forbidden.unnameable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一名玩家身上的不可名状来源集合（服务端权威，挂在 {@code SanityState} 下并落盘）。
 *
 * <p>每个来源记剩余 tick 与“新施加顺序”。同一来源刷新只延长剩余时间、不改顺序——
 * 祭坛和理智过低都每秒刷新，若刷新也算“最近”，色偏会在两者之间来回跳。
 *
 * <p>所有修改方法返回“解析结果是否变化”。调用方只在变化时打同步脏标记，
 * 每秒刷新同一来源不会产生额外同步包。
 */
public final class UnnameableSourceSet {

    /** 来源条目上限：超出时移除最早施加的来源，防止内容侧乱传 ID 撑大存档与同步包 */
    public static final int MAX_SOURCES = 32;

    private static final String TAG_LIST = "list";
    private static final String TAG_ID = "id";
    private static final String TAG_TICKS = "ticks";
    private static final String TAG_LOW_SANITY = "low_sanity";

    private static final class Entry {
        int remaining;
        final long order;

        Entry(int remaining, long order) {
            this.remaining = remaining;
            this.order = order;
        }
    }

    private final Map<ResourceLocation, Entry> entries = new LinkedHashMap<>();
    private final LowSanityUnnameable lowSanity = new LowSanityUnnameable();
    private long nextOrder;
    private int onsetSeq;
    private int onsetExposureSeconds;
    private UnnameableResolved resolved = UnnameableResolved.NONE;

    /**
     * 记录一次施加。null ID 记为默认来源；非正时长忽略。
     *
     * @return 解析结果是否变化
     */
    public boolean apply(ResourceLocation sourceId, int durationTicks) {
        if (durationTicks <= 0) {
            return false;
        }
        ResourceLocation id = sourceId == null ? UnnameableSources.DEFAULT : sourceId;
        Entry entry = entries.get(id);
        if (entry == null) {
            addEntry(id, durationTicks);
        } else if (!isNatural(id)) {
            entry.remaining = Math.max(entry.remaining, durationTicks);
        }
        UnnameableProfile profile = UnnameableSources.get(id);
        if (profile.onsetExposureSeconds() > 0) {
            onsetSeq = onsetSeq == Integer.MAX_VALUE ? 1 : onsetSeq + 1;
            onsetExposureSeconds = profile.onsetExposureSeconds();
        }
        return refresh();
    }

    /**
     * 推进时间，移除到期来源。
     *
     * @return 解析结果是否变化
     */
    public boolean tick(int elapsedTicks) {
        if (elapsedTicks <= 0 || entries.isEmpty()) {
            return false;
        }
        boolean expired = entries.entrySet().removeIf(e -> {
            if (isNatural(e.getKey())) {
                return false;
            }
            Entry entry = e.getValue();
            entry.remaining -= elapsedTicks;
            return entry.remaining <= 0;
        });
        return expired && refresh();
    }

    /** Advance the natural source once. Higher timed effects can mask its grade while its clock runs. */
    public boolean tickLowSanity(float percent, boolean enabled) {
        int before = lowSanity.grade();
        lowSanity.tick(percent, enabled);
        int after = lowSanity.grade();
        if (before == after) {
            return false;
        }
        if (after == 0) {
            entries.remove(UnnameableSources.LOW_SANITY);
        } else if (before == 0 && !entries.containsKey(UnnameableSources.LOW_SANITY)) {
            addEntry(UnnameableSources.LOW_SANITY, 0);
        }
        return refresh();
    }

    /** Vanilla effect removal clears timed sources. The natural source is driven by SAN. */
    public boolean clearTimedSources() {
        return entries.keySet().removeIf(id -> !isNatural(id)) && refresh();
    }

    private boolean isNatural(ResourceLocation id) {
        return lowSanity.grade() > 0 && UnnameableSources.LOW_SANITY.equals(id);
    }

    private void addEntry(ResourceLocation id, int durationTicks) {
        if (entries.size() >= MAX_SOURCES) {
            evictOldest();
        }
        entries.put(id, new Entry(durationTicks, nextOrder++));
    }

    /** 清空全部来源（效果被移除时） */
    public boolean clear() {
        if (entries.isEmpty()) {
            return false;
        }
        entries.clear();
        lowSanity.reset();
        return refresh();
    }

    public UnnameableResolved resolved() {
        return resolved;
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int size() {
        return entries.size();
    }

    /** 某来源的剩余 tick；不在集合中返回 0 */
    public int remainingTicks(ResourceLocation id) {
        Entry entry = entries.get(id);
        return entry == null ? 0 : entry.remaining;
    }

    /** 存档：按施加顺序写 {id, ticks} 列表；起手序号不落盘（重登后客户端暴露同样从头计） */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (Map.Entry<ResourceLocation, Entry> e : sortedByOrder()) {
            CompoundTag item = new CompoundTag();
            item.putString(TAG_ID, e.getKey().toString());
            item.putInt(TAG_TICKS, isNatural(e.getKey()) ? 0 : e.getValue().remaining);
            list.add(item);
        }
        tag.put(TAG_LIST, list);
        if (lowSanity.grade() > 0) {
            tag.put(TAG_LOW_SANITY, lowSanity.save());
        }
        return tag;
    }

    /** 读档：坏 ID、非正剩余、重复项跳过；缺键得到空集合 */
    public void load(CompoundTag tag) {
        entries.clear();
        nextOrder = 0;
        onsetSeq = 0;
        onsetExposureSeconds = 0;
        lowSanity.load(tag == null ? new CompoundTag() : tag.getCompound(TAG_LOW_SANITY));
        if (tag != null) {
            ListTag list = tag.getList(TAG_LIST, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size() && entries.size() < MAX_SOURCES; i++) {
                CompoundTag item = list.getCompound(i);
                ResourceLocation id = ResourceLocation.tryParse(item.getString(TAG_ID));
                int ticks = item.getInt(TAG_TICKS);
                if (id == null || (ticks <= 0 && !isNatural(id)) || entries.containsKey(id)) {
                    continue;
                }
                entries.put(id, new Entry(ticks, nextOrder++));
            }
        }
        if (lowSanity.grade() > 0 && !entries.containsKey(UnnameableSources.LOW_SANITY)) {
            addEntry(UnnameableSources.LOW_SANITY, 0);
        }
        resolved = compute();
    }

    private boolean refresh() {
        UnnameableResolved next = compute();
        if (next.equals(resolved)) {
            return false;
        }
        resolved = next;
        return true;
    }

    private UnnameableResolved compute() {
        if (entries.isEmpty()) {
            return UnnameableResolved.NONE;
        }
        float ceiling = 0f;
        boolean combatSafe = false;
        ResourceLocation primary = null;
        long latest = Long.MIN_VALUE;
        for (Map.Entry<ResourceLocation, Entry> e : entries.entrySet()) {
            UnnameableProfile profile = UnnameableSources.get(e.getKey());
            ceiling = Math.max(ceiling, profile.ceiling());
            combatSafe |= profile.combatSafe();
            if (e.getValue().order > latest) {
                latest = e.getValue().order;
                primary = e.getKey();
            }
        }
        int tint = UnnameableSources.get(primary).tint();
        return new UnnameableResolved(true, ceiling, tint, combatSafe, onsetSeq, onsetExposureSeconds,
                primary, lowSanity.grade());
    }

    private void evictOldest() {
        ResourceLocation oldest = null;
        long min = Long.MAX_VALUE;
        for (Map.Entry<ResourceLocation, Entry> e : entries.entrySet()) {
            if (!isNatural(e.getKey()) && e.getValue().order < min) {
                min = e.getValue().order;
                oldest = e.getKey();
            }
        }
        if (oldest != null) {
            entries.remove(oldest);
        }
    }

    private List<Map.Entry<ResourceLocation, Entry>> sortedByOrder() {
        List<Map.Entry<ResourceLocation, Entry>> list = new ArrayList<>(entries.entrySet());
        list.sort(Comparator.comparingLong(e -> e.getValue().order));
        return list;
    }
}