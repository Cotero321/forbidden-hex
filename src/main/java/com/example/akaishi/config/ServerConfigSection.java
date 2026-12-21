package com.example.akaishi.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 服务端配置分区契约：每个子系统独立定义自己的 TOML 分区、烘焙到 {@code volatile} 字段，
 * 并支持在测试环境中一键恢复默认值。
 */
public interface ServerConfigSection {
    /** TOML 顶层分区名（如 {@code sanity}、{@code altar}、{@code boss}）。 */
    String sectionId();

    /** 将本分区的全部键注册到共享的 {@link ForgeConfigSpec.Builder}。 */
    void define(ForgeConfigSpec.Builder builder);

    /** 在配置加载或热重载时把 Spec 值烘焙到热路径 {@code volatile} 字段。 */
    void bake();

    /** 将全部 {@code volatile} 缓存字段恢复为内置默认值（供单元测试与安全回退使用）。 */
    void resetDefaults();
}
