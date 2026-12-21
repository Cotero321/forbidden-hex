package com.example.akaishi.forbidden.action.core;

/**
 * 动作通道枚举，决定多动作并发与互斥压制关系。
 *
 * <p>{@link #FULL_BODY} 激活时压制 {@link #UPPER_BODY}、{@link #MAIN_HAND}、{@link #OFF_HAND}；
 * {@link #UPPER_BODY} 激活时压制 {@link #MAIN_HAND}、{@link #OFF_HAND}；
 * {@link #FACE} 仅作用于面部/凝视层，可与躯干和四肢通道并存（过场或死亡由宿主单独拦截）。
 */
public enum ActionChannel {
    FULL_BODY,
    UPPER_BODY,
    MAIN_HAND,
    OFF_HAND,
    FACE;

    /** 返回当前通道的动作是否应压制 {@code other} 通道的动作。 */
    public boolean suppresses(ActionChannel other) {
        if (other == null || other == this) {
            return false;
        }
        return switch (this) {
            case FULL_BODY -> other == UPPER_BODY || other == MAIN_HAND || other == OFF_HAND;
            case UPPER_BODY -> other == MAIN_HAND || other == OFF_HAND;
            default -> false;
        };
    }
}
