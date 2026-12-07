package com.example.akaishi.forbidden.ritual;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/** Locked settings for the paid field after its preparation stages. */
record RitualSustain(int radius, int duration, int rate) {
    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Radius", radius);
        tag.putInt("Duration", duration);
        tag.putInt("Rate", rate);
        return tag;
    }

    @Nullable
    static RitualSustain load(CompoundTag tag) {
        if (!tag.contains("Radius", Tag.TAG_INT) || !tag.contains("Duration", Tag.TAG_INT)
                || !tag.contains("Rate", Tag.TAG_INT)) return null;
        int radius = tag.getInt("Radius");
        int duration = tag.getInt("Duration");
        int rate = tag.getInt("Rate");
        return radius >= 1 && radius <= 16 && duration >= 1 && duration <= 3600 && rate >= 1 && rate <= 64
                ? new RitualSustain(radius, duration, rate) : null;
    }
}
