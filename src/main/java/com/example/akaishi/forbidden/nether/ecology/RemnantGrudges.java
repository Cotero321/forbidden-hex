package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Bounded per-attacker memory. Loaded game ticks, never day time or wall-clock time. */
public final class RemnantGrudges {
    public static final int DURATION_TICKS = 1200;
    public static final int MAX_ATTACKERS = 16;
    private final LinkedHashMap<UUID, Integer> remaining = new LinkedHashMap<>();

    public void remember(UUID attacker) {
        remaining.remove(attacker);
        remaining.put(attacker, DURATION_TICKS);
        while (remaining.size() > MAX_ATTACKERS) remaining.remove(remaining.keySet().iterator().next());
    }

    public boolean contains(UUID attacker) { return remaining.getOrDefault(attacker, 0) > 0; }
    public int remaining(UUID attacker) { return remaining.getOrDefault(attacker, 0); }

    public void tick() {
        Iterator<Map.Entry<UUID, Integer>> iterator = remaining.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Integer> entry = iterator.next();
            int value = entry.getValue() - 1;
            if (value <= 0) iterator.remove(); else entry.setValue(value);
        }
    }

    public ListTag save() {
        ListTag list = new ListTag();
        remaining.forEach((id, ticks) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Attacker", id);
            entry.putInt("Ticks", ticks);
            list.add(entry);
        });
        return list;
    }

    public void load(ListTag list) {
        remaining.clear();
        for (int i = 0; i < Math.min(list.size(), MAX_ATTACKERS); i++) {
            CompoundTag entry = list.getCompound(i);
            if (!entry.hasUUID("Attacker") || !entry.contains("Ticks", Tag.TAG_ANY_NUMERIC)) continue;
            int ticks = Math.min(DURATION_TICKS, Math.max(0, entry.getInt("Ticks")));
            if (ticks > 0) remaining.put(entry.getUUID("Attacker"), ticks);
        }
    }
}
