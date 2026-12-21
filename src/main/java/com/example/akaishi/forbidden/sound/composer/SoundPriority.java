package com.example.akaishi.forbidden.sound.composer;

/**
 * 声部优先级：当声部预算或单 tick 配额吃紧时，高优先级层可抢占低优先级声部，
 * 避免高频普通命中淹没破盾、抵抗、失败或主目标反馈。
 */
public enum SoundPriority {
    AMBIENT(0),
    NORMAL(1),
    IMPORTANT(2),
    CRITICAL(3);

    private final int weight;

    SoundPriority(int weight) {
        this.weight = weight;
    }

    public int weight() {
        return weight;
    }

    public boolean outranks(SoundPriority other) {
        return this.weight > other.weight;
    }
}
