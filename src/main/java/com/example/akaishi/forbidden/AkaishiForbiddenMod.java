package com.example.akaishi.forbidden;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.effect.ScreenFlashS2C;
import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.block.AkaishiForbiddenBlocks;
import com.example.akaishi.forbidden.block.AkaishiMotherAltarBlocks;
import com.example.akaishi.forbidden.block.entity.AkaishiForbiddenBlockEntities;
import com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHallArena;
import com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.example.akaishi.forbidden.item.AkaishiSanityItems;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.menu.AkaishiForbiddenMenuRegs;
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
import dev.architectury.event.events.common.TickEvent;
import dev.architectury.platform.Platform;
import dev.architectury.utils.Env;

public final class AkaishiForbiddenMod {
    public static final String MOD_ID = AkaishiMod.MOD_ID;
    private static boolean initialized;

    private AkaishiForbiddenMod() {
    }

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen.register();
        com.example.akaishi.forbidden.ember.EmberGate.register();
        com.example.akaishi.forbidden.ember.EmberMineralContent.register();
        com.example.akaishi.forbidden.ember.EmberMasonry.register();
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
        com.example.akaishi.forbidden.ritual.RitualContent.register();
        AkaishiForbiddenBlockEntities.register();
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
        com.example.akaishi.forbidden.action.net.ActionNetwork.register();
        com.example.akaishi.forbidden.action.core.ActionBuiltins.register();
        com.example.akaishi.forbidden.boss.agaitolos.arena.AgaitolosPreludeSync.register();
        com.example.akaishi.forbidden.forge.CodexReadingSync.register();
        com.example.akaishi.forbidden.forge.CodexProjectionBuild.register();
        SanityServices.register(SanityServiceImpl.instance());
        SanityBuiltinRules.register();
        com.example.akaishi.forbidden.nether.NetherSurvivalRules.register();
        SanityBuiltinFood.register();
        SanityBuiltinFirstEncounters.register();
        SanityFirstEncounterSettlement.registerNotifier();
        com.example.akaishi.forbidden.codex.CodexDiscovery.register();
        SanityBuiltinRestores.register();
        SanityBuiltinThresholdCuts.register();
        TickEvent.SERVER_LEVEL_POST.register(SanityEnvironmentSettlement::serverTick);
        TickEvent.SERVER_LEVEL_POST.register(SanityPenaltySettlement::serverTick);
        TickEvent.SERVER_LEVEL_POST.register(SanityPhantomDive::serverTick);
        TickEvent.SERVER_LEVEL_POST.register(SanityFoodSettlement::serverTick);
        TickEvent.SERVER_LEVEL_POST.register(SanityNaturalRegen::serverTick);
        TickEvent.SERVER_LEVEL_POST.register(SanitySleepDeprivation::serverTick);
        // 不可名状来源剪枝（每秒；先于同步，使来源变化当拍下发）
        TickEvent.SERVER_LEVEL_POST.register(com.example.akaishi.forbidden.unnameable.Unnameable::serverTick);
        TickEvent.SERVER_LEVEL_POST.register(SanitySyncS2C::serverTick);
        com.example.akaishi.forbidden.magic.MagicPoolRegen.register();
        com.example.akaishi.forbidden.magic.MagicHeatSettlement.register();
        com.example.akaishi.forbidden.magic.cast.MagicCastManager.register();
        com.example.akaishi.forbidden.magic.exec.MagicExecBuiltins.register();
        com.example.akaishi.forbidden.magic.rework.ReworkLegacyDamageFeedback.register();
        com.example.akaishi.forbidden.api.magic.MagicServices.register(
                com.example.akaishi.forbidden.magic.MagicServiceImpl.instance());
        TickEvent.SERVER_LEVEL_POST.register(com.example.akaishi.forbidden.magic.MagicSyncS2C::serverTick);
        TickEvent.SERVER_LEVEL_POST.register(ThroneHallArena::serverTick);
        // 宫城配乐进出同步（每秒判定，变化时下发）
        com.example.akaishi.forbidden.nether.PalaceMusicSync.register();
        TickEvent.SERVER_LEVEL_POST.register(com.example.akaishi.forbidden.nether.PalaceMusicSync::serverTick);
        AkaishiForbiddenSounds.touch();
        if (Platform.getEnvironment() == Env.CLIENT) {
            com.example.akaishi.forbidden.forge.nether.UpperWeatherClient.register();
            com.example.akaishi.forbidden.magic.ancient.AncientSpellFx.registerClientReceiver();
            com.example.akaishi.forbidden.magic.rework.ReworkCastFx.registerClientReceiver();
            com.example.akaishi.forbidden.forge.client.cinematic.CinematicClient.registerNetwork();
            com.example.akaishi.forbidden.action.net.ActionNetwork.registerClient();
            com.example.akaishi.forbidden.boss.agaitolos.arena.AgaitolosPreludeSync.registerClient();
            SanitySyncS2C.registerClient();
            ScreenFlashS2C.registerClient();
            com.example.akaishi.forbidden.magic.cast.MagicCastStateS2C.registerClient();
            com.example.akaishi.forbidden.magic.MagicSyncS2C.registerClient();
            com.example.akaishi.forbidden.nether.PalaceMusicSync.registerClient();
            com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroCueS2C.registerClient();
        }
    }
}
