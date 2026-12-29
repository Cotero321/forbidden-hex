package com.example.akaishi.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * BOSS 战斗平衡服务端配置（{@code [boss.agaitolos]} 分区）。
 * 收口阿盖托洛丝多人缩放与阶段节奏的 P8 待调手感值；默认值与原设计口径逐位一致。
 */
public final class BossConfig implements ServerConfigSection {
    public static final BossConfig INSTANCE = new BossConfig();

    // --- 阿盖托洛丝多人缩放（AgaitolosScaling） ---
    public volatile double agaitolosDamagePerExtraPlayer = 0.15;
    public volatile int agaitolosMaxScaledPlayers = 8;
    public volatile double agaitolosMinionAttrPerExtraPlayer = 0.30;
    public volatile int agaitolosMinionExtraMeleePerPlayer = 1;
    public volatile int agaitolosMinionExtraRangedPerPlayer = 1;
    public volatile int agaitolosMinionMaxMelee = 9;
    public volatile int agaitolosMinionMaxRanged = 9;
    public volatile double agaitolosFallbackPlayerRadius = 64.0;

    // --- 阿盖托洛丝阶段节奏（AgaitolosPace） ---
    public volatile double agaitolosPhase2MoveSpeed = 1.25;
    public volatile double agaitolosPhase3MoveSpeed = 1.40;
    public volatile double agaitolosPhase2CooldownScale = 0.75;
    public volatile double agaitolosPhase3CooldownScale = 0.60;

    private ForgeConfigSpec.DoubleValue damagePerExtraPlayerSpec;
    private ForgeConfigSpec.IntValue maxScaledPlayersSpec;
    private ForgeConfigSpec.DoubleValue minionAttrPerExtraPlayerSpec;
    private ForgeConfigSpec.IntValue minionExtraMeleePerPlayerSpec;
    private ForgeConfigSpec.IntValue minionExtraRangedPerPlayerSpec;
    private ForgeConfigSpec.IntValue minionMaxMeleeSpec;
    private ForgeConfigSpec.IntValue minionMaxRangedSpec;
    private ForgeConfigSpec.DoubleValue fallbackPlayerRadiusSpec;
    private ForgeConfigSpec.DoubleValue phase2MoveSpeedSpec;
    private ForgeConfigSpec.DoubleValue phase3MoveSpeedSpec;
    private ForgeConfigSpec.DoubleValue phase2CooldownScaleSpec;
    private ForgeConfigSpec.DoubleValue phase3CooldownScaleSpec;

    private BossConfig() {
    }

    @Override
    public String sectionId() {
        return "boss";
    }

    @Override
    public void define(ForgeConfigSpec.Builder builder) {
        builder.push("boss");
        builder.push("agaitolos");
        damagePerExtraPlayerSpec = builder.comment("每多 1 名参战玩家的固定数值伤害加成比例（默认 0.15 = +15%）。")
                .defineInRange("damagePerExtraPlayer", 0.15, 0.0, 2.0);
        maxScaledPlayersSpec = builder.comment("计入多人缩放的玩家数硬上限（默认 8）。")
                .defineInRange("maxScaledPlayers", 8, 1, 64);
        minionAttrPerExtraPlayerSpec = builder.comment("每多 1 名参战玩家的召唤物生命/伤害加成比例（默认 0.30 = +30%）。")
                .defineInRange("minionAttrPerExtraPlayer", 0.30, 0.0, 2.0);
        minionExtraMeleePerPlayerSpec = builder.comment("每多 1 名参战玩家额外召唤的近战凋零骷髅数量（默认 1）。")
                .defineInRange("minionExtraMeleePerPlayer", 1, 0, 8);
        minionExtraRangedPerPlayerSpec = builder.comment("每多 1 名参战玩家额外召唤的远程凋零骷髅数量（默认 1）。")
                .defineInRange("minionExtraRangedPerPlayer", 1, 0, 8);
        minionMaxMeleeSpec = builder.comment("近战召唤物数量硬上限（默认 9）。")
                .defineInRange("minionMaxMelee", 9, 1, 32);
        minionMaxRangedSpec = builder.comment("远程召唤物数量硬上限（默认 9）。")
                .defineInRange("minionMaxRanged", 9, 1, 32);
        fallbackPlayerRadiusSpec = builder.comment("王庭之外战斗统计在场玩家数的判据半径 (格，默认 64.0)。")
                .defineInRange("fallbackPlayerRadius", 64.0, 16.0, 256.0);
        phase2MoveSpeedSpec = builder.comment("阶段二移动/冲锋速度倍率（默认 1.25）。")
                .defineInRange("phase2MoveSpeed", 1.25, 0.5, 3.0);
        phase3MoveSpeedSpec = builder.comment("阶段三移动/冲锋速度倍率（默认 1.40）。")
                .defineInRange("phase3MoveSpeed", 1.40, 0.5, 3.0);
        phase2CooldownScaleSpec = builder.comment("阶段二技能冷却系数，越小出手越密（默认 0.75）。")
                .defineInRange("phase2CooldownScale", 0.75, 0.2, 2.0);
        phase3CooldownScaleSpec = builder.comment("阶段三技能冷却系数，越小出手越密（默认 0.60）。")
                .defineInRange("phase3CooldownScale", 0.60, 0.2, 2.0);
        builder.pop();
        builder.pop();
    }

    @Override
    public void bake() {
        agaitolosDamagePerExtraPlayer = damagePerExtraPlayerSpec.get();
        agaitolosMaxScaledPlayers = maxScaledPlayersSpec.get();
        agaitolosMinionAttrPerExtraPlayer = minionAttrPerExtraPlayerSpec.get();
        agaitolosMinionExtraMeleePerPlayer = minionExtraMeleePerPlayerSpec.get();
        agaitolosMinionExtraRangedPerPlayer = minionExtraRangedPerPlayerSpec.get();
        agaitolosMinionMaxMelee = minionMaxMeleeSpec.get();
        agaitolosMinionMaxRanged = minionMaxRangedSpec.get();
        agaitolosFallbackPlayerRadius = fallbackPlayerRadiusSpec.get();
        agaitolosPhase2MoveSpeed = phase2MoveSpeedSpec.get();
        agaitolosPhase3MoveSpeed = phase3MoveSpeedSpec.get();
        agaitolosPhase2CooldownScale = phase2CooldownScaleSpec.get();
        agaitolosPhase3CooldownScale = phase3CooldownScaleSpec.get();
    }

    @Override
    public void resetDefaults() {
        agaitolosDamagePerExtraPlayer = 0.15;
        agaitolosMaxScaledPlayers = 8;
        agaitolosMinionAttrPerExtraPlayer = 0.30;
        agaitolosMinionExtraMeleePerPlayer = 1;
        agaitolosMinionExtraRangedPerPlayer = 1;
        agaitolosMinionMaxMelee = 9;
        agaitolosMinionMaxRanged = 9;
        agaitolosFallbackPlayerRadius = 64.0;
        agaitolosPhase2MoveSpeed = 1.25;
        agaitolosPhase3MoveSpeed = 1.40;
        agaitolosPhase2CooldownScale = 0.75;
        agaitolosPhase3CooldownScale = 0.60;
    }
}
