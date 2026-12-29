package com.example.akaishi.forbidden.forge;

import com.example.akaishi.forbidden.action.client.pose.ActionPosePipeline;
import com.example.akaishi.forbidden.action.client.pose.ForgedWeaponPoseLayer;
import com.example.akaishi.forbidden.action.client.render.ActionWorldPass;
import com.example.akaishi.forbidden.action.client.render.ForgedWeaponWorldFx;
import com.example.akaishi.forbidden.block.entity.AkaishiForbiddenBlockEntities;
import com.example.akaishi.forbidden.engine.client.ClientModule;
import com.example.akaishi.forbidden.engine.client.ClientModule.Info;
import com.example.akaishi.forbidden.engine.client.ClientModule.Phase;
import com.example.akaishi.forbidden.engine.client.ClientModuleBootstrap;
import com.example.akaishi.forbidden.engine.client.ForbiddenClientLifecycle;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosBossBarOverlay;
import com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosMusicHandler;
import com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosRenderer;
import com.example.akaishi.forbidden.forge.boss.chimera.ChimeraRenderer;
import com.example.akaishi.forbidden.forge.boss.chimera.ChimeraHeadRenderer;
import com.example.akaishi.forbidden.forge.client.AkaishiDeepSeaFogHandler;
import com.example.akaishi.forbidden.forge.client.codex.CodexBookSwingAnimation;
import com.example.akaishi.forbidden.visual.api.client.post.ClientPostEffects;
import com.example.akaishi.forbidden.forge.client.UnnameableAtmosphere;
import com.example.akaishi.forbidden.forge.client.MotherAltarRenderer;
import com.example.akaishi.forbidden.forge.client.hud.AkaishiSanityHudElement;
import com.example.akaishi.forbidden.forge.client.hud.AkaishiWandFocusOverlay;
import com.example.akaishi.forbidden.forge.magic.SpellCircleRenderer;
import com.example.akaishi.forbidden.forge.magic.SpellProjectileRenderer;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientBladeSwingAnimation;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientPoseLayers;
import com.example.akaishi.forbidden.forge.sanity.shadow.ShadowRenderer;
import com.example.akaishi.forbidden.forge.familiar.FamiliarRenderer;
import com.example.akaishi.forbidden.forge.familiar.FamiliarWorkbenchScreen;
import com.example.akaishi.forbidden.forge.familiar.FamiliarInfoScreen;
import com.example.akaishi.forbidden.forge.familiar.ActivationInfuserScreen;
import com.example.akaishi.forbidden.forge.transmutation.SourceTransmutationFurnaceScreen;
import com.example.akaishi.forbidden.forge.transmutation.BiomassConverterScreen;
import com.example.akaishi.forbidden.armor.ArmorForgeContent;
import com.example.akaishi.forbidden.forge.armor.ArmorForgeScreen;
import com.example.akaishi.forbidden.familiar.workbench.FamiliarWorkbenchContent;
import com.example.akaishi.forbidden.familiar.info.FamiliarInfoMenu;
import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceContent;
import com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterContent;
import com.example.akaishi.forbidden.weapon.WeaponForgeAssembly;
import com.example.akaishi.forbidden.weapon.WeaponForgeContent;
import dev.architectury.registry.menu.MenuRegistry;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.WitherSkullRenderer;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import com.example.akaishi.forbidden.forge.nether.GraytailRockRatRenderer;
import com.example.akaishi.forbidden.forge.nether.LostTownerRenderer;
import com.example.akaishi.forbidden.forge.nether.LightlessRenderer;
import com.example.akaishi.forbidden.forge.nether.SinkingRayRenderer;
import com.example.akaishi.forbidden.forge.nether.LavaWhaleRenderer;
import com.example.akaishi.forbidden.forge.nether.CrystalCrabRenderer;
import com.example.akaishi.forbidden.forge.nether.AshDeerRenderer;
import com.example.akaishi.forbidden.forge.nether.AshBeetleRenderer;
import com.example.akaishi.forbidden.forge.nether.EmberMothRenderer;
import com.example.akaishi.forbidden.forge.nether.CinderFeatherCrowRenderer;
import com.example.akaishi.forbidden.forge.nether.GrayManeHunterRenderer;
import com.example.akaishi.forbidden.forge.nether.WitheredPigRenderer;
import com.example.akaishi.forbidden.forge.nether.WitheredCowRenderer;
import com.example.akaishi.forbidden.forge.nether.WitheredSheepRenderer;
import com.example.akaishi.forbidden.forge.nether.WitheredHoglinRenderer;
import com.example.akaishi.forbidden.forge.nether.WitheredZoglinRenderer;
import com.example.akaishi.forbidden.forge.nether.WitheredZombifiedPiglinRenderer;
import com.example.akaishi.forbidden.forge.nether.WitheredMountainHorseRenderer;
import com.example.akaishi.forbidden.forge.client.MountainHorseKeybind;
import com.example.akaishi.forbidden.forge.nether.EmberPredatorRenderer;
import com.example.akaishi.forbidden.forge.nether.ObsidianAmbushLizardRenderer;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.List;

/**
 * 禁忌模块的客户端专属注册（P3b 随理智系统、P3c 随 BOSS 从本体 {@code AkaishiModForge} 迁入）。
 *
 * <p>单独成类是为了不在服务端加载任何客户端类型；由平台入口用
 * {@code DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)} 延时求值。
 */
public final class AkaishiForbiddenClientSetup {

    /** 客户端模块化装配清单（4 个构造期模块 + 9 个 FMLClientSetup 模块），与服务端 ModuleBootstrap 对称。 */
    private static final ClientModuleBootstrap MODULES = new ClientModuleBootstrap(List.of(
            new ClientModule(new Info("client.config_shaders", 1, Phase.MOD_CONSTRUCT,
                    List.of(), List.of(), List.of("client.config_shaders"), List.of(), List.of()),
                    AkaishiForbiddenClientSetup::registerConfigAndShaders),
            new ClientModule(new Info("client.network", 1, Phase.MOD_CONSTRUCT,
                    List.of("client.config_shaders"), List.of(), List.of("client.network"),
                    List.of("client.agaitolos_intro", "client.palace_music", "client.cast_state",
                            "client.engine_tables"), List.of()),
                    AkaishiForbiddenClientSetup::registerNetworkReceivers),
            new ClientModule(new Info("client.mod_bus_events", 1, Phase.MOD_CONSTRUCT,
                    List.of("client.config_shaders", "client.network"), List.of(), List.of("client.mod_bus_events"),
                    List.of(), List.of()),
                    AkaishiForbiddenClientSetup::registerModBusEvents),
            new ClientModule(new Info("client.lifecycle", 1, Phase.MOD_CONSTRUCT,
                    List.of("client.config_shaders", "client.network", "client.mod_bus_events"), List.of(),
                    List.of("client.lifecycle"), List.of("client.diagnostics"), List.of()),
                    ForbiddenClientLifecycle::install),
            ClientModule.setup(new Info("client.brewing_surfaces", 1, Phase.CLIENT_SETUP,
                    List.of("client.lifecycle"), List.of(), List.of("client.brewing_surfaces"),
                    List.of("cinematic.playback"),
                    List.of("cinematic.reload", "visual.sage_familiar", "client.shared_reloads")),
                    AkaishiForbiddenClientSetup::registerBrewingAndSurfaces),
            ClientModule.setup(new Info("client.actions", 1, Phase.CLIENT_SETUP,
                    List.of("client.network", "client.lifecycle"), List.of(), List.of("client.actions"),
                    List.of("action.pose"), List.of()),
                    AkaishiForbiddenClientSetup::registerClientActions),
            ClientModule.setup(new Info("client.codex_projection", 1, Phase.CLIENT_SETUP,
                    List.of("client.network", "client.actions"), List.of(), List.of("client.codex_projection"),
                    List.of("codex.identity", "codex.held_book", "projection.client"),
                    List.of("codex.resources")),
                    AkaishiForbiddenClientSetup::registerCodexAndProjection),
            ClientModule.setup(new Info("client.wand_input", 1, Phase.CLIENT_SETUP,
                    List.of("client.network", "client.mod_bus_events"), List.of(), List.of("client.wand_input"),
                    List.of("wand.keybind", "wand.core_selector", "wand.visuals"), List.of()),
                    AkaishiForbiddenClientSetup::registerWandAndInput),
            ClientModule.setup(new Info("client.renderers.entities", 1, Phase.CLIENT_SETUP,
                    List.of("client.config_shaders"), List.of(), List.of("client.renderers.entities"),
                    List.of(), List.of()),
                    AkaishiForbiddenClientSetup::registerEntityRenderers),
            ClientModule.setup(new Info("client.renderers.block_entities_screens", 1, Phase.CLIENT_SETUP,
                    List.of("client.config_shaders"), List.of(), List.of("client.renderers.block_entities_screens"),
                    List.of(), List.of()),
                    AkaishiForbiddenClientSetup::registerScreensAndBlockEntityRenderers),
            ClientModule.setup(new Info("client.visual_audio", 1, Phase.CLIENT_SETUP,
                    List.of("client.config_shaders", "client.network", "client.wand_input"), List.of(),
                    List.of("client.visual_audio"),
                    List.of("visual.fx_preview", "visual.spell_feedback", "visual.ritual_fx",
                            "visual.spell_light_nodes", "visual.ancient_cast", "visual.projectile_trails",
                            "visual.spell_circle_runes", "visual.spell_circle_world", "visual.spell_events",
                            "visual.ancient_director", "visual.rework_director", "sound.spell_handler"),
                    List.of()),
                    AkaishiForbiddenClientSetup::registerVisualAndAudio),
            ClientModule.setup(new Info("client.atmosphere_post", 1, Phase.CLIENT_SETUP,
                    List.of("client.config_shaders", "client.network", "client.lifecycle"), List.of(),
                    List.of("client.atmosphere_post"),
                    List.of("state.snapshot_session"), List.of("post.sanity_composite")),
                    AkaishiForbiddenClientSetup::registerAtmosphereAndPost),
            ClientModule.setup(new Info("client.ember_gpu", 1, Phase.CLIENT_SETUP,
                    List.of("client.config_shaders", "client.lifecycle"), List.of(), List.of("client.ember_gpu"),
                    List.of("ember.gl43_compute"), List.of()),
                    com.example.akaishi.forbidden.forge.client.worldgen.EmberGl43ComputeBackend::registerClient)
    ), ForbiddenClientLifecycle.builtinLogoutHooks(), ForbiddenClientLifecycle.builtinReloadHooks());

    private AkaishiForbiddenClientSetup() {
    }

    public static List<Info> modulePlan() {
        return MODULES.plan();
    }

    public static ClientModuleBootstrap.Result moduleStatus() {
        return MODULES.snapshot();
    }

    /**
     * 模组构造阶段（仅客户端）统一注册：客户端配置、S2C 接收器、着色器元数据、mod 总线注册监听与统一客户端生命周期总线。
     * 所有客户端类引用均收口于本类，保证 {@code AkaishiForbiddenMod} 与 {@code AkaishiForbiddenModForge}
     * 在独立服务端上完全不触碰任何客户端字节码。
     */
    public static void registerModConstruction(IEventBus modBus) {
        MODULES.registerModConstruction(modBus);
    }

    /** 客户端注册（<b>运行期</b>部分）：按 {@link ClientModuleBootstrap} 拓扑序执行全部 {@code CLIENT_SETUP} 模块。 */
    public static void register() {
        MODULES.registerClientSetup();
    }

    private static void registerConfigAndShaders(IEventBus modBus) {
        ModLoadingContext.get().registerConfig(net.minecraftforge.fml.config.ModConfig.Type.CLIENT,
                com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig.SPEC,
                "forbidden_hex-client.toml");
        // 本体内置的材质与程序必须早于首次着色器及资源重载登记。
        com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders.register();
    }

    private static void registerNetworkReceivers(IEventBus modBus) {
        registerClientNetworkReceivers();
    }

    private static void registerModBusEvents(IEventBus modBus) {
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(AkaishiForbiddenClientSetup::register));
        modBus.addListener(com.example.akaishi.forbidden.forge.client.cinematic.CinematicOverlay::registerKeyMapping);
        modBus.addListener(AkaishiForbiddenClientSetup::registerKeyMapping);
        modBus.addListener(AkaishiForbiddenClientSetup::registerOverlays);
        modBus.addListener((net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event) ->
                com.example.akaishi.forbidden.forge.client.WandPartColors.register(event));
        modBus.addListener((net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event) ->
                com.example.akaishi.forbidden.forge.client.WeaponItemColors.register(event));
        modBus.addListener(AkaishiForbiddenClientSetup::registerWandPartModels);
    }

    private static void registerClientNetworkReceivers() {
        com.example.akaishi.forbidden.forge.nether.UpperWeatherClient.register();
        com.example.akaishi.forbidden.magic.ancient.AncientSpellFx.registerClientReceiver();
        com.example.akaishi.forbidden.magic.rework.ReworkCastFx.registerClientReceiver();
        com.example.akaishi.forbidden.forge.client.cinematic.CinematicClient.registerNetwork();
        com.example.akaishi.forbidden.action.net.ActionNetwork.registerClient();
        com.example.akaishi.forbidden.boss.agaitolos.arena.AgaitolosPreludeSync.registerClient(
                com.example.akaishi.forbidden.forge.client.cinematic.AgaitolosPrelude::begin);
        com.example.akaishi.forbidden.sanity.SanitySyncS2C.registerClient();
        com.example.akaishi.effect.ScreenFlashS2C.registerClient();
        com.example.akaishi.forbidden.magic.cast.MagicCastStateS2C.registerClient();
        com.example.akaishi.forbidden.magic.MagicSyncS2C.registerClient();
        com.example.akaishi.forbidden.nether.PalaceMusicSync.registerClient();
        com.example.akaishi.forbidden.engine.EngineTableSync.registerClient();
        com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroCueS2C.registerClient(
                com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosIntroClientFx.INSTANCE::onCue);
    }

    private static void registerBrewingAndSurfaces() {
        com.example.akaishi.forbidden.brewing.client.BrewingClientSetup.register();
        com.example.akaishi.forbidden.forge.client.visual.SageItemSurfaces.registerItems();
        com.example.akaishi.forbidden.forge.client.cinematic.CinematicOverlay.register();
    }

    private static void registerClientActions() {
        ActionWorldPass.register();
        ActionWorldPass.addDrawer(ForgedWeaponWorldFx.INSTANCE);
        AncientPoseLayers.register();
        ActionPosePipeline.registerItem(AkaishiWandItems.ancientStanceBlade.get(), new AncientBladeSwingAnimation());
        ActionPosePipeline.registerItem(AkaishiCodexItems.forbiddenCodex.get(), new CodexBookSwingAnimation());
        var weaponPose = new ForgedWeaponPoseLayer();
        for (WeaponForgeAssembly recipe : WeaponForgeAssembly.values()) {
            ActionPosePipeline.registerItem(WeaponForgeContent.weapon(recipe).get(), weaponPose);
        }
    }

    private static void registerCodexAndProjection() {
        com.example.akaishi.forbidden.item.AkaishiCodexItem.installHeldToggle(
                com.example.akaishi.forbidden.forge.client.codex.CodexHeldBook::toggle);
        com.example.akaishi.forbidden.forge.client.codex.CodexHeldBook.register(MinecraftForge.EVENT_BUS);
        com.example.akaishi.forbidden.visual.ItemTooltipMode.installClientReader(() ->
                com.example.akaishi.forbidden.visual.ItemTooltipMode.select(
                        net.minecraft.client.gui.screens.Screen.hasShiftDown(),
                        net.minecraft.client.gui.screens.Screen.hasControlDown()));
        com.example.akaishi.forbidden.forge.client.ClientCodexIdentityState.register();
    }

    private static void registerWandAndInput() {
        // 视觉库锚点的法杖出口采样由法杖内容提供（世界渲染前装入；未装入时走身体相对回退）。
        com.example.akaishi.forbidden.visual.api.client.FxAnchor.setOutletSampler(
                com.example.akaishi.forbidden.forge.magic.visual.WandTipEffects::worldTip);
        com.example.akaishi.forbidden.forge.familiar.FamiliarMaterialItemProperties.register();
        com.example.akaishi.forbidden.forge.familiar.FamiliarContractItemProperties.register();
        com.example.akaishi.forbidden.forge.client.WeaponItemColors.registerHandleProperties();
        com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles.setLocalParticleGate(
                com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualBudgets.SPELL::reserveLocal);
        // 咒核镶嵌按键的运行期部分：forge 总线消费点击 + 把真实键名注入 tooltip 提示。
        // 键位本身在 {@link #registerKeyMapping} 里注册（由模组构造阶段挂上的监听调用）
        MinecraftForge.EVENT_BUS.addListener(MountainHorseKeybind::tick);
        com.example.akaishi.forbidden.forge.client.WandSocketKeybind.registerRuntime(MinecraftForge.EVENT_BUS);
    }

    private static void registerEntityRenderers() {
        // 影怪：GeckoLib 几何动画渲染 + 眼睛自发光图层（图层在渲染器构造器内注册）
        EntityRenderers.register(AkaishiForbiddenEntities.SHADOW.get(), ShadowRenderer::new);
        // 影怪的精神弹：复用原版凋零头渲染器（零新增贴图，见 ShadowBolt 类注释）
        EntityRenderers.register(AkaishiForbiddenEntities.SHADOW_BOLT.get(), WitherSkullRenderer::new);
        // 阿盖托洛丝：GeckoLib 几何动画渲染（阶段模型/动画 + 自发光图层）
        EntityRenderers.register(AkaishiForbiddenEntities.AGAITOLOS.get(), AgaitolosRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.AGAITOLOS_SIGN.get(),
                com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosRoyalSignRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.CHIMERA.get(), ChimeraRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.CHIMERA_HEAD.get(), ChimeraHeadRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.CHIMERA_ORB.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        // 阿盖托洛丝的远程弹体：复用原版凋零头渲染器（子类可被 EntityRenderer<WitherSkull> 直接渲染）
        EntityRenderers.register(AkaishiForbiddenEntities.AGAITOLOS_WITHER_SKULL.get(), WitherSkullRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.AGAITOLOS_HEX_ORB.get(),
                com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosHexOrbRenderer::new);
        // 法术弹体（X2 投射）：程序化绘制 —— 形态由核心 E 决定、配色由源与墨决定（见 SpellProjectileRenderer）。
        // 不再复用原版凋零头模型：固定模型无法表达"这一发是火墨的尖刺还是渊墨的涡旋"
        EntityRenderers.register(AkaishiForbiddenEntities.SPELL_BOLT.get(), SpellProjectileRenderer::new);
        // 法阵（X5 布场）：程序化绘制主体 + 覆盖圈 + 词符环（零新增贴图，见 SpellCircleRenderer）
        EntityRenderers.register(AkaishiForbiddenEntities.SPELL_CIRCLE.get(), SpellCircleRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.FAMILIAR.get(), FamiliarRenderer::new);
        com.example.akaishi.forbidden.forge.familiar.FamiliarSoulAura.register();
        // 影 placeholder: vanilla player model with the caster's skin (no new texture; formal visual in the visual batch)
        EntityRenderers.register(AkaishiForbiddenEntities.REWORK_DECOY.get(),
                com.example.akaishi.forbidden.forge.magic.ReworkDecoyRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.GRAYTAIL_ROCK_RAT.get(), GraytailRockRatRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.ASH_BEETLE.get(), AshBeetleRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.EMBER_MOTH.get(), EmberMothRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.CINDER_FEATHER_CROW.get(), CinderFeatherCrowRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.GRAY_CROW.get(), CinderFeatherCrowRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.LOST_TOWNER.get(), LostTownerRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.LIGHTLESS.get(), LightlessRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.SINKING_RAY.get(), SinkingRayRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.LAVA_WHALE.get(), LavaWhaleRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.CRYSTAL_CRAB.get(), CrystalCrabRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.ASH_DEER.get(), AshDeerRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.GRAY_MANE_HUNTER.get(), GrayManeHunterRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.WITHERED_PIG.get(), WitheredPigRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.WITHERED_COW.get(), WitheredCowRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.WITHERED_SHEEP.get(), WitheredSheepRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.WITHERED_HOGLIN.get(), WitheredHoglinRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.WITHERED_ZOGLIN.get(), WitheredZoglinRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.WITHERED_ZOMBIFIED_PIGLIN.get(), WitheredZombifiedPiglinRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.MOLTSPINE.get(), ctx -> new EmberPredatorRenderer(ctx, "moltspine"));
        EntityRenderers.register(AkaishiForbiddenEntities.EMBER_HOUND.get(), ctx -> new EmberPredatorRenderer(ctx, "ember_hound"));
        EntityRenderers.register(AkaishiForbiddenEntities.SCORCH_LIZARD.get(),
                com.example.akaishi.forbidden.forge.nether.ScorchLizardRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.OBSIDIAN_AMBUSH_LIZARD.get(), ObsidianAmbushLizardRenderer::new);
        com.example.akaishi.forbidden.forge.nether.UpperHostileRenderers.register();
        EntityRenderers.register(AkaishiForbiddenEntities.WITHERED_MOUNTAIN_HORSE.get(), WitheredMountainHorseRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.WITHERED_REMNANT.get(),
                com.example.akaishi.forbidden.forge.nether.WitheredRemnantRenderer::new);
        EntityRenderers.register(AkaishiForbiddenEntities.INCINERATION_SPIRIT.get(), com.example.akaishi.forbidden.forge.nether.IncinerationRenderers.Spirit::new);
        EntityRenderers.register(AkaishiForbiddenEntities.INCINERATION_BOMB.get(), com.example.akaishi.forbidden.forge.nether.IncinerationRenderers.Bomb::new);
    }

    private static void registerScreensAndBlockEntityRenderers() {
        MenuRegistry.registerScreenFactory(
                com.example.akaishi.forbidden.menu.AkaishiForbiddenMenuRegs.INSCRIPTION_TABLE.get(),
                com.example.akaishi.forbidden.menu.AkaishiInscriptionTableScreen::new);
        MenuRegistry.registerScreenFactory(
                com.example.akaishi.forbidden.menu.AkaishiForbiddenMenuRegs.CHISHI_MOTHER_ALTAR.get(),
                com.example.akaishi.forbidden.menu.AkaishiMotherAltarScreen::new);
        MenuRegistry.registerScreenFactory(
                com.example.akaishi.forbidden.menu.AkaishiForbiddenMenuRegs.SOURCE_ALTAR.get(),
                com.example.akaishi.forbidden.menu.SourceAltarScreen::new);
        MenuRegistry.registerScreenFactory(FamiliarWorkbenchContent.MENU.get(), FamiliarWorkbenchScreen::new);
        MenuRegistry.registerScreenFactory(com.example.akaishi.forbidden.familiar.chimera.ChimeraFurnaceContent.MENU.get(),
                com.example.akaishi.forbidden.forge.familiar.ChimeraFurnaceScreen::new);
        MenuRegistry.registerScreenFactory(FamiliarInfoMenu.MENU.get(), FamiliarInfoScreen::new);
        MenuRegistry.registerScreenFactory(com.example.akaishi.forbidden.familiar.activation.ActivationInfuserContent.MENU.get(), ActivationInfuserScreen::new);
        MenuRegistry.registerScreenFactory(com.example.akaishi.forbidden.familiar.refit.FamiliarRefitterContent.MENU.get(),
                com.example.akaishi.forbidden.forge.familiar.FamiliarRefitterScreen::new);
        MenuRegistry.registerScreenFactory(SourceTransmutationFurnaceContent.MENU.get(), SourceTransmutationFurnaceScreen::new);
        MenuRegistry.registerScreenFactory(BiomassConverterContent.MENU.get(), BiomassConverterScreen::new);
        MenuRegistry.registerScreenFactory(ArmorForgeContent.MENU.get(), ArmorForgeScreen::new);
        MenuRegistry.registerScreenFactory(
                com.example.akaishi.forbidden.altar.workbench.SourceWorkbenchContent.MENU.get(),
                com.example.akaishi.forbidden.forge.altar.SourceWorkbenchScreen::new);
        // 母神祭坛：方块实体渲染器（供奉物悬浮展示，P3d 随祭坛自本体迁入）
        BlockEntityRenderers.register(
                AkaishiForbiddenBlockEntities.CHISHI_MOTHER_ALTAR.get(), MotherAltarRenderer::new);
        BlockEntityRenderers.register(AkaishiForbiddenBlockEntities.SOURCE_ALTAR.get(),
                com.example.akaishi.forbidden.forge.client.SourceAltarRenderer::new);
        BlockEntityRenderers.register(AkaishiForbiddenBlockEntities.OFFERING_PEDESTAL.get(),
                com.example.akaishi.forbidden.forge.client.OfferingPedestalRenderer::new);
        // 仪式核心中心物品与仪式基座祭品的悬浮展示
        BlockEntityRenderers.register(AkaishiForbiddenBlockEntities.RITUAL_CORE.get(),
                com.example.akaishi.forbidden.forge.client.RitualCoreRenderer::new);
        BlockEntityRenderers.register(AkaishiForbiddenBlockEntities.RITUAL_PEDESTAL.get(),
                com.example.akaishi.forbidden.forge.client.RitualPedestalRenderer::new);
        BlockEntityRenderers.register(AkaishiForbiddenBlockEntities.RITUAL_CHALK.get(),
                com.example.akaishi.forbidden.forge.client.RitualChalkRenderer::new);
    }

    private static void registerVisualAndAudio() {
        MinecraftForge.EVENT_BUS.register(com.example.akaishi.forbidden.forge.magic.visual.ProjectileTrailEffects.INSTANCE);
        com.example.akaishi.forbidden.forge.magic.visual.ProjectileTrailEffects.INSTANCE.registerWorld();
        com.example.akaishi.forbidden.boss.agaitolos.entity.AgaitolosHexOrb.setClientImpactHandler(
                com.example.akaishi.forbidden.forge.magic.visual.ProjectileTrailEffects.INSTANCE::hexOrbBurst);
        com.example.akaishi.forbidden.forge.magic.visual.SpellVisualEventHandler.INSTANCE.register();
        com.example.akaishi.forbidden.forge.magic.visual.AncientCastVisuals.register();
        com.example.akaishi.forbidden.forge.client.visual.SpellLightNodes.register();
        com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFxDirector.register();
        com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkFxDirector.register();
        com.example.akaishi.forbidden.forge.client.visual.RitualClientFx.registerWorld();
        com.example.akaishi.forbidden.forge.client.visual.ClientFxPreview.registerWorld();
        com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFxDirector.registerRecipe(
                com.example.akaishi.forbidden.magic.ancient.AncientSpell.HOMING_MISSILES,
                com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientMissileVisual::new);
        com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFxDirector.registerRecipe(
                com.example.akaishi.forbidden.magic.ancient.AncientSpell.ULTIMATE_FLASH,
                com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientFlashVisual::new);
        MinecraftForge.EVENT_BUS.register(com.example.akaishi.forbidden.forge.magic.visual.SpellVisualEventHandler.INSTANCE);
        com.example.akaishi.forbidden.forge.magic.sound.SpellSoundHandler.INSTANCE.register();
        MinecraftForge.EVENT_BUS.register(com.example.akaishi.forbidden.forge.magic.sound.SpellSoundHandler.INSTANCE);
        // 仪式演出（第 6–10 条）：公共代码经挂钩通知客户端调度器
        com.example.akaishi.forbidden.ritual.RitualFxHooks.setClient(
                com.example.akaishi.forbidden.forge.client.visual.RitualClientFx.INSTANCE);
    }

    private static void registerAtmosphereAndPost() {
        com.example.akaishi.forbidden.block.entity.AkaishiMotherAltarBlockEntity.installClientAmbience(
                com.example.akaishi.forbidden.forge.sound.AltarAmbienceSounds.INSTANCE::refresh);
        MinecraftForge.EVENT_BUS.register(com.example.akaishi.forbidden.forge.sound.AltarAmbienceSounds.INSTANCE);
        // 深海视野锁定：主世界海洋群系 Y<0 时大幅收拢雾距并染深水色
        MinecraftForge.EVENT_BUS.register(AkaishiDeepSeaFogHandler.INSTANCE);
        // 低理智和不可名状后处理由同一调度器管理所有权与优先级；内容定义注册到 本体视觉库 调度器（事件由库自行挂接）。
        com.example.akaishi.forbidden.forge.client.ForbiddenPostEffects.register();
        // 阿盖托洛丝战斗音乐：附近有存活 BOSS 时挂一条跟随它的循环位置音效（客户端 TickableSoundInstance）
        MinecraftForge.EVENT_BUS.register(AgaitolosMusicHandler.INSTANCE);
        // 宫城配乐《高岭之花v1》：服务端判定在宫城内时循环播放，与 BOSS 战斗音乐互斥
        MinecraftForge.EVENT_BUS.register(com.example.akaishi.forbidden.forge.nether.PalaceMusicHandler.INSTANCE);
        // 阿盖托洛丝出场一期：落地震屏与宣战横幅（客户端开关见 ForbiddenVisualConfig）
        MinecraftForge.EVENT_BUS.register(com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosIntroClientFx.INSTANCE);
        // 阿盖托洛丝战斗氛围：解除封闭场地后改为客户端雾距/雾色（开关 visuals.agaitolosArenaAtmosphere）
        MinecraftForge.EVENT_BUS.register(com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosAtmosphereHandler.INSTANCE);
    }

    /**
     * 键位注册（mod 总线 · {@code RegisterKeyMappingsEvent}）。
     *
     * <p>由 {@code AkaishiForbiddenModForge} 在<b>模组构造阶段</b>挂上的监听调用 ——
     * 该事件与 {@code FMLClientSetupEvent} 同阶段但不保证在其之后，晚挂就等于没挂。
     */
    public static void registerKeyMapping(RegisterKeyMappingsEvent event) {
        MountainHorseKeybind.registerKeyMapping(event);
        com.example.akaishi.forbidden.forge.client.WandSocketKeybind.registerKeyMapping(event);
        com.example.akaishi.forbidden.forge.client.codex.CodexBookKeys.registerKeyMapping(event);
        com.example.akaishi.forbidden.forge.client.projection.ProjectionKeys.registerKeyMapping(event);
    }

    /**
     * HUD 叠加层注册（mod 总线 · {@code RegisterGuiOverlaysEvent}）。
     *
     * <p>同上：必须由构造阶段挂上的监听调用，否则叠加层永不绘制。
     */
    public static void registerOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.EXPERIENCE_BAR.id(),
                "sanity", new AkaishiSanityHudElement());
        // 阿盖托洛丝铭牌血条：锚在原版 boss 血条层。
        // 挂上去即占据"原版血条的位置"（该层已空 —— 本 BOSS 不用 ServerBossEvent）
        event.registerAbove(VanillaGuiOverlay.BOSS_EVENT_PROGRESS.id(),
                "agaitolos_boss_bar", new AgaitolosBossBarOverlay());
        // 法杖 HUD·准星区（缩小后的冷却环 + 魔力条；释放中改画光环与微光）：
        // 挂在原版准星之上 —— 准星本体仍由原版画，我们只在它周围加东西
        event.registerAbove(VanillaGuiOverlay.CROSSHAIR.id(),
                "forbidden_hex_wand_focus", new AkaishiWandFocusOverlay());
        // 投影面板：结构/区域/标本投影的进度、缺失材料与按键提示。
        event.registerAbove(VanillaGuiOverlay.CROSSHAIR.id(), "forbidden_hex_projection",
                com.example.akaishi.forbidden.forge.client.projection.ProjectionHud.INSTANCE);
    }

    /**
     * 法杖<b>部件模型</b>注册（mod 总线 · {@code ModelEvent.RegisterAdditional}）。
     *
     * <p><b>为什么必须显式注册</b>：{@code assets/.../models/item/wand_parts/<id>.json} 不被任何
     * 物品模型引用 —— 光有文件，模型烘焙器不会去烘它，运行时
     * {@code ModelManager#getModel} 只会拿到 missing model（表现：整根法杖一段都画不出来）。
     * 注册进附加模型后才会随资源重载一起烘焙。
     *
     * <p>id 表沿用 {@link AkaishiWandItems#parts()}（唯一真源），与渲染端的查询路径逐字一致：
     * {@code forbidden_hex:item/wand_parts/<部件id>}。
     */
    public static void registerWandPartModels(net.minecraftforge.client.event.ModelEvent.RegisterAdditional event) {
        for (String id : AkaishiWandItems.parts().keySet()) {
            event.register(new ResourceLocation(com.example.akaishi.AkaishiMod.MOD_ID,
                    "item/wand_parts/" + id));
        }
    }
}
