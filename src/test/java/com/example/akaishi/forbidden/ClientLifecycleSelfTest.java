package com.example.akaishi.forbidden;

import com.example.akaishi.forbidden.engine.client.ClientDiagnostics;
import com.example.akaishi.forbidden.engine.client.ClientModule;
import com.example.akaishi.forbidden.engine.client.ClientModule.Info;
import com.example.akaishi.forbidden.engine.client.ClientModule.LifecycleHook;
import com.example.akaishi.forbidden.engine.client.ClientModule.Phase;
import com.example.akaishi.forbidden.engine.client.ClientModuleBootstrap;
import com.example.akaishi.forbidden.engine.client.ForbiddenClientLifecycle;
import com.example.akaishi.forbidden.forge.AkaishiForbiddenClientSetup;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import org.objectweb.asm.AnnotationVisitor;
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

/**
 * 第 9 道独立架构/字节码自检门禁（ClientLifecycleSelfTest）：
 * <ol>
 *   <li>离线测试 {@link ForbiddenClientLifecycle.Registry} 的执行序、异常隔离与所有权冲突保护；</li>
 *   <li>离线测试 {@link ClientModuleBootstrap} 的两阶段装配、依赖拓扑校验、环检测与钩子归属强校验；</li>
 *   <li>通过 ASM 核验 {@link AkaishiForbiddenClientSetup} 13 模块清单、25 个断线钩子、5 组重载钩子及 7 个秘典重载委托；</li>
 *   <li>全类 ASM 扫描 {@code com/example/akaishi/**}（独立视觉库 {@code visual/api/**} 与 {@code visual/internal/**} 除外），
 *       强制断言 0 处散落的 {@code LoggingOut} / {@code RegisterClientReloadListenersEvent} 订阅。</li>
 * </ol>
 */
public final class ClientLifecycleSelfTest {
    private static final String BASE = "com/example/akaishi/forbidden/";
    private static final String CLIENT_SETUP = BASE + "forge/AkaishiForbiddenClientSetup";
    private static final String BOOTSTRAP = BASE + "engine/client/ClientModuleBootstrap";
    private static final String LIFECYCLE = BASE + "engine/client/ForbiddenClientLifecycle";
    private static final String DIAGNOSTICS = BASE + "engine/client/ClientDiagnostics";
    private static final String CODEX_BOOK = BASE + "forge/client/codex/CodexHeldBook";
    private static final String VISUAL_API = BASE + "visual/api/";
    private static final String VISUAL_INTERNAL = BASE + "visual/internal/";
    private static final String LOGOUT_EVENT = "net/minecraftforge/client/event/ClientPlayerNetworkEvent$LoggingOut";
    private static final String RELOAD_EVENT = "net/minecraftforge/client/event/RegisterClientReloadListenersEvent";
    private static final String SUBSCRIBE_DESC = "Lnet/minecraftforge/eventbus/api/SubscribeEvent;";

    private record ExpectedModule(String id, Phase phase, String target) {}
    private record ExpectedHook(String id, String owner, String target) {}

    private static final List<ExpectedModule> MODULES = List.of(
            new ExpectedModule("client.config_shaders", Phase.MOD_CONSTRUCT, "forge/AkaishiForbiddenClientSetup#registerConfigAndShaders"),
            new ExpectedModule("client.network", Phase.MOD_CONSTRUCT, "forge/AkaishiForbiddenClientSetup#registerNetworkReceivers"),
            new ExpectedModule("client.mod_bus_events", Phase.MOD_CONSTRUCT, "forge/AkaishiForbiddenClientSetup#registerModBusEvents"),
            new ExpectedModule("client.lifecycle", Phase.MOD_CONSTRUCT, "engine/client/ForbiddenClientLifecycle#install"),
            new ExpectedModule("client.brewing_surfaces", Phase.CLIENT_SETUP, "forge/AkaishiForbiddenClientSetup#registerBrewingAndSurfaces"),
            new ExpectedModule("client.actions", Phase.CLIENT_SETUP, "forge/AkaishiForbiddenClientSetup#registerClientActions"),
            new ExpectedModule("client.codex_projection", Phase.CLIENT_SETUP, "forge/AkaishiForbiddenClientSetup#registerCodexAndProjection"),
            new ExpectedModule("client.wand_input", Phase.CLIENT_SETUP, "forge/AkaishiForbiddenClientSetup#registerWandAndInput"),
            new ExpectedModule("client.renderers.entities", Phase.CLIENT_SETUP, "forge/AkaishiForbiddenClientSetup#registerEntityRenderers"),
            new ExpectedModule("client.renderers.block_entities_screens", Phase.CLIENT_SETUP, "forge/AkaishiForbiddenClientSetup#registerScreensAndBlockEntityRenderers"),
            new ExpectedModule("client.visual_audio", Phase.CLIENT_SETUP, "forge/AkaishiForbiddenClientSetup#registerVisualAndAudio"),
            new ExpectedModule("client.atmosphere_post", Phase.CLIENT_SETUP, "forge/AkaishiForbiddenClientSetup#registerAtmosphereAndPost"),
            new ExpectedModule("client.ember_gpu", Phase.CLIENT_SETUP, "forge/client/worldgen/EmberGl43ComputeBackend#registerClient")
    );

    private static final List<ExpectedHook> LOGOUT_HOOKS = List.of(
            new ExpectedHook("client.agaitolos_intro", "client.network", "forge/boss/agaitolos/AgaitolosIntroClientFx#clearClientState"),
            new ExpectedHook("client.palace_music", "client.network", "nether/PalaceMusicSync#clearClient"),
            new ExpectedHook("client.cast_state", "client.network", "magic/ClientCastState#clear"),
            new ExpectedHook("client.engine_tables", "client.network", "engine/EngineTableSync#clearClientState"),
            new ExpectedHook("client.diagnostics", "client.lifecycle", "engine/client/ClientDiagnostics#clearClientState"),
            new ExpectedHook("cinematic.playback", "client.brewing_surfaces", "forge/client/cinematic/CinematicClient#clearClientState"),
            new ExpectedHook("action.pose", "client.actions", "action/client/pose/ActionPoseEvents#onLoggingOut"),
            new ExpectedHook("codex.identity", "client.codex_projection", "forge/client/ClientCodexIdentityState#clearClientState"),
            new ExpectedHook("codex.held_book", "client.codex_projection", "forge/client/codex/CodexHeldBook#clearClientState"),
            new ExpectedHook("projection.client", "client.codex_projection", "forge/client/projection/ProjectionClient#clearClientState"),
            new ExpectedHook("wand.keybind", "client.wand_input", "forge/client/WandSocketKeybind#clearClientState"),
            new ExpectedHook("wand.core_selector", "client.wand_input", "forge/client/hud/WandCoreSelector#clearClientState"),
            new ExpectedHook("wand.visuals", "client.wand_input", "forge/client/visual/ClientWandVisuals#clearClientState"),
            new ExpectedHook("visual.fx_preview", "client.visual_audio", "forge/client/visual/ClientFxPreview#clearClientState"),
            new ExpectedHook("visual.spell_feedback", "client.visual_audio", "forge/client/visual/ClientSpellFeedback#clearClientState"),
            new ExpectedHook("visual.ritual_fx", "client.visual_audio", "forge/client/visual/RitualClientFx#clearClientState"),
            new ExpectedHook("visual.spell_light_nodes", "client.visual_audio", "forge/client/visual/SpellLightNodes#clearClientState"),
            new ExpectedHook("visual.ancient_cast", "client.visual_audio", "forge/magic/visual/AncientCastVisuals#clearClientState"),
            new ExpectedHook("visual.projectile_trails", "client.visual_audio", "forge/magic/visual/ProjectileTrailEffects#clearClientState"),
            new ExpectedHook("visual.spell_circle_runes", "client.visual_audio", "forge/magic/visual/SpellCircleRuneGraph#clearClientState"),
            new ExpectedHook("visual.spell_circle_world", "client.visual_audio", "forge/magic/visual/SpellCircleWorldGraph#clear"),
            new ExpectedHook("visual.spell_events", "client.visual_audio", "forge/magic/visual/SpellVisualEventHandler#clearClientState"),
            new ExpectedHook("visual.ancient_director", "client.visual_audio", "forge/magic/visual/ancient/AncientFxDirector#clearClientState"),
            new ExpectedHook("visual.rework_director", "client.visual_audio", "forge/magic/visual/rework/ReworkFxDirector#clearClientState"),
            new ExpectedHook("sound.spell_handler", "client.visual_audio", "forge/magic/sound/SpellSoundHandler#clearClientState"),
            new ExpectedHook("state.snapshot_session", "client.atmosphere_post", "state/ClientSnapshotSession#logout"),
            new ExpectedHook("ember.gl43_compute", "client.ember_gpu", "forge/client/worldgen/EmberGl43ComputeBackend#clearClientState")
    );

    private static final List<ExpectedHook> RELOAD_HOOKS = List.of(
            new ExpectedHook("cinematic.reload", "client.brewing_surfaces", "forge/client/cinematic/CinematicClient#registerReloadListener"),
            new ExpectedHook("visual.sage_familiar", "client.brewing_surfaces", "forge/client/visual/SageFamiliarSurfaces#registerReloadListener"),
            new ExpectedHook("client.shared_reloads", "client.brewing_surfaces", "forge/client/ForbiddenClientReloads#registerReloadListeners"),
            new ExpectedHook("codex.resources", "client.codex_projection", "forge/client/codex/CodexHeldBook#registerReloadListeners"),
            new ExpectedHook("post.sanity_composite", "client.atmosphere_post", "forge/client/SanityPostComposite#registerReloadListener")
    );

    private static final List<String> CODEX_RELOAD_DELEGATES = List.of(
            BASE + "forge/client/codex/CodexBookSurface#register",
            BASE + "forge/client/codex/CodexChalkRunes#register",
            BASE + "forge/client/codex/CodexComposedPages#register",
            BASE + "forge/client/codex/CodexGuideText#register",
            BASE + "forge/client/codex/CodexLinkCatalog#register",
            BASE + "forge/client/codex/CodexPageIcons#register",
            BASE + "forge/client/codex/CodexSupplementalGlyphs#register"
    );

    private ClientLifecycleSelfTest() {
    }

    public static void main(String[] args) throws IOException {
        Path classesRoot = args.length > 0
                ? Path.of(args[0])
                : Path.of("build", "classes", "java", "main");
        if (!Files.isDirectory(classesRoot)) {
            throw new IllegalStateException("Compiled classes directory not found: " + classesRoot.toAbsolutePath());
        }

        verifyRegistryBehavior();
        verifyBootstrapBehavior();
        verifyDiagnosticsBehavior();
        int auditedClasses = verifyClientWiringAndContracts(classesRoot);
        System.out.println("ClientLifecycleSelfTest: registry + bootstrap + diagnostics (/fh_client) + " + MODULES.size() + " client modules, "
                + LOGOUT_HOOKS.size() + " logout hooks, " + RELOAD_HOOKS.size() + " reload groups ("
                + CODEX_RELOAD_DELEGATES.size() + " codex delegates), "
                + auditedClasses + " compiled classes audited with 0 scattered subscriptions passed");
    }

    private static void verifyDiagnosticsBehavior() {
        var sampler = new ClientDiagnostics.FrameSampler(4);
        check(sampler.capacity() == 4, "FrameSampler capacity mismatch");
        var empty = sampler.snapshot();
        check(empty.samples() == 0 && empty.totalFrames() == 0 && empty.estimatedFps() == 0.0,
                "Empty FrameSampler snapshot mismatch: " + empty);

        // 5 frames with 20ms, 10ms, 10ms, 40ms intervals and 2ms, 3ms, 4ms, 5ms, 6ms render durations
        long t = 1_000_000_000L;
        long[] intervals = {20_000_000L, 10_000_000L, 10_000_000L, 40_000_000L};
        long[] renders = {2_000_000L, 3_000_000L, 4_000_000L, 5_000_000L, 6_000_000L};
        sampler.beginFrame(t);
        sampler.endFrame(t + renders[0]);
        for (int i = 0; i < intervals.length; i++) {
            t += intervals[i];
            sampler.beginFrame(t);
            sampler.endFrame(t + renders[i + 1]);
        }
        var stats = sampler.snapshot();
        check(stats.samples() == 4 && stats.totalFrames() == 5, "FrameSampler sample count mismatch: " + stats);
        // Window of 4 intervals: [10ms, 10ms, 20ms, 40ms] -> avg=20ms (50 FPS), p95=40ms, max=40ms
        check(stats.avgFrameNanos() == 20_000_000L && stats.p95FrameNanos() == 40_000_000L
                && stats.maxFrameNanos() == 40_000_000L && Math.abs(stats.estimatedFps() - 50.0) < 1e-6,
                "FrameSampler interval stats mismatch: " + stats);
        // Window of last 4 renders: [3ms, 4ms, 5ms, 6ms] -> avg=4.5ms, p95=6ms, max=6ms
        check(stats.avgRenderNanos() == 4_500_000L && stats.p95RenderNanos() == 6_000_000L
                && stats.maxRenderNanos() == 6_000_000L,
                "FrameSampler render duration stats mismatch: " + stats);

        sampler.reset();
        var afterReset = sampler.snapshot();
        check(afterReset.samples() == 0 && afterReset.totalFrames() == 0 && afterReset.avgFrameNanos() == 0L,
                "FrameSampler reset mismatch: " + afterReset);

        // Offline safety of ClientDiagnostics.resetMetrics() & VisualPipeline read-only counters
        ClientDiagnostics.resetMetrics();
        check(ClientDiagnostics.frameStats().samples() == 0 && VisualPipeline.timings().size() == VisualPipeline.registeredGraphCount(),
                "ClientDiagnostics offline reset/VisualPipeline timing contract mismatch");
    }

    private static void verifyRegistryBehavior() {
        List<String> trace = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        var registry = new ForbiddenClientLifecycle.Registry<String, String>((id, err) -> {
            errors.add(id + ":" + err.getMessage());
            if (id.equals("reload_b")) throw new IllegalStateException("handler crash");
        });

        registry.onLogout("logout_a", "mod_a", conn -> trace.add("logout:a:" + conn));
        registry.onLogout("logout_b", "mod_b", conn -> {
            trace.add("logout:b:boom");
            throw new RuntimeException("boom");
        });
        registry.onLogout("logout_c", "mod_c", conn -> trace.add("logout:c:" + conn));
        expectIllegalState(() -> registry.onLogout("logout_a", "other", c -> {}), "logout_a");
        expectIllegalState(() -> registry.replaceLogout("logout_a", "other", c -> {}), "logout_a");
        registry.replaceLogout("logout_a", "mod_a", conn -> trace.add("logout:a_v2:" + conn));

        registry.onReload("reload_a", "mod_a", ev -> trace.add("reload:a:" + ev));
        registry.onReload("reload_b", "mod_b", ev -> {
            trace.add("reload:b:fail");
            throw new IllegalStateException("bad_reload");
        });
        registry.onShutdown("shut_a", "mod_a", () -> trace.add("shut:a"));

        check(registry.logoutIds().equals(List.of("logout_a", "logout_b", "logout_c")), "logout id order");
        check(registry.reloadIds().equals(List.of("reload_a", "reload_b")), "reload id order");
        check(registry.shutdownIds().equals(List.of("shut_a")), "shutdown id order");

        check(registry.runLogout("conn1") == 1, "expected 1 logout failure");
        check(registry.runReload("ev1") == 1, "expected 1 reload failure");
        check(registry.runShutdown() == 0, "expected 0 shutdown failures");
        check(trace.equals(List.of(
                "logout:a_v2:conn1", "logout:b:boom", "logout:c:conn1",
                "reload:a:ev1", "reload:b:fail", "shut:a")), "unexpected trace: " + trace);
        check(errors.equals(List.of("logout_b:boom", "reload_b:bad_reload")), "unexpected errors: " + errors);
    }

    private static void verifyBootstrapBehavior() {
        List<String> order = new ArrayList<>();
        var m2 = ClientModule.setup(new Info("b.setup", 1, Phase.CLIENT_SETUP,
                List.of("a.cap"), List.of(), List.of("b.cap"), List.of("b.out"), List.of("b.rel")),
                () -> order.add("b"));
        var m1 = new ClientModule(new Info("a.construct", 1, Phase.MOD_CONSTRUCT,
                List.of(), List.of(), List.of("a.cap"), List.of("a.out"), List.of()),
                bus -> order.add("a"));
        var bootstrap = new ClientModuleBootstrap(List.of(m2, m1),
                List.of(new LifecycleHook("a.out", "a.construct"), new LifecycleHook("b.out", "b.setup")),
                List.of(new LifecycleHook("b.rel", "b.setup")));
        var plan = bootstrap.plan();
        check(plan.size() == 2 && plan.get(0).id().equals("a.construct") && plan.get(1).id().equals("b.setup"),
                "unexpected client bootstrap plan: " + plan);
        expectIllegalState(bootstrap::registerClientSetup, "registerModConstruction");

        // Cycle rejection
        var cycA = ClientModule.setup(new Info("cyc.a", 1, Phase.CLIENT_SETUP,
                List.of("cyc.b"), List.of(), List.of("cyc.a"), List.of(), List.of()), () -> {});
        var cycB = ClientModule.setup(new Info("cyc.b", 1, Phase.CLIENT_SETUP,
                List.of("cyc.a"), List.of(), List.of("cyc.b"), List.of(), List.of()), () -> {});
        expectIllegalArg(() -> new ClientModuleBootstrap(List.of(cycA, cycB), List.of(), List.of()).plan(), "cycle");

        // Cross-phase reverse dependency rejection
        var badEarly = new ClientModule(new Info("bad.early", 1, Phase.MOD_CONSTRUCT,
                List.of("late.cap"), List.of(), List.of("early.cap"), List.of(), List.of()), bus -> {});
        var late = ClientModule.setup(new Info("late.mod", 1, Phase.CLIENT_SETUP,
                List.of(), List.of(), List.of("late.cap"), List.of(), List.of()), () -> {});
        expectIllegalArg(() -> new ClientModuleBootstrap(List.of(badEarly, late), List.of(), List.of()).plan(), "later");

        // Undeclared hook rejection
        expectIllegalArg(() -> new ClientModuleBootstrap(List.of(m1),
                List.of(new LifecycleHook("a.out", "a.construct"), new LifecycleHook("extra", "a.construct")),
                List.of()).plan(), "Undeclared");
    }

    private static int verifyClientWiringAndContracts(Path classesRoot) throws IOException {
        var plan = AkaishiForbiddenClientSetup.modulePlan();
        check(plan.size() == MODULES.size(), "unexpected client module count: " + plan);
        for (int i = 0; i < MODULES.size(); i++) {
            ExpectedModule expected = MODULES.get(i);
            var actual = plan.get(i);
            check(expected.id().equals(actual.id()) && expected.phase() == actual.phase(),
                    "client module #" + (i + 1) + " expected " + expected + ", got " + actual);
            var expectedLogouts = LOGOUT_HOOKS.stream().filter(h -> h.owner().equals(actual.id())).map(ExpectedHook::id).toList();
            var expectedReloads = RELOAD_HOOKS.stream().filter(h -> h.owner().equals(actual.id())).map(ExpectedHook::id).toList();
            check(actual.logoutHooks().equals(expectedLogouts), "logout hook mismatch for " + actual.id());
            check(actual.reloadHooks().equals(expectedReloads), "reload hook mismatch for " + actual.id());
        }

        check(ForbiddenClientLifecycle.builtinLogoutHooks().equals(
                LOGOUT_HOOKS.stream().map(h -> new LifecycleHook(h.id(), h.owner())).toList()),
                "builtin logout hook inventory mismatch");
        check(ForbiddenClientLifecycle.builtinReloadHooks().equals(
                RELOAD_HOOKS.stream().map(h -> new LifecycleHook(h.id(), h.owner())).toList()),
                "builtin reload hook inventory mismatch");

        ForbiddenClientLifecycle.installBuiltinHooks();
        check(ForbiddenClientLifecycle.logoutHookIds().equals(LOGOUT_HOOKS.stream().map(ExpectedHook::id).toList()),
                "installed logout hooks mismatch");
        check(ForbiddenClientLifecycle.reloadHookIds().equals(RELOAD_HOOKS.stream().map(ExpectedHook::id).toList()),
                "installed reload hooks mismatch");

        // Bytecode wiring checks on AkaishiForbiddenClientSetup, ForbiddenClientLifecycle, and CodexHeldBook
        var setup = scanMethodCalls(classesRoot, CLIENT_SETUP);
        once(setup.get("registerModConstruction(Lnet/minecraftforge/eventbus/api/IEventBus;)V"),
                BOOTSTRAP + "#registerModConstruction", "registerModConstruction");
        once(setup.get("register()V"), BOOTSTRAP + "#registerClientSetup", "register");
        once(setup.get("registerClientNetworkReceivers()V"), BASE + "engine/EngineTableSync#registerClient",
                "registerClientNetworkReceivers -> EngineTableSync.registerClient");
        once(setup.get("<clinit>()V"), LIFECYCLE + "#builtinLogoutHooks", "client logout inventory");
        once(setup.get("<clinit>()V"), LIFECYCLE + "#builtinReloadHooks", "client reload inventory");
        var moduleRefs = setup.getOrDefault("refs:<clinit>()V", List.of());
        check(moduleRefs.equals(MODULES.stream().map(m -> BASE + m.target()).toList()),
                "client module callback refs mismatch: " + moduleRefs);

        var lc = scanMethodCalls(classesRoot, LIFECYCLE);
        var logoutRefs = lc.getOrDefault("refs:builtinLogouts()Ljava/util/List;", List.of());
        check(logoutRefs.equals(LOGOUT_HOOKS.stream().map(h -> BASE + h.target()).toList()),
                "logout callback refs mismatch: " + logoutRefs);
        var reloadRefs = lc.getOrDefault("refs:builtinReloads()Ljava/util/List;", List.of());
        check(reloadRefs.equals(RELOAD_HOOKS.stream().map(h -> BASE + h.target()).toList()),
                "reload callback refs mismatch: " + reloadRefs);
        once(lc.get("handleLoggingOut(Lnet/minecraftforge/client/event/ClientPlayerNetworkEvent$LoggingOut;)V"),
                LIFECYCLE + "$Registry#runLogout", "handleLoggingOut");
        once(lc.get("handleReloadListeners(Lnet/minecraftforge/client/event/RegisterClientReloadListenersEvent;)V"),
                LIFECYCLE + "$Registry#runReload", "handleReloadListeners");
        once(lc.get("handleShutdown(Lnet/minecraftforge/event/GameShuttingDownEvent;)V"),
                LIFECYCLE + "$Registry#runShutdown", "handleShutdown");
        once(lc.get("install(Lnet/minecraftforge/eventbus/api/IEventBus;)V"),
                DIAGNOSTICS + "#install", "ForbiddenClientLifecycle.install -> ClientDiagnostics.install");

        // Verify ClientDiagnostics wires /fh_client command and RenderTickEvent sampler through install()
        var diag = scanMethodCalls(classesRoot, DIAGNOSTICS);
        var diagRefs = diag.getOrDefault("refs:install()V", List.of());
        check(diagRefs.contains(DIAGNOSTICS + "#registerCommands") && diagRefs.contains(DIAGNOSTICS + "#onRenderTick"),
                "ClientDiagnostics.install must wire registerCommands and onRenderTick, got: " + diagRefs);
        check(diag.containsKey("registerCommands(Lnet/minecraftforge/client/event/RegisterClientCommandsEvent;)V"),
                "ClientDiagnostics missing registerCommands(RegisterClientCommandsEvent)");
        check(diag.containsKey("onRenderTick(Lnet/minecraftforge/event/TickEvent$RenderTickEvent;)V"),
                "ClientDiagnostics missing onRenderTick(TickEvent.RenderTickEvent)");

        var codexCalls = scanMethodCalls(classesRoot, CODEX_BOOK)
                .get("registerReloadListeners(Lnet/minecraftforge/client/event/RegisterClientReloadListenersEvent;)V");
        check(codexCalls != null && codexCalls.equals(CODEX_RELOAD_DELEGATES),
                "CodexHeldBook.registerReloadListeners delegates mismatch: " + codexCalls);

        // Full-mod ASM scatter audit: outside visual/ standalone library and ForbiddenClientLifecycle,
        // zero classes may subscribe to LoggingOut or RegisterClientReloadListenersEvent.
        Set<String> scatteredViolations = new LinkedHashSet<>();
        int audited = 0;
        Path packageRoot = classesRoot.resolve("com/example/akaishi");
        try (Stream<Path> stream = Files.walk(packageRoot)) {
            List<Path> classFiles = stream.filter(p -> p.toString().endsWith(".class")).sorted().toList();
            for (Path classFile : classFiles) {
                String internalName = classesRoot.relativize(classFile).toString()
                        .replace('\\', '/').replaceAll("\\.class$", "");
                if (internalName.equals(LIFECYCLE) || internalName.startsWith(LIFECYCLE + "$")
                        || internalName.startsWith(VISUAL_API) || internalName.startsWith(VISUAL_INTERNAL)) {
                    continue;
                }
                audited++;
                scanScatteredSubscriptions(classFile, internalName, scatteredViolations);
            }
        }
        check(scatteredViolations.isEmpty(),
                "Scattered client lifecycle subscriptions found (route via ForbiddenClientLifecycle): " + scatteredViolations);
        return audited;
    }

    private static void scanScatteredSubscriptions(Path classFile, String internalName,
                                                   Set<String> violations) throws IOException {
        try (InputStream in = Files.newInputStream(classFile)) {
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    boolean takesLogout = descriptor.contains("L" + LOGOUT_EVENT + ";");
                    boolean takesReload = descriptor.contains("L" + RELOAD_EVENT + ";");
                    boolean syntheticLambda = (access & Opcodes.ACC_SYNTHETIC) != 0 && name.startsWith("lambda$");
                    if (syntheticLambda && takesLogout) {
                        violations.add(internalName + "#" + name + " (lambda LoggingOut)");
                    }
                    if (syntheticLambda && takesReload) {
                        violations.add(internalName + "#" + name + " (lambda RegisterClientReloadListenersEvent)");
                    }
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                            if (SUBSCRIBE_DESC.equals(desc)) {
                                if (takesLogout) violations.add(internalName + "#" + name + " (@SubscribeEvent LoggingOut)");
                                if (takesReload) violations.add(internalName + "#" + name + " (@SubscribeEvent Reload)");
                            }
                            return null;
                        }

                        @Override
                        public void visitInvokeDynamicInsn(String indyName, String desc,
                                                           Handle bsm, Object... bsmArgs) {
                            for (Object arg : bsmArgs) {
                                if (arg instanceof Handle handle) {
                                    String hDesc = handle.getDesc();
                                    if (hDesc.contains("L" + LOGOUT_EVENT + ";")) {
                                        violations.add(internalName + "#" + name + " -> " + handle.getOwner() + "#" + handle.getName() + " (LoggingOut ref)");
                                    }
                                    if (hDesc.contains("L" + RELOAD_EVENT + ";")
                                            && !internalName.equals(CLIENT_SETUP)) {
                                        violations.add(internalName + "#" + name + " -> " + handle.getOwner() + "#" + handle.getName() + " (Reload ref)");
                                    }
                                }
                            }
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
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
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    List<String> calls = methods.computeIfAbsent(name + descriptor, key -> new ArrayList<>());
                    List<String> refs = methods.computeIfAbsent("refs:" + name + descriptor, key -> new ArrayList<>());
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String methodName,
                                                    String desc, boolean isInterface) {
                            calls.add(owner + "#" + methodName);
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

    private static void expectIllegalState(Runnable op, String token) {
        try {
            op.run();
            throw new AssertionError("Expected IllegalStateException containing: " + token);
        } catch (IllegalStateException expected) {
            check(expected.getMessage() != null && expected.getMessage().contains(token),
                    "Missing token '" + token + "' in: " + expected);
        }
    }

    private static void expectIllegalArg(Runnable op, String token) {
        try {
            op.run();
            throw new AssertionError("Expected IllegalArgumentException containing: " + token);
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage() != null && expected.getMessage().contains(token),
                    "Missing token '" + token + "' in: " + expected);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("ClientLifecycleSelfTest failed: " + message);
        }
    }
}
