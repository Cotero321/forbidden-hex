package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Held by the server level. Only pack satiety survives a save, not live hunt reservations. */
final class GrayManeHunts extends SavedData {
    static final int SATIETY_TICKS = 12_000;
    private static final double LOCAL_SEPARATION_SQ = 96 * 96;
    private final Map<UUID, Long> fedUntil = new HashMap<>();
    private final Map<UUID, Hunt> active = new HashMap<>();

    static GrayManeHunts get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(GrayManeHunts::load, GrayManeHunts::new, "forbidden_hex_gray_mane_hunts");
    }

    boolean isFed(UUID pack, long now) { return fedUntil.getOrDefault(pack, 0L) > now; }

    Hunt current(ServerLevel level, UUID pack) {
        Hunt hunt = active.get(pack);
        if (hunt == null) return null;
        if (hunt.expires <= level.getGameTime() || !(level.getEntity(hunt.leader) instanceof Mob leader)
                || !leader.isAlive() || leader.isNoAi()
                || !(level.getEntity(hunt.prey) instanceof LivingEntity prey) || !prey.isAlive()) {
            active.remove(pack);
            return null;
        }
        return hunt;
    }

    boolean isAreaBusy(ServerLevel level, BlockPos home) {
        for (UUID other : active.keySet().toArray(UUID[]::new)) {
            Hunt hunt = current(level, other);
            if (hunt != null && nearby(hunt, home)) return true;
        }
        return false;
    }

    boolean reserve(ServerLevel level, UUID pack, Mob leader, LivingEntity prey, BlockPos home) {
        for (UUID other : active.keySet().toArray(UUID[]::new)) {
            Hunt hunt = current(level, other);
            if (hunt != null && (hunt.prey.equals(prey.getUUID()) || other.equals(pack) || nearby(hunt, home))) return false;
        }
        active.put(pack, new Hunt(leader.getUUID(), prey.getUUID(), home.immutable(), level.getGameTime() + 400));
        return true;
    }

    private static boolean nearby(Hunt hunt, BlockPos home) {
        return hunt.home.distSqr(home) < LOCAL_SEPARATION_SQ;
    }

    void cancel(UUID pack, UUID leader) {
        Hunt hunt = active.get(pack);
        if (hunt != null && hunt.leader.equals(leader)) active.remove(pack);
    }

    void finish(UUID pack, Hunt hunt, long now) {
        if (!active.remove(pack, hunt)) return;
        fedUntil.values().removeIf(end -> end <= now);
        fedUntil.put(pack, now + SATIETY_TICKS);
        setDirty();
    }

    private static GrayManeHunts load(CompoundTag tag) {
        GrayManeHunts data = new GrayManeHunts();
        ListTag packs = tag.getList("FedPacks", Tag.TAG_COMPOUND);
        for (int i = 0; i < packs.size(); i++) {
            CompoundTag pack = packs.getCompound(i);
            if (pack.hasUUID("Pack") && pack.getLong("Until") > 0) data.fedUntil.put(pack.getUUID("Pack"), pack.getLong("Until"));
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        ListTag packs = new ListTag();
        fedUntil.forEach((id, until) -> {
            CompoundTag pack = new CompoundTag();
            pack.putUUID("Pack", id);
            pack.putLong("Until", until);
            packs.add(pack);
        });
        tag.put("FedPacks", packs);
        return tag;
    }

    record Hunt(UUID leader, UUID prey, BlockPos home, long expires) { }
}
