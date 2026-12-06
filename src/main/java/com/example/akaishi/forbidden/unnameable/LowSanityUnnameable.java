package com.example.akaishi.forbidden.unnameable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** The natural source's server clock, measured in online player ticks. */
final class LowSanityUnnameable {
    private static final float ENTRY_PERCENT = 20f;
    private static final float ACCELERATED_PERCENT = 10f;
    private static final int RECOVERY_TICKS = 100;

    private enum Stage {
        INACTIVE(0, 0, 0f),
        ONE(600, 100, 24f),
        TWO(1200, 300, 22f),
        THREE(0, 0, 20f);

        final int normalTicks;
        final int acceleratedTicks;
        final float recoveryPercent;

        Stage(int normalTicks, int acceleratedTicks, float recoveryPercent) {
            this.normalTicks = normalTicks;
            this.acceleratedTicks = acceleratedTicks;
            this.recoveryPercent = recoveryPercent;
        }
    }

    private static final Stage[] STAGES = Stage.values();
    private Stage stage = Stage.INACTIVE;
    private int dwellTicks;
    private int recoveryTicks;

    int grade() {
        return stage.ordinal();
    }

    void tick(float percent, boolean enabled) {
        if (!enabled) {
            moveTo(Stage.INACTIVE);
            return;
        }
        if (stage == Stage.INACTIVE) {
            if (percent <= ENTRY_PERCENT) {
                moveTo(Stage.ONE);
            }
            return;
        }
        if (percent > stage.recoveryPercent) {
            if (++recoveryTicks >= RECOVERY_TICKS) {
                moveTo(STAGES[grade() - 1]);
            }
            return;
        }
        recoveryTicks = 0;
        if (stage != Stage.THREE && percent <= ENTRY_PERCENT) {
            int required = percent <= ACCELERATED_PERCENT ? stage.acceleratedTicks : stage.normalTicks;
            if (++dwellTicks >= required) {
                moveTo(STAGES[grade() + 1]);
            }
        }
    }

    void reset() {
        moveTo(Stage.INACTIVE);
    }

    private void moveTo(Stage next) {
        stage = next;
        dwellTicks = 0;
        recoveryTicks = 0;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("grade", grade());
        tag.putInt("dwell", dwellTicks);
        tag.putInt("recovery", recoveryTicks);
        return tag;
    }

    void load(CompoundTag tag) {
        reset();
        int grade = tag.getInt("grade");
        if (!tag.contains("grade", Tag.TAG_INT) || grade <= 0 || grade >= STAGES.length) {
            return;
        }
        stage = STAGES[grade];
        dwellTicks = Math.max(0, Math.min(Math.max(0, stage.normalTicks - 1), tag.getInt("dwell")));
        recoveryTicks = Math.max(0, Math.min(RECOVERY_TICKS - 1, tag.getInt("recovery")));
    }
}
