package com.example.akaishi.forbidden.engine.client;

import com.example.akaishi.forbidden.action.client.pose.ActionPoseEvents;
import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.example.akaishi.forbidden.engine.EngineTableSync;
import com.example.akaishi.forbidden.engine.client.ClientModule.LifecycleHook;
import com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosIntroClientFx;
import com.example.akaishi.forbidden.forge.client.ClientCodexIdentityState;
import com.example.akaishi.forbidden.forge.client.ForbiddenClientReloads;
import com.example.akaishi.forbidden.forge.client.SanityPostComposite;
import com.example.akaishi.forbidden.forge.client.WandSocketKeybind;
import com.example.akaishi.forbidden.forge.client.cinematic.CinematicClient;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldBook;
import com.example.akaishi.forbidden.forge.client.hud.WandCoreSelector;
import com.example.akaishi.forbidden.forge.client.projection.ProjectionClient;
import com.example.akaishi.forbidden.forge.client.visual.ClientFxPreview;
import com.example.akaishi.forbidden.forge.client.visual.ClientSpellFeedback;
import com.example.akaishi.forbidden.forge.client.visual.ClientWandVisuals;
import com.example.akaishi.forbidden.forge.client.visual.RitualClientFx;
import com.example.akaishi.forbidden.forge.client.visual.SageFamiliarSurfaces;
import com.example.akaishi.forbidden.forge.client.visual.SpellLightNodes;
import com.example.akaishi.forbidden.forge.client.worldgen.EmberGl43ComputeBackend;
import com.example.akaishi.forbidden.forge.magic.sound.SpellSoundHandler;
import com.example.akaishi.forbidden.forge.magic.visual.AncientCastVisuals;
import com.example.akaishi.forbidden.forge.magic.visual.ProjectileTrailEffects;
import com.example.akaishi.forbidden.forge.magic.visual.SpellCircleRuneGraph;
import com.example.akaishi.forbidden.forge.magic.visual.SpellCircleWorldGraph;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualEventHandler;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFxDirector;
import com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkFxDirector;
import com.example.akaishi.forbidden.magic.ClientCastState;
import com.example.akaishi.forbidden.nether.PalaceMusicSync;
import com.example.akaishi.forbidden.state.ClientSnapshotSession;
import net.minecraft.network.Connection;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.eventbus.api.IEventBus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 客户端统一生命周期总线（与 {@code ForbiddenServerLifecycle} 对称，严格仅客户端加载）：
 * <ul>
 *   <li>{@link ClientPlayerNetworkEvent.LoggingOut}：退出存档/断线时按注册序清空全部客户端会话镜像与 FX 缓存；</li>
 *   <li>{@link RegisterClientReloadListenersEvent}：统一注册全部宿主/秘典/音频/表面资源重载监听器；</li>
 *   <li>{@link GameShuttingDownEvent}：客户端退出时执行可选停机清理钩子。</li>
 * </ul>
 * 按注册顺序确定性执行，并对单条钩子做异常隔离，防止某一模块异常导致后续状态或 GPU 缓存残留。
 * 内置槽位从装配开始保留，不允许外部抢占或替换。
 */
public final class ForbiddenClientLifecycle {
    private static final Registry<Connection, RegisterClientReloadListenersEvent> REGISTRY = new Registry<>((id, error) ->
            EngineDiagnostics.failure("client.lifecycle", "cleanup", id, error.getClass().getName(), error));
    private static final List<BuiltinLogout> BUILTIN_LOGOUTS = builtinLogouts();
    private static final List<BuiltinReload> BUILTIN_RELOADS = builtinReloads();
    private static boolean installed;
    private static boolean busAttached;

    private ForbiddenClientLifecycle() {
    }

    private record BuiltinLogout(String id, String owner, Consumer<Connection> cleanup) {
        private BuiltinLogout {
            Objects.requireNonNull(cleanup, "Missing logout cleanup for " + owner + ": " + id);
        }
    }

    private record BuiltinReload(String id, String owner, Consumer<RegisterClientReloadListenersEvent> registrar) {
        private BuiltinReload {
            Objects.requireNonNull(registrar, "Missing reload registrar for " + owner + ": " + id);
        }
    }

    private static BuiltinLogout logout(String id, String owner, Runnable cleanup) {
        Objects.requireNonNull(cleanup, "cleanup");
        return new BuiltinLogout(id, owner, ignored -> cleanup.run());
    }

    /** 仅使用静态方法引用，保证离线自检读取内置表时不触发任何客户端单例的静态初始化。 */
    private static List<BuiltinLogout> builtinLogouts() {
        return List.of(
                logout("client.agaitolos_intro", "client.network", AgaitolosIntroClientFx::clearClientState),
                logout("client.palace_music", "client.network", PalaceMusicSync::clearClient),
                logout("client.cast_state", "client.network", ClientCastState::clear),
                logout("client.engine_tables", "client.network", EngineTableSync::clearClientState),
                logout("client.diagnostics", "client.lifecycle", ClientDiagnostics::clearClientState),
                logout("cinematic.playback", "client.brewing_surfaces", CinematicClient::clearClientState),
                logout("action.pose", "client.actions", ActionPoseEvents::onLoggingOut),
                logout("codex.identity", "client.codex_projection", ClientCodexIdentityState::clearClientState),
                logout("codex.held_book", "client.codex_projection", CodexHeldBook::clearClientState),
                logout("projection.client", "client.codex_projection", ProjectionClient::clearClientState),
                logout("wand.keybind", "client.wand_input", WandSocketKeybind::clearClientState),
                logout("wand.core_selector", "client.wand_input", WandCoreSelector::clearClientState),
                logout("wand.visuals", "client.wand_input", ClientWandVisuals::clearClientState),
                logout("visual.fx_preview", "client.visual_audio", ClientFxPreview::clearClientState),
                logout("visual.spell_feedback", "client.visual_audio", ClientSpellFeedback::clearClientState),
                logout("visual.ritual_fx", "client.visual_audio", RitualClientFx::clearClientState),
                logout("visual.spell_light_nodes", "client.visual_audio", SpellLightNodes::clearClientState),
                logout("visual.ancient_cast", "client.visual_audio", AncientCastVisuals::clearClientState),
                logout("visual.projectile_trails", "client.visual_audio", ProjectileTrailEffects::clearClientState),
                logout("visual.spell_circle_runes", "client.visual_audio", SpellCircleRuneGraph::clearClientState),
                logout("visual.spell_circle_world", "client.visual_audio", SpellCircleWorldGraph::clear),
                logout("visual.spell_events", "client.visual_audio", SpellVisualEventHandler::clearClientState),
                logout("visual.ancient_director", "client.visual_audio", AncientFxDirector::clearClientState),
                logout("visual.rework_director", "client.visual_audio", ReworkFxDirector::clearClientState),
                logout("sound.spell_handler", "client.visual_audio", SpellSoundHandler::clearClientState),
                new BuiltinLogout("state.snapshot_session", "client.atmosphere_post", ClientSnapshotSession::logout),
                logout("ember.gl43_compute", "client.ember_gpu", EmberGl43ComputeBackend::clearClientState)
        );
    }

    private static List<BuiltinReload> builtinReloads() {
        return List.of(
                new BuiltinReload("cinematic.reload", "client.brewing_surfaces", CinematicClient::registerReloadListener),
                new BuiltinReload("visual.sage_familiar", "client.brewing_surfaces", SageFamiliarSurfaces::registerReloadListener),
                new BuiltinReload("client.shared_reloads", "client.brewing_surfaces", ForbiddenClientReloads::registerReloadListeners),
                new BuiltinReload("codex.resources", "client.codex_projection", CodexHeldBook::registerReloadListeners),
                new BuiltinReload("post.sanity_composite", "client.atmosphere_post", SanityPostComposite::registerReloadListener)
        );
    }

    public static List<LifecycleHook> builtinLogoutHooks() {
        return BUILTIN_LOGOUTS.stream().map(hook -> new LifecycleHook(hook.id(), hook.owner())).toList();
    }

    public static List<LifecycleHook> builtinReloadHooks() {
        return BUILTIN_RELOADS.stream().map(hook -> new LifecycleHook(hook.id(), hook.owner())).toList();
    }

    /** 离线或运行时安装全部内置槽位（幂等，无总线副作用）。 */
    public static synchronized void installBuiltinHooks() {
        if (installed) return;
        for (BuiltinLogout hook : BUILTIN_LOGOUTS) {
            REGISTRY.onLogout(hook.id(), hook.owner(), hook.cleanup());
        }
        for (BuiltinReload hook : BUILTIN_RELOADS) {
            REGISTRY.onReload(hook.id(), hook.owner(), hook.registrar());
        }
        installed = true;
    }

    /** 客户端模组构造期入口：先装内置槽位，再向 modBus 与 Forge 总线挂接统一监听器。 */
    public static synchronized void install(IEventBus modBus) {
        Objects.requireNonNull(modBus, "modBus");
        installBuiltinHooks();
        if (busAttached) return;
        modBus.addListener(ForbiddenClientLifecycle::handleReloadListeners);
        MinecraftForge.EVENT_BUS.addListener(ForbiddenClientLifecycle::handleLoggingOut);
        MinecraftForge.EVENT_BUS.addListener(ForbiddenClientLifecycle::handleShutdown);
        ClientDiagnostics.install();
        busAttached = true;
    }

    public static void onLogout(String id, String owner, Runnable hook) {
        Objects.requireNonNull(hook, "hook");
        REGISTRY.onLogout(externalLogoutId(id, owner), owner, ignored -> hook.run());
    }

    public static void onReload(String id, String owner, Consumer<RegisterClientReloadListenersEvent> registrar) {
        REGISTRY.onReload(externalReloadId(id, owner), owner, registrar);
    }

    public static void onShutdown(String id, String owner, Runnable hook) {
        REGISTRY.onShutdown(id, owner, hook);
    }

    public static List<String> logoutHookIds() {
        return REGISTRY.logoutIds();
    }

    public static List<String> reloadHookIds() {
        return REGISTRY.reloadIds();
    }

    public static List<String> shutdownHookIds() {
        return REGISTRY.shutdownIds();
    }

    private static String externalLogoutId(String id, String owner) {
        String key = Registry.requireName(id, "id");
        for (BuiltinLogout builtin : BUILTIN_LOGOUTS) {
            if (builtin.id().equals(key)) {
                throw new IllegalStateException("Client logout hook " + key + " reserved by " + builtin.owner()
                        + ", requested by " + owner);
            }
        }
        return key;
    }

    private static String externalReloadId(String id, String owner) {
        String key = Registry.requireName(id, "id");
        for (BuiltinReload builtin : BUILTIN_RELOADS) {
            if (builtin.id().equals(key)) {
                throw new IllegalStateException("Client reload hook " + key + " reserved by " + builtin.owner()
                        + ", requested by " + owner);
            }
        }
        return key;
    }

    static void handleReloadListeners(RegisterClientReloadListenersEvent event) {
        REGISTRY.runReload(event);
    }

    static void handleLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        REGISTRY.runLogout(event.getConnection());
    }

    static void handleShutdown(GameShuttingDownEvent event) {
        REGISTRY.runShutdown();
    }

    /** 纯 Java、零 Minecraft/Forge 依赖的客户端生命周期注册表，供独立单元测试直接验收。 */
    public static final class Registry<C, R> {
        private record Hook<T>(String id, String owner, T callback) {}

        private final Map<String, Hook<Consumer<C>>> logout = new LinkedHashMap<>();
        private final Map<String, Hook<Consumer<R>>> reload = new LinkedHashMap<>();
        private final Map<String, Hook<Runnable>> shutdown = new LinkedHashMap<>();
        private final BiConsumer<String, Throwable> errorHandler;

        public Registry(BiConsumer<String, Throwable> errorHandler) {
            this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        }

        public synchronized void onLogout(String id, String owner, Consumer<C> hook) {
            bind(logout, "logout", id, owner, hook, false);
        }

        public synchronized void replaceLogout(String id, String owner, Consumer<C> hook) {
            bind(logout, "logout", id, owner, hook, true);
        }

        public synchronized void onReload(String id, String owner, Consumer<R> hook) {
            bind(reload, "reload", id, owner, hook, false);
        }

        public synchronized void replaceReload(String id, String owner, Consumer<R> hook) {
            bind(reload, "reload", id, owner, hook, true);
        }

        public synchronized void onShutdown(String id, String owner, Runnable hook) {
            bind(shutdown, "shutdown", id, owner, hook, false);
        }

        public synchronized void replaceShutdown(String id, String owner, Runnable hook) {
            bind(shutdown, "shutdown", id, owner, hook, true);
        }

        private static <T> void bind(Map<String, Hook<T>> hooks, String phase, String id, String owner,
                                     T callback, boolean replace) {
            String key = requireName(id, "id");
            String source = requireName(owner, "owner");
            Objects.requireNonNull(callback, "hook");
            Hook<T> old = hooks.get(key);
            if (old == null) {
                if (replace) {
                    throw new IllegalStateException("Missing client " + phase + " hook " + key + " for " + source);
                }
            } else {
                if (!replace && old.owner().equals(source) && old.callback() == callback) return;
                if (!replace || !old.owner().equals(source)) {
                    throw new IllegalStateException("Conflicting client " + phase + " hook " + key + ": "
                            + old.owner() + " and " + source);
                }
            }
            hooks.put(key, new Hook<>(key, source, callback));
        }

        public synchronized List<String> logoutIds() {
            return List.copyOf(logout.keySet());
        }

        public synchronized List<String> reloadIds() {
            return List.copyOf(reload.keySet());
        }

        public synchronized List<String> shutdownIds() {
            return List.copyOf(shutdown.keySet());
        }

        public int runLogout(C connection) {
            List<Hook<Consumer<C>>> snapshot;
            synchronized (this) {
                snapshot = List.copyOf(logout.values());
            }
            int failures = 0;
            for (var entry : snapshot) {
                try {
                    entry.callback().accept(connection);
                } catch (Throwable error) {
                    if (error instanceof VirtualMachineError || error instanceof ThreadDeath) throw (Error) error;
                    failures++;
                    report(entry.id(), error);
                }
            }
            return failures;
        }

        public int runReload(R registrarEvent) {
            List<Hook<Consumer<R>>> snapshot;
            synchronized (this) {
                snapshot = List.copyOf(reload.values());
            }
            int failures = 0;
            for (var entry : snapshot) {
                try {
                    entry.callback().accept(registrarEvent);
                } catch (Throwable error) {
                    if (error instanceof VirtualMachineError || error instanceof ThreadDeath) throw (Error) error;
                    failures++;
                    report(entry.id(), error);
                }
            }
            return failures;
        }

        public int runShutdown() {
            List<Hook<Runnable>> snapshot;
            synchronized (this) {
                snapshot = List.copyOf(shutdown.values());
            }
            int failures = 0;
            for (var entry : snapshot) {
                try {
                    entry.callback().run();
                } catch (Throwable error) {
                    if (error instanceof VirtualMachineError || error instanceof ThreadDeath) throw (Error) error;
                    failures++;
                    report(entry.id(), error);
                }
            }
            return failures;
        }

        private void report(String id, Throwable error) {
            try {
                errorHandler.accept(id, error);
            } catch (Throwable ignored) {
                if (ignored instanceof VirtualMachineError || ignored instanceof ThreadDeath) throw (Error) ignored;
            }
        }

        private static String requireName(String value, String field) {
            if (value == null || value.isBlank() || !value.equals(value.strip())) {
                throw new IllegalArgumentException("Invalid client lifecycle " + field + ": " + value);
            }
            return value;
        }
    }
}
