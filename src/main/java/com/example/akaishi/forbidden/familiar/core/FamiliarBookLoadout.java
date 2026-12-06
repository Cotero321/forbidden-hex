package com.example.akaishi.forbidden.familiar.core;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.EnumSet;

/** Immutable book knowledge and slot assignments for one familiar. */
public final class FamiliarBookLoadout {
    public static final int SLOT_COUNT = 4;
    public static final FamiliarBookLoadout EMPTY = new FamiliarBookLoadout(
            EnumSet.noneOf(FamiliarBookSkill.class), new FamiliarBookSkill[SLOT_COUNT]);

    private final EnumSet<FamiliarBookSkill> learned;
    private final FamiliarBookSkill[] slots;

    private FamiliarBookLoadout(EnumSet<FamiliarBookSkill> learned, FamiliarBookSkill[] slots) {
        this.learned = learned;
        this.slots = slots;
    }

    public static int unlockedSlots(int level) {
        return Math.min(SLOT_COUNT, 1 + Math.max(0, level) / 3);
    }

    public boolean learned(FamiliarBookSkill skill) {
        return learned.contains(skill);
    }

    @Nullable
    public FamiliarBookSkill equipped(int slot) {
        return slot >= 0 && slot < SLOT_COUNT ? slots[slot] : null;
    }

    public int slotOf(FamiliarBookSkill skill) {
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (skill != null && slots[i] == skill) return i;
        }
        return -1;
    }

    private static boolean eligible(FamiliarBookSkill skill, int level, FamiliarTemplateId template, int traits) {
        return skill != null && template.isConfigured() && level >= skill.minLevel() && skill.supports(template, traits);
    }

    /** Returns the original snapshot when the requested change is invalid. */
    public FamiliarBookLoadout withAction(FamiliarBookSkill skill, int slot, int level, FamiliarTemplateId template, int traits) {
        if (!eligible(skill, level, template, traits)) return this;
        if (slot == -1) {
            if (learned(skill)) return this;
            EnumSet<FamiliarBookSkill> next = learned.clone();
            next.add(skill);
            return new FamiliarBookLoadout(next, slots);
        }
        if (slot < 0 || slot >= unlockedSlots(level) || !learned(skill)) return this;
        FamiliarBookSkill[] next = slots.clone();
        int previous = slotOf(skill);
        if (previous >= 0) next[previous] = slots[slot];
        next[slot] = previous == slot ? null : skill;
        return new FamiliarBookLoadout(learned, next);
    }

    /** Losing a slot or changing form only removes the affected assignments. */
    public FamiliarBookLoadout forForm(int level, FamiliarTemplateId template, int traits) {
        FamiliarBookSkill[] next = slots;
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (slots[i] != null && (i >= unlockedSlots(level) || !eligible(slots[i], level, template, traits))) {
                if (next == slots) next = slots.clone();
                next[i] = null;
            }
        }
        return next == slots ? this : new FamiliarBookLoadout(learned, next);
    }

    /** Each learned skill's stable ID maps to its slot, or -1 when unequipped. */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        for (FamiliarBookSkill skill : learned) tag.putInt(skill.id(), slotOf(skill));
        return tag;
    }

    public static FamiliarBookLoadout load(CompoundTag tag) {
        if (tag.isEmpty()) return EMPTY;
        EnumSet<FamiliarBookSkill> learned = EnumSet.noneOf(FamiliarBookSkill.class);
        FamiliarBookSkill[] slots = new FamiliarBookSkill[SLOT_COUNT];
        for (FamiliarBookSkill skill : FamiliarBookSkill.values()) {
            if (!tag.contains(skill.id(), Tag.TAG_INT)) continue;
            learned.add(skill);
            int slot = tag.getInt(skill.id());
            if (slot >= 0 && slot < SLOT_COUNT && slots[slot] == null) slots[slot] = skill;
        }
        return learned.isEmpty() ? EMPTY : new FamiliarBookLoadout(learned, slots);
    }
}
