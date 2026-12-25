package com.example.akaishi.forbidden;

import com.example.akaishi.forbidden.state.ForbiddenServerLifecycle;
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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Standalone self-test for {@link ForbiddenServerLifecycle}:
 * <ol>
 *   <li>Verifies registry phase ordering, idempotent named registration, exception isolation, and input validation;</li>
 *   <li>Verifies via ASM bytecode inspection that {@code AkaishiForbiddenMod.init()} installs builtin hooks,
 *       that {@code ForbiddenServerLifecycle} wires all 21 subsystem cleanup entrypoints (covering all 60 runtime
 *       cache classes), and that each aggregated subsystem actually invokes every member's clear method.</li>
 * </ol>
 */
public final class ServerLifecycleSelfTest {
    private static final List<String> EXPECTED_ROOT_HOOK_TARGETS = List.of(
            "com/example/akaishi/forbidden/action/net/ActionNetwork#clearAllServerPlayers",
            "com/example/akaishi/forbidden/altar/SourceEnergyNetwork#clear",
            "com/example/akaishi/forbidden/armor/ArmorTraitRuntime#clearAllServerState",
            "com/example/akaishi/forbidden/boss/agaitolos/AgaitolosIntroMachine#clearServerState",
            "com/example/akaishi/forbidden/boss/agaitolos/AgaitolosSaveProtection#clearServerState",
            "com/example/akaishi/forbidden/brewing/BrewingScorchTrails#clear",
            "com/example/akaishi/forbidden/ember/EmberFluids#clearAllServerState",
            "com/example/akaishi/forbidden/nether/worldgen/compute/EmberComputeService#clearAllServerState",
            "com/example/akaishi/forbidden/familiar/FamiliarFieldSkills#clearAllServerState",
            "com/example/akaishi/forbidden/forge/CodexReadingSync#clearAllServerState",
            "com/example/akaishi/forbidden/forge/weapon/ForgedWeaponCombat#clearAllServerState",
            "com/example/akaishi/forbidden/life/altar/AkaishiAltarDrain#clearServerState",
            "com/example/akaishi/forbidden/magic/ancient/AncientCastRuntime#clearAllServerState",
            "com/example/akaishi/forbidden/magic/cast/MagicCastManager#clearAllServerState",
            "com/example/akaishi/forbidden/magic/exec/MagicScheduler#clear",
            "com/example/akaishi/forbidden/magic/link/MagicLinks#clear",
            "com/example/akaishi/forbidden/magic/projectile/SpellProjectiles#clear",
            "com/example/akaishi/forbidden/magic/rework/ReworkServerSessions#clearAllServerState",
            "com/example/akaishi/forbidden/nether/ecology/CinderFeatherCrowFood#clearServerState",
            "com/example/akaishi/forbidden/nether/PalaceMusicSync#clearServerState",
            "com/example/akaishi/forbidden/ritual/RitualRuntime#clearAllServerState",
            "com/example/akaishi/forbidden/sanity/SanityEnvironmentSettlement#clearAllServerState",
            "com/example/akaishi/forbidden/wand/WandComboTracker#clearAllServerState"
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
                "com/example/akaishi/forbidden/forge/CodexResearchSync#clearServerState"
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
        verifyBytecodeWiring(classesRoot);
        System.out.println("ServerLifecycleSelfTest: registry behavior + 21 root hooks (60 runtime cache classes) passed");
    }

    private static void verifyRegistryBehavior() {
        List<String> events = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        var registry = new ForbiddenServerLifecycle.Registry<String>((id, err) -> errors.add(id + ":" + err.getMessage()));

        registry.onStopping("alpha", server -> events.add("stopping:alpha:" + server));
        registry.onStopping("beta", server -> {
            events.add("stopping:beta:boom");
            throw new IllegalStateException("boom");
        });
        registry.onStopping("gamma", server -> events.add("stopping:gamma:" + server));
        // Idempotent replacement preserves ordering and does not duplicate
        registry.onStopping("alpha", server -> events.add("stopping:alpha_v2:" + server));

        registry.onStopped("cache_a", () -> events.add("stopped:a"));
        registry.onStopped("cache_b", () -> {
            events.add("stopped:b:fail");
            throw new RuntimeException("bad_cache");
        });
        registry.onStopped("cache_c", () -> events.add("stopped:c"));
        registry.onStopped("cache_a", () -> events.add("stopped:a_v2"));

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
            registry.onStopped("   ", () -> { });
        } catch (IllegalArgumentException expected) {
            rejectedBlank = true;
        }
        check(rejectedBlank, "blank hook id must be rejected");
    }

    private static void verifyBytecodeWiring(Path classesRoot) throws IOException {
        List<String> failures = new ArrayList<>();

        Set<String> modInitCalls = scanMethodCalls(classesRoot, "com/example/akaishi/forbidden/AkaishiForbiddenMod");
        if (!modInitCalls.contains("com/example/akaishi/forbidden/state/ForbiddenServerLifecycle#installBuiltinHooks")) {
            failures.add("AkaishiForbiddenMod.init() does not call ForbiddenServerLifecycle.installBuiltinHooks()");
        }

        Set<String> lifecycleCalls = scanMethodCalls(classesRoot, "com/example/akaishi/forbidden/state/ForbiddenServerLifecycle");
        for (String expected : EXPECTED_ROOT_HOOK_TARGETS) {
            if (!lifecycleCalls.contains(expected)) {
                failures.add("ForbiddenServerLifecycle missing root hook call: " + expected);
            }
        }

        for (var entry : EXPECTED_SUBSYSTEM_DELEGATES.entrySet()) {
            Set<String> calls = scanMethodCalls(classesRoot, entry.getKey());
            for (String delegate : entry.getValue()) {
                if (!calls.contains(delegate)) {
                    failures.add(entry.getKey() + " missing delegate clear call: " + delegate);
                }
            }
        }

        // Ensure ForbiddenServerLifecycle itself has no forbidden client references
        for (String call : lifecycleCalls) {
            if (call.startsWith("net/minecraft/client/") || call.startsWith("com/mojang/blaze3d/")) {
                failures.add("ForbiddenServerLifecycle references client class: " + call);
            }
        }

        if (!failures.isEmpty()) {
            StringBuilder sb = new StringBuilder("ServerLifecycleSelfTest FAILED:\n");
            for (String f : failures) sb.append("  - ").append(f).append('\n');
            throw new AssertionError(sb.toString());
        }
    }

    private static Set<String> scanMethodCalls(Path classesRoot, String internalName) throws IOException {
        Path classFile = classesRoot.resolve(internalName + ".class");
        if (!Files.isRegularFile(classFile)) {
            throw new IllegalStateException("Missing compiled class: " + classFile);
        }
        Set<String> calls = new LinkedHashSet<>();
        try (InputStream in = Files.newInputStream(classFile)) {
            ClassReader reader = new ClassReader(in);
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String methodName,
                                                    String desc, boolean isInterface) {
                            calls.add(owner + "#" + methodName);
                        }

                        @Override
                        public void visitInvokeDynamicInsn(String indyName, String desc,
                                                           Handle bsm, Object... bsmArgs) {
                            if (bsmArgs != null) {
                                for (Object arg : bsmArgs) {
                                    if (arg instanceof Handle handle) {
                                        calls.add(handle.getOwner() + "#" + handle.getName());
                                    }
                                }
                            }
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return calls;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("ServerLifecycleSelfTest failed: " + message);
        }
    }
}
