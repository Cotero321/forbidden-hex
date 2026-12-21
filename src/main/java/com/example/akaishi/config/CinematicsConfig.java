package com.example.akaishi.config;

import com.example.akaishi.forbidden.cinematic.CinematicDefinition.SkipPolicyOverride;
import net.minecraftforge.common.ForgeConfigSpec;

/** 过场演出服务端配置（{@code [cinematics]} 分区）。 */
public final class CinematicsConfig implements ServerConfigSection {
    public static final CinematicsConfig INSTANCE = new CinematicsConfig();

    public volatile SkipPolicyOverride skipPolicyOverride = SkipPolicyOverride.DEFINITION;

    private ForgeConfigSpec.EnumValue<SkipPolicyOverride> skipPolicyOverrideSpec;

    private CinematicsConfig() {
    }

    @Override
    public String sectionId() {
        return "cinematics";
    }

    @Override
    public void define(ForgeConfigSpec.Builder builder) {
        builder.push("cinematics");
        skipPolicyOverrideSpec = builder.comment("过场演出跳过策略覆写（DEFINITION 遵循定义文件默认策略）。")
                .defineEnum("skipPolicyOverride", SkipPolicyOverride.DEFINITION);
        builder.pop();
    }

    @Override
    public void bake() {
        skipPolicyOverride = skipPolicyOverrideSpec.get();
    }

    @Override
    public void resetDefaults() {
        skipPolicyOverride = SkipPolicyOverride.DEFINITION;
    }
}
