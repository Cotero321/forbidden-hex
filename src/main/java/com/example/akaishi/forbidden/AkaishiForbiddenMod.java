package com.example.akaishi.forbidden;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionBuiltins;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.block.AkaishiForbiddenBlocks;
import com.example.akaishi.forbidden.block.AkaishiMotherAltarBlocks;
import com.example.akaishi.forbidden.block.entity.AkaishiForbiddenBlockEntities;
import com.example.akaishi.forbidden.boss.agaitolos.arena.AgaitolosPreludeSync;
import com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHallArena;
import com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects;
import com.example.akaishi.forbidden.engine.CommonModule;
import com.example.akaishi.forbidden.engine.CommonModule.Info;
import com.example.akaishi.forbidden.engine.CommonModule.Phase;
import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.example.akaishi.forbidden.engine.LevelTasks;
import com.example.akaishi.forbidden.engine.ModuleBootstrap;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.forge.CodexReadingSync;
import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.example.akaishi.forbidden.item.AkaishiSanityItems;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.menu.AkaishiForbiddenMenuRegs;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.sanity.SanityEnvironmentSettlement;
import com.example.akaishi.forbidden.sanity.SanityFirstEncounterSettlement;
import com.example.akaishi.forbidden.sanity.SanityNaturalRegen;
import com.example.akaishi.forbidden.sanity.SanityPenaltySettlement;
import com.example.akaishi.forbidden.sanity.SanityPhantomDive;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.SanitySleepDeprivation;
import com.example.akaishi.forbidden.sanity.SanitySyncS2C;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinFirstEncounters;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinFood;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinRestores;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinRules;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinThresholdCuts;
import com.example.akaishi.forbidden.sanity.content.SanityFoodSettlement;
import com.example.akaishi.forbidden.sanity.content.SanityRestorePotions;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.state.ForbiddenServerLifecycle;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import com.example.akaishi.forbidden.wand.AkaishiWandRecipes;
import com.example.akaishi.forbidden.wand.WandMagicHook;
import com.example.akaishi.forbidden.wand.WandSettlement;
import com.example.akaishi.forbidden.item.ForbiddenMaterialItems;
import com.example.akaishi.forbidden.item.RedMaterialItems;
import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.soul.SoulContent;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceContent;
import com.example.akaishi.forbidden.armor.ArmorForgeContent;
import com.example.akaishi.forbidden.ore.ForbiddenOres;

import java.util.List;

public final class AkaishiForbiddenMod {
    public static final String MOD_ID = AkaishiMod.MOD_ID;

    // 只组合公共入口。保留未拆分的原注册段，声明清单时不执行任何注册。
    private static final ModuleBootstrap MODULES = new ModuleBootstrap(List.of(
            new CommonModule(new Info("content.base", 1, Phase.CONTENT, List.of(), List.of(),
                    List.of("content.base"), List.of("altar.source_energy", "armor.runtime", "ember.runtime",
                    "ember.compute", "familiar.runtime", "life_altar.drain_warn", "nether.ecology_food")),
                    AkaishiForbiddenMod::registerBaseContent),
            new CommonModule(new Info("ritual.content", 1, Phase.CONTENT, List.of("content.base"), List.of(),
                    List.of("ritual.blocks", "ritual.items"), List.of("ritual.runtime")), RitualContent::register),
            new CommonModule("content.block_entities", Phase.BLOCK_ENTITIES, AkaishiForbiddenBlockEntities::register,
                    "content.base", "ritual.blocks"),
            new CommonModule(new Info("common.setup", 1, Phase.SETUP,
                    List.of("content.block_entities", "ritual.items"), List.of(),
                    List.of("common.setup", "codex.items", "wand.setup"),
                    List.of("boss.intro_machine", "boss.save_protection", "brewing.scorch_trails", "wand.runtime")),
                    AkaishiForbiddenMod::registerSetup),
            // 公共标志和控制器入口。S2C 接收器仍由客户端构造阶段安装。
            new CommonModule(new Info("action.network", 1, Phase.ACTIONS, List.of(), List.of(),
                    List.of("action.common"), List.of("action.network")), ActionNetwork::register),
            new CommonModule(new Info("action.builtins", 1, Phase.ACTIONS, List.of("action.common"), List.of(),
                    List.of("action.builtins"), List.of("weapon.combat")), ActionBuiltins::register),
            new CommonModule("boss.prelude", Phase.SYNC, AgaitolosPreludeSync::register),
            new CommonModule(new Info("codex.sync", 1, Phase.SYNC, List.of("codex.items", "ritual.items"), List.of(),
                    List.of("codex.reading", "codex.research", "ritual.diagram"), List.of("codex.sync")),
                    CodexReadingSync::register),
            new CommonModule(new Info("codex.projection", 1, Phase.SYNC,
                    List.of("codex.items", "codex.research", "ritual.diagram", "ritual.blocks", "ritual.items"), List.of(),
                    List.of("codex.projection", "projection.network"), List.of("projection.data")),
                    AkaishiForbiddenMod::registerProjection),
            new CommonModule(new Info("common.runtime", 1, Phase.RUNTIME,
                    List.of("common.setup", "wand.setup", "codex.items", "codex.research", "boss.prelude"), List.of(),
                    List.of("common.runtime", "sanity.service", "magic.service"),
                    List.of("magic.ancient", "magic.cast", "magic.scheduler", "magic.links", "magic.projectiles",
                            "magic.rework", "nether.palace_music", "sanity.settlement", "engine.diagnostics",
                            "engine.tables")),
                    AkaishiForbiddenMod::registerRuntime),
            new CommonModule("server.lifecycle", Phase.LIFECYCLE, ForbiddenServerLifecycle::installBuiltinHooks,
                    "action.common", "action.builtins", "ritual.blocks", "codex.reading", "codex.projection",
                    "projection.network", "sanity.service", "magic.service"),
            new CommonModule("content.sounds", Phase.SOUNDS, AkaishiForbiddenSounds::touch)
    ), ForbiddenServerLifecycle.builtinStoppedHooks());

    private AkaishiForbiddenMod() {
    }

    public static void init() {
        MODULES.register();
    }

    public static List<Info> modulePlan() {
        return MODULES.plan();
    }

    public static ModuleBootstrap.Result moduleStatus() {
        return MODULES.snapshot();
    }

    /** Projection blueprints, codex bindings and the build/sync channels. */
    private static void registerProjection() {
        com.example.akaishi.forbidden.forge.projection.ProjectionNetwork.register();
        com.example.akaishi.forbidden.projection.builtin.BuiltinProjections.register();
    }

    private static void registerBaseContent() {
        com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen.register();
        com.example.akaishi.forbidden.ember.EmberGate.register();
        com.example.akaishi.forbidden.ember.EmberMineralContent.register();
        com.example.akaishi.forbidden.ember.EmberMasonry.register();
        com.example.akaishi.forbidden.ember.EmberCourtBlocks.register();
        com.example.akaishi.forbidden.ember.EmberSurvival.register();
        com.example.akaishi.forbidden.overworld.worldgen.OverworldWorldgen.register();
        com.example.akaishi.forbidden.nether.NetherTerrainBlocks.register();
        com.example.akaishi.forbidden.nether.survival.UpperFluidContent.register();
        com.example.akaishi.forbidden.nether.survival.UpperWeatherContent.register();
        com.example.akaishi.forbidden.nether.survival.UpperWeather.register();
        com.example.akaishi.forbidden.nether.survival.UpperFarmContent.register();
        com.example.akaishi.forbidden.nether.survival.UpperSettlementContent.register();
        com.example.akaishi.forbidden.nether.survival.UpperMiningContent.register();
        com.example.akaishi.forbidden.nether.vegetation.NetherVegetation.register();
        com.example.akaishi.forbidden.nether.NetherBuildingBlocks.register();
        com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover.register();
        com.example.akaishi.forbidden.nether.scrub.NetherScrub.register();
        ForbiddenOres.register();
        ForbiddenMaterialItems.register();
        RedMaterialItems.register();
        FamiliarContent.register();
        ArmorForgeContent.register();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(com.example.akaishi.forbidden.armor.ArmorAttributeEvents.class);
        com.example.akaishi.forbidden.familiar.activation.ActivationInfuserContent.register();
        com.example.akaishi.forbidden.familiar.refit.FamiliarRefitterContent.register();
        SoulContent.register();
        LifeFurnaceContent.register();
        com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterContent.register();
        SourceTransmutationFurnaceContent.register();
        com.example.akaishi.forbidden.alchemy.AlchemyContent.register();
        com.example.akaishi.forbidden.brewing.BrewingItems.register();
        com.example.akaishi.forbidden.brewing.BrewingRecipes.register();
        com.example.akaishi.forbidden.brewing.BrewingMenus.register();
        AkaishiForbiddenBlocks.register();
        AkaishiMotherAltarBlocks.register();
        com.example.akaishi.forbidden.altar.SourceAltarContent.register();
        com.example.akaishi.forbidden.altar.workbench.SourceWorkbenchContent.register();
    }

    private static void registerSetup() {
        AkaishiCodexItems.register();
        AkaishiForbiddenEntities.register();
        com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRewards.register();
        AkaishiForbiddenEffects.register();
        com.example.akaishi.forbidden.magic.MagicAttributes.register();
        com.example.akaishi.forbidden.brewing.BrewingStatusEffects.register();
        com.example.akaishi.forbidden.brewing.BrewingWorldEffects.register();
        AkaishiSanityItems.register();
        AkaishiMagicItems.register();
        AkaishiMagicParticles.register();
        AkaishiWandItems.register();
        AkaishiWandRecipes.register();
        WandMagicHook.install();
        WandSettlement.register();
        com.example.akaishi.forbidden.magic.rework.ReworkPresentationProtocol.register();
        com.example.akaishi.forbidden.wand.WandSocketC2S.register();
        SanityRestorePotions.register();
        AkaishiForbiddenCreativeTabs.register();
        AkaishiForbiddenMenuRegs.register();
        com.example.akaishi.forbidden.cinematic.Cinematics.registerNetwork();
    }

    private static void registerRuntime() {
        SanityServices.register(SanityServiceImpl.instance());
        SanityBuiltinRules.register();
        com.example.akaishi.forbidden.nether.NetherSurvivalRules.register();
        SanityBuiltinFood.register();
        SanityBuiltinFirstEncounters.register();
        SanityFirstEncounterSettlement.registerNotifier();
        com.example.akaishi.forbidden.codex.CodexDiscovery.register();
        SanityBuiltinRestores.register();
        SanityBuiltinThresholdCuts.register();
        LevelTasks.register("sanity.environment", SanityEnvironmentSettlement::serverTick);
        LevelTasks.register("sanity.penalty", SanityPenaltySettlement::serverTick);
        LevelTasks.register("sanity.phantom_dive", SanityPhantomDive::serverTick);
        LevelTasks.register("sanity.food", SanityFoodSettlement::serverTick);
        LevelTasks.register("sanity.natural_regen", SanityNaturalRegen::serverTick);
        LevelTasks.register("sanity.sleep_deprivation", SanitySleepDeprivation::serverTick);
        // 不可名状来源剪枝（每秒；先于同步，使来源变化当拍下发）
        LevelTasks.register("unnameable.prune", com.example.akaishi.forbidden.unnameable.Unnameable::serverTick);
        LevelTasks.register("sanity.sync", SanitySyncS2C::serverTick);
        com.example.akaishi.forbidden.magic.MagicPoolRegen.register();
        com.example.akaishi.forbidden.magic.MagicHeatSettlement.register();
        com.example.akaishi.forbidden.magic.cast.MagicCastManager.register();
        com.example.akaishi.forbidden.magic.exec.MagicExecBuiltins.register();
        com.example.akaishi.forbidden.magic.rework.ReworkLegacyDamageFeedback.register();
        com.example.akaishi.forbidden.api.magic.MagicServices.register(
                com.example.akaishi.forbidden.magic.MagicServiceImpl.instance());
        LevelTasks.register("magic.sync", com.example.akaishi.forbidden.magic.MagicSyncS2C::serverTick);
        LevelTasks.register("boss.throne_hall", ThroneHallArena::serverTick);
        // 宫城配乐进出同步（每秒判定，变化时下发）
        com.example.akaishi.forbidden.nether.PalaceMusicSync.register();
        LevelTasks.register("nether.palace_music", com.example.akaishi.forbidden.nether.PalaceMusicSync::serverTick);
        LevelTasks.freeze();
        com.example.akaishi.forbidden.engine.EngineTableSync.register();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(EngineDiagnostics::registerCommands);
    }
}
