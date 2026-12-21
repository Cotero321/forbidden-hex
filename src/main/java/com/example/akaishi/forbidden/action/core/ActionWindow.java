package com.example.akaishi.forbidden.action.core;

/**
 * 动作内的半开时间窗口 {@code [startTick, endTick)}（单位：经 rate 缩放后的动作 tick）。
 */
public record ActionWindow(int startTick, int endTick) {
    public static final ActionWindow EMPTY = new ActionWindow(0, 0);

    public ActionWindow {
        if (startTick < 0 || endTick < startTick) {
            throw new IllegalArgumentException("Invalid action window: [" + startTick + ", " + endTick + ")");
        }
    }

    public boolean isEmpty() {
        return endTick <= startTick;
    }

    public boolean contains(double age) {
        return !isEmpty() && age >= startTick && age < endTick;
    }
}
