package com.example.akaishi.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 魔法系统服务端平衡配置（{@code [magic]} 分区：三池自然恢复与过载热值散热）。 */
public final class MagicConfig implements ServerConfigSection {
    public static final MagicConfig INSTANCE = new MagicConfig();

    public volatile float poolRegenPerInterval = 10.0f;
    public volatile float poolSleepRegenMultiplier = 3.0f;
    public volatile float heatCoolingPerSecond = 10.0f;
    public volatile float heatOverloadCoolingPerSecond = 25.0f;

    private ForgeConfigSpec.DoubleValue poolRegenPerIntervalSpec;
    private ForgeConfigSpec.DoubleValue poolSleepRegenMultiplierSpec;
    private ForgeConfigSpec.DoubleValue heatCoolingPerSecondSpec;
    private ForgeConfigSpec.DoubleValue heatOverloadCoolingPerSecondSpec;

    private MagicConfig() {
    }

    @Override
    public String sectionId() {
        return "magic";
    }

    @Override
    public void define(ForgeConfigSpec.Builder builder) {
        builder.push("magic");
        poolRegenPerIntervalSpec = builder.comment("三池每 5 秒（100 tick）单次自然恢复量（默认 10.0）。")
                .defineInRange("poolRegenPerInterval", 10.0, 0.0, 200.0);
        poolSleepRegenMultiplierSpec = builder.comment("睡眠时三池自然恢复倍率（默认 3.0）。")
                .defineInRange("poolSleepRegenMultiplier", 3.0, 1.0, 20.0);
        heatCoolingPerSecondSpec = builder.comment("未施法时的自然散热速率（热值/秒，默认 10.0）。")
                .defineInRange("heatCoolingPerSecond", 10.0, 0.5, 200.0);
        heatOverloadCoolingPerSecondSpec = builder.comment("过载罚站期间的加速散热速率（热值/秒，默认 25.0）。")
                .defineInRange("heatOverloadCoolingPerSecond", 25.0, 1.0, 200.0);
        builder.pop();
    }

    @Override
    public void bake() {
        poolRegenPerInterval = poolRegenPerIntervalSpec.get().floatValue();
        poolSleepRegenMultiplier = poolSleepRegenMultiplierSpec.get().floatValue();
        heatCoolingPerSecond = heatCoolingPerSecondSpec.get().floatValue();
        heatOverloadCoolingPerSecond = heatOverloadCoolingPerSecondSpec.get().floatValue();
    }

    @Override
    public void resetDefaults() {
        poolRegenPerInterval = 10.0f;
        poolSleepRegenMultiplier = 3.0f;
        heatCoolingPerSecond = 10.0f;
        heatOverloadCoolingPerSecond = 25.0f;
    }
}
