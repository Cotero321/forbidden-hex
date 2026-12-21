package com.example.akaishi.forbidden.action.core;

/**
 * 具备服务端权威动作控制器的实体接口。
 *
 * <p>BOSS、使魔或特殊实体直接持有一个 {@link ActionController} 成员并实现本接口；
 * 无需新增额外 Forge Capability 样板。
 */
public interface ActionHost {
    ActionController actionController();
}
