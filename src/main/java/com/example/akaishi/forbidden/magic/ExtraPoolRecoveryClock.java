package com.example.akaishi.forbidden.magic;

/** 每玩家每源一只在线倒计时。无真实时间/离线补跳，不归物品栈所有。 */
public final class ExtraPoolRecoveryClock {
    public static final int MIN_INTERVAL = 50;
    public static final int MAX_INTERVAL = 100;
    private int remaining = -1;
    public int remaining() { return remaining; }
    public void loadRemaining(int ticks) {
        remaining = ticks < 0 ? -1 : Math.max(1, Math.min(MAX_INTERVAL, ticks));
    }
    /** 每个实际在线server tick调用一次；不会批量补历史跳。 */
    public boolean advance(int nextInterval, boolean receiverAvailable) {
        if (nextInterval < MIN_INTERVAL || nextInterval > MAX_INTERVAL)
            throw new IllegalArgumentException("extra recovery interval outside 50..100 ticks");
        if (remaining < 0) {
            if (receiverAvailable) remaining = nextInterval;
            return false;
        }
        if (remaining > 1) { remaining--; return false; }
        remaining = nextInterval;
        return receiverAvailable;
    }
}
