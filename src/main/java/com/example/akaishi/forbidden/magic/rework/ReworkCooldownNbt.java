package com.example.akaishi.forbidden.magic.rework;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bounded storage adapter; absolute server deadlines survive the existing player lifecycle. */
public final class ReworkCooldownNbt {
    private static final int MAX_READ_ENTRIES = ReworkCooldownLedger.MAX_KEYS * 4;
    private ReworkCooldownNbt() {}

    public static CompoundTag save(ReworkCooldownLedger ledger) {
        var snapshot = ledger.snapshot();
        CompoundTag tag = new CompoundTag();
        ListTag entries = new ListTag();
        for (var entry : snapshot.entries()) {
            CompoundTag item = new CompoundTag();
            item.putString("effect", entry.key().effectId());
            item.putString("delivery", entry.key().deliveryFamily().name());
            item.putLong("until", entry.deadlineTick());
            entries.add(item);
        }
        if (!entries.isEmpty()) tag.put("effects", entries);
        if (snapshot.hasSharedLock()) tag.putLong("shared_until", snapshot.sharedLockDeadlineTick());
        return tag;
    }

    /** Invalid entries are ignored; duplicates merge by max so a short duplicate cannot clear CD.
     * No wall-clock conversion or dimension-local timestamp is introduced during reload.
     */
    public static ReworkCooldownLedger.Snapshot load(CompoundTag tag) {
        Map<ReworkCooldownLedger.Key, Long> merged = new LinkedHashMap<>();
        ListTag entries = tag.getList("effects", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(entries.size(), MAX_READ_ENTRIES); i++) {
            CompoundTag item = entries.getCompound(i);
            if (!item.contains("effect", Tag.TAG_STRING) || !item.contains("delivery", Tag.TAG_STRING)
                    || !item.contains("until", Tag.TAG_LONG) || item.getLong("until") < 0) continue;
            String effect = item.getString("effect"), delivery = item.getString("delivery");
            if (effect.length() > 128 || delivery.length() > 32) continue;
            try {
                var family = ReworkCooldownLedger.DeliveryFamily.valueOf(delivery);
                var key = new ReworkCooldownLedger.Key(effect, family);
                merged.merge(key, item.getLong("until"), Math::max);
            } catch (IllegalArgumentException ignored) {
                // Unknown effects/families have no executable authority in this version.
            }
        }
        boolean hasShared = tag.contains("shared_until", Tag.TAG_LONG) && tag.getLong("shared_until") >= 0;
        List<ReworkCooldownLedger.Entry> valid = merged.entrySet().stream()
                .map(e -> new ReworkCooldownLedger.Entry(e.getKey(), e.getValue())).toList();
        return new ReworkCooldownLedger.Snapshot(valid, hasShared, hasShared ? tag.getLong("shared_until") : 0);
    }
}
