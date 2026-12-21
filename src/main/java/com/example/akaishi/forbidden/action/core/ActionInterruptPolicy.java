package com.example.akaishi.forbidden.action.core;

/**
 * 动作可被打断的条件位标志（死亡与跨维度切换始终强制取消，不受此标志豁免）。
 */
public final class ActionInterruptPolicy {
    public static final int NONE = 0;
    public static final int ON_HIGHER_PRIORITY = 1 << 0;
    public static final int ON_SAME_OR_HIGHER_PRIORITY = 1 << 1;
    public static final int ON_MOVE = 1 << 2;
    public static final int ON_HURT = 1 << 3;
    public static final int ON_ITEM_SWAP = 1 << 4;

    /** 默认战斗动作策略：允许更高优先级打断与主手换物打断。 */
    public static final int DEFAULT_COMBAT = ON_HIGHER_PRIORITY | ON_ITEM_SWAP;

    /** 默认不可取消的高优动作（如过场、处决）：仅允许更高优先级抢占。 */
    public static final int LOCKED = ON_HIGHER_PRIORITY;

    private ActionInterruptPolicy() {
    }

    public static boolean has(int flags, int mask) {
        return (flags & mask) != 0;
    }

    public static boolean allowsPreempt(int currentFlags, int currentPriority, int incomingPriority) {
        if (incomingPriority > currentPriority) {
            return has(currentFlags, ON_HIGHER_PRIORITY) || has(currentFlags, ON_SAME_OR_HIGHER_PRIORITY);
        }
        if (incomingPriority == currentPriority) {
            return has(currentFlags, ON_SAME_OR_HIGHER_PRIORITY);
        }
        return false;
    }
}
