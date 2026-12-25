package com.example.akaishi.forbidden.compat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Early-bootstrap Mixin compatibility gate for Forbidden Hex.
 *
 * <p>Classifies all 89 mixins in {@code forbidden_hex.mixins.json} without loading Minecraft or Forge
 * runtime classes, providing:
 * <ul>
 *   <li>Bytecode-verified optional bridges for foreign mods (FantasyEnding, Blueprint);</li>
 *   <li>Early config toggles ({@code config/forbidden_hex-mixins.properties}) and JVM overrides
 *       ({@code -Dforbidden_hex.mixin.<key>=false}) for high-conflict startup, worldgen, client and gameplay groups;</li>
 *   <li>Automatic conflict avoidance for cosmetic startup overlays when known custom loading-screen mods are installed;</li>
 *   <li>Structural protection locking {@code @Accessor}/{@code @Invoker} mixins against accidental disablement.</li>
 * </ul>
 */
public final class ForbiddenHexMixinPlugin implements IMixinConfigPlugin {
    public static final String MIXIN_PACKAGE_PREFIX = "com.example.akaishi.forbidden.mixin.";

    private static final String HEALTH_MIXIN = MIXIN_PACKAGE_PREFIX + "AgaitolosFantasyEndingHealthMixin";
    private static final String BLUEPRINT_SOURCE_MIXIN = MIXIN_PACKAGE_PREFIX + "BlueprintBiomeSourceAccessor";

    private static final List<String> HEALTH_METHODS = List.of(
            "special_getHealth(FLjava/lang/Object;)F",
            "special_isAlive(ZLjava/lang/Object;)Z",
            "special_isDeadOrDying(ZLjava/lang/Object;)Z",
            "getHealthDelta(Lnet/minecraft/world/entity/LivingEntity;)F",
            "setHealthDelta(Lnet/minecraft/world/entity/LivingEntity;F)V");

    /** Known custom loading-screen mods that replace ForgeLoadingOverlay / early splash behavior. */
    static final Set<String> STARTUP_CONFLICT_MODS = Set.of(
            "fancymenu",
            "drippyloadingscreen",
            "customloadingscreen",
            "darkloadingscreen"
    );

    public enum Group {
        ACCESSOR_LOCKED(null),
        BOSS_GUARD_LOCKED(null),
        COMPAT_FANTASY_ENDING("compat.fantasy_ending_health"),
        COMPAT_BLUEPRINT("compat.blueprint_biome_source"),
        STARTUP_PRESENTATION("group.startup_presentation"),
        NETHER_WORLDGEN("group.nether_worldgen"),
        EMBER_WORLDGEN("group.ember_worldgen"),
        NETHER_AMBIENCE("group.nether_ambience"),
        CLIENT_CINEMATICS("group.client_cinematics"),
        CLIENT_VISUALS("group.client_visuals"),
        CLIENT_AUDIO("group.client_audio"),
        COMBAT_WEAPON("group.combat_weapon"),
        BREWING_MECHANICS("group.brewing_mechanics"),
        MAGIC_HOOKS("group.magic_hooks"),
        WORLD_MECHANICS("group.world_mechanics");

        private final String configKey;

        Group(String configKey) {
            this.configKey = configKey;
        }

        public String configKey() {
            return configKey;
        }

        public boolean isLocked() {
            return this == ACCESSOR_LOCKED || this == BOSS_GUARD_LOCKED;
        }
    }

    private static final Map<String, Group> CLASSIFIED_MIXINS = buildClassification();
    private static final Set<String> MANAGED_SIMPLE_NAMES = buildSimpleNames(CLASSIFIED_MIXINS);

    private MixinCompatConfig config = MixinCompatConfig.defaults();
    private Set<String> loadedModIds = Set.of();
    private boolean silentLogging;

    private static Map<String, Group> buildClassification() {
        Map<String, Group> map = new LinkedHashMap<>();

        // --- Optional third-party mod compatibility bridges (2) ---
        putAll(map, Group.COMPAT_FANTASY_ENDING, "AgaitolosFantasyEndingHealthMixin");
        putAll(map, Group.COMPAT_BLUEPRINT, "BlueprintBiomeSourceAccessor");

        // --- Structural @Accessor / @Invoker mixins (21 locked; never disabled by config) ---
        putAll(map, Group.ACCESSOR_LOCKED,
                "EmberBeardifierAccessor",
                "EmberNormalNoiseAccessor",
                "EmberPerlinNoiseAccessor",
                "EmberImprovedNoiseAccessor",
                "EmberNoiseGeneratorAccessor",
                "EmberMultiNoiseSourceAccessor",
                "EmberStructureManagerAccessor",
                "EmberChunkSectionAccessor",
                "EmberSurfaceContextAccessor",
                "LightningVisualOnlyAccessor",
                "AgaitolosHealthDataAccess",
                "ReworkArrowPickupAccess",
                "MobEffectInstanceAccess",
                "AncientLivingDamageAccess",
                "visual.PostChainAccess",
                "CinematicLevelRendererAccess",
                "CinematicViewAreaAccess",
                "WandHandCameraAccess",
                "WandHandPoseAccess",
                "CodexMapHandAccess",
                "CodexChatAccess");

        // --- Mandatory Boss Health Guard mixins (2 locked; never disabled by config) ---
        putAll(map, Group.BOSS_GUARD_LOCKED,
                "BrewingEffectLifecycleMixin",
                "AgaitolosRemovalMixin");

        // --- High-conflict startup overlay (4) ---
        putAll(map, Group.STARTUP_PRESENTATION,
                "StartupMainMixin",
                "StartupForgeOverlayMixin",
                "StartupReloadMixin",
                "StartupPresentationMixin");

        // --- High-conflict dual-layer Nether worldgen (7) ---
        putAll(map, Group.NETHER_WORLDGEN,
                "LayeredNetherCarvingMixin",
                "NetherRoofStructureMixin",
                "LowerNetherPlacementMixin",
                "LowerNetherFungusMixin",
                "LowerNetherWriteCeilingMixin",
                "LowerNetherWriteRegionMixin",
                "LowerNetherDecorationResetMixin");

        // --- High-conflict Ember dimension worldgen & travel (7) ---
        putAll(map, Group.EMBER_WORLDGEN,
                "EmberLevelMixin",
                "EmberChunkGenMixin",
                "EmberNoiseChunkMixin",
                "EmberSurfaceMixin",
                "EmberIceMixin",
                "EmberRitualMixin",
                "EmberTravelMixin");

        // --- High-conflict client lightmap ambience (1) ---
        putAll(map, Group.NETHER_AMBIENCE, "NetherAmbientLightmapMixin");

        // --- Client cinematics (3) ---
        putAll(map, Group.CLIENT_CINEMATICS,
                "CinematicCameraMixin",
                "CinematicProjectionMixin",
                "CinematicMouseMixin");

        // --- Client visuals, action poses, item rendering & codex HUD (12) ---
        putAll(map, Group.CLIENT_VISUALS,
                "visual.SurfaceFrameMixin",
                "visual.PostPassMixin",
                "action.LivingEntityActionMixin",
                "action.HumanoidModelActionMixin",
                "action.ItemInHandLayerActionMixin",
                "action.ItemInHandRendererActionMixin",
                "SageItemSurfaceMixin",
                "MagicCoreItemRendererMixin",
                "AncientClientRevealMixin",
                "WandItemRenderContextMixin",
                "CodexMouseSwipeMixin",
                "CodexSelectedItemNameMixin");

        // --- Client audio atmosphere (2) ---
        putAll(map, Group.CLIENT_AUDIO,
                "UnnameableFootstepMixin",
                "UnnameableSoundGainMixin");

        // --- Gameplay: combat, food exhaustion & armor (4) ---
        putAll(map, Group.COMBAT_WEAPON,
                "PlayerFoodExhaustionMixin",
                "WarhammerHeavyStrikeMixin",
                "ArmorEffectDurationMixin",
                "ArmorTraitWearMixin");

        // --- Gameplay: brewing & fume effects (7) ---
        putAll(map, Group.BREWING_MECHANICS,
                "BrewingCloudImmunityMixin",
                "BrewingFluidWalkingMixin",
                "BrewingDrugResponseMixin",
                "BrewingPerceptionMixin",
                "BrewingJumpControlMixin",
                "BrewingSprintControlMixin",
                "BrewingSleepMovementMixin");

        // --- Gameplay: word-magic rework & ancient spells (11) ---
        putAll(map, Group.MAGIC_HOOKS,
                "ReworkDamageKnockbackMixin",
                "ReworkBreachArmorMixin",
                "ReworkSpellAlarmMixin",
                "ReworkPersonalWardMixin",
                "ReworkGuardLinkLivingMixin",
                "ReworkSealWitchMixin",
                "ReworkSealBlazeMixin",
                "AncientMobSleepMixin",
                "AncientFrenzyMeleeMixin",
                "AncientBladeAttackPacketMixin",
                "AncientStanceOffhandMixin");

        // --- Gameplay: world mechanics, rituals & source altar (6) ---
        putAll(map, Group.WORLD_MECHANICS,
                "WitheredPigGenerationHeightMixin",
                "MountainHorseVehicleInputMixin",
                "RitualCurseFoodDataMixin",
                "RitualCurseHorseRegenMixin",
                "SourceAltarBlockChangeMixin",
                "SourceAltarBeaconChangeMixin");

        return Collections.unmodifiableMap(map);
    }

    private static void putAll(Map<String, Group> map, Group group, String... relativeNames) {
        for (String name : relativeNames) {
            if (map.put(name, group) != null) {
                throw new IllegalStateException("Duplicate mixin classification: " + name);
            }
        }
    }

    private static Set<String> buildSimpleNames(Map<String, Group> classified) {
        Set<String> names = new LinkedHashSet<>();
        for (String rel : classified.keySet()) {
            names.add(simpleNameOf(rel));
        }
        return Collections.unmodifiableSet(names);
    }

    public static Map<String, Group> classifiedMixins() {
        return CLASSIFIED_MIXINS;
    }

    static Set<String> allManagedSimpleNames() {
        return MANAGED_SIMPLE_NAMES;
    }

    static String relativeMixinName(String mixinClassName) {
        if (mixinClassName != null && mixinClassName.startsWith(MIXIN_PACKAGE_PREFIX)) {
            return mixinClassName.substring(MIXIN_PACKAGE_PREFIX.length());
        }
        return mixinClassName == null ? "" : mixinClassName;
    }

    static String simpleNameOf(String mixinName) {
        int dot = mixinName.lastIndexOf('.');
        return dot >= 0 ? mixinName.substring(dot + 1) : mixinName;
    }

    @Override
    public void onLoad(String mixinPackage) {
        Path configDir = resolveConfigDir();
        this.config = MixinCompatConfig.loadOrCreate(configDir);
        this.loadedModIds = discoverLoadingModIds();
    }

    /** Test hook: injects deterministic config and loaded mod set without touching Forge bootstrap. */
    void configureForTest(MixinCompatConfig config, Set<String> loadedModIds) {
        this.config = config == null ? MixinCompatConfig.defaults() : config;
        this.loadedModIds = loadedModIds == null ? Set.of() : Set.copyOf(loadedModIds);
        this.silentLogging = true;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String rel = relativeMixinName(mixinClassName);
        String simpleName = simpleNameOf(rel);
        Group group = CLASSIFIED_MIXINS.get(rel);

        if (group != null) {
            String autoConflictMod = detectConflictMod(group, loadedModIds);
            MixinCompatConfig.Decision decision = config.evaluate(group, simpleName, autoConflictMod);
            if (decision != MixinCompatConfig.Decision.ALLOW) {
                logSkipped(rel, group, decision, autoConflictMod);
                return false;
            }
        } else {
            // Unclassified fallback still respects emergency per-mixin override
            Boolean override = config.explicitFlag("mixin." + simpleName);
            if (Boolean.FALSE.equals(override)) {
                logSkipped(rel, null, MixinCompatConfig.Decision.DISABLED_BY_MIXIN_FLAG, null);
                return false;
            }
        }

        if (BLUEPRINT_SOURCE_MIXIN.equals(mixinClassName)) {
            return supportsBlueprintSource(targetClassName);
        }
        if (HEALTH_MIXIN.equals(mixinClassName)) {
            return supportsFantasyEndingHealth(targetClassName);
        }
        return true;
    }

    static String detectConflictMod(Group group, Set<String> mods) {
        if (mods == null || mods.isEmpty()) return null;
        if (group == Group.STARTUP_PRESENTATION) {
            for (String conflict : STARTUP_CONFLICT_MODS) {
                if (mods.contains(conflict)) {
                    return conflict;
                }
            }
        }
        return null;
    }

    private void logSkipped(String rel, Group group, MixinCompatConfig.Decision decision, String conflictMod) {
        if (silentLogging) {
            return;
        }
        try {
            var logger = MixinService.getService().getLogger("forbidden_hex");
            switch (decision) {
                case DISABLED_BY_GROUP_FLAG -> logger.info(
                        "Skipping mixin {} because {} is disabled in {}",
                        rel, group != null ? group.configKey() : "group", MixinCompatConfig.FILE_NAME);
                case DISABLED_BY_MIXIN_FLAG -> logger.warn(
                        "Skipping mixin {} via explicit override mixin.{}=false",
                        rel, simpleNameOf(rel));
                case SKIPPED_AUTO_COMPAT -> logger.warn(
                        "Auto-skipping cosmetic mixin {} due to detected conflicting mod '{}'. "
                                + "Set {}=true or {}=false in {} to override.",
                        rel, conflictMod, group != null ? group.configKey() : "group",
                        MixinCompatConfig.AUTO_COMPAT_DETECT_KEY, MixinCompatConfig.FILE_NAME);
                default -> { }
            }
        } catch (Throwable ignored) {
            // Standalone unit tests run without a live MixinService logger.
        }
    }

    private static boolean supportsFantasyEndingHealth(String targetClassName) {
        try {
            // ModLauncher's bytecode provider runs transformers but does not define/initialize the class.
            ClassNode target = MixinService.getService().getBytecodeProvider().getClassNode(targetClassName);
            String unsupported = unsupportedHealthMethod(target);
            if (unsupported == null) {
                return true;
            }
            warnUnsupported(targetClassName, "missing concrete static method " + unsupported);
        } catch (ClassNotFoundException absent) {
            return false;
        } catch (IOException unreadable) {
            warnUnsupported(targetClassName, "could not read target bytecode: " + unreadable);
        }
        return false;
    }

    private static boolean supportsBlueprintSource(String target) {
        try {
            ClassNode node = MixinService.getService().getBytecodeProvider().getClassNode(target);
            if (node.fields.stream().anyMatch(field -> field.name.equals("originalSource")
                    && field.desc.equals("Lnet/minecraft/world/level/biome/BiomeSource;")
                    && (field.access & Opcodes.ACC_STATIC) == 0)) return true;
            MixinService.getService().getLogger("forbidden_hex").warn(
                    "Skipping optional Blueprint biome source bridge for {}: unsupported field layout", target);
        } catch (ClassNotFoundException absent) {
            return false;
        } catch (IOException unreadable) {
            MixinService.getService().getLogger("forbidden_hex").warn(
                    "Skipping optional Blueprint biome source bridge for {}: {}", target, unreadable);
        }
        return false;
    }

    private static void warnUnsupported(String target, String reason) {
        MixinService.getService().getLogger("forbidden_hex").warn(
                "Skipping optional FantasyEnding health compatibility for {}: {}. "
                        + "Its health overrides are not covered by this compatibility bridge.", target, reason);
    }

    static String unsupportedHealthMethod(ClassNode target) {
        for (String signature : HEALTH_METHODS) {
            boolean supported = target.methods.stream().anyMatch(method ->
                    signature.equals(method.name + method.desc)
                            && (method.access & Opcodes.ACC_STATIC) != 0
                            && (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0);
            if (!supported) {
                return signature;
            }
        }
        return null;
    }

    private static Path resolveConfigDir() {
        try {
            Class<?> fmlPaths = Class.forName("net.minecraftforge.fml.loading.FMLPaths");
            Object configDirEnum = fmlPaths.getField("CONFIGDIR").get(null);
            Object path = configDirEnum.getClass().getMethod("get").invoke(configDirEnum);
            if (path instanceof Path resolved) {
                return resolved;
            }
        } catch (Throwable ignored) {
            // Fallback when running outside FML (e.g. standalone unit tests)
        }
        return Path.of("config");
    }

    private static Set<String> discoverLoadingModIds() {
        try {
            Class<?> fmlLoader = Class.forName("net.minecraftforge.fml.loading.FMLLoader");
            Object modList = fmlLoader.getMethod("getLoadingModList").invoke(null);
            if (modList == null) return Set.of();
            Object mods = modList.getClass().getMethod("getMods").invoke(modList);
            if (!(mods instanceof Iterable<?> iterable)) return Set.of();
            Set<String> ids = new LinkedHashSet<>();
            for (Object modInfo : iterable) {
                Object modId = modInfo.getClass().getMethod("getModId").invoke(modInfo);
                if (modId instanceof String id && !id.isEmpty()) {
                    ids.add(id);
                }
            }
            return Collections.unmodifiableSet(ids);
        } catch (Throwable ignored) {
            return Set.of();
        }
    }

    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                                   IMixinInfo mixinInfo) { }
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName,
                                    IMixinInfo mixinInfo) { }
}
