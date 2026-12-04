package com.example.akaishi.forbidden.unnameable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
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

    private static final class Entry {
        int remaining;
        final long order;

        Entry(int remaining, long order) {
            this.remaining = remaining;
            this.order = order;
        }
    }

    private final Map<ResourceLocation, Entry> entries = new LinkedHashMap<>();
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
            if (entries.size() >= MAX_SOURCES) {
                evictOldest();
            }
            entries.put(id, new Entry(durationTicks, nextOrder++));
        } else {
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
        Iterator<Entry> it = entries.values().iterator();
        while (it.hasNext()) {
            Entry entry = it.next();
            entry.remaining -= elapsedTicks;
            if (entry.remaining <= 0) {
                it.remove();
            }
        }
        return refresh();
    }

    /** 清空全部来源（效果被移除时） */
    public boolean clear() {
        if (entries.isEmpty()) {
            return false;
        }
        entries.clear();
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
            item.putInt(TAG_TICKS, e.getValue().remaining);
            list.add(item);
        }
        tag.put(TAG_LIST, list);
        return tag;
    }

    /** 读档：坏 ID、非正剩余、重复项跳过；缺键得到空集合 */
    public void load(CompoundTag tag) {
        entries.clear();
        nextOrder = 0;
        onsetSeq = 0;
        onsetExposureSeconds = 0;
        if (tag != null) {
            ListTag list = tag.getList(TAG_LIST, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size() && entries.size() < MAX_SOURCES; i++) {
                CompoundTag item = list.getCompound(i);
                ResourceLocation id = ResourceLocation.tryParse(item.getString(TAG_ID));
                int ticks = item.getInt(TAG_TICKS);
                if (id == null || ticks <= 0 || entries.containsKey(id)) {
                    continue;
                }
                entries.put(id, new Entry(ticks, nextOrder++));
            }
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
        return new UnnameableResolved(true, ceiling, tint, combatSafe, onsetSeq, onsetExposureSeconds, primary);
    }

    private void evictOldest() {
        ResourceLocation oldest = null;
        long min = Long.MAX_VALUE;
        for (Map.Entry<ResourceLocation, Entry> e : entries.entrySet()) {
            if (e.getValue().order < min) {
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