package com.example.akaishi.config;

import com.example.akaishi.forbidden.cinematic.CinematicDefinition.SkipPolicyOverride;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.config.ModConfigEvent;

import java.util.List;

/**
 * 禁忌模块服务端配置聚合入口与向后兼容门面。
 *
 * <p>内部按子系统拆分为六个独立分区（{@link RitualConfig}、{@link SanityConfig}、
 * {@link AltarConfig}、{@link CinematicsConfig}、{@link MagicConfig}、{@link BossConfig}），
 * 共享同一份 {@code forbidden_hex-server.toml} 并在加载/热重载时统一烘焙到 {@code volatile} 字段。
 * 原有全部 {@code ModConfig.*} 静态字段与 TOML 键路径均完整保留，确保老存档与既有调用方零破坏迁移。
 */
public final class ModConfig {
    private static final List<ServerConfigSection> SECTIONS = List.of(
            RitualConfig.INSTANCE,
            SanityConfig.INSTANCE,
            AltarConfig.INSTANCE,
            CinematicsConfig.INSTANCE,
            MagicConfig.INSTANCE,
            BossConfig.INSTANCE
    );

    // --- 兼容镜像字段（随 bake/resetDefaults 同步自对应子系统分区） ---
    public static volatile boolean sanityEnabled = SanityConfig.INSTANCE.enabled;
    public static volatile int sanityDarkLightCooldownTicks = SanityConfig.INSTANCE.darkLightCooldownTicks;
    public static volatile int sanityFoodRefreshTicks = SanityConfig.INSTANCE.foodRefreshTicks;
    public static volatile int sanityNetherRoofY = SanityConfig.INSTANCE.netherRoofY;
    public static volatile int sanityNaturalRegenPeriodTicks = SanityConfig.INSTANCE.naturalRegenPeriodTicks;
    public static volatile int sanityFlowerCountThreshold = SanityConfig.INSTANCE.flowerCountThreshold;
    public static volatile int sanitySleepDeprivationDays = SanityConfig.INSTANCE.sleepDeprivationDays;
    public static volatile double sanitySleepDeprivationDailyDebit = SanityConfig.INSTANCE.sleepDeprivationDailyDebit;

    public static volatile boolean altarDrainEnabled = AltarConfig.INSTANCE.drainEnabled;
    public static volatile int altarDrainRadius = AltarConfig.INSTANCE.drainRadius;
    public static volatile int altarDrainIntervalTicks = AltarConfig.INSTANCE.drainIntervalTicks;
    public static volatile double altarDrainHealthPercent = AltarConfig.INSTANCE.drainHealthPercent;
    public static volatile long altarDrainEnergyPerHp = AltarConfig.INSTANCE.drainEnergyPerHp;
    public static volatile int altarDrainMaxTargets = AltarConfig.INSTANCE.drainMaxTargets;
    public static volatile long altarDrainMaxEnergyPerTarget = AltarConfig.INSTANCE.drainMaxEnergyPerTarget;
    public static volatile boolean altarDrainExemptCreative = AltarConfig.INSTANCE.drainExemptCreative;
    public static volatile int altarNewRecipeTierRequired = AltarConfig.INSTANCE.newRecipeTierRequired;
    public static volatile long altarNewRecipeProgressMax = AltarConfig.INSTANCE.newRecipeProgressMax;
    public static volatile long altarLegacyProgressMax = AltarConfig.INSTANCE.legacyProgressMax;

    public static volatile SkipPolicyOverride cinematicSkipPolicyOverride = CinematicsConfig.INSTANCE.skipPolicyOverride;
    public static volatile boolean ritualExcavationDiscardDrops = RitualConfig.INSTANCE.excavationDiscardDrops;
    public static volatile boolean ritualMeteorBreakBlocks = RitualConfig.INSTANCE.meteorBreakBlocks;

    public static final ForgeConfigSpec.BooleanValue RITUAL_EXCAVATION_DISCARD_DROPS;
    public static final ForgeConfigSpec.BooleanValue RITUAL_METEOR_BREAK_BLOCKS;
    public static final ForgeConfigSpec SPEC;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        for (ServerConfigSection section : SECTIONS) {
            section.define(builder);
        }
        RITUAL_EXCAVATION_DISCARD_DROPS = RitualConfig.INSTANCE.excavationDiscardDropsSpec;
        RITUAL_METEOR_BREAK_BLOCKS = RitualConfig.INSTANCE.meteorBreakBlocksSpec;
        SPEC = builder.build();
    }

    private ModConfig() {
    }

    public static List<ServerConfigSection> sections() {
        return SECTIONS;
    }

    public static SanityConfig sanity() {
        return SanityConfig.INSTANCE;
    }

    public static AltarConfig altar() {
        return AltarConfig.INSTANCE;
    }

    public static RitualConfig ritual() {
        return RitualConfig.INSTANCE;
    }

    public static CinematicsConfig cinematics() {
        return CinematicsConfig.INSTANCE;
    }

    public static MagicConfig magic() {
        return MagicConfig.INSTANCE;
    }

    public static BossConfig boss() {
        return BossConfig.INSTANCE;
    }

    /** 在模组构造阶段挂载配置加载与重载监听；入口另行注册 SERVER SPEC。 */
    public static void bake(IEventBus modBus) {
        modBus.addListener((ModConfigEvent.Loading event) -> apply(event));
        modBus.addListener((ModConfigEvent.Reloading event) -> apply(event));
    }

    /** 将全部子系统配置与兼容镜像重置为内置默认值（供单元测试与自检使用）。 */
    public static void resetAllToDefaults() {
        for (ServerConfigSection section : SECTIONS) {
            section.resetDefaults();
        }
        syncLegacyFields();
    }

    private static void apply(ModConfigEvent event) {
        if (event.getConfig().getSpec() != SPEC) {
            return;
        }
        for (ServerConfigSection section : SECTIONS) {
            section.bake();
        }
        syncLegacyFields();
    }

    static void syncLegacyFields() {
        SanityConfig s = SanityConfig.INSTANCE;
        sanityEnabled = s.enabled;
        sanityDarkLightCooldownTicks = s.darkLightCooldownTicks;
        sanityFoodRefreshTicks = s.foodRefreshTicks;
        sanityNetherRoofY = s.netherRoofY;
        sanityNaturalRegenPeriodTicks = s.naturalRegenPeriodTicks;
        sanityFlowerCountThreshold = s.flowerCountThreshold;
        sanitySleepDeprivationDays = s.sleepDeprivationDays;
        sanitySleepDeprivationDailyDebit = s.sleepDeprivationDailyDebit;

        AltarConfig a = AltarConfig.INSTANCE;
        altarDrainEnabled = a.drainEnabled;
        altarDrainRadius = a.drainRadius;
        altarDrainIntervalTicks = a.drainIntervalTicks;
        altarDrainHealthPercent = a.drainHealthPercent;
        altarDrainEnergyPerHp = a.drainEnergyPerHp;
        altarDrainMaxTargets = a.drainMaxTargets;
        altarDrainMaxEnergyPerTarget = a.drainMaxEnergyPerTarget;
        altarDrainExemptCreative = a.drainExemptCreative;
        altarNewRecipeTierRequired = a.newRecipeTierRequired;
        altarNewRecipeProgressMax = a.newRecipeProgressMax;
        altarLegacyProgressMax = a.legacyProgressMax;

        cinematicSkipPolicyOverride = CinematicsConfig.INSTANCE.skipPolicyOverride;
        ritualExcavationDiscardDrops = RitualConfig.INSTANCE.excavationDiscardDrops;
        ritualMeteorBreakBlocks = RitualConfig.INSTANCE.meteorBreakBlocks;
    }
}
