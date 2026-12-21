package com.example.akaishi.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 母神祭坛服务端配置（{@code [altar]} 分区，严格保留原有 TOML 键名与默认值）。 */
public final class AltarConfig implements ServerConfigSection {
    public static final AltarConfig INSTANCE = new AltarConfig();

    public volatile boolean drainEnabled = true;
    public volatile int drainRadius = 64;
    public volatile int drainIntervalTicks = 20;
    public volatile double drainHealthPercent = 0.10;
    public volatile long drainEnergyPerHp = 1000L;
    public volatile int drainMaxTargets = 16;
    public volatile long drainMaxEnergyPerTarget = 5000L;
    public volatile boolean drainExemptCreative = true;
    public volatile int newRecipeTierRequired = 3;
    public volatile long newRecipeProgressMax = 800_000L;
    public volatile long legacyProgressMax = 80_000L;

    private ForgeConfigSpec.BooleanValue drainEnabledSpec;
    private ForgeConfigSpec.IntValue drainRadiusSpec;
    private ForgeConfigSpec.IntValue drainIntervalSpec;
    private ForgeConfigSpec.DoubleValue drainHealthPercentSpec;
    private ForgeConfigSpec.LongValue drainEnergyPerHpSpec;
    private ForgeConfigSpec.IntValue drainMaxTargetsSpec;
    private ForgeConfigSpec.LongValue drainMaxEnergySpec;
    private ForgeConfigSpec.BooleanValue drainExemptCreativeSpec;
    private ForgeConfigSpec.IntValue newRecipeTierSpec;
    private ForgeConfigSpec.LongValue newRecipeProgressSpec;
    private ForgeConfigSpec.LongValue legacyProgressSpec;

    private AltarConfig() {
    }

    @Override
    public String sectionId() {
        return "altar";
    }

    @Override
    public void define(ForgeConfigSpec.Builder builder) {
        builder.push("altar");
        drainEnabledSpec = builder.comment("配方齐备时自动吸取周边生物。")
                .define("drainEnabled", true);
        drainRadiusSpec = builder.defineInRange("drainRadius", 64, 4, 128);
        drainIntervalSpec = builder.defineInRange("drainIntervalTicks", 20, 1, 200);
        drainHealthPercentSpec = builder.defineInRange("drainHealthPercent", 0.10, 0.0, 1.0);
        drainEnergyPerHpSpec = builder.defineInRange("drainEnergyPerHp", 1000L, 1L, 100_000L);
        drainMaxTargetsSpec = builder.defineInRange("drainMaxTargets", 16, 1, 128);
        drainMaxEnergySpec = builder.comment("单只单次能量贡献上限；0 = 不限制。")
                .defineInRange("drainMaxEnergyPerTarget", 5000L, 0L, 1_000_000L);
        drainExemptCreativeSpec = builder.define("drainExemptCreative", true);
        newRecipeTierSpec = builder.defineInRange("newRecipeTierRequired", 3, 1, 3);
        newRecipeProgressSpec = builder.defineInRange("newRecipeProgressMax", 800_000L, 1L, Long.MAX_VALUE);
        legacyProgressSpec = builder.defineInRange("legacyProgressMax", 80_000L, 1L, Long.MAX_VALUE);
        builder.pop();
    }

    @Override
    public void bake() {
        drainEnabled = drainEnabledSpec.get();
        drainRadius = drainRadiusSpec.get();
        drainIntervalTicks = drainIntervalSpec.get();
        drainHealthPercent = drainHealthPercentSpec.get();
        drainEnergyPerHp = drainEnergyPerHpSpec.get();
        drainMaxTargets = drainMaxTargetsSpec.get();
        drainMaxEnergyPerTarget = drainMaxEnergySpec.get();
        drainExemptCreative = drainExemptCreativeSpec.get();
        newRecipeTierRequired = newRecipeTierSpec.get();
        newRecipeProgressMax = newRecipeProgressSpec.get();
        legacyProgressMax = legacyProgressSpec.get();
    }

    @Override
    public void resetDefaults() {
        drainEnabled = true;
        drainRadius = 64;
        drainIntervalTicks = 20;
        drainHealthPercent = 0.10;
        drainEnergyPerHp = 1000L;
        drainMaxTargets = 16;
        drainMaxEnergyPerTarget = 5000L;
        drainExemptCreative = true;
        newRecipeTierRequired = 3;
        newRecipeProgressMax = 800_000L;
        legacyProgressMax = 80_000L;
    }
}
