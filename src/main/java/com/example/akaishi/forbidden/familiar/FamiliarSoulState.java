package com.example.akaishi.forbidden.familiar;

import net.minecraft.nbt.CompoundTag;

/** Contract-persisted timers use overworld game time, never entity tickCount. */
public final class FamiliarSoulState {
    private CompoundTag data = new CompoundTag();

    public CompoundTag save() { return data.copy(); }
    public CompoundTag section(String key) {
        if (!data.contains(key, net.minecraft.nbt.Tag.TAG_COMPOUND)) data.put(key, new CompoundTag());
        return data.getCompound(key);
    }
    public void load(CompoundTag tag) { data = tag.copy(); }
    public long time(String key) { return data.getLong(key); }
    public void time(String key, long value) { data.putLong(key, value); }
    public boolean ready(String key, long now) { return !data.contains(key) || time(key) <= now; }
    public boolean claim(String key, long now, int ticks) {
        if (!ready(key, now)) return false;
        time(key, now + ticks);
        return true;
    }
    public int count(String key) { return data.getInt(key); }
    public void count(String key, int value) { data.putInt(key, Math.max(0, value)); }
    public void text(String key, String value) { data.putString(key, value); }
    public String text(String key) { return data.getString(key); }
    public int chargeHunger(double cost) {
        double debt = data.getDouble("hungerDebt") + Math.max(0, cost);
        int paid = (int) Math.floor(debt + 1.0E-9);
        data.putDouble("hungerDebt", Math.max(0, debt - paid));
        return paid;
    }
    public boolean attackReady(double ticksPerAttack) {
        double progress = data.getDouble("attackProgress") + 1;
        boolean ready = progress + 1.0E-9 >= ticksPerAttack;
        data.putDouble("attackProgress", ready ? Math.max(0, progress - ticksPerAttack) : progress);
        return ready;
    }
}
