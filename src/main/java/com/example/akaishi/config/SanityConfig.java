package com.example.akaishi.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 理智系统服务端配置（{@code [sanity]} 及其子分区 {@code [sanity.kill_reward]}、{@code [sanity.shadow]}）。
 * 原有 8 项键路径与默认值严格保持向后兼容，新增击杀奖励与影怪战斗待调手感值。
 */
public final class SanityConfig implements ServerConfigSection {
    public static final SanityConfig INSTANCE = new SanityConfig();

    // --- 核心理智开关与环境/恢复节拍（保留原有 TOML 键路径） ---
    public volatile boolean enabled = true;
    public volatile int darkLightCooldownTicks = 18_000;
    public volatile int foodRefreshTicks = 18_000;
    public volatile int netherRoofY = 128;
    public volatile int naturalRegenPeriodTicks = 6_000;
    public volatile int flowerCountThreshold = 10;
    public volatile int sleepDeprivationDays = 5;
    public volatile double sleepDeprivationDailyDebit = 10.0;

    // --- 击杀奖励待调手感值（[sanity.kill_reward]） ---
    public volatile float killRewardHostileSan = 3.0f;
    public volatile float killRewardShadowSan = 5.0f;
    public volatile float killRewardTempSancRelief = 5.0f;
    public volatile float killRewardDailySanCap = 30.0f;

    // --- 影怪战斗待调手感值（[sanity.shadow]） ---
    public volatile float shadowMeleeDamage = 4.0f;
    public volatile float shadowBoltDamage = 3.0f;
    public volatile int shadowMeleeCooldownTicks = 40;
    public volatile int shadowBoltCooldownTicks = 60;

    private ForgeConfigSpec.BooleanValue enabledSpec;
    private ForgeConfigSpec.IntValue darkLightCooldownSpec;
    private ForgeConfigSpec.IntValue foodRefreshSpec;
    private ForgeConfigSpec.IntValue netherRoofYSpec;
    private ForgeConfigSpec.IntValue naturalRegenPeriodSpec;
    private ForgeConfigSpec.IntValue flowerCountSpec;
    private ForgeConfigSpec.IntValue sleepDaysSpec;
    private ForgeConfigSpec.DoubleValue sleepDebitSpec;

    private ForgeConfigSpec.DoubleValue killHostileSanSpec;
    private ForgeConfigSpec.DoubleValue killShadowSanSpec;
    private ForgeConfigSpec.DoubleValue killTempSancReliefSpec;
    private ForgeConfigSpec.DoubleValue killDailySanCapSpec;

    private ForgeConfigSpec.DoubleValue shadowMeleeDamageSpec;
    private ForgeConfigSpec.DoubleValue shadowBoltDamageSpec;
    private ForgeConfigSpec.IntValue shadowMeleeCooldownSpec;
    private ForgeConfigSpec.IntValue shadowBoltCooldownSpec;

    private SanityConfig() {
    }

    @Override
    public String sectionId() {
        return "sanity";
    }

    @Override
    public void define(ForgeConfigSpec.Builder builder) {
        builder.push("sanity");
        enabledSpec = builder.comment("理智系统总开关：关闭后不结算理智，也不绘制 HUD。")
                .define("enabled", true);
        darkLightCooldownSpec = builder.comment("重见光明后的暗处冷却 (tick)；0 = 内置默认 18000。")
                .defineInRange("darkLightCooldownTicks", 18_000, 0, Integer.MAX_VALUE);
        foodRefreshSpec = builder.comment("连续食用衰减的重置时间 (tick)；0 = 内置默认 18000。")
                .defineInRange("foodRefreshTicks", 18_000, 0, Integer.MAX_VALUE);
        netherRoofYSpec = builder.comment("下界顶部的脚部 Y 判据；0 = 内置默认 128。")
                .defineInRange("netherRoofY", 128, 0, 320);
        naturalRegenPeriodSpec = builder.comment("自然恢复基础周期 (tick)；0 = 内置默认 6000。")
                .defineInRange("naturalRegenPeriodTicks", 6_000, 0, Integer.MAX_VALUE);
        flowerCountSpec = builder.comment("自然恢复花丛加成的花朵数量阈值；0 = 内置默认 10。")
                .defineInRange("flowerCountThreshold", 10, 0, 1000);
        sleepDaysSpec = builder.comment("睡眠剥夺开始惩罚的游戏日数；0 = 内置默认 5。")
                .defineInRange("sleepDeprivationDays", 5, 0, 1000);
        sleepDebitSpec = builder.comment("睡眠剥夺每天扣减的理智；0 = 内置默认 10。")
                .defineInRange("sleepDeprivationDailyDebit", 10.0, 0.0, 1000.0);

        builder.push("kill_reward");
        killHostileSanSpec = builder.comment("击杀普通敌对生物恢复的 SAN（默认 3.0）。")
                .defineInRange("hostileSan", 3.0, 0.0, 100.0);
        killShadowSanSpec = builder.comment("击杀影怪恢复的 SAN（默认 5.0）。")
                .defineInRange("shadowSan", 5.0, 0.0, 100.0);
        killTempSancReliefSpec = builder.comment("每次有效击杀减免的临时 SANC 削减量（默认 5.0）。")
                .defineInRange("tempSancRelief", 5.0, 0.0, 100.0);
        killDailySanCapSpec = builder.comment("每个游戏日通过击杀可获得的 SAN 恢复上限（默认 30.0）。")
                .defineInRange("dailySanCap", 30.0, 0.0, 1000.0);
        builder.pop();

        builder.push("shadow");
        shadowMeleeDamageSpec = builder.comment("影怪近战扑击基础精神伤害（默认 4.0）。")
                .defineInRange("meleeDamage", 4.0, 0.5, 100.0);
        shadowBoltDamageSpec = builder.comment("影怪远程精神弹基础精神伤害（默认 3.0）。")
                .defineInRange("boltDamage", 3.0, 0.5, 100.0);
        shadowMeleeCooldownSpec = builder.comment("影怪近战出手基础间隔 (tick，默认 40)。")
                .defineInRange("meleeCooldownTicks", 40, 5, 400);
        shadowBoltCooldownSpec = builder.comment("影怪远程出手基础间隔 (tick，默认 60)。")
                .defineInRange("boltCooldownTicks", 60, 5, 400);
        builder.pop();

        builder.pop();
    }

    @Override
    public void bake() {
        enabled = enabledSpec.get();
        darkLightCooldownTicks = darkLightCooldownSpec.get();
        foodRefreshTicks = foodRefreshSpec.get();
        netherRoofY = netherRoofYSpec.get();
        naturalRegenPeriodTicks = naturalRegenPeriodSpec.get();
        flowerCountThreshold = flowerCountSpec.get();
        sleepDeprivationDays = sleepDaysSpec.get();
        sleepDeprivationDailyDebit = sleepDebitSpec.get();

        killRewardHostileSan = killHostileSanSpec.get().floatValue();
        killRewardShadowSan = killShadowSanSpec.get().floatValue();
        killRewardTempSancRelief = killTempSancReliefSpec.get().floatValue();
        killRewardDailySanCap = killDailySanCapSpec.get().floatValue();

        shadowMeleeDamage = shadowMeleeDamageSpec.get().floatValue();
        shadowBoltDamage = shadowBoltDamageSpec.get().floatValue();
        shadowMeleeCooldownTicks = shadowMeleeCooldownSpec.get();
        shadowBoltCooldownTicks = shadowBoltCooldownSpec.get();
    }

    @Override
    public void resetDefaults() {
        enabled = true;
        darkLightCooldownTicks = 18_000;
        foodRefreshTicks = 18_000;
        netherRoofY = 128;
        naturalRegenPeriodTicks = 6_000;
        flowerCountThreshold = 10;
        sleepDeprivationDays = 5;
        sleepDeprivationDailyDebit = 10.0;

        killRewardHostileSan = 3.0f;
        killRewardShadowSan = 5.0f;
        killRewardTempSancRelief = 5.0f;
        killRewardDailySanCap = 30.0f;

        shadowMeleeDamage = 4.0f;
        shadowBoltDamage = 3.0f;
        shadowMeleeCooldownTicks = 40;
        shadowBoltCooldownTicks = 60;
    }
}
