package com.example.akaishi.forbidden.forge;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.boss.chimera.ChimeraEntity;
import com.example.akaishi.forbidden.boss.chimera.ChimeraHeadHitbox;
import com.example.akaishi.forbidden.command.AkaishiSanityCommand;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.forge.AkaishiAltarDrainHandler;
import com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosArenaEvents;
import com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosDoomHandler;
import com.example.akaishi.forbidden.forge.ore.ForbiddenOreDataProvider;
import com.example.akaishi.forbidden.forge.data.ForbiddenItemTagsProvider;
import com.example.akaishi.config.ModConfig;
import dev.architectury.platform.forge.EventBuses;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.eventbus.api.IEventBus;
import com.example.akaishi.forbidden.forge.magic.AkaishiMagicRegistryChecker;
import com.example.akaishi.forbidden.forge.sanity.AkaishiSanityCombatHandler;
import com.example.akaishi.forbidden.forge.sanity.AkaishiSanityDamageHandler;
import com.example.akaishi.forbidden.forge.sanity.AkaishiSanityDamageSeenHandler;
import com.example.akaishi.forbidden.forge.sanity.AkaishiSanityFoodHandler;
import com.example.akaishi.forbidden.forge.sanity.AkaishiSanityKillHandler;
import com.example.akaishi.forbidden.forge.sanity.AkaishiSanityPotionBrewing;
import com.example.akaishi.forbidden.forge.sanity.AkaishiSanitySleepHandler;
import com.example.akaishi.forbidden.forge.sound.AkaishiAltarSoundMuter;
import com.example.akaishi.forbidden.sanity.shadow.ShadowEntity;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import com.example.akaishi.forbidden.forge.nether.GraytailRockRatSpawnRegistration;
import com.example.akaishi.forbidden.forge.nether.AshBeetleSpawnRegistration;
import com.example.akaishi.forbidden.forge.nether.EmberMothSpawnRegistration;
import com.example.akaishi.forbidden.forge.nether.CinderFeatherCrowSpawnRegistration;
import com.example.akaishi.forbidden.forge.nether.GrayManeHunterSpawnRegistration;
import com.example.akaishi.forbidden.forge.nether.WitheredPigSpawnRegistration;
import com.example.akaishi.forbidden.forge.nether.WitheredCowSpawnRegistration;
import com.example.akaishi.forbidden.forge.nether.WitheredSheepSpawnRegistration;
import com.example.akaishi.forbidden.forge.nether.WitheredHoglinSpawnRegistration;
import com.example.akaishi.forbidden.forge.nether.WitheredZoglinSpawnRegistration;
import com.example.akaishi.forbidden.forge.nether.WitheredZombifiedPiglinSpawnRegistration;
import com.example.akaishi.forbidden.forge.nether.WitheredMountainHorseSpawnRegistration;
import com.example.akaishi.forbidden.nether.ecology.GraytailRockRatEntity;
import com.example.akaishi.forbidden.nether.ecology.LostTowner;
import com.example.akaishi.forbidden.nether.ecology.Lightless;
import com.example.akaishi.forbidden.nether.ecology.SinkingRay;
import com.example.akaishi.forbidden.nether.ecology.LavaWhale;
import com.example.akaishi.forbidden.nether.ecology.CrystalCrab;
import com.example.akaishi.forbidden.nether.ecology.AshDeer;
import com.example.akaishi.forbidden.nether.ecology.AshBeetleEntity;
import com.example.akaishi.forbidden.nether.ecology.EmberMothEntity;
import com.example.akaishi.forbidden.nether.ecology.CinderFeatherCrowEntity;
import com.example.akaishi.forbidden.nether.ecology.GrayManeHunterEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredPigEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredCowEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredSheepEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredHoglinEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredZoglinEntity;
import com.example.akaishi.forbidden.nether.ecology.UpperHostileEntity;
import com.example.akaishi.forbidden.nether.ecology.UpperHostileSpawns;
import net.minecraft.world.entity.ai.attributes.Attributes;
import com.example.akaishi.forbidden.nether.ecology.WitheredZombifiedPiglinEntity;
import com.example.akaishi.forbidden.nether.ecology.WitheredMountainHorseEntity;
import com.example.akaishi.forbidden.nether.ecology.MountainHorseDashInput;
import com.example.akaishi.forbidden.nether.ecology.EmberPredator;
import com.example.akaishi.forbidden.nether.ecology.ObsidianAmbushLizardEntity;
import com.example.akaishi.forbidden.forge.nether.ObsidianAmbushLizardSpawnRegistration;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * 赤石禁忌的 Forge 平台入口（mods.toml 中 modId = forbidden_hex 的实现类）。
 *
 * <p>P3a 仅完成构造与通用初始化转发；P3b 起承接理智系统的平台生效层：
 * 8 个 Forge 事件处理器、酿造配方、影怪属性/渲染器、HUD 元素、深海视野锁定、
 * 低理智视野后处理与 {@code /akaishi sanity} 调试指令；P3c 起承接 BOSS 阿盖托洛丝的平台生效层：
 * 凋亡降低治疗、王庭方块保护事件、BOSS 属性与渲染器、铭牌血条与战斗音乐。
 */
@Mod(AkaishiForbiddenMod.MOD_ID)
public final class AkaishiForbiddenModForge {

    public AkaishiForbiddenModForge() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        MagicStoneChestLoot.register(modBus);
        EventBuses.registerModEventBus(AkaishiForbiddenMod.MOD_ID, modBus);
        ModLoadingContext.get().registerConfig(net.minecraftforge.fml.config.ModConfig.Type.SERVER, ModConfig.SPEC);
        ModConfig.bake(modBus);
        com.example.akaishi.forbidden.brewing.WitchOvenBlockEntity.setFuelProvider(stack ->
                net.minecraftforge.common.ForgeHooks.getBurnTime(stack, net.minecraft.world.item.crafting.RecipeType.SMELTING),
                net.minecraft.world.item.ItemStack::getCraftingRemainingItem);
        com.example.akaishi.forbidden.brewing.BrewingBlocks.register(
                com.example.akaishi.forbidden.forge.brewing.ForgeCrucibleBlockEntity::new);
        modBus.addListener((net.minecraftforge.data.event.GatherDataEvent event) ->
                event.getGenerator().addProvider(event.includeServer() || event.includeClient(),
                        new com.example.akaishi.forbidden.forge.brewing.BrewingDataProvider(event.getGenerator().getPackOutput())));
        modBus.addListener((net.minecraftforge.data.event.GatherDataEvent event) ->
                event.getGenerator().addProvider(event.includeServer() || event.includeClient(),
                        new ForbiddenOreDataProvider(event.getGenerator().getPackOutput())));
        modBus.addListener((net.minecraftforge.data.event.GatherDataEvent event) ->
                event.getGenerator().addProvider(event.includeServer() || event.includeClient(),
                        new com.example.akaishi.forbidden.forge.alchemy.AlchemyDataProvider(event.getGenerator().getPackOutput())));
        modBus.addListener((net.minecraftforge.data.event.GatherDataEvent event) ->
                event.getGenerator().addProvider(event.includeServer() || event.includeClient(),
                        new com.example.akaishi.forbidden.forge.altar.SourceAltarDataProvider(event.getGenerator().getPackOutput())));
        modBus.addListener((net.minecraftforge.data.event.GatherDataEvent event) ->
                event.getGenerator().addProvider(event.includeServer() || event.includeClient(),
                        new com.example.akaishi.forbidden.forge.ritual.RitualDataProvider(event.getGenerator().getPackOutput())));
        modBus.addListener((net.minecraftforge.data.event.GatherDataEvent event) ->
                event.getGenerator().addProvider(event.includeServer(), new ForbiddenItemTagsProvider(
                        event.getGenerator().getPackOutput(), event.getLookupProvider(), event.getExistingFileHelper())));
        modBus.addListener((net.minecraftforge.data.event.GatherDataEvent event) ->
                event.getGenerator().addProvider(event.includeServer(),
                        new com.example.akaishi.forbidden.forge.magic.SpellDamageDataProvider(event.getGenerator().getPackOutput())));
        com.example.akaishi.forbidden.brewing.BrewingEntities.register(
                com.example.akaishi.forbidden.forge.brewing.ForgeBrewingPotionProjectile::new,
                com.example.akaishi.forbidden.forge.brewing.ForgeBrewingEffectCloud::new);
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> com.example.akaishi.forbidden.brewing.client.BrewingClientSetup::register)));
        AkaishiForbiddenMod.init();

        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (FMLCommonSetupEvent event) -> event.enqueueWork(AkaishiSanityPotionBrewing::register));
        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (EntityAttributeCreationEvent event) ->
                        event.put(AkaishiForbiddenEntities.SHADOW.get(), ShadowEntity.createAttributes().build()));
        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (EntityAttributeCreationEvent event) ->
                        event.put(AkaishiForbiddenEntities.FAMILIAR.get(), FamiliarEntity.createAttributes().build()));
        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (EntityAttributeCreationEvent event) -> event.put(AkaishiForbiddenEntities.REWORK_DECOY.get(),
                        net.minecraft.world.entity.LivingEntity.createLivingAttributes().build()));
        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (EntityAttributeCreationEvent event) ->
                        event.put(AkaishiForbiddenEntities.AGAITOLOS.get(), AgaitolosEntity.createAttributes().build()));
        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (EntityAttributeCreationEvent event) ->
                        event.put(AkaishiForbiddenEntities.CHIMERA.get(), ChimeraEntity.createAttributes().build()));

        modBus.addListener(com.example.akaishi.forbidden.forge.magic.SpellDamageEvents::attributes);
        modBus.addListener(GraytailRockRatSpawnRegistration::register);
        modBus.addListener(Lightless::placements);
        modBus.addListener(SinkingRay::placements);
        modBus.addListener(LavaWhale::placements);
        modBus.addListener(CrystalCrab::placements);
        modBus.addListener(AshDeer::placements);
        modBus.addListener(AshBeetleSpawnRegistration::register);
        modBus.addListener(EmberMothSpawnRegistration::register);
        modBus.addListener(CinderFeatherCrowSpawnRegistration::register);
        modBus.addListener(GrayManeHunterSpawnRegistration::register);
        modBus.addListener(WitheredPigSpawnRegistration::register);
        modBus.addListener(WitheredCowSpawnRegistration::register);
        modBus.addListener(WitheredSheepSpawnRegistration::register);
        modBus.addListener(WitheredHoglinSpawnRegistration::register);
        modBus.addListener(WitheredZoglinSpawnRegistration::register);
        modBus.addListener(UpperHostileSpawns::register);
        modBus.addListener(WitheredZombifiedPiglinSpawnRegistration::register);
        modBus.addListener((net.minecraftforge.event.entity.SpawnPlacementRegisterEvent event) -> {
            for (var entry : java.util.List.of(AkaishiForbiddenEntities.MOLTSPINE, AkaishiForbiddenEntities.EMBER_HOUND)) {
                event.register(entry.get(), net.minecraft.world.entity.SpawnPlacements.Type.ON_GROUND,
                        net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        EmberPredator::spawn, net.minecraftforge.event.entity.SpawnPlacementRegisterEvent.Operation.REPLACE);
            }
        });
        modBus.addListener(ObsidianAmbushLizardSpawnRegistration::register);
        modBus.addListener(WitheredMountainHorseSpawnRegistration::register);
        modBus.addListener((EntityAttributeCreationEvent event) -> {
            event.put(AkaishiForbiddenEntities.GRAYTAIL_ROCK_RAT.get(), GraytailRockRatEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.ASH_BEETLE.get(), AshBeetleEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.EMBER_MOTH.get(), EmberMothEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.CINDER_FEATHER_CROW.get(), CinderFeatherCrowEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.GRAY_CROW.get(), CinderFeatherCrowEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.LOST_TOWNER.get(), LostTowner.attributes().build());
            event.put(AkaishiForbiddenEntities.LIGHTLESS.get(), Lightless.attributes().build());
            event.put(AkaishiForbiddenEntities.SINKING_RAY.get(), SinkingRay.attributes().build());
            event.put(AkaishiForbiddenEntities.LAVA_WHALE.get(), LavaWhale.attributes().build());
            event.put(AkaishiForbiddenEntities.CRYSTAL_CRAB.get(), CrystalCrab.attributes().build());
            event.put(AkaishiForbiddenEntities.ASH_DEER.get(), AshDeer.attributes().build());
            event.put(AkaishiForbiddenEntities.GRAY_MANE_HUNTER.get(), GrayManeHunterEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.WITHERED_PIG.get(), WitheredPigEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.WITHERED_COW.get(), WitheredCowEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.WITHERED_SHEEP.get(), WitheredSheepEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.WITHERED_HOGLIN.get(), WitheredHoglinEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.WITHERED_ZOGLIN.get(), WitheredZoglinEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.WITHERED_ZOMBIFIED_PIGLIN.get(), WitheredZombifiedPiglinEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.MOLTSPINE.get(), EmberPredator.attributes(true));
            event.put(AkaishiForbiddenEntities.EMBER_HOUND.get(), EmberPredator.attributes(false));
            event.put(AkaishiForbiddenEntities.SCORCH_LIZARD.get(), com.example.akaishi.forbidden.nether.ecology.ScorchLizard.attributes());
            event.put(AkaishiForbiddenEntities.OBSIDIAN_AMBUSH_LIZARD.get(), ObsidianAmbushLizardEntity.createAttributes().build());
            event.put(AkaishiForbiddenEntities.REMNANT_WALKER.get(), UpperHostileEntity.attributes(22, 0.23, 4, 24).build());
            event.put(AkaishiForbiddenEntities.REMNANT_SKELETON.get(), UpperHostileEntity.attributes(18, 0.24, 3, 24).build());
            event.put(AkaishiForbiddenEntities.OBSIDIAN_COLOSSUS.get(), UpperHostileEntity.attributes(54, 0.19, 9, 20)
                    .add(Attributes.ARMOR, 8).add(Attributes.KNOCKBACK_RESISTANCE, 0.85)
                    .add(Attributes.ATTACK_KNOCKBACK, 1.25).build());
            event.put(AkaishiForbiddenEntities.WARPED_FIEND.get(), UpperHostileEntity.attributes(20, 0.30, 5, 24).build());
            event.put(AkaishiForbiddenEntities.INCINERATION_THRALL.get(), UpperHostileEntity.attributes(12, 0.27, 3, 18).build());
            event.put(AkaishiForbiddenEntities.WITHERED_MOUNTAIN_HORSE.get(), WitheredMountainHorseEntity.createAttributes().build());
        });
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(MountainHorseDashInput::register));
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,
                CinderFeatherCrowSpawnRegistration::recordAnimalDeath);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,
                GrayManeHunterSpawnRegistration::protectHandledLivestock);
        modBus.addListener((EntityAttributeCreationEvent event) -> event.put(AkaishiForbiddenEntities.WITHERED_REMNANT.get(),
                com.example.akaishi.forbidden.nether.ecology.WitheredRemnantEntity.createAttributes().build()));
        modBus.addListener((EntityAttributeCreationEvent event) -> event.put(AkaishiForbiddenEntities.INCINERATION_SPIRIT.get(),
                com.example.akaishi.forbidden.nether.ecology.IncinerationSpiritEntity.attributes().build()));
        modBus.addListener((EntityAttributeCreationEvent event) -> event.put(AkaishiForbiddenEntities.AGAITOLOS_SIGN.get(),
                net.minecraft.world.entity.Mob.createMobAttributes().build()));
        MinecraftForge.EVENT_BUS.register(com.example.akaishi.forbidden.forge.magic.SpellDamageEvents.INSTANCE);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, true,
                (net.minecraftforge.event.entity.living.ShieldBlockEvent event) ->
                com.example.akaishi.forbidden.boss.chimera.ChimeraSkillDirector.observeShieldBlock(
                        event.getEntity(), event.getDamageSource(),
                        () -> !event.isCanceled() && event.getBlockedDamage() >= event.getOriginalBlockedDamage()));

        // 理智系统·精神伤害减免：只处理 forbidden_hex:psychic 伤害（减伤口径在 common 的 SanityDamageGuard 内）
        MinecraftForge.EVENT_BUS.register(AkaishiSanityDamageHandler.INSTANCE);
        // 禁忌秘典·"挨过的伤害类型"记档：LivingHurtEvent 里把玩家被打中的伤害类型记进 SanityState
        MinecraftForge.EVENT_BUS.register(AkaishiSanityDamageSeenHandler.INSTANCE);
        // 理智系统·阈值惩罚（伤害侧）：攻击效能 / 易伤 / 护甲效能 / 0% 档精神化 / 骷髅凋零
        MinecraftForge.EVENT_BUS.register(AkaishiSanityCombatHandler.INSTANCE);
        // 理智系统·食补触发：原版进食 Finish 事件 → common 的食补入口
        MinecraftForge.EVENT_BUS.register(AkaishiSanityFoodHandler.INSTANCE);
        // （2026-11-26 移除）理智系统·遭遇不可名状的起手 −10：改为 III 级起 5 分钟累计扣减，不再挂施加钩子
        // 理智系统·击杀类首见上报：LivingDeathEvent 里按"责任实体是玩家"归因
        MinecraftForge.EVENT_BUS.register(AkaishiSanityKillHandler.INSTANCE);
        // 理智系统·睡眠（P6）：睡醒奖励 + 幻翼附加精神伤害投递
        MinecraftForge.EVENT_BUS.register(AkaishiSanitySleepHandler.INSTANCE);

        // BOSS 阿盖托洛丝（P3c 自本体迁入）：
        // 阶段三「凋亡」的降低治疗层：common 无治疗钩子，故在此消费 Forge 的 LivingHealEvent
        MinecraftForge.EVENT_BUS.register(AgaitolosDoomHandler.INSTANCE);
        // 女王场地方块不可破坏（BreakEvent / ExplosionEvent.Detonate）；召唤仪式已于 2026-11-24 删除
        MinecraftForge.EVENT_BUS.register(AgaitolosArenaEvents.INSTANCE);

        // 母神祭坛（P3d 自本体迁入）：
        // 祭坛成型静音：屏蔽四个结构信标的环境音/激活音（取消位置音事件，无需 Mixin）
        MinecraftForge.EVENT_BUS.register(AkaishiAltarSoundMuter.INSTANCE);
        // 仪式吸取掉落豁免：被吸死无掉落/无经验（common 定钩子，此处注入实现并消费事件，D158/D257）
        AkaishiAltarDrainHandler.install();
        MinecraftForge.EVENT_BUS.register(AkaishiAltarDrainHandler.INSTANCE);

        // 理智系统调试指令：/akaishi sanity get|set|env|food；魔法侧调试：/akaishi magic unlockall|maxlevel|resetwords
        MinecraftForge.EVENT_BUS.addListener(
                (RegisterCommandsEvent event) -> {
                    com.example.akaishi.forbidden.cinematic.CinematicDebugCommand.register(event.getDispatcher());
                    AkaishiSanityCommand.register(event.getDispatcher());
                    com.example.akaishi.forbidden.command.AkaishiMagicCommand.register(event.getDispatcher());
                });

        // 魔法侧静态表自检：dev 环境 -Dakaishi.gametest=1 时，服务端启动后同步核对
        // （表规模 / 交叉引用 / 词分组 / 墨色唯一 / 词协同与对立轴互斥 / 加词不得变弱）
        MinecraftForge.EVENT_BUS.addListener((ServerStartedEvent event) -> {
            if (System.getProperty("akaishi.gametest") != null) {
                AkaishiMagicRegistryChecker.run();
                if (Boolean.getBoolean("akaishi.magic.worldcheck"))
                    com.example.akaishi.forbidden.forge.magic.MagicPlanWorldCheck.run(event.getServer().overworld());
            }
        });

        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (FMLClientSetupEvent event) -> event.enqueueWork(() ->
                        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> AkaishiForbiddenClientSetup::register)));

        // ⚠ 注册类事件（键位 / HUD 叠加层）必须在**模组构造阶段**就挂上监听。
        // 它们与 FMLClientSetupEvent **同阶段**但不保证在其之后 —— 若在 FMLClientSetupEvent 内部再
        // addListener，事件可能已经派发完毕 ⇒ 键位没注册、overlay 永不绘制（表现：按 R 无反应 / HUD 不显示）。
        // 本体 AkaishiModForge 正是构造阶段挂的，此处与它同口径。
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            ModLoadingContext.get().registerConfig(net.minecraftforge.fml.config.ModConfig.Type.CLIENT,
                    com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig.SPEC,
                    "forbidden_hex-client.toml");
            // 共用画质、回退与距离设置由 UmbralLib 的 umbralib-client.toml 管理；本模组只保留自己的粒子通道上限。
            // 本模组的内容着色器与材质登记到 UmbralLib 注册表（须早于首次着色器/资源重载）。
            com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders.register();
            FMLJavaModLoadingContext.get().getModEventBus().addListener(
                    com.example.akaishi.forbidden.forge.client.cinematic.CinematicClient::registerReloadListener);
            FMLJavaModLoadingContext.get().getModEventBus().addListener(
                    com.example.akaishi.forbidden.forge.client.cinematic.CinematicOverlay::registerKeyMapping);
            FMLJavaModLoadingContext.get().getModEventBus().addListener(
                    (RegisterKeyMappingsEvent event) -> AkaishiForbiddenClientSetup.registerKeyMapping(event));
            FMLJavaModLoadingContext.get().getModEventBus().addListener(
                    (RegisterGuiOverlaysEvent event) -> AkaishiForbiddenClientSetup.registerOverlays(event));
            FMLJavaModLoadingContext.get().getModEventBus().addListener(
                    (net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event) ->
                            com.example.akaishi.forbidden.forge.client.WandPartColors.register(event));
            FMLJavaModLoadingContext.get().getModEventBus().addListener(
                    (net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event) ->
                            com.example.akaishi.forbidden.forge.client.WeaponItemColors.register(event));
            FMLJavaModLoadingContext.get().getModEventBus().addListener(
                    (ModelEvent.RegisterAdditional event) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                            () -> () -> AkaishiForbiddenClientSetup.registerWandPartModels(event)));
        });
    }
}
