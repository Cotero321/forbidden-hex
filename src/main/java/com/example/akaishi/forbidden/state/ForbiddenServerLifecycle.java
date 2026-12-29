package com.example.akaishi.forbidden.state;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.armor.ArmorTraitRuntime;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroMachine;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosSaveProtection;
import com.example.akaishi.forbidden.brewing.BrewingScorchTrails;
import com.example.akaishi.forbidden.ember.EmberFluids;
import com.example.akaishi.forbidden.engine.CommonModule.StoppedHook;
import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.example.akaishi.forbidden.engine.EngineTableSync;
import com.example.akaishi.forbidden.familiar.FamiliarFieldSkills;
import com.example.akaishi.forbidden.forge.CodexReadingSync;
import com.example.akaishi.forbidden.forge.weapon.ForgedWeaponCombat;
import com.example.akaishi.forbidden.life.altar.AkaishiAltarDrain;
import com.example.akaishi.forbidden.magic.ancient.AncientCastRuntime;
import com.example.akaishi.forbidden.magic.cast.MagicCastManager;
import com.example.akaishi.forbidden.magic.exec.MagicScheduler;
import com.example.akaishi.forbidden.magic.link.MagicLinks;
import com.example.akaishi.forbidden.magic.projectile.SpellProjectiles;
import com.example.akaishi.forbidden.magic.rework.ReworkServerSessions;
import com.example.akaishi.forbidden.nether.PalaceMusicSync;
import com.example.akaishi.forbidden.nether.ecology.CinderFeatherCrowFood;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberComputeService;
import com.example.akaishi.forbidden.projection.ProjectionApi;
import com.example.akaishi.forbidden.ritual.RitualRuntime;
import com.example.akaishi.forbidden.sanity.SanityEnvironmentSettlement;
import com.example.akaishi.forbidden.wand.WandComboTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 服务端统一生命周期清理总线：
 * <ul>
 *   <li>{@link ServerStoppingEvent}：世界与实体仍存活、保存尚未结束。</li>
 *   <li>{@link ServerStoppedEvent}：世界与存档已落盘卸载，清空内存会话缓存。</li>
 * </ul>
 * 按注册顺序执行，单条异常不影响后续钩子。内置停服槽位从装配开始保留，不允许外部抢占或替换。
 */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class ForbiddenServerLifecycle {
    private static final Registry<MinecraftServer> REGISTRY = new Registry<>((id, error) ->
            EngineDiagnostics.failure("server.lifecycle", "cleanup", id, error.getClass().getName(), error));
    private static final List<Builtin> BUILTINS = builtins();
    private static boolean installed;

    private ForbiddenServerLifecycle() {
    }

    private record Builtin(String id, String owner, Runnable cleanup) {
        private Builtin {
            Objects.requireNonNull(cleanup, "Missing cleanup for " + owner + ": " + id);
        }
    }

    private static List<Builtin> builtins() {
        return List.of(
                new Builtin("action.network", "action.network", ActionNetwork::clearAllServerPlayers),
                new Builtin("altar.source_energy", "content.base", SourceEnergyNetwork::clear),
                new Builtin("armor.runtime", "content.base", ArmorTraitRuntime::clearAllServerState),
                new Builtin("boss.intro_machine", "common.setup", AgaitolosIntroMachine::clearServerState),
                new Builtin("boss.save_protection", "common.setup", AgaitolosSaveProtection::clearServerState),
                new Builtin("brewing.scorch_trails", "common.setup", BrewingScorchTrails::clear),
                new Builtin("codex.sync", "codex.sync", CodexReadingSync::clearAllServerState),
                new Builtin("ember.runtime", "content.base", EmberFluids::clearAllServerState),
                new Builtin("ember.compute", "content.base", EmberComputeService::clearAllServerState),
                new Builtin("familiar.runtime", "content.base", FamiliarFieldSkills::clearAllServerState),
                new Builtin("life_altar.drain_warn", "content.base", AkaishiAltarDrain::clearServerState),
                new Builtin("magic.ancient", "common.runtime", AncientCastRuntime::clearAllServerState),
                new Builtin("magic.cast", "common.runtime", MagicCastManager::clearAllServerState),
                new Builtin("magic.scheduler", "common.runtime", MagicScheduler::clear),
                new Builtin("magic.links", "common.runtime", MagicLinks::clear),
                new Builtin("magic.projectiles", "common.runtime", SpellProjectiles::clear),
                new Builtin("magic.rework", "common.runtime", ReworkServerSessions::clearAllServerState),
                new Builtin("nether.ecology_food", "content.base", CinderFeatherCrowFood::clearServerState),
                new Builtin("nether.palace_music", "common.runtime", PalaceMusicSync::clearServerState),
                new Builtin("ritual.runtime", "ritual.content", RitualRuntime::clearAllServerState),
                new Builtin("sanity.settlement", "common.runtime", SanityEnvironmentSettlement::clearAllServerState),
                new Builtin("wand.runtime", "common.setup", WandComboTracker::clearAllServerState),
                new Builtin("weapon.combat", "action.builtins", ForgedWeaponCombat::clearAllServerState),
                new Builtin("projection.data", "codex.projection", ForbiddenServerLifecycle::clearServerProjections),
                new Builtin("engine.diagnostics", "common.runtime", EngineDiagnostics::clearServerState),
                new Builtin("engine.tables", "common.runtime", EngineTableSync::clearServerState)
        );
    }

    private static void clearServerProjections() {
        ProjectionApi.installData(false, ProjectionApi.DataSet.EMPTY);
    }

    /** 装配校验和安装共用同一份有序表，不提前执行回调。 */
    public static List<StoppedHook> builtinStoppedHooks() {
        return BUILTINS.stream().map(hook -> new StoppedHook(hook.id(), hook.owner())).toList();
    }

    public static synchronized void installBuiltinHooks() {
        if (installed) return;
        for (Builtin hook : BUILTINS) {
            REGISTRY.onStopped(hook.id(), hook.owner(), hook.cleanup());
        }
        installed = true;
    }

    public static void onStopping(String id, String owner, Consumer<MinecraftServer> hook) {
        REGISTRY.onStopping(id, owner, hook);
    }

    public static void replaceStopping(String id, String owner, Consumer<MinecraftServer> hook) {
        REGISTRY.replaceStopping(id, owner, hook);
    }

    public static void onStopped(String id, String owner, Runnable hook) {
        REGISTRY.onStopped(externalId(id, owner), owner, hook);
    }

    public static void replaceStopped(String id, String owner, Runnable hook) {
        REGISTRY.replaceStopped(externalId(id, owner), owner, hook);
    }

    private static String externalId(String id, String owner) {
        String key = Registry.requireName(id, "id");
        for (Builtin builtin : BUILTINS) {
            if (builtin.id().equals(key)) {
                throw new IllegalStateException("Stopped hook " + key + " reserved by " + builtin.owner()
                        + ", requested by " + owner);
            }
        }
        return key;
    }

    public static List<String> stoppingHookIds() {
        return REGISTRY.stoppingIds();
    }

    public static List<String> stoppedHookIds() {
        return REGISTRY.stoppedIds();
    }

    @SubscribeEvent
    public static void handleServerStopping(ServerStoppingEvent event) {
        REGISTRY.runStopping(event.getServer());
    }

    @SubscribeEvent
    public static void handleServerStopped(ServerStoppedEvent event) {
        REGISTRY.runStopped();
    }

    /** 纯 Java、零 Minecraft 类依赖的生命周期注册表，可直接用于脱离游戏环境的独立单元测试。 */
    public static final class Registry<S> {
        private record Hook<T>(String id, String owner, T callback) {}

        private final Map<String, Hook<Consumer<S>>> stopping = new LinkedHashMap<>();
        private final Map<String, Hook<Runnable>> stopped = new LinkedHashMap<>();
        private final BiConsumer<String, Throwable> errorHandler;

        public Registry(BiConsumer<String, Throwable> errorHandler) {
            this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        }

        public synchronized void onStopping(String id, String owner, Consumer<S> hook) {
            bind(stopping, "stopping", id, owner, hook, false);
        }

        public synchronized void onStopped(String id, String owner, Runnable hook) {
            bind(stopped, "stopped", id, owner, hook, false);
        }

        public synchronized void replaceStopping(String id, String owner, Consumer<S> hook) {
            bind(stopping, "stopping", id, owner, hook, true);
        }

        public synchronized void replaceStopped(String id, String owner, Runnable hook) {
            bind(stopped, "stopped", id, owner, hook, true);
        }

        // 同一来源重复提交同一回调对象只登记一次。显式替换只允许原来源修改本阶段已有槽位。
        private static <T> void bind(Map<String, Hook<T>> hooks, String phase, String id, String owner,
                                     T callback, boolean replace) {
            String key = requireName(id, "id");
            String source = requireName(owner, "owner");
            Objects.requireNonNull(callback, "hook");
            Hook<T> old = hooks.get(key);
            if (old == null) {
                if (replace) {
                    throw new IllegalStateException("Missing " + phase + " hook " + key + " for " + source);
                }
            } else {
                if (!replace && old.owner().equals(source) && old.callback() == callback) return;
                if (!replace || !old.owner().equals(source)) {
                    throw new IllegalStateException("Conflicting " + phase + " hook " + key + ": "
                            + old.owner() + " and " + source);
                }
            }
            hooks.put(key, new Hook<>(key, source, callback));
        }

        public synchronized List<String> stoppingIds() {
            return List.copyOf(stopping.keySet());
        }

        public synchronized List<String> stoppedIds() {
            return List.copyOf(stopped.keySet());
        }

        public int runStopping(S server) {
            List<Hook<Consumer<S>>> snapshot;
            synchronized (this) {
                snapshot = List.copyOf(stopping.values());
            }
            int failures = 0;
            for (var entry : snapshot) {
                try {
                    entry.callback().accept(server);
                } catch (RuntimeException | Error failure) {
                    failures++;
                    reportFailure(entry.id(), failure);
                }
            }
            return failures;
        }

        public int runStopped() {
            List<Hook<Runnable>> snapshot;
            synchronized (this) {
                snapshot = List.copyOf(stopped.values());
            }
            int failures = 0;
            for (var entry : snapshot) {
                try {
                    entry.callback().run();
                } catch (RuntimeException | Error failure) {
                    failures++;
                    reportFailure(entry.id(), failure);
                }
            }
            return failures;
        }

        private void reportFailure(String id, Throwable failure) {
            try {
                errorHandler.accept(id, failure);
            } catch (RuntimeException | Error ignored) {
                // 即使错误处理器失效，也继续清理。失败仍计入本阶段返回值。
            }
        }

        private static String requireName(String value, String field) {
            String trimmed = Objects.requireNonNull(value, field).trim();
            if (trimmed.isEmpty()) {
                throw new IllegalArgumentException("Lifecycle hook " + field + " must not be blank");
            }
            return trimmed;
        }
    }
}
