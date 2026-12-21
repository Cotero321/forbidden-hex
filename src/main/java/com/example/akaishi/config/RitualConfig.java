package com.example.akaishi.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 仪式系统服务端配置（{@code [ritual]} 分区）。 */
public final class RitualConfig implements ServerConfigSection {
    public static final RitualConfig INSTANCE = new RitualConfig();

    public volatile boolean excavationDiscardDrops = false;
    public volatile boolean meteorBreakBlocks = true;

    ForgeConfigSpec.BooleanValue excavationDiscardDropsSpec;
    ForgeConfigSpec.BooleanValue meteorBreakBlocksSpec;

    private RitualConfig() {
    }

    @Override
    public String sectionId() {
        return "ritual";
    }

    @Override
    public void define(ForgeConfigSpec.Builder builder) {
        builder.push("ritual");
        excavationDiscardDropsSpec = builder.comment("末影掘地仪式是否直接销毁挖掘掉落物（默认 false）。")
                .define("excavationDiscardDrops", false);
        meteorBreakBlocksSpec = builder.comment("地狱陨石仪式落点爆炸是否破坏地形方块（默认 true）。")
                .define("meteorBreakBlocks", true);
        builder.pop();
    }

    @Override
    public void bake() {
        excavationDiscardDrops = excavationDiscardDropsSpec.get();
        meteorBreakBlocks = meteorBreakBlocksSpec.get();
    }

    @Override
    public void resetDefaults() {
        excavationDiscardDrops = false;
        meteorBreakBlocks = true;
    }
}
