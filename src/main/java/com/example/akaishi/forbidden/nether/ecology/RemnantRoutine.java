package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.nbt.CompoundTag;

/** Loaded simulation ticks only. Day time, wall time and unloaded time cannot grant stock. */
public final class RemnantRoutine {
    public static final int CYCLE_TICKS = 24000;
    public static final int WORK_REQUIRED = 600;
    public static final int RESTOCK_INTERVAL = 6000;
    public enum Profession { GROCER, HERDER, ARTISAN, FARMER, COOK, WEAVER }
    public enum Activity { REST, WORK, SOCIAL, TRADE, WATCH, DEFEND, RETREAT, RETURN }
    private int cycleTick;
    private int workTicks;
    private int restocks;
    private int restockCooldown;

    public Activity scheduled(int stagger) {
        int phase = Math.floorMod(cycleTick + stagger, CYCLE_TICKS);
        if (phase < 2400) return Activity.WATCH;
        if (phase < 12000) return Activity.WORK;
        if (phase < 15600) return Activity.SOCIAL;
        return Activity.REST;
    }

    public void tick(boolean safelyWorking) {
        if (++cycleTick == CYCLE_TICKS) { cycleTick = 0; restocks = 0; }
        if (restockCooldown > 0) restockCooldown--;
        if (safelyWorking && workTicks < WORK_REQUIRED) workTicks++;
    }

    public boolean readyToRestock() {
        return workTicks >= WORK_REQUIRED && restocks < 2 && restockCooldown == 0;
    }

    public void didRestock() {
        if (!readyToRestock()) throw new IllegalStateException("Restocking requires safe loaded work");
        workTicks = 0;
        restocks++;
        restockCooldown = RESTOCK_INTERVAL;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("CycleTick", cycleTick);
        tag.putInt("WorkTicks", workTicks);
        tag.putInt("Restocks", restocks);
        tag.putInt("RestockCooldown", restockCooldown);
        return tag;
    }

    public void load(CompoundTag tag) {
        cycleTick = Math.max(0, Math.min(CYCLE_TICKS - 1, tag.getInt("CycleTick")));
        workTicks = Math.max(0, Math.min(WORK_REQUIRED, tag.getInt("WorkTicks")));
        restocks = Math.max(0, Math.min(2, tag.getInt("Restocks")));
        restockCooldown = Math.max(0, Math.min(RESTOCK_INTERVAL, tag.getInt("RestockCooldown")));
    }
}
