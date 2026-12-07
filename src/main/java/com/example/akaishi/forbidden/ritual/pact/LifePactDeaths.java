package com.example.akaishi.forbidden.ritual.pact;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Deaths of bound non-player entities. Unload, despawn and dimension travel never enter this set. */
final class LifePactDeaths extends SavedData {
    private static final String SAVE_ID = "forbidden_hex_life_pact_deaths";
    private static final String TRACKED = "forbidden_hex:life_pact_tracked";
    private final Set<UUID> confirmed = new HashSet<>();

    static void watch(LivingEntity target) {
        if (!(target instanceof Player)) target.getPersistentData().putBoolean(TRACKED, true);
    }

    static void record(ServerLevel level, LivingEntity target) {
        if (target instanceof Player || !target.getPersistentData().getBoolean(TRACKED)) return;
        LifePactDeaths data = get(level);
        if (data.confirmed.add(target.getUUID())) data.setDirty();
    }

    static boolean contains(ServerLevel level, UUID targetId) {
        return get(level).confirmed.contains(targetId);
    }

    private static LifePactDeaths get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage()
                .computeIfAbsent(LifePactDeaths::load, LifePactDeaths::new, SAVE_ID);
    }

    private static LifePactDeaths load(CompoundTag tag) {
        LifePactDeaths data = new LifePactDeaths();
        for (Tag entry : tag.getList("Deaths", Tag.TAG_INT_ARRAY)) {
            if (entry instanceof IntArrayTag uuid && uuid.size() == 4) {
                data.confirmed.add(NbtUtils.loadUUID(uuid));
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag deaths = new ListTag();
        for (UUID uuid : confirmed) deaths.add(NbtUtils.createUUID(uuid));
        tag.put("Deaths", deaths);
        return tag;
    }
}
