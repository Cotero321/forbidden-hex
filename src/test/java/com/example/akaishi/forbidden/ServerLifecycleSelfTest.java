package com.example.akaishi.forbidden;

import com.example.akaishi.forbidden.altar.SourceAltarRules;
import com.example.akaishi.forbidden.armor.ArmorForgeAssembly;
import com.example.akaishi.forbidden.armor.ArmorForgePart;
import com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout;
import com.example.akaishi.forbidden.armor.ArmorMaterialStats;
import com.example.akaishi.forbidden.armor.ArmorPart;
import com.example.akaishi.forbidden.armor.ArmorStyle;
import com.example.akaishi.forbidden.armor.ForgePartTable;
import com.example.akaishi.forbidden.brewing.BrewingEffectType;
import com.example.akaishi.forbidden.brewing.BrewingFumes;
import com.example.akaishi.forbidden.brewing.BrewingModifier;
import com.example.akaishi.forbidden.brewing.BrewingModifiers;
import com.example.akaishi.forbidden.brewing.BrewingPlants;
import com.example.akaishi.forbidden.brewing.BrewingPotionData;
import com.example.akaishi.forbidden.engine.CommonModule.Phase;
import com.example.akaishi.forbidden.engine.CommonModule.StoppedHook;
import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.example.akaishi.forbidden.engine.EngineNetworkAoi;
import com.example.akaishi.forbidden.engine.EngineTableSync;
import com.example.akaishi.forbidden.engine.LevelTasks;
import com.example.akaishi.forbidden.engine.PerformanceRedlines;
import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import com.example.akaishi.forbidden.sound.composer.SoundBudgetPlanner;
import com.example.akaishi.forbidden.sound.composer.SoundCuePlan;
import com.example.akaishi.forbidden.sound.composer.SoundLayer;
import com.example.akaishi.forbidden.sound.composer.SoundPriority;
import com.example.akaishi.forbidden.sound.composer.SpatialAcoustics;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.magic.table.MagicDeliveryTable;
import com.example.akaishi.forbidden.magic.table.MagicEffectTable;
import com.example.akaishi.forbidden.magic.table.MagicIds;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.magic.table.MagicTableValidator;
import com.example.akaishi.forbidden.nether.ecology.RemnantRoutine;
import com.example.akaishi.forbidden.nether.ecology.RemnantTrades;
import com.example.akaishi.forbidden.sanity.SanityCogCurve;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinFood;
import com.example.akaishi.forbidden.state.ForbiddenServerLifecycle;
import com.example.akaishi.forbidden.wand.WandPartCatalog;
import com.example.akaishi.forbidden.wand.WandTableValidator;
import com.example.akaishi.forbidden.weapon.WeaponForgePart;
import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** Compare the actual plan, installed registry and method-scoped bytecode without running game callbacks. */
public final class ServerLifecycleSelfTest {
    private static final String BASE = "com/example/akaishi/forbidden/";
    private static final String MOD = BASE + "AkaishiForbiddenMod";
    private static final String BUS = BASE + "state/ForbiddenServerLifecycle";
    private static final String BOOTSTRAP = BASE + "engine/ModuleBootstrap";
    private static final String TASKS = BASE + "engine/LevelTasks";
    private static final String ENGINE_NET = BASE + "engine/EngineNetwork";
    private static final String ENGINE_DIAG = BASE + "engine/EngineDiagnostics";
    private static final String ARCH_NET = "dev/architectury/networking/NetworkManager";
    private static final String ARCH_C2S = "dev/architectury/networking/NetworkManager$Side.C2S";
    private static final String POST = "dev/architectury/event/events/common/TickEvent.SERVER_LEVEL_POST";

    private record Module(String id, Phase phase, String target) {}
    private record Root(String id, String owner, String target) {}

    private static final List<Module> MODULES = List.of(
            new Module("content.base", Phase.CONTENT, "AkaishiForbiddenMod#registerBaseContent"),
            new Module("ritual.content", Phase.CONTENT, "ritual/RitualContent#register"),
            new Module("content.block_entities", Phase.BLOCK_ENTITIES, "block/entity/AkaishiForbiddenBlockEntities#register"),
            new Module("common.setup", Phase.SETUP, "AkaishiForbiddenMod#registerSetup"),
            new Module("action.network", Phase.ACTIONS, "action/net/ActionNetwork#register"),
            new Module("action.builtins", Phase.ACTIONS, "action/core/ActionBuiltins#register"),
            new Module("boss.prelude", Phase.SYNC, "boss/agaitolos/arena/AgaitolosPreludeSync#register"),
            new Module("codex.sync", Phase.SYNC, "forge/CodexReadingSync#register"),
            new Module("codex.projection", Phase.SYNC, "AkaishiForbiddenMod#registerProjection"),
            new Module("common.runtime", Phase.RUNTIME, "AkaishiForbiddenMod#registerRuntime"),
            new Module("server.lifecycle", Phase.LIFECYCLE, "state/ForbiddenServerLifecycle#installBuiltinHooks"),
            new Module("content.sounds", Phase.SOUNDS, "sound/AkaishiForbiddenSounds#touch")
    );

    private static final List<Root> ROOTS = List.of(
            new Root("action.network", "action.network", "action/net/ActionNetwork#clearAllServerPlayers"),
            new Root("altar.source_energy", "content.base", "altar/SourceEnergyNetwork#clear"),
            new Root("armor.runtime", "content.base", "armor/ArmorTraitRuntime#clearAllServerState"),
            new Root("boss.intro_machine", "common.setup", "boss/agaitolos/AgaitolosIntroMachine#clearServerState"),
            new Root("boss.save_protection", "common.setup", "boss/agaitolos/AgaitolosSaveProtection#clearServerState"),
            new Root("brewing.scorch_trails", "common.setup", "brewing/BrewingScorchTrails#clear"),
            new Root("codex.sync", "codex.sync", "forge/CodexReadingSync#clearAllServerState"),
            new Root("ember.runtime", "content.base", "ember/EmberFluids#clearAllServerState"),
            new Root("ember.compute", "content.base", "nether/worldgen/compute/EmberComputeService#clearAllServerState"),
            new Root("familiar.runtime", "content.base", "familiar/FamiliarFieldSkills#clearAllServerState"),
            new Root("life_altar.drain_warn", "content.base", "life/altar/AkaishiAltarDrain#clearServerState"),
            new Root("magic.ancient", "common.runtime", "magic/ancient/AncientCastRuntime#clearAllServerState"),
            new Root("magic.cast", "common.runtime", "magic/cast/MagicCastManager#clearAllServerState"),
            new Root("magic.scheduler", "common.runtime", "magic/exec/MagicScheduler#clear"),
            new Root("magic.links", "common.runtime", "magic/link/MagicLinks#clear"),
            new Root("magic.projectiles", "common.runtime", "magic/projectile/SpellProjectiles#clear"),
            new Root("magic.rework", "common.runtime", "magic/rework/ReworkServerSessions#clearAllServerState"),
            new Root("nether.ecology_food", "content.base", "nether/ecology/CinderFeatherCrowFood#clearServerState"),
            new Root("nether.palace_music", "common.runtime", "nether/PalaceMusicSync#clearServerState"),
            new Root("ritual.runtime", "ritual.content", "ritual/RitualRuntime#clearAllServerState"),
            new Root("sanity.settlement", "common.runtime", "sanity/SanityEnvironmentSettlement#clearAllServerState"),
            new Root("wand.runtime", "common.setup", "wand/WandComboTracker#clearAllServerState"),
            new Root("weapon.combat", "action.builtins", "forge/weapon/ForgedWeaponCombat#clearAllServerState"),
            new Root("projection.data", "codex.projection", "state/ForbiddenServerLifecycle#clearServerProjections"),
            new Root("engine.diagnostics", "common.runtime", "engine/EngineDiagnostics#clearServerState"),
            new Root("engine.tables", "common.runtime", "engine/EngineTableSync#clearServerState")
    );

    // Reference order before consolidation. Keep the two sync points in the same sequence as gameplay.
    private static final List<String> LEVEL_CALLBACKS = List.of(
            "nether/survival/UpperWeather#tick", "wand/WandSettlement#serverTick",
            "sanity/SanityEnvironmentSettlement#serverTick", "sanity/SanityPenaltySettlement#serverTick",
            "sanity/SanityPhantomDive#serverTick", "sanity/content/SanityFoodSettlement#serverTick",
            "sanity/SanityNaturalRegen#serverTick", "sanity/SanitySleepDeprivation#serverTick",
            "unnameable/Unnameable#serverTick", "sanity/SanitySyncS2C#serverTick",
            "magic/MagicPoolRegen#serverTick", "magic/MagicHeatSettlement#serverTick",
            "magic/cast/MagicCastManager#serverTick", "magic/exec/MagicScheduler#serverTick",
            "magic/projectile/SpellProjectiles#serverTick", "magic/link/MagicLinks#serverTick",
            "magic/MagicSyncS2C#serverTick", "boss/agaitolos/arena/ThroneHallArena#serverTick",
            "nether/PalaceMusicSync#serverTick"
    );

    private static final Map<String, List<String>> EXPECTED_SUBSYSTEM_DELEGATES = buildSubsystemDelegates();

    private ServerLifecycleSelfTest() {
    }

    private static Map<String, List<String>> buildSubsystemDelegates() {
        Map<String, List<String>> map = new LinkedHashMap<>();
        map.put("com/example/akaishi/forbidden/magic/rework/ReworkServerSessions", List.of(
                "com/example/akaishi/forbidden/magic/rework/ReworkAttachedFields#clearServerState",
                "com/example/akaishi/forbidden/magic/rework/ReworkChannels#clearServerState",
                "com/example/akaishi/forbidden/magic/rework/ReworkControl#clearServerState",
                "com/example/akaishi/forbidden/magic/rework/ReworkGuardLink#clearServerState",
                "com/example/akaishi/forbidden/magic/rework/ReworkMarks#clearServerState",
                "com/example/akaishi/forbidden/magic/rework/ReworkPlacedScreens#clearServerState",
                "com/example/akaishi/forbidden/magic/rework/ReworkPlacements#clearServerState",
                "com/example/akaishi/forbidden/magic/rework/ReworkProjectiles#clearServerState",
                "com/example/akaishi/forbidden/magic/rework/ReworkTriggers#clearServerState",
                "com/example/akaishi/forbidden/magic/rework/ReworkWandCasting#clearServerState",
                "com/example/akaishi/forbidden/magic/rework/ReworkWardZones#clearServerState"
        ));
        map.put("com/example/akaishi/forbidden/magic/ancient/AncientCastRuntime", List.of(
                "com/example/akaishi/forbidden/magic/ancient/AncientBladeWave#clearServerState",
                "com/example/akaishi/forbidden/magic/ancient/AncientChannels#clearServerState",
                "com/example/akaishi/forbidden/magic/ancient/AncientFields#clearServerState",
                "com/example/akaishi/forbidden/magic/ancient/AncientMinions#clearServerState",
                "com/example/akaishi/forbidden/magic/ancient/AncientScreens#clearServerState",
                "com/example/akaishi/forbidden/magic/ancient/AncientStanceBlade#clearServerState",
                "com/example/akaishi/forbidden/magic/ancient/AncientStatuses#clearServerState",
                "com/example/akaishi/forbidden/magic/ancient/AncientTerrain#clearServerState",
                "com/example/akaishi/forbidden/magic/ancient/AncientTreasure#clearServerState"
        ));
        map.put("com/example/akaishi/forbidden/sanity/SanityEnvironmentSettlement", List.of(
                "com/example/akaishi/forbidden/sanity/SanityNaturalRegen#clearServerState",
                "com/example/akaishi/forbidden/sanity/SanityPhantomDive#clearServerState",
                "com/example/akaishi/forbidden/sanity/SanitySleepDeprivation#clearServerState",
                "com/example/akaishi/forbidden/sanity/content/SanityFoodSettlement#clearServerState"
        ));
        map.put("com/example/akaishi/forbidden/familiar/FamiliarFieldSkills", List.of(
                "com/example/akaishi/forbidden/familiar/FamiliarFieldScout#clearServerState",
                "com/example/akaishi/forbidden/familiar/FamiliarBookOrders#clearServerState",
                "com/example/akaishi/forbidden/familiar/FamiliarBookProtection#clearServerState"
        ));
        map.put("com/example/akaishi/forbidden/ritual/RitualRuntime", List.of(
                "com/example/akaishi/forbidden/ritual/data/RitualRegistry#clear",
                "com/example/akaishi/forbidden/ritual/RitualStructureTracker#clear",
                "com/example/akaishi/forbidden/ritual/ChimeraRitualOutcome#clearServerState",
                "com/example/akaishi/forbidden/ritual/InfernalRitualFields#clearServerState",
                "com/example/akaishi/forbidden/ritual/InfernalRitualMeteor#clearServerState"
        ));
        map.put("com/example/akaishi/forbidden/armor/ArmorTraitRuntime", List.of(
                "com/example/akaishi/forbidden/armor/ArmorAttributeEvents#clearServerState",
                "com/example/akaishi/forbidden/armor/WeightedArmorPiece#clearCache"
        ));
        map.put("com/example/akaishi/forbidden/ember/EmberFluids", List.of(
                "com/example/akaishi/forbidden/ember/GateNetwork#clearServerState"
        ));
        map.put("com/example/akaishi/forbidden/nether/worldgen/compute/EmberComputeService", List.of(
                "com/example/akaishi/forbidden/nether/worldgen/compute/EmberBatchCoordinator#clearAllServerState",
                "com/example/akaishi/forbidden/nether/worldgen/compute/EmberChunkPrefetcher#clearAll",
                "com/example/akaishi/forbidden/nether/worldgen/compute/EmberPrecomputedChunkCache#clearAll",
                "com/example/akaishi/forbidden/nether/worldgen/compute/EmberColumnClimateCache#clearAll",
                "com/example/akaishi/forbidden/nether/worldgen/compute/EmberNoiseExtractor#clearAll",
                "com/example/akaishi/forbidden/nether/worldgen/NetherWorldgen#clearEmberSiteCaches"
        ));
        map.put("com/example/akaishi/forbidden/nether/worldgen/NetherWorldgen", List.of(
                "com/example/akaishi/forbidden/nether/worldgen/EmberBasins#clearSiteCache",
                "com/example/akaishi/forbidden/nether/worldgen/EmberLandmarks#clearSiteCache",
                "com/example/akaishi/forbidden/nether/worldgen/EmberSettlement#clearSiteCache"
        ));
        map.put("com/example/akaishi/forbidden/forge/CodexReadingSync", List.of(
                "com/example/akaishi/forbidden/forge/CodexIdentitySync#clearServerState",
                "com/example/akaishi/forbidden/forge/CodexResearchSync#clearServerState",
                "com/example/akaishi/forbidden/forge/ritual/RitualDiagramSync#clearServerState"
        ));
        map.put("com/example/akaishi/forbidden/forge/weapon/ForgedWeaponCombat", List.of(
                "com/example/akaishi/forbidden/forge/weapon/WeaponApproach#clearServerState"
        ));
        map.put("com/example/akaishi/forbidden/magic/cast/MagicCastManager", List.of(
                "com/example/akaishi/forbidden/magic/cast/MagicPayment#clearServerState"
        ));
        map.put("com/example/akaishi/forbidden/wand/WandComboTracker", List.of(
                "com/example/akaishi/forbidden/wand/WandSelectionService#clearAll",
                "com/example/akaishi/forbidden/wand/WandSessionLinks#clearServerState"
        ));
        map.put(BASE + "engine/EngineDiagnostics", List.of(TASKS + "#clearTimings"));
        return Map.copyOf(map);
    }

    public static void main(String[] args) throws IOException {
        Path classesRoot = args.length > 0
                ? Path.of(args[0])
                : Path.of("build", "classes", "java", "main");
        if (!Files.isDirectory(classesRoot)) {
            throw new IllegalStateException("Compiled classes directory not found: " + classesRoot.toAbsolutePath());
        }

        verifyRegistryBehavior();
        verifyDiagnosticsBehavior();
        verifyAcousticsAoiAndRedlines(classesRoot);
        verifyEngineTables(classesRoot);
        verifyBytecodeWiring(classesRoot);
        int auditedNetClasses = verifyNetworkFacadeCoverage(classesRoot);
        int delegates = EXPECTED_SUBSYSTEM_DELEGATES.values().stream().mapToInt(List::size).sum();
        System.out.println("ServerLifecycleSelfTest: registry behavior + diagnostics + acoustics/AOI/redlines + 19 engine tables + " + MODULES.size() + " modules, "
                + LEVEL_CALLBACKS.size() + " level tasks, " + ROOTS.size() + " root hooks, "
                + delegates + " delegate calls in " + EXPECTED_SUBSYSTEM_DELEGATES.size() + " groups, "
                + auditedNetClasses + " EngineNetwork callers passed");
    }

    private static void verifyRegistryBehavior() {
        List<String> events = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        var registry = new ForbiddenServerLifecycle.Registry<String>((id, err) -> {
            errors.add(id + ":" + err.getMessage());
            if (id.equals("cache_b")) throw new IllegalStateException("error handler failed");
        });

        registry.onStopping("alpha", "owner", server -> events.add("stopping:alpha:" + server));
        registry.onStopping("beta", "owner", server -> {
            events.add("stopping:beta:boom");
            throw new IllegalStateException("boom");
        });
        registry.onStopping("gamma", "owner", server -> events.add("stopping:gamma:" + server));
        rejectConflict("alpha", () -> registry.onStopping("alpha", "owner", ignored -> {}));
        registry.replaceStopping("alpha", "owner", server -> events.add("stopping:alpha_v2:" + server));

        registry.onStopped("cache_a", "owner", () -> events.add("stopped:a"));
        registry.onStopped("cache_b", "owner", () -> {
            events.add("stopped:b:fail");
            throw new RuntimeException("bad_cache");
        });
        registry.onStopped("cache_c", "owner", () -> events.add("stopped:c"));
        rejectConflict("cache_a", () -> registry.onStopped("cache_a", "other", () -> {}), "owner", "other");
        rejectConflict("cache_a", () -> registry.replaceStopped("cache_a", "other", () -> {}), "owner", "other");
        rejectConflict("alpha", () -> registry.replaceStopped("alpha", "owner", () -> {}));
        registry.replaceStopped("cache_a", "owner", () -> events.add("stopped:a_v2"));

        check(registry.stoppingIds().equals(List.of("alpha", "beta", "gamma")), "stopping id order");
        check(registry.stoppedIds().equals(List.of("cache_a", "cache_b", "cache_c")), "stopped id order");

        int stoppingFailures = registry.runStopping("srv1");
        int stoppedFailures = registry.runStopped();

        check(stoppingFailures == 1, "expected 1 stopping failure");
        check(stoppedFailures == 1, "expected 1 stopped failure");
        check(events.equals(List.of(
                "stopping:alpha_v2:srv1",
                "stopping:beta:boom",
                "stopping:gamma:srv1",
                "stopped:a_v2",
                "stopped:b:fail",
                "stopped:c"
        )), "unexpected lifecycle execution trace: " + events);
        check(errors.equals(List.of("beta:boom", "cache_b:bad_cache")), "unexpected errors: " + errors);

        boolean rejectedBlank = false;
        try {
            registry.onStopped("   ", "owner", () -> { });
        } catch (IllegalArgumentException expected) {
            rejectedBlank = true;
        }
        check(rejectedBlank, "blank hook id must be rejected");
    }

    private static void verifyDiagnosticsBehavior() {
        EngineDiagnostics.clearServerState();
        ResourceLocation chA = new ResourceLocation("forbidden_hex", "self_test_alpha");
        ResourceLocation chB = new ResourceLocation("forbidden_hex", "self_test_beta");
        EngineDiagnostics.sent(chA, 40);
        EngineDiagnostics.sent(chA, 25, 3);
        EngineDiagnostics.receivedC2S(chA, 16);
        EngineDiagnostics.rejectedC2S(chA, "invalid");
        EngineDiagnostics.sentToServer(chA, 16);
        EngineDiagnostics.sent(chB, 200);
        EngineDiagnostics.sent(chB, -5);
        EngineDiagnostics.sent(chB, 10, 0);
        EngineDiagnostics.aoiCulled(chA, 7);
        EngineDiagnostics.aoiThrottled(chA, 3);
        EngineDiagnostics.failure("self_test", "check", "chA", "synthetic");

        var snap = EngineDiagnostics.snapshot();
        check(snap.totalFailures() == 1, "expected 1 recorded failure, got " + snap.totalFailures());
        check(snap.aoiCulled() == 7 && snap.aoiThrottled() == 3,
                "expected aoiCulled=7, aoiThrottled=3, got " + snap.aoiCulled() + "/" + snap.aoiThrottled());
        check(snap.channels().size() == 2, "expected 2 channels, got " + snap.channels());
        // Sorted descending by serverBytes (chB=200 > chA=40+75+16=131)
        check(snap.channels().get(0).channel().equals(chB), "expected chB first, got " + snap.channels());
        var statsA = snap.channels().get(1);
        check(statsA.channel().equals(chA), "expected chA second");
        check(statsA.s2cPackets() == 4 && statsA.s2cBytes() == 115, "unexpected s2c stats: " + statsA);
        check(statsA.c2sPackets() == 1 && statsA.c2sBytes() == 16 && statsA.c2sRejected() == 1,
                "unexpected c2s stats: " + statsA);
        check(statsA.clientC2sPackets() == 1 && statsA.clientC2sBytes() == 16,
                "unexpected client_out stats: " + statsA);

        EngineDiagnostics.resetMetrics();
        var afterReset = EngineDiagnostics.snapshot();
        check(afterReset.totalFailures() == 0 && afterReset.channels().isEmpty()
                        && afterReset.aoiCulled() == 0 && afterReset.aoiThrottled() == 0,
                "resetMetrics must clear traffic, AOI, and failure counts: " + afterReset);
        EngineDiagnostics.clearServerState();
    }

    private static void verifyAcousticsAoiAndRedlines(Path classesRoot) throws IOException {
        // 1) SpatialAcoustics 5-environment classification & SoundBudgetPlanner non-recursive echo tail
        var open = SpatialAcoustics.classify(false, 0.05f, 0.0f, SpatialAcoustics.MAX_CEILING_PROBE, 80.0);
        var hall = SpatialAcoustics.classify(false, 0.65f, 0.85f, 14, 116.0);
        var cavern = SpatialAcoustics.classify(false, 0.80f, 0.30f, 5, 40.0);
        var high = SpatialAcoustics.classify(false, 0.0f, 0.0f, SpatialAcoustics.MAX_CEILING_PROBE, 172.0);
        var water = SpatialAcoustics.classify(true, 1.0f, 0.0f, 0, 50.0);
        check(open.environment() == SpatialAcoustics.Environment.OPEN_SKY && !open.hasReflection(), "OPEN_SKY mismatch");
        check(hall.environment() == SpatialAcoustics.Environment.STONE_HALL && hall.hasReflection()
                && hall.echoDelayTicks() == 3 && hall.echoGain() > 0.2f, "STONE_HALL mismatch: " + hall);
        check(cavern.environment() == SpatialAcoustics.Environment.DEEP_CAVERN && cavern.hasReflection()
                && cavern.echoDelayTicks() == 2, "DEEP_CAVERN mismatch: " + cavern);
        check(high.environment() == SpatialAcoustics.Environment.HIGH_ALTITUDE && high.pitchShift() > 1.0f
                && !high.hasReflection(), "HIGH_ALTITUDE mismatch: " + high);
        check(water.environment() == SpatialAcoustics.Environment.UNDERWATER && water.volumeGain() < 0.85f
                && water.pitchShift() < 0.9f && !water.hasReflection(), "UNDERWATER mismatch: " + water);
        // Loop sound real-time spatial acoustics shaping & smooth interpolation
        check(SpatialAcoustics.loopVolumeGain(water) < 0.75f && SpatialAcoustics.loopPitchShift(water) < 0.85f,
                "Underwater loop sound must attenuate and lower pitch");
        check(SpatialAcoustics.loopVolumeGain(hall) > 1.04f && SpatialAcoustics.loopVolumeGain(cavern) > 1.01f
                && SpatialAcoustics.loopPitchShift(high) > 1.02f && SpatialAcoustics.loopVolumeGain(open) == 1.0f,
                "Loop acoustics gains/pitch across 5 environments mismatch");
        float smoothed = 1.0f;
        for (int step = 0; step < 30; step++) {
            smoothed = SpatialAcoustics.smoothStep(smoothed, SpatialAcoustics.loopVolumeGain(water),
                    SpatialAcoustics.LOOP_SMOOTH_ALPHA);
        }
        check(Math.abs(smoothed - SpatialAcoustics.loopVolumeGain(water)) < 1e-3f,
                "SpatialAcoustics.smoothStep did not converge smoothly: " + smoothed);

        var planner = new SoundBudgetPlanner<SoundLayer>(10);
        planner.setAcousticProfile(hall);
        List<SoundLayer> launched = new ArrayList<>();
        var pos = new net.minecraft.world.phys.Vec3(0.0, 116.0, 0.0);
        var layer = SoundLayer.simple("spell.cast.release", pos, 0.8f, 1.0f, SoundPriority.IMPORTANT);
        planner.submit(SoundCuePlan.of(layer), 100L, pos, 32, 0, (l, t) -> { launched.add(l); return l; }, h -> {});
        check(launched.size() == 1 && planner.totalAcousticTails() == 1 && planner.pendingLayerCount() == 1,
                "STONE_HALL IMPORTANT sound must schedule exactly 1 acoustic reflection tail");
        check(Math.abs(launched.get(0).volume() - 0.8f * hall.volumeGain()) < 1e-4f,
                "Direct voice volume must reflect acoustic volumeGain");
        for (long t = 101L; t <= 110L; t++) {
            planner.tick(t, pos, 32, 0, (l, now) -> { launched.add(l); return l; }, h -> {});
        }
        check(launched.size() == 2 && planner.totalAcousticTails() == 1 && planner.pendingLayerCount() == 0,
                "Acoustic reflection tail must fire once without recursive echo storm, got " + launched.size());
        check(launched.get(1).volume() < launched.get(0).volume() * 0.4f,
                "Reflection tail must be quieter than dry direct sound");

        // UI sound must never spawn spatial reflection tails
        var uiLayer = SoundLayer.ui(new ResourceLocation("forbidden_hex", "ui.codex.flip"))
                .priority(SoundPriority.CRITICAL).build();
        planner.submit(SoundCuePlan.of(uiLayer), 120L, pos, 32, 0, (l, t) -> { launched.add(l); return l; }, h -> {});
        check(planner.totalAcousticTails() == 1 && planner.pendingLayerCount() == 0,
                "Relative UI sound must bypass spatial acoustics echo");

        // 2) EngineNetworkAoi point/segment geometry & per-player/channel RateLimiter
        var v0 = new net.minecraft.world.phys.Vec3(0.0, 64.0, 0.0);
        var vNear = new net.minecraft.world.phys.Vec3(30.0, 64.0, 40.0); // dist=50
        var vFar = new net.minecraft.world.phys.Vec3(60.0, 64.0, 80.0);  // dist=100
        check(EngineNetworkAoi.isWithinRange(vNear, v0, 50.0) && !EngineNetworkAoi.isWithinRange(vFar, v0, 96.0),
                "Point AOI range check mismatch");
        check(!EngineNetworkAoi.isWithinRange(v0, v0, Double.NaN) && !EngineNetworkAoi.isWithinRange(v0, v0, -5.0),
                "Point AOI must reject NaN/non-positive radius");
        // Beam from (-120,64,0) to (+120,64,0): both endpoints > 96 from (0,64,10), but midpoint is 10 blocks away
        var segA = new net.minecraft.world.phys.Vec3(-120.0, 64.0, 0.0);
        var segB = new net.minecraft.world.phys.Vec3(120.0, 64.0, 0.0);
        check(EngineNetworkAoi.isWithinSegmentRange(new net.minecraft.world.phys.Vec3(0.0, 64.0, 10.0), segA, segB, 32.0),
                "Segment AOI must admit viewer near beam midpoint even when endpoints are far");
        check(!EngineNetworkAoi.isWithinSegmentRange(new net.minecraft.world.phys.Vec3(0.0, 64.0, 50.0), segA, segB, 32.0),
                "Segment AOI must cull viewer beyond maxRadius from beam");

        var limiter = new EngineNetworkAoi.RateLimiter();
        java.util.UUID p1 = java.util.UUID.randomUUID();
        java.util.UUID p2 = java.util.UUID.randomUUID();
        ResourceLocation ch = new ResourceLocation("forbidden_hex", "aoi_probe");
        check(limiter.tryAcquire(p1, ch, 500L, 2) && limiter.tryAcquire(p1, ch, 500L, 2),
                "RateLimiter must allow up to maxPerTick");
        check(!limiter.tryAcquire(p1, ch, 500L, 2), "RateLimiter must reject packet exceeding maxPerTick");
        check(limiter.tryAcquire(p2, ch, 500L, 2), "RateLimiter must isolate distinct players");
        check(limiter.tryAcquire(p1, ch, 501L, 2), "RateLimiter must reset on next game tick");

        // 3) PerformanceRedlines server & client PASS / WARN / BREACH contracts
        var okServer = PerformanceRedlines.auditServer(
                List.of(new LevelTasks.Timing("magic.scheduler", 100L, 30_000_000L, 1_200_000L)),
                new EngineDiagnostics.Snapshot(0L, List.of(
                        new EngineDiagnostics.ChannelStats(ch, 50L, 4_000L, 0L, 0L, 0L, 0L, 0L)), 12L, 0L));
        check(okServer.status() == PerformanceRedlines.Status.PASS && okServer.findings().isEmpty(),
                "Healthy server snapshot must PASS: " + okServer);

        var breachServer = PerformanceRedlines.auditServer(
                List.of(new LevelTasks.Timing("heavy.task", 10L, 40_000_000L, 20_000_000L)),
                new EngineDiagnostics.Snapshot(2L, List.of(
                        new EngineDiagnostics.ChannelStats(ch, 2L, 40_000L, 0L, 0L, 0L, 0L, 0L)), 0L, 5L));
        check(breachServer.status() == PerformanceRedlines.Status.BREACH && breachServer.findings().size() >= 3,
                "Over-budget server snapshot must BREACH: " + breachServer);

        var okClient = PerformanceRedlines.auditClient(60L, 14_000_000L, 1.2, 2.5, 0, 0);
        check(okClient.status() == PerformanceRedlines.Status.PASS && okClient.findings().isEmpty(),
                "Healthy client snapshot must PASS: " + okClient);

        var warnClient = PerformanceRedlines.auditClient(60L, 20_000_000L, 3.0, 2.5, 0, 1);
        check(warnClient.status() == PerformanceRedlines.Status.WARN && warnClient.findings().size() == 3,
                "Elevated client snapshot must WARN: " + warnClient);

        var breachClient = PerformanceRedlines.auditClient(60L, 30_000_000L, 4.5, 2.5, 1, 0);
        check(breachClient.status() == PerformanceRedlines.Status.BREACH && breachClient.findings().size() >= 3,
                "Over-redline client snapshot must BREACH: " + breachClient);

        // Real GL33 World GPU timing PASS / WARN / BREACH contracts
        var okGpu = PerformanceRedlines.auditClient(60L, 14_000_000L, 1.0, 2.5, 30L, 1_800_000L, 3_500_000L, 0, 0);
        check(okGpu.status() == PerformanceRedlines.Status.PASS && okGpu.findings().isEmpty()
                && okGpu.headline().contains("gpuP95=1.80ms"), "Healthy GPU snapshot must PASS: " + okGpu);
        var warnGpu = PerformanceRedlines.auditClient(60L, 14_000_000L, 1.0, 2.5, 30L, 3_000_000L, 6_000_000L, 0, 0);
        check(warnGpu.status() == PerformanceRedlines.Status.WARN && warnGpu.findings().size() == 2,
                "Elevated GPU p95/peak snapshot must WARN: " + warnGpu);
        var breachGpu = PerformanceRedlines.auditClient(60L, 14_000_000L, 1.0, 2.5, 30L, 4_200_000L, 9_500_000L, 0, 0);
        check(breachGpu.status() == PerformanceRedlines.Status.BREACH && breachGpu.findings().size() == 2,
                "Over-redline GPU p95/peak snapshot must BREACH: " + breachGpu);

        // 4) ASM wiring verification for AOI & PerformanceRedlines integration
        var netCalls = scanMethodCalls(classesRoot, ENGINE_NET);
        Set<String> allNetCalls = new LinkedHashSet<>();
        netCalls.values().forEach(allNetCalls::addAll);
        check(allNetCalls.contains(ENGINE_DIAG + "#aoiCulled") && allNetCalls.contains(ENGINE_DIAG + "#aoiThrottled"),
                "EngineNetwork AOI helpers must report aoiCulled & aoiThrottled to EngineDiagnostics");
        var soundRouterCalls = scanMethodCalls(classesRoot, BASE + "sound/composer/ModSoundRouter");
        Set<String> soundAll = new LinkedHashSet<>();
        soundRouterCalls.values().forEach(soundAll::addAll);
        check(soundAll.contains(ENGINE_DIAG + "#aoiCulled"),
                "ModSoundRouter.broadcast must report AOI culled recipients");
        var ancientFxCalls = scanMethodCalls(classesRoot, BASE + "magic/ancient/AncientSpellFx");
        Set<String> ancientAll = new LinkedHashSet<>();
        ancientFxCalls.values().forEach(ancientAll::addAll);
        check(ancientAll.contains(ENGINE_DIAG + "#aoiCulled"),
                "AncientSpellFx.send must report AOI culled recipients");
        var reworkFxCalls = scanMethodCalls(classesRoot, BASE + "magic/rework/ReworkCastFx");
        Set<String> reworkAll = new LinkedHashSet<>();
        reworkFxCalls.values().forEach(reworkAll::addAll);
        var reworkStreamCalls = scanMethodCalls(classesRoot, BASE + "magic/rework/ReworkCastFx$Stream");
        reworkStreamCalls.values().forEach(reworkAll::addAll);
        check(reworkAll.contains(ENGINE_DIAG + "#aoiCulled")
                        && reworkAll.contains(BASE + "engine/EngineNetworkAoi#isWithinRange")
                        && reworkAll.contains(BASE + "engine/EngineNetworkAoi#isWithinSegmentRange"),
                "ReworkCastFx must route distance filtering via EngineNetworkAoi and report aoiCulled");
        var actionNetCalls = scanMethodCalls(classesRoot, BASE + "action/net/ActionNetwork");
        Set<String> actionNetAll = new LinkedHashSet<>();
        actionNetCalls.values().forEach(actionNetAll::addAll);
        check(actionNetAll.contains(ENGINE_DIAG + "#aoiCulled")
                        && actionNetAll.contains(BASE + "engine/EngineNetworkAoi#isWithinRange"),
                "ActionNetwork.broadcast must route tracking range via EngineNetworkAoi and report aoiCulled");
        var diagCalls = scanMethodCalls(classesRoot, ENGINE_DIAG);
        Set<String> diagAll = new LinkedHashSet<>();
        diagCalls.values().forEach(diagAll::addAll);
        check(diagAll.contains(BASE + "engine/PerformanceRedlines#auditServer"),
                "EngineDiagnostics must wire /fh_engine perf to PerformanceRedlines.auditServer");
        var clientDiagCalls = scanMethodCalls(classesRoot, BASE + "engine/client/ClientDiagnostics");
        Set<String> clientDiagAll = new LinkedHashSet<>();
        clientDiagCalls.values().forEach(clientDiagAll::addAll);
        check(clientDiagAll.contains(BASE + "visual/api/client/ClientVisualBudget#worldCostSnapshot")
                        && clientDiagAll.contains(BASE + "engine/PerformanceRedlines#auditClient"),
                "ClientDiagnostics must wire WorldFrameCost GPU snapshot to /fh_client perf redlines");
        for (String loopClass : List.of(
                BASE + "forge/magic/sound/WordSpellLoopSound",
                BASE + "forge/magic/sound/AncientSpellLoopSound")) {
            var loopCalls = scanMethodCalls(classesRoot, loopClass);
            Set<String> loopAll = new LinkedHashSet<>();
            loopCalls.values().forEach(loopAll::addAll);
            check(loopAll.contains(BASE + "forge/magic/sound/SpellSoundHandler#acousticProfile")
                            && loopAll.contains(BASE + "sound/composer/SpatialAcoustics#smoothStep"),
                    loopClass + " must wire SpatialAcoustics real-time loop shaping");
        }
    }

    private static void verifyEngineTables(Path classesRoot) throws IOException {
        // Legacy StartupTable location must be completely deleted
        check(!Files.exists(classesRoot.resolve(BASE + "magic/table/StartupTable.class")),
                "Legacy magic/table/StartupTable.class still exists");
        check(Files.isRegularFile(classesRoot.resolve(BASE + "engine/StartupTable.class")),
                "Missing engine/StartupTable.class");

        // All 19 bundled engine declaration tables must be packaged on classpath
        for (String table : List.of("magic_deliveries.json", "magic_inks.json", "magic_effects.json",
                "armor_materials.json", "armor_assemblies.json", "weapon_assemblies.json",
                "ritual_diagram_bindings.json", "ancient_spells.json", "brewing_effects.json",
                "familiar_skills.json", "wand_parts.json", "rework_words.json", "source_altar_rules.json",
                "brewing_modifiers.json", "brewing_fumes.json", "sanity_food.json", "sanity_cog_curve.json",
                "remnant_trades.json", "forge_parts.json")) {
            check(StartupTable.class.getResource("/data/forbidden_hex/engine/" + table) != null,
                    "Missing engine table resource: " + table);
        }

        // Full magic static table cross-validation (triggers Delivery, Effect, Ink JSON loading)
        List<String> magicViolations = MagicTableValidator.inspect();
        check(magicViolations.isEmpty(), "MagicTableValidator violations: " + magicViolations);
        check(MagicDeliveryTable.size() == 7, "expected 7 deliveries");
        check(MagicEffectTable.size() == 20, "expected 20 effects");
        check(MagicInkTable.size() == 11, "expected 11 inks");
        check(MagicInkTable.order().equals(List.of(
                MagicIds.Ink.CHI, MagicIds.Ink.RANG, MagicIds.Ink.JU,
                MagicIds.Ink.MAN, MagicIds.Ink.SHI,
                MagicIds.Ink.XU, MagicIds.Ink.HUN,
                MagicIds.Ink.YUAN,
                MagicIds.Ink.YAO, MagicIds.Ink.AN,
                MagicIds.Ink.XING)), "unexpected ink tier order: " + MagicInkTable.order());
        check(MagicInkTable.get(MagicIds.Ink.CHI).rgb() == 0xFF6A2A, "unexpected chi ink color");
        check(MagicEffectTable.get(MagicIds.Effect.DAMAGE).baseP() == 6.0f, "unexpected damage baseP");
        check(MagicEffectTable.get(MagicIds.Effect.FIELD).radius() == 4.0f, "unexpected field radius");

        // Armor material budget table exact parity checks (normal + activated + non-metal 1.25x scaling)
        check(ArmorMaterialStats.materialCount() == 24, "expected 24 armor materials, got " + ArmorMaterialStats.materialCount());
        check(ArmorMaterialStats.metalCount() == 17, "expected 17 armor metals, got " + ArmorMaterialStats.metalCount());
        var starfallenNormal = ArmorMaterialStats.forId("starfallen_iron", false);
        var starfallenActive = ArmorMaterialStats.forId("starfallen_iron", true);
        check(starfallenNormal.armor() == 3.0 && starfallenNormal.toughness() == 1.0, "starfallen_iron normal mismatch");
        check(starfallenActive.armor() == 3.6 && starfallenActive.toughness() == 1.0, "starfallen_iron active mismatch");
        var shadowActive = ArmorMaterialStats.forId("forbidden_hex:shadow_iron", true);
        check(Math.abs(shadowActive.manaCapacityPoints() - 2.4666666667) < 1e-9, "shadow_iron active mana mismatch");
        var threadActive = ArmorMaterialStats.forId("windwhisper_thread", true);
        check(threadActive.durabilityPct() == 2.5 && threadActive.movementPoints() == 2.5, "non-metal 1.25x scaling mismatch");
        var voidActive = ArmorMaterialStats.forId("void_obsidian", true);
        check(voidActive.armor() == 0.0 && voidActive.magicResistancePp() == 0.0, "void_obsidian must stay zero");

        // Armor forge assembly table exact parity checks (12 assemblies, 46 requirements, exact NBT slot order)
        var armorSpecs = ArmorForgeAssembly.loadSpecs();
        check(armorSpecs.size() == 12, "expected 12 armor assemblies, got " + armorSpecs.size());
        Map<String, ArmorForgeAssembly.Spec> armorById = new LinkedHashMap<>();
        int totalArmorReqs = 0;
        Set<String> usedArmorParts = new LinkedHashSet<>();
        for (var spec : armorSpecs) {
            armorById.put(spec.id(), spec);
            var reqs = spec.requirements();
            check(reqs.size() >= 3 && reqs.size() <= 5, "unexpected req count for " + spec.id());
            totalArmorReqs += reqs.size();
            for (var req : reqs) usedArmorParts.add(req.partId());
        }
        check(totalArmorReqs == 46, "expected 46 total armor requirements, got " + totalArmorReqs);
        check(usedArmorParts.size() == 22,
                "every one of the 22 ArmorForgePart ids must be used in armor_assemblies.json, used=" + usedArmorParts.size());
        // Heavy chest preserves 5-slot order: MAIN -> MAIN_TWO(back_plate) -> SECONDARY -> LINING -> THREAD
        var chestSpec = armorById.get("chest");
        check(chestSpec != null && chestSpec.style() == ArmorStyle.HEAVY
                && chestSpec.equipment() == ArmorPart.CHEST, "CHEST style/equipment mismatch");
        check(chestSpec.requirements().stream().map(ArmorForgeAssembly.SlotSpec::slot).toList().equals(
                List.of(ArmorForgeSlotLayout.ASSEMBLY_MAIN, ArmorForgeSlotLayout.ASSEMBLY_MAIN_TWO,
                        ArmorForgeSlotLayout.ASSEMBLY_SECONDARY, ArmorForgeSlotLayout.ASSEMBLY_LINING,
                        ArmorForgeSlotLayout.ASSEMBLY_THREAD)), "CHEST slot order mismatch");
        // Light legs MUST preserve exact legacy NBT order: MAIN -> SECONDARY -> MAIN_TWO -> THREAD
        var lightLegsSpec = armorById.get("light_legs");
        check(lightLegsSpec != null && lightLegsSpec.requirements().stream().map(ArmorForgeAssembly.SlotSpec::slot).toList().equals(
                List.of(ArmorForgeSlotLayout.ASSEMBLY_MAIN, ArmorForgeSlotLayout.ASSEMBLY_SECONDARY,
                        ArmorForgeSlotLayout.ASSEMBLY_MAIN_TWO, ArmorForgeSlotLayout.ASSEMBLY_THREAD)),
                "LIGHT_LEGS NBT slot order mismatch");
        var lightBootsSpec = armorById.get("light_boots");
        check(lightBootsSpec != null && lightBootsSpec.requirementAt(ArmorForgeSlotLayout.ASSEMBLY_LINING).role().equals("sole"),
                "LIGHT_BOOTS lining role must remain sole");

        // Ancient spells table (64 entries) + cross-check against MagicInkTable
        check(AncientSpell.values().length == 64, "expected 64 ancient spells");
        for (AncientSpell spell : AncientSpell.values()) {
            check(MagicInkTable.order().contains(spell.ink()), "unknown ink in AncientSpell " + spell + ": " + spell.ink());
            check(spell.minimumCooldownTicks() <= spell.cooldownTicks(), "minCooldown > cooldown in " + spell);
        }
        check(AncientSpell.UNDEAD_BANE.tier() == 1 && AncientSpell.UNDEAD_BANE.source() == MagicSource.WHITE
                && AncientSpell.UNDEAD_BANE.price() == 95 && AncientSpell.UNDEAD_BANE.cooldownTicks() == 400
                && AncientSpell.UNDEAD_BANE.minimumCooldownTicks() == 280
                && AncientSpell.UNDEAD_BANE.effectProfile().equals("forbidden_hex:word_ward"),
                "AncientSpell UNDEAD_BANE parity mismatch");
        check(AncientSpell.REBIRTH.tier() == 4 && AncientSpell.REBIRTH.price() == 1500
                && AncientSpell.REBIRTH.cooldownTicks() == 12000 && AncientSpell.REBIRTH.minimumCooldownTicks() == 6000,
                "AncientSpell REBIRTH parity mismatch");

        // Brewing effects table (101 entries)
        check(BrewingEffectType.values().length == 101, "expected 101 brewing effects");
        check(BrewingEffectType.GLOWING.cost() == 1 && BrewingEffectType.GLOWING.color() == 0xD8C75A
                && !BrewingEffectType.GLOWING.instantaneous() && BrewingEffectType.GLOWING.ticks(1, 1) == 1200,
                "BrewingEffectType GLOWING parity mismatch");
        check(BrewingEffectType.EXTINGUISH.instantaneous() && BrewingEffectType.EXTINGUISH.color() == 0x579DD0,
                "BrewingEffectType EXTINGUISH parity mismatch");
        check(BrewingEffectType.SINKING_WATER_ACCLIMATION.cost() == 1
                && BrewingEffectType.SINKING_WATER_ACCLIMATION.color() == 0x55AAAD
                && BrewingEffectType.SINKING_WATER_ACCLIMATION.ticks(1, 1) == 600,
                "BrewingEffectType SINKING_WATER_ACCLIMATION parity mismatch");

        // Familiar book skills table (64 entries)
        check(FamiliarBookSkill.values().length == 64, "expected 64 familiar skills");
        check(FamiliarBookSkill.TRAIL_CLAW.rank() == 1 && FamiliarBookSkill.TRAIL_CLAW.cost() == 8
                && FamiliarBookSkill.TRAIL_CLAW.cooldownTicks() == 200
                && FamiliarBookSkill.TRAIL_CLAW.supports(FamiliarTemplateId.WOLF)
                && !FamiliarBookSkill.TRAIL_CLAW.supports(FamiliarTemplateId.FROG),
                "FamiliarBookSkill TRAIL_CLAW parity mismatch");
        check(FamiliarBookSkill.ECHO_DISCIPLINE.cost() == 0 && FamiliarBookSkill.ECHO_DISCIPLINE.cooldownTicks() == 0
                && FamiliarBookSkill.ECHO_DISCIPLINE.supports(FamiliarTemplateId.BAT),
                "FamiliarBookSkill ECHO_DISCIPLINE parity mismatch");
        check(FamiliarBookSkill.RESCUE_LINE.rank() == 4 && FamiliarBookSkill.RESCUE_LINE.cost() == 40
                && FamiliarBookSkill.RESCUE_LINE.cooldownTicks() == 1200
                && FamiliarBookSkill.RESCUE_LINE.supports(FamiliarTemplateId.DRAGON, 4)
                && !FamiliarBookSkill.RESCUE_LINE.supports(FamiliarTemplateId.DRAGON, 0),
                "FamiliarBookSkill RESCUE_LINE parity mismatch");

        // Wand parts catalog (129 entries: 40/36/53) + full WandTableValidator cross-validation
        List<String> wandViolations = WandTableValidator.inspect();
        check(wandViolations.isEmpty(), "WandTableValidator violations: " + wandViolations);
        check(WandPartCatalog.all().size() == 129, "expected 129 wand parts, got " + WandPartCatalog.all().size());
        var copperTip = WandPartCatalog.get("forbidden_hex_wand_tip_copper");
        check(copperTip != null && copperTip.color() == 0xE07B53
                && copperTip.values().equals("SPELL_POWER=0.016;COST=0.968"),
                "WandPartCatalog copper tip parity mismatch: " + copperTip);
        var sageCoreActive = WandPartCatalog.get("forbidden_hex_wand_core_sage_brocade_active");
        check(sageCoreActive != null && sageCoreActive.activated() && sageCoreActive.color() == -1
                && sageCoreActive.valueMap().get("SPELL_POWER").equals("0.25"),
                "WandPartCatalog sage core active parity mismatch: " + sageCoreActive);

        // Rework word catalog (66 words) + full built-in ReworkWordCatalog.check()
        ReworkWordCatalog.check();
        var strikeWord = ReworkWordCatalog.WordKey.STRIKE.word();
        check(strikeWord != null && strikeWord.cost() == 80 && strikeWord.cooldownTicks() == 24
                && strikeWord.traits().deliveries().size() == 6
                && strikeWord.traits().layer().primitive().equals("contact_cone")
                && strikeWord.has(ReworkWordCatalog.Role.RAMP_HP),
                "ReworkWordCatalog STRIKE parity mismatch: " + strikeWord);
        var markWord = ReworkWordCatalog.WordKey.MARK.word();
        check(markWord != null && markWord.traits().audience() == ReworkFxDescriptor.Audience.AUTHORIZED
                && markWord.traits().minimumCooldownTicks() == 8,
                "ReworkWordCatalog MARK audience parity mismatch");
        var selfWord = ReworkWordCatalog.WordKey.SELF.word();
        check(selfWord != null && ReworkWordCatalog.isTargetWord(selfWord.id()) && selfWord.cost() == 0,
                "ReworkWordCatalog SELF target parity mismatch");

        // Source altar rules (134 JSON entries -> 131 expanded environment entries + heads/lights/implements/offerings)
        var altarEnv = SourceAltarRules.environmentEntries();
        check(altarEnv.size() == 131, "expected 131 expanded source altar environment entries, got " + altarEnv.size());
        check(altarEnv.get("minecraft:tall_grass").key().equals("minecraft:grass")
                && altarEnv.get("minecraft:tall_grass").limit() == 30, "tall_grass alias mismatch");
        check(altarEnv.get("minecraft:tube_coral_wall_fan").key().equals("minecraft:tube_coral"),
                "coral alias mismatch");
        for (String tree : BrewingPlants.TREES) {
            check(altarEnv.containsKey(SourceAltarRules.custom(tree + "_log"))
                    && altarEnv.containsKey(SourceAltarRules.custom(tree + "_leaves"))
                    && altarEnv.containsKey(SourceAltarRules.custom(tree + "_sapling")),
                    "missing BrewingPlants tree in source_altar_rules.json: " + tree);
        }
        for (String herb : BrewingPlants.HERBS) {
            check(altarEnv.containsKey(SourceAltarRules.custom(herb + "_crop")),
                    "missing BrewingPlants herb in source_altar_rules.json: " + herb);
        }
        check(SourceAltarRules.headMultiplier("minecraft:wither_skeleton_wall_skull") == 4
                && SourceAltarRules.headMultiplier("minecraft:player_head") == 5
                && SourceAltarRules.lightMultiplier(SourceAltarRules.custom("sacred_candelabrum")) == 10,
                "SourceAltarRules head/light multiplier mismatch");

        // Brewing modifiers table (20 entries, offline-safe without item registry bootstrap)
        var modifierSpecs = BrewingModifiers.loadSpecs();
        check(modifierSpecs.size() == 20, "expected 20 brewing modifiers, got " + modifierSpecs.size());
        check(modifierSpecs.stream().filter(m -> m.kind() == BrewingModifier.Kind.CAPACITY).count() == 6
                && modifierSpecs.stream().filter(m -> m.kind() == BrewingModifier.Kind.DURATION).count() == 5
                && modifierSpecs.stream().filter(m -> m.kind() == BrewingModifier.Kind.STRENGTH).count() == 4
                && modifierSpecs.stream().filter(m -> m.kind() == BrewingModifier.Kind.DELIVERY).count() == 3,
                "BrewingModifiers kind distribution mismatch");
        check(modifierSpecs.stream().anyMatch(m -> m.itemId().toString().equals("minecraft:glowstone")
                        && m.kind() == BrewingModifier.Kind.STRENGTH && m.value() == 2)
                && modifierSpecs.stream().anyMatch(m -> m.itemId().toString().equals("forbidden_hex:forbidden_hex_henbane")
                        && m.kind() == BrewingModifier.Kind.DELIVERY && m.delivery() == BrewingPotionData.Delivery.DIRECT),
                "BrewingModifiers spot-check mismatch");

        // Brewing fumes table (36 entries: 22 STANDARD + 1 EVIL + 13 REFINED)
        check(BrewingFumes.NON_EVIL.size() == 22 && BrewingFumes.REFINED.size() == 13,
                "unexpected BrewingFumes sizes: " + BrewingFumes.NON_EVIL.size() + "/" + BrewingFumes.REFINED.size());
        check(BrewingFumes.isAllowed(BrewingFumes.EVIL_BREATH) && !BrewingFumes.isNonEvil(BrewingFumes.EVIL_BREATH)
                && BrewingFumes.effect(BrewingFumes.EVIL_BREATH) == null
                && BrewingFumes.color(BrewingFumes.EVIL_BREATH) == 0x4C364F,
                "BrewingFumes EVIL_BREATH mismatch");
        check(BrewingFumes.effect(BrewingFumes.EARTH_BREATH) == BrewingEffectType.TENACITY
                && BrewingFumes.color(BrewingFumes.EARTH_BREATH) == 0xA08051
                && BrewingFumes.effect(BrewingFumes.DEFLAGRATION_BREATH) == BrewingEffectType.DEFLAGRATION
                && BrewingFumes.color(BrewingFumes.DEFLAGRATION_BREATH) == BrewingEffectType.DEFLAGRATION.color(),
                "BrewingFumes effect/color parity mismatch");

        // Sanity food profiles (6 entries)
        var foodProfiles = SanityBuiltinFood.loadProfiles();
        check(foodProfiles.size() == 6, "expected 6 sanity food profiles, got " + foodProfiles.size());
        var honey = foodProfiles.stream().filter(p -> p.itemId().equals(SanityBuiltinFood.HONEY_BOTTLE)).findFirst().orElse(null);
        check(honey != null && honey.windowTicks() == 600 && honey.totalSan() == 10f
                && honey.decayTiers().length == 3 && honey.decayTiers()[1] == 0.6f,
                "SanityBuiltinFood HONEY_BOTTLE mismatch");
        var egApple = foodProfiles.stream().filter(p -> p.itemId().equals(SanityBuiltinFood.ENCHANTED_GOLDEN_APPLE)).findFirst().orElse(null);
        check(egApple != null && egApple.windowTicks() == 400 && egApple.totalSan() == 40f
                && egApple.protection() == 15f && egApple.instantSan() == 5f,
                "SanityBuiltinFood ENCHANTED_GOLDEN_APPLE mismatch");
        var goldenMelon = foodProfiles.stream().filter(p -> p.itemId().equals(SanityBuiltinFood.GOLDEN_MELON_SLICE)).findFirst().orElse(null);
        check(goldenMelon != null && goldenMelon.decayTiers().length == 8 && goldenMelon.decayTiers()[7] == 1.0f,
                "SanityBuiltinFood GOLDEN_MELON_SLICE no-decay mismatch");

        // Sanity COG curve (5 tiers + psychic reduction linear ramp)
        check(SanityCogCurve.tierCount() == 5, "expected 5 SanityCogCurve tiers");
        check(SanityCogCurve.envDeductionFactor(Float.NaN) == 1.0f
                && SanityCogCurve.envDeductionFactor(49.9f) == 1.0f
                && SanityCogCurve.envDeductionFactor(50f) == 0.6f
                && SanityCogCurve.sancEfficiency(100f) == 0.8f
                && SanityCogCurve.foodEfficiency(150f) == 0.7f
                && SanityCogCurve.naturalRegenMultiplier(200f) == 2.0f,
                "SanityCogCurve tier lookup mismatch");
        check(SanityCogCurve.psychicDamageReduction(Float.NaN) == 0f
                && SanityCogCurve.psychicDamageReduction(99.9f) == 0f
                && Math.abs(SanityCogCurve.psychicDamageReduction(100f) - 0.20f) < 1e-6f
                && Math.abs(SanityCogCurve.psychicDamageReduction(150f) - 0.35f) < 1e-6f
                && Math.abs(SanityCogCurve.psychicDamageReduction(250f) - 0.50f) < 1e-6f,
                "SanityCogCurve psychic damage reduction mismatch");

        // Forge parts table (27 entries: 22 armor + 5 weapon, 100% offline-safe without item tag Bootstrap)
        // Also triggers full offline ArmorForgeAssembly <-> ArmorForgePart role/material_tag cross-validation!
        check(ForgePartTable.all().size() == 27, "expected 27 forge parts, got " + ForgePartTable.all().size());
        check(ArmorForgePart.values().length == 22 && WeaponForgePart.values().length == 5,
                "unexpected forge part enum counts");
        check(ArmorForgePart.CHEST_MAIN.id().equals("heavy_chest_main")
                && ArmorForgePart.CHEST_MAIN.inputCount() == 2 && ArmorForgePart.CHEST_MAIN.outputCount() == 1
                && ArmorForgePart.CHEST_MAIN.materialTagId().toString().equals("forbidden_hex:materials/metals"),
                "ArmorForgePart CHEST_MAIN parity mismatch");
        check(WeaponForgePart.HAMMER_HEAD.id().equals("hammer_head")
                && WeaponForgePart.HAMMER_HEAD.inputCount() == 5 && WeaponForgePart.HAMMER_HEAD.outputCount() == 1
                && WeaponForgePart.SHORT_GRIP.materialTagId().toString().equals("forbidden_hex:materials/weapon_handles")
                && WeaponForgePart.SHORT_GRIP.outputCount() == 2,
                "WeaponForgePart parity mismatch");
        Set<ArmorForgePart> boundArmorParts = new LinkedHashSet<>();
        int boundArmorReqs = 0;
        for (ArmorForgeAssembly assembly : ArmorForgeAssembly.values()) {
            for (var req : assembly.requirements()) {
                boundArmorParts.add(req.part());
                boundArmorReqs++;
            }
        }
        check(boundArmorReqs == 46 && boundArmorParts.size() == 22,
                "Offline ArmorForgeAssembly <-> ArmorForgePart binding mismatch: reqs=" + boundArmorReqs
                        + " parts=" + boundArmorParts.size());

        // Remnant trades table (38 entries: 31 GLOBAL + 7 EMBER across 6 professions)
        var tradeSpecs = RemnantTrades.loadSpecs();
        check(tradeSpecs.size() == 38, "expected 38 remnant trades, got " + tradeSpecs.size());
        long globalTrades = tradeSpecs.stream().filter(t -> t.scope() == RemnantTrades.Scope.GLOBAL).count();
        long emberTrades = tradeSpecs.stream().filter(t -> t.scope() == RemnantTrades.Scope.EMBER).count();
        check(globalTrades == 31 && emberTrades == 7,
                "unexpected remnant trade scope split: " + globalTrades + "/" + emberTrades);
        Map<RemnantRoutine.Profession, Integer> expectedGlobal = Map.of(
                RemnantRoutine.Profession.GROCER, 6, RemnantRoutine.Profession.HERDER, 6,
                RemnantRoutine.Profession.ARTISAN, 6, RemnantRoutine.Profession.FARMER, 3,
                RemnantRoutine.Profession.COOK, 8, RemnantRoutine.Profession.WEAVER, 2);
        Map<RemnantRoutine.Profession, Integer> expectedEmber = Map.of(
                RemnantRoutine.Profession.GROCER, 1, RemnantRoutine.Profession.HERDER, 1,
                RemnantRoutine.Profession.ARTISAN, 2, RemnantRoutine.Profession.FARMER, 1,
                RemnantRoutine.Profession.COOK, 1, RemnantRoutine.Profession.WEAVER, 1);
        for (RemnantRoutine.Profession prof : RemnantRoutine.Profession.values()) {
            long g = tradeSpecs.stream().filter(t -> t.scope() == RemnantTrades.Scope.GLOBAL && t.profession() == prof).count();
            long e = tradeSpecs.stream().filter(t -> t.scope() == RemnantTrades.Scope.EMBER && t.profession() == prof).count();
            check(g == expectedGlobal.get(prof) && e == expectedEmber.get(prof),
                    "RemnantTrades profession distribution mismatch for " + prof + ": " + g + "/" + e);
        }
        check(tradeSpecs.stream().allMatch(t -> t.inputItem().equals(RemnantTrades.CURRENCY) ^ t.outputItem().equals(RemnantTrades.CURRENCY)),
                "every remnant trade must use ember_gem on exactly one side");

        verifyReloadableEngineTables(classesRoot);
    }

    private static void verifyReloadableEngineTables(Path classesRoot) throws IOException {
        ReloadableEngineRegistry.ensureAllRegistered();
        check(ReloadableEngineRegistry.all().size() == 16,
                "Expected 16 reloadable engine tables (5 open + 11 fixed-key), found " + ReloadableEngineRegistry.all().size());
        check(ReloadableEngineRegistry.overriddenCount() == 0 && ReloadableEngineRegistry.syncedCount() == 0,
                "All reloadable tables must start at BUILTIN baseline");

        // 1) Valid datapack overrides: SERVER_ONLY (remnant_trades) + SERVER_AND_CLIENT (sanity_cog_curve, sanity_food)
        String customTrades = """
                {
                  "schema_version": 1,
                  "entries": [
                    { "id": "custom_coal", "profession": "GROCER", "scope": "GLOBAL", "input_item": "minecraft:coal", "input_count": 9, "output_item": "forbidden_hex:forbidden_hex_ember_gem", "output_count": 1 }
                  ]
                }
                """;
        String customCurve = """
                {
                  "schema_version": 1,
                  "entries": [
                    { "id": "tier_0", "kind": "TIER", "min_cog": 0, "env_deduction": 1.0, "sanc_efficiency": 1.0, "food_efficiency": 1.0, "natural_regen": 1.0 },
                    { "id": "tier_1", "kind": "TIER", "min_cog": 50, "env_deduction": 0.25, "sanc_efficiency": 0.5, "food_efficiency": 0.5, "natural_regen": 2.5 },
                    { "id": "psychic_reduction", "kind": "PSYCHIC_REDUCTION", "min_cog": 100, "max_cog": 200, "reduction_at_min": 0.1, "reduction_max": 0.4 }
                  ]
                }
                """;
        String customFood = """
                {
                  "schema_version": 1,
                  "entries": [
                    { "id": "minecraft:honey_bottle", "window_ticks": 300, "total_san": 25.0, "decay_tiers": [1.0, 0.5] }
                  ]
                }
                """;
        var reload1 = ReloadableEngineRegistry.reloadFromBytes(Map.of(
                "remnant_trades.json", customTrades.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "sanity_cog_curve.json", customCurve.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "sanity_food.json", customFood.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        check(reload1.total() == 16 && reload1.overridden() == 3 && reload1.builtin() == 13 && reload1.failed() == 0,
                "Unexpected datapack reload summary: " + reload1);
        check(RemnantTrades.loadSpecs().size() == 1 && RemnantTrades.loadSpecs().get(0).inputCount() == 9,
                "RemnantTrades datapack override did not take effect");
        check(SanityCogCurve.tierCount() == 2 && Math.abs(SanityCogCurve.envDeductionFactor(60f) - 0.25f) < 1e-6f,
                "SanityCogCurve datapack override did not take effect");
        check(SanityBuiltinFood.loadProfiles().size() == 1 && SanityBuiltinFood.loadProfiles().get(0).totalSan() == 25f,
                "SanityBuiltinFood datapack override did not take effect");

        // 2) S2C sync payload must ONLY carry SERVER_AND_CLIENT overridden tables (exclude SERVER_ONLY remnant_trades)
        byte[] syncPayload = ReloadableEngineRegistry.encodeSyncPayload();
        EngineTableSync.clearServerState();
        check(RemnantTrades.loadSpecs().size() == 38 && SanityCogCurve.tierCount() == 5
                && SanityBuiltinFood.loadProfiles().size() == 6 && ReloadableEngineRegistry.overriddenCount() == 0,
                "EngineTableSync.clearServerState did not restore all tables to BUILTIN");

        int synced = ReloadableEngineRegistry.applySyncPayload(syncPayload);
        check(synced == 2 && ReloadableEngineRegistry.syncedCount() == 2,
                "Expected 2 synced client tables, got " + synced);
        check(SanityCogCurve.tierCount() == 2 && Math.abs(SanityCogCurve.envDeductionFactor(60f) - 0.25f) < 1e-6f,
                "Synced SanityCogCurve mismatch");
        check(SanityBuiltinFood.loadProfiles().size() == 1 && SanityBuiltinFood.loadProfiles().get(0).totalSan() == 25f,
                "Synced SanityBuiltinFood mismatch");
        check(RemnantTrades.loadSpecs().size() == 38
                && ReloadableEngineRegistry.byId("remnant_trades").meta().source() == ReloadableEngineTable.Source.BUILTIN,
                "SERVER_ONLY remnant_trades must not be overwritten by client sync");

        // 3) Invalid datapack JSON must fail safely and preserve previous valid snapshot
        String brokenCurve = """
                { "schema_version": 1, "entries": [ { "id": "bad", "kind": "TIER", "unknown_field": 1 } ] }
                """;
        var reloadBad = ReloadableEngineRegistry.reloadFromBytes(Map.of(
                "sanity_cog_curve.json", brokenCurve.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "sanity_food.json", customFood.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        check(reloadBad.failed() == 1 && SanityCogCurve.tierCount() == 2,
                "Invalid datapack table must preserve previous valid snapshot: " + reloadBad);

        // 4) Corrupted sync payload must be rejected without mutating state
        boolean rejectedBadSync = false;
        try {
            ReloadableEngineRegistry.applySyncPayload(new byte[]{1, 2, 3, 4});
        } catch (IllegalArgumentException expected) {
            rejectedBadSync = true;
        }
        check(rejectedBadSync && SanityCogCurve.tierCount() == 2,
                "Corrupted sync payload was not rejected cleanly");

        // 5) Builtin-only empty sync frame resets client tables back to BUILTIN with minimal overhead
        EngineTableSync.clearClientState();
        byte[] emptySync = ReloadableEngineRegistry.encodeSyncPayload();
        check(emptySync.length < 64, "Empty builtin sync frame unexpectedly large: " + emptySync.length);
        check(ReloadableEngineRegistry.applySyncPayload(emptySync) == 0
                && SanityCogCurve.tierCount() == 5 && SanityBuiltinFood.loadProfiles().size() == 6
                && ReloadableEngineRegistry.overriddenCount() == 0,
                "Empty sync frame did not keep all tables at BUILTIN");

        // 5b) Batch R2 fixed-key balance tables: valid overrides + derived cache refresh + strict key/validator rejection
        String ancientJson = new String(StartupTable.readBuiltinBytes("ancient_spells.json"), java.nio.charset.StandardCharsets.UTF_8);
        String patchedAncient = ancientJson.replaceFirst("\"price\": 95,", "\"price\": 123,");
        check(!patchedAncient.equals(ancientJson), "ancient_spells patch marker missing");
        String wandJson = new String(StartupTable.readBuiltinBytes("wand_parts.json"), java.nio.charset.StandardCharsets.UTF_8);
        String patchedWand = wandJson.replaceFirst("\"SPELL_POWER\": 0.016,", "\"SPELL_POWER\": 0.025,");
        check(!patchedWand.equals(wandJson), "wand_parts patch marker missing");
        String wordsJson = new String(StartupTable.readBuiltinBytes("rework_words.json"), java.nio.charset.StandardCharsets.UTF_8);
        String patchedWords = wordsJson.replaceFirst("\"cost\": 80,", "\"cost\": 96,");
        check(!patchedWords.equals(wordsJson), "rework_words patch marker missing");
        String armorJson = new String(StartupTable.readBuiltinBytes("armor_materials.json"), java.nio.charset.StandardCharsets.UTF_8);
        String patchedArmor = armorJson.replace("\"armor\": 3, \"toughness\": 1", "\"armor\": 4.5, \"toughness\": 1.5");
        check(!patchedArmor.equals(armorJson), "armor_materials patch marker missing");

        var reloadR2 = ReloadableEngineRegistry.reloadFromBytes(Map.of(
                "ancient_spells.json", patchedAncient.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "wand_parts.json", patchedWand.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "rework_words.json", patchedWords.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "armor_materials.json", patchedArmor.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        check(reloadR2.overridden() == 4 && reloadR2.failed() == 0, "Batch R2 reload summary mismatch: " + reloadR2);
        check(AncientSpell.UNDEAD_BANE.price() == 123, "AncientSpell hot reload did not apply");
        check(ArmorMaterialStats.forId("starfallen_iron", false).armor() == 4.5, "ArmorMaterialStats hot reload did not apply");
        check(ReworkWordCatalog.byLabel("击").cost() == 96, "ReworkWordCatalog hot reload did not apply");
        check(WandTableValidator.inspect().isEmpty(), "WandTableValidator failed after wand_parts hot reload");
        check(Math.abs(com.example.akaishi.forbidden.wand.WandTipTable.get("forbidden_hex_wand_tip_copper")
                .mod(com.example.akaishi.forbidden.wand.WandMod.SPELL_POWER) - 0.025f) < 1e-6f,
                "WandTipTable did not reflect wand_parts hot reload");
        check(com.example.akaishi.forbidden.magic.rework.ReworkPartCatalog.requirePart("forbidden_hex_wand_tip_copper")
                .value(com.example.akaishi.forbidden.magic.rework.ReworkPartCatalog.Stat.SPELL_POWER)
                .equals(com.example.akaishi.forbidden.magic.rework.ExactValue.decimal("0.025")),
                "ReworkPartCatalog did not refresh after wand_parts hot reload");

        // Sync all 4 Batch R2 overrides to client and verify round-trip
        byte[] r2Sync = ReloadableEngineRegistry.encodeSyncPayload();
        EngineTableSync.clearServerState();
        check(AncientSpell.UNDEAD_BANE.price() == 95 && ArmorMaterialStats.forId("starfallen_iron", false).armor() == 3.0
                && ReworkWordCatalog.byLabel("击").cost() == 80, "Batch R2 resetToBuiltin mismatch");
        check(ReloadableEngineRegistry.applySyncPayload(r2Sync) == 4 && AncientSpell.UNDEAD_BANE.price() == 123
                && ArmorMaterialStats.forId("starfallen_iron", false).armor() == 4.5
                && ReworkWordCatalog.byLabel("击").cost() == 96, "Batch R2 S2C sync round-trip mismatch");

        // Reject fixed-key violations: unknown ink in ancient_spells, out-of-range SPELL_POWER in wand_parts, renamed ID in armor_materials
        String badAncientInk = ancientJson.replaceFirst("\"ink\": \"yao\",", "\"ink\": \"nonexistent_ink\",");
        String badWandPower = wandJson.replaceFirst("\"SPELL_POWER\": 0.016,", "\"SPELL_POWER\": 0.99,");
        String badArmorKey = armorJson.replace("\"starfallen_iron\"", "\"renamed_iron\"");
        var reloadR2Bad = ReloadableEngineRegistry.reloadFromBytes(Map.of(
                "ancient_spells.json", badAncientInk.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "wand_parts.json", badWandPower.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "armor_materials.json", badArmorKey.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        check(reloadR2Bad.failed() == 3 && AncientSpell.UNDEAD_BANE.price() == 123
                && ArmorMaterialStats.forId("starfallen_iron", false).armor() == 4.5,
                "Invalid Batch R2 fixed-key overrides must be rejected without mutating active snapshots: " + reloadR2Bad);

        EngineTableSync.clearClientState();
        check(AncientSpell.UNDEAD_BANE.price() == 95 && ArmorMaterialStats.forId("starfallen_iron", false).armor() == 3.0
                && ReworkWordCatalog.byLabel("击").cost() == 80 && WandTableValidator.inspect().isEmpty()
                && ReloadableEngineRegistry.overriddenCount() == 0,
                "Final Batch R2 clearClientState did not restore exact builtin baseline");

        // 5c) Batch R3 fixed-key balance tables (magic_deliveries, magic_inks, magic_effects, forge_parts, brewing_fumes)
        String deliveriesJson = new String(StartupTable.readBuiltinBytes("magic_deliveries.json"), java.nio.charset.StandardCharsets.UTF_8);
        String patchedDeliveries = deliveriesJson.replaceFirst("\"cost\": 1\\.0,", "\"cost\": 1.25,");
        check(!patchedDeliveries.equals(deliveriesJson), "magic_deliveries patch marker missing");
        String inksJson = new String(StartupTable.readBuiltinBytes("magic_inks.json"), java.nio.charset.StandardCharsets.UTF_8);
        String patchedInks = inksJson.replaceFirst("\"cost_mul\": 1\\.3,", "\"cost_mul\": 1.45,");
        check(!patchedInks.equals(inksJson), "magic_inks patch marker missing");
        String effectsJson = new String(StartupTable.readBuiltinBytes("magic_effects.json"), java.nio.charset.StandardCharsets.UTF_8);
        String patchedEffects = effectsJson.replaceFirst("\"base_p\": 6\\.0,", "\"base_p\": 7.5,");
        check(!patchedEffects.equals(effectsJson), "magic_effects patch marker missing");
        String forgePartsJson = new String(StartupTable.readBuiltinBytes("forge_parts.json"), java.nio.charset.StandardCharsets.UTF_8);
        String patchedForgeParts = forgePartsJson.replaceFirst(
                "\"heavy_chest_main\", \"domain\": \"ARMOR\", \"enum_name\": \"CHEST_MAIN\", \"material_tag\": \"forbidden_hex:materials/metals\", \"input_count\": 2, \"output_count\": 1",
                "\"heavy_chest_main\", \"domain\": \"ARMOR\", \"enum_name\": \"CHEST_MAIN\", \"material_tag\": \"forbidden_hex:materials/metals\", \"input_count\": 3, \"output_count\": 2");
        check(!patchedForgeParts.equals(forgePartsJson), "forge_parts patch marker missing");
        String fumesJson = new String(StartupTable.readBuiltinBytes("brewing_fumes.json"), java.nio.charset.StandardCharsets.UTF_8);
        String patchedFumes = fumesJson.replaceFirst("#A08051", "#B29263");
        check(!patchedFumes.equals(fumesJson), "brewing_fumes patch marker missing");

        var reloadR3 = ReloadableEngineRegistry.reloadFromBytes(Map.of(
                "magic_deliveries.json", patchedDeliveries.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "magic_inks.json", patchedInks.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "magic_effects.json", patchedEffects.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "forge_parts.json", patchedForgeParts.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "brewing_fumes.json", patchedFumes.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        check(reloadR3.overridden() == 5 && reloadR3.failed() == 0, "Batch R3 reload summary mismatch: " + reloadR3);
        check(Math.abs(MagicDeliveryTable.get(MagicIds.Delivery.INSTANT).costMul() - 1.25f) < 1e-6f, "MagicDeliveryTable hot reload did not apply");
        check(Math.abs(MagicInkTable.get(MagicIds.Ink.CHI).costMul() - 1.45f) < 1e-6f, "MagicInkTable hot reload did not apply");
        check(Math.abs(MagicEffectTable.get(MagicIds.Effect.DAMAGE).baseP() - 7.5f) < 1e-6f, "MagicEffectTable hot reload did not apply");
        check(ArmorForgePart.CHEST_MAIN.inputCount() == 3 && ArmorForgePart.CHEST_MAIN.outputCount() == 2, "ForgePartTable hot reload did not apply to ArmorForgePart");
        check(BrewingFumes.color(BrewingFumes.EARTH_BREATH) == 0xB29263, "BrewingFumes hot reload did not apply");

        byte[] r3Sync = ReloadableEngineRegistry.encodeSyncPayload();
        EngineTableSync.clearServerState();
        check(Math.abs(MagicDeliveryTable.get(MagicIds.Delivery.INSTANT).costMul() - 1.0f) < 1e-6f
                && Math.abs(MagicEffectTable.get(MagicIds.Effect.DAMAGE).baseP() - 6.0f) < 1e-6f
                && ArmorForgePart.CHEST_MAIN.inputCount() == 2
                && BrewingFumes.color(BrewingFumes.EARTH_BREATH) == 0xA08051, "Batch R3 resetToBuiltin mismatch");
        check(ReloadableEngineRegistry.applySyncPayload(r3Sync) == 5
                && Math.abs(MagicDeliveryTable.get(MagicIds.Delivery.INSTANT).costMul() - 1.25f) < 1e-6f
                && Math.abs(MagicInkTable.get(MagicIds.Ink.CHI).costMul() - 1.45f) < 1e-6f
                && Math.abs(MagicEffectTable.get(MagicIds.Effect.DAMAGE).baseP() - 7.5f) < 1e-6f
                && ArmorForgePart.CHEST_MAIN.inputCount() == 3
                && BrewingFumes.color(BrewingFumes.EARTH_BREATH) == 0xB29263, "Batch R3 S2C sync round-trip mismatch");

        // Reject fixed-key / semantic violations across all 5 Batch R3 tables without mutating active snapshots
        String badEffectUnit = effectsJson.replaceFirst("\"unit\": \"HP\",", "\"unit\": \"SECONDS\",");
        String badForgeTag = forgePartsJson.replaceFirst("forbidden_hex:materials/leathers", "forbidden_hex:materials/metals");
        String badFumeCat = fumesJson.replaceFirst("\"category\": \"STANDARD\"", "\"category\": \"REFINED\"");
        String badInkDupColor = inksJson.replaceFirst("#8C6239", "#FF6A2A");
        String badDeliveryExec = deliveriesJson.replaceFirst("\"executor\": \"IMMEDIATE\"", "\"executor\": \"PROJECTILE\"");
        var reloadR3Bad = ReloadableEngineRegistry.reloadFromBytes(Map.of(
                "magic_effects.json", badEffectUnit.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "forge_parts.json", badForgeTag.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "brewing_fumes.json", badFumeCat.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "magic_inks.json", badInkDupColor.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "magic_deliveries.json", badDeliveryExec.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        check(reloadR3Bad.failed() == 5
                && Math.abs(MagicEffectTable.get(MagicIds.Effect.DAMAGE).baseP() - 7.5f) < 1e-6f
                && ArmorForgePart.CHEST_MAIN.inputCount() == 3
                && BrewingFumes.color(BrewingFumes.EARTH_BREATH) == 0xB29263,
                "Invalid Batch R3 fixed-key overrides must be rejected without mutating active snapshots: " + reloadR3Bad);

        EngineTableSync.clearClientState();
        check(Math.abs(MagicDeliveryTable.get(MagicIds.Delivery.INSTANT).costMul() - 1.0f) < 1e-6f
                && Math.abs(MagicInkTable.get(MagicIds.Ink.CHI).costMul() - 1.3f) < 1e-6f
                && Math.abs(MagicEffectTable.get(MagicIds.Effect.DAMAGE).baseP() - 6.0f) < 1e-6f
                && ArmorForgePart.CHEST_MAIN.inputCount() == 2
                && BrewingFumes.color(BrewingFumes.EARTH_BREATH) == 0xA08051
                && ReloadableEngineRegistry.overriddenCount() == 0,
                "Final Batch R3 clearClientState did not restore exact builtin baseline");
        EngineDiagnostics.clearServerState();

        // 6) ASM wiring verification for EngineTableSync & EngineTableReloadListener (incl. ActionCueOverrides)
        var syncMethods = scanMethodCalls(classesRoot, BASE + "engine/EngineTableSync");
        once(syncMethods.get("onDatapackSync(Lnet/minecraftforge/event/OnDatapackSyncEvent;)V"),
                ENGINE_NET + "#sendSplit", "EngineTableSync.onDatapackSync -> EngineNetwork.sendSplit");
        once(syncMethods.get("sendActionCueSync(Ljava/util/List;)V"),
                ENGINE_NET + "#sendSplit", "EngineTableSync.sendActionCueSync -> EngineNetwork.sendSplit");
        once(syncMethods.get("clearServerState()V"),
                BASE + "action/core/ActionCueOverrides#resetToBuiltin",
                "EngineTableSync.clearServerState -> ActionCueOverrides.resetToBuiltin");
        once(syncMethods.get("clearClientState()V"),
                BASE + "action/core/ActionCueOverrides#resetToBuiltin",
                "EngineTableSync.clearClientState -> ActionCueOverrides.resetToBuiltin");
        var regRefs = syncMethods.getOrDefault("refs:register()V", List.of());
        check(regRefs.contains(BASE + "engine/EngineTableSync#onAddReloadListeners")
                && regRefs.contains(BASE + "engine/EngineTableSync#onDatapackSync"),
                "EngineTableSync.register missing reload/sync listeners: " + regRefs);
        var listenerMethods = scanMethodCalls(classesRoot, BASE + "engine/EngineTableReloadListener");
        Set<String> listenerCalls = new LinkedHashSet<>();
        listenerMethods.values().forEach(listenerCalls::addAll);
        check(listenerCalls.contains(BASE + "action/core/ActionCueOverrides#reloadFromBytes"),
                "EngineTableReloadListener must reload ActionCueOverrides from action_cues/*.json");
    }

    private static int verifyNetworkFacadeCoverage(Path classesRoot) throws IOException {
        var netMethods = scanMethodCalls(classesRoot, ENGINE_NET);
        Set<String> allNetCalls = new LinkedHashSet<>();
        netMethods.values().forEach(allNetCalls::addAll);
        check(allNetCalls.contains(ENGINE_DIAG + "#sent"), "EngineNetwork must report S2C traffic");
        check(allNetCalls.contains(ENGINE_DIAG + "#sentToServer"), "EngineNetwork must report client C2S traffic");
        check(allNetCalls.contains(ENGINE_DIAG + "#receivedC2S"), "EngineNetwork must report inbound C2S traffic");
        check(allNetCalls.contains(ENGINE_DIAG + "#rejectedC2S"), "EngineNetwork must report rejected C2S traffic");

        Set<String> bypassViolations = new LinkedHashSet<>();
        Set<String> engineNetCallers = new LinkedHashSet<>();
        Path packageRoot = classesRoot.resolve("com/example/akaishi");
        try (Stream<Path> stream = Files.walk(packageRoot)) {
            List<Path> classFiles = stream.filter(p -> p.toString().endsWith(".class")).sorted().toList();
            for (Path classFile : classFiles) {
                String internalName = classesRoot.relativize(classFile).toString()
                        .replace('\\', '/').replaceAll("\\.class$", "");
                if (internalName.equals(ENGINE_NET) || internalName.startsWith(ENGINE_NET + "$")) {
                    continue;
                }
                scanNetworkContract(classFile, internalName, bypassViolations, engineNetCallers);
            }
        }
        check(bypassViolations.isEmpty(),
                "Direct NetworkManager bypasses found (route via EngineNetwork): " + bypassViolations);
        check(engineNetCallers.size() >= 28,
                "Expected at least 28 classes wired through EngineNetwork, found " + engineNetCallers.size());
        return engineNetCallers.size();
    }

    private static void scanNetworkContract(Path classFile, String internalName,
                                            Set<String> violations, Set<String> callers) throws IOException {
        try (InputStream in = Files.newInputStream(classFile)) {
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    boolean[] refsC2s = {false};
                    boolean[] callsRegister = {false};
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitFieldInsn(int opcode, String owner, String fieldName, String desc) {
                            if (ARCH_C2S.equals(owner + "." + fieldName)) {
                                refsC2s[0] = true;
                            }
                        }

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String methodName,
                                                    String desc, boolean isInterface) {
                            if (ENGINE_NET.equals(owner)) {
                                callers.add(internalName);
                            }
                            if (ARCH_NET.equals(owner)) {
                                switch (methodName) {
                                    case "sendToPlayer", "sendToPlayers", "sendToServer", "toPacket" ->
                                            violations.add(internalName + "#" + name + " -> " + methodName);
                                    case "registerReceiver" -> callsRegister[0] = true;
                                    default -> { }
                                }
                            }
                        }

                        @Override
                        public void visitEnd() {
                            if (refsC2s[0] && callsRegister[0]) {
                                violations.add(internalName + "#" + name + " -> registerReceiver(Side.C2S)");
                            }
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
    }

    private static void rejectConflict(String id, Runnable operation, String... owners) {
        try {
            operation.run();
            throw new AssertionError("Unexpectedly accepted lifecycle binding " + id);
        } catch (IllegalStateException expected) {
            check(expected.getMessage().contains(id), "missing hook id in diagnostic: " + expected);
            for (String owner : owners) {
                check(expected.getMessage().contains(owner), "missing hook owner in diagnostic: " + expected);
            }
        }
    }

    private static void verifyBytecodeWiring(Path classesRoot) throws IOException {
        var plan = AkaishiForbiddenMod.modulePlan();
        check(plan.size() == MODULES.size(), "unexpected module plan: " + plan);
        for (int i = 0; i < MODULES.size(); i++) {
            Module expected = MODULES.get(i);
            var actual = plan.get(i);
            check(expected.id().equals(actual.id()) && expected.phase() == actual.phase(),
                    "module #" + (i + 1) + " expected " + expected + ", got " + actual);
            var hooks = ROOTS.stream().filter(root -> root.owner().equals(actual.id())).map(Root::id).toList();
            check(actual.stoppedHooks().equals(hooks), "stop hook declaration mismatch for " + actual);
        }

        var bindings = ROOTS.stream().map(root -> new StoppedHook(root.id(), root.owner())).toList();
        check(ForbiddenServerLifecycle.builtinStoppedHooks().equals(bindings), "builtin owner/order mismatch");
        ForbiddenServerLifecycle.installBuiltinHooks();
        var installed = ForbiddenServerLifecycle.stoppedHookIds();
        check(installed.equals(ROOTS.stream().map(Root::id).toList()), "installed stop hooks: " + installed);

        var forge = scanMethodCalls(classesRoot, BASE + "forge/AkaishiForbiddenModForge");
        once(forge.get("<init>()V"), MOD + "#init", "Forge constructor");
        var mod = scanMethodCalls(classesRoot, MOD);
        once(mod.get("init()V"), BOOTSTRAP + "#register", "init");
        once(mod.get("<clinit>()V"), BUS + "#builtinStoppedHooks", "stop hook inventory");
        var callbacks = mod.getOrDefault("refs:<clinit>()V", List.of());
        check(callbacks.equals(MODULES.stream().map(module -> BASE + module.target()).toList()),
                "module callbacks: " + callbacks);
        check(mod.getOrDefault("registerProjection()V", List.of()).equals(List.of(BASE + "forge/projection/ProjectionNetwork#register",
                BASE + "projection/builtin/BuiltinProjections#register")), "projection registration order");
        verifyLevelTasks(classesRoot, mod);

        var bootstrap = scanMethodCalls(classesRoot, BOOTSTRAP).get("register()L" + BOOTSTRAP + "$Result;");
        int validate = once(bootstrap, BOOTSTRAP + "#resolve", "bootstrap");
        int callback = once(bootstrap, BASE + "engine/CommonModule#register", "bootstrap");
        int run = once(bootstrap, "java/lang/Runnable#run", "bootstrap");
        check(validate < callback && callback < run, "module callbacks must follow validation");

        var lifecycle = scanMethodCalls(classesRoot, BUS);
        var targets = lifecycle.getOrDefault("refs:builtins()Ljava/util/List;", List.of());
        check(targets.equals(ROOTS.stream().map(root -> BASE + root.target()).toList()),
                "stopped hook callbacks: " + targets);
        once(lifecycle.get("handleServerStopping(Lnet/minecraftforge/event/server/ServerStoppingEvent;)V"),
                BUS + "$Registry#runStopping", "ServerStoppingEvent");
        once(lifecycle.get("handleServerStopped(Lnet/minecraftforge/event/server/ServerStoppedEvent;)V"),
                BUS + "$Registry#runStopped", "ServerStoppedEvent");
        for (String owner : List.of("forge/altar/SourceEnergyEvents", "forge/brewing/BrewingScorchEvents",
                "forge/wand/WandSelectionLifecycle")) {
            var methods = scanMethodCalls(classesRoot, BASE + owner);
            check(methods.keySet().stream().noneMatch(key -> key.contains("Lnet/minecraftforge/event/server/ServerStoppedEvent;")),
                    owner + " still subscribes to ServerStoppedEvent");
        }
        check(lifecycle.getOrDefault("clearServerProjections()V", List.of()).equals(List.of("ICONST_0",
                BASE + "projection/ProjectionApi$DataSet.EMPTY", BASE + "projection/ProjectionApi#installData")),
                "projection cleanup must install the empty server dataset");
        for (var calls : lifecycle.values()) {
            for (String call : calls) {
                check(!call.startsWith("net/minecraft/client/") && !call.startsWith("com/mojang/blaze3d/"),
                        "ForbiddenServerLifecycle references client class: " + call);
            }
        }

        // Follow the actual cleanup method, including the second hop through NetherWorldgen.
        for (var entry : EXPECTED_SUBSYSTEM_DELEGATES.entrySet()) {
            String owner = entry.getKey();
            String method = switch (owner) {
                case BASE + "nether/worldgen/NetherWorldgen" -> "clearEmberSiteCaches";
                case BASE + "engine/EngineDiagnostics" -> "clearServerState";
                default -> "clearAllServerState";
            };
            List<String> calls = scanMethodCalls(classesRoot, owner).get(method + "()V");
            for (String delegate : entry.getValue()) {
                once(calls, delegate, owner + "#" + method);
            }
        }
    }

    private static void verifyLevelTasks(Path classesRoot, Map<String, List<String>> mod) throws IOException {
        var tasks = scanMethodCalls(classesRoot, TASKS);
        once(tasks.get("freeze()V"), POST, "level dispatcher");
        once(tasks.get("refs:freeze()V"), TASKS + "#tick", "level dispatcher");
        once(tasks.get("tick(Lnet/minecraft/server/level/ServerLevel;)V"), "java/util/function/Consumer#accept", "tick");
        check(mod.values().stream().noneMatch(calls -> calls.contains(POST)), "direct level listener in common setup");

        // Expand calls at their actual positions, including the three nested MagicExecBuiltins registrations.
        List<String> chain = new ArrayList<>();
        for (String method : List.of("registerBaseContent", "registerSetup", "registerRuntime")) {
            chain.addAll(mod.get(method + "()V"));
        }
        expandRegistration(classesRoot, chain, BASE + "magic/exec/MagicExecBuiltins");
        for (String callback : LEVEL_CALLBACKS) {
            expandRegistration(classesRoot, chain, BASE + callback.substring(0, callback.indexOf('#')));
        }
        int freeze = once(chain, TASKS + "#freeze", "common runtime");
        check(chain.lastIndexOf(TASKS + "#register") < freeze, "task registered after freeze");
        var actual = chain.stream().filter(call -> call.startsWith("task:")).toList();
        check(actual.equals(LEVEL_CALLBACKS.stream().map(callback -> "task:" + BASE + callback).toList()),
                "level task order: " + actual);
        once(mod.get("refs:registerRuntime()V"), BASE + "engine/EngineDiagnostics#registerCommands", "diagnostics");
        once(mod.get("registerRuntime()V"), BASE + "engine/EngineTableSync#register", "engine tables");
    }

    private static void expandRegistration(Path classesRoot, List<String> chain, String owner) throws IOException {
        var methods = scanMethodCalls(classesRoot, owner);
        check(methods.values().stream().noneMatch(calls -> calls.contains(POST)), "direct level listener in " + owner);
        String target = owner + "#register";
        if (chain.contains(target)) {
            int at = once(chain, target, owner);
            var registration = methods.get("register()V");
            check(registration != null, "missing no-argument registration in " + owner);
            chain.addAll(at, registration);
        }
    }

    private static int once(List<String> calls, String target, String context) {
        check(calls != null && Collections.frequency(calls, target) == 1,
                context + " expected exactly one call to " + target + ", got " + calls);
        return calls.indexOf(target);
    }

    private static Map<String, List<String>> scanMethodCalls(Path classesRoot, String internalName) throws IOException {
        Path classFile = classesRoot.resolve(internalName + ".class");
        if (!Files.isRegularFile(classFile)) {
            throw new IllegalStateException("Missing compiled class: " + classFile);
        }
        Map<String, List<String>> methods = new LinkedHashMap<>();
        try (InputStream in = Files.newInputStream(classFile)) {
            ClassReader reader = new ClassReader(in);
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    List<String> calls = methods.computeIfAbsent(name + descriptor, key -> new ArrayList<>());
                    List<String> refs = methods.computeIfAbsent("refs:" + name + descriptor, key -> new ArrayList<>());
                    boolean projection = internalName.equals(BUS) && name.equals("clearServerProjections");
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitInsn(int opcode) {
                            if (projection && (opcode == Opcodes.ICONST_0 || opcode == Opcodes.ICONST_1)) {
                                calls.add(opcode == Opcodes.ICONST_0 ? "ICONST_0" : "ICONST_1");
                            }
                        }

                        @Override
                        public void visitFieldInsn(int opcode, String owner, String fieldName, String desc) {
                            String field = owner + "." + fieldName;
                            if (projection || POST.equals(field)) calls.add(field);
                        }

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String methodName,
                                                    String desc, boolean isInterface) {
                            calls.add(owner + "#" + methodName);
                            if (owner.equals(TASKS) && methodName.equals("register")) {
                                check(!refs.isEmpty(), "missing callback for level task in " + internalName);
                                calls.add("task:" + refs.get(refs.size() - 1));
                            }
                        }

                        @Override
                        public void visitInvokeDynamicInsn(String indyName, String desc,
                                                           Handle bsm, Object... bsmArgs) {
                            for (Object arg : bsmArgs) {
                                if (arg instanceof Handle handle) {
                                    refs.add(handle.getOwner() + "#" + handle.getName());
                                }
                            }
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return methods;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("ServerLifecycleSelfTest failed: " + message);
        }
    }
}
