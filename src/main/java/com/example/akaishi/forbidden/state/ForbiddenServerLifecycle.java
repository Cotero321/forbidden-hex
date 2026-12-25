package com.example.akaishi.forbidden.state;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.armor.ArmorTraitRuntime;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroMachine;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosSaveProtection;
import com.example.akaishi.forbidden.brewing.BrewingScorchTrails;
import com.example.akaishi.forbidden.ember.EmberFluids;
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
import com.example.akaishi.forbidden.ritual.RitualRuntime;
import com.example.akaishi.forbidden.sanity.SanityEnvironmentSettlement;
import com.example.akaishi.forbidden.wand.WandComboTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 服务端统一生命周期清理总线：
 * <ul>
 *   <li>{@link #onStopping(String, Consumer)} 绑定 {@link ServerStoppingEvent}（世界与实体仍存活、保存尚未结束）；</li>
 *   <li>{@link #onStopped(String, Runnable)} 绑定 {@link ServerStoppedEvent}（世界与存档已落盘卸载，安全清空全部内存会话缓存）。</li>
 * </ul>
 * 按名称幂等注册、按注册顺序确定性执行，并对单条钩子做异常隔离，防止切档或停服时因单个子系统异常导致后续缓存残留。
 */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class ForbiddenServerLifecycle {
    private static final Logger LOGGER = LoggerFactory.getLogger(ForbiddenServerLifecycle.class);
    private static final Registry<MinecraftServer> REGISTRY = new Registry<>((id, error) ->
            LOGGER.error("Server lifecycle cleanup hook '{}' failed; continuing remaining hooks", id, error));

    private ForbiddenServerLifecycle() {
    }

    /** 注册停服前清理钩子（世界尚未卸载）。同 id 重复注册保持原顺序并更新回调。 */
    public static void onStopping(String id, Consumer<MinecraftServer> hook) {
        REGISTRY.onStopping(id, hook);
    }

    /** 注册停服后内存缓存清理钩子（世界与玩家已落盘卸载）。同 id 重复注册保持原顺序并更新回调。 */
    public static void onStopped(String id, Runnable hook) {
        REGISTRY.onStopped(id, hook);
    }

    public static List<String> stoppingHookIds() {
        return REGISTRY.stoppingIds();
    }

    public static List<String> stoppedHookIds() {
        return REGISTRY.stoppedIds();
    }

    /** 统一注册全模组 60 个服务端运行时缓存类的停服清理钩子（幂等，由 {@code AkaishiForbiddenMod.init()} 调用）。 */
    public static void installBuiltinHooks() {
        onStopped("action.network", ActionNetwork::clearAllServerPlayers);
        onStopped("altar.source_energy", SourceEnergyNetwork::clear);
        onStopped("armor.runtime", ArmorTraitRuntime::clearAllServerState);
        onStopped("boss.intro_machine", AgaitolosIntroMachine::clearServerState);
        onStopped("boss.save_protection", AgaitolosSaveProtection::clearServerState);
        onStopped("brewing.scorch_trails", BrewingScorchTrails::clear);
        onStopped("codex.sync", CodexReadingSync::clearAllServerState);
        onStopped("ember.runtime", EmberFluids::clearAllServerState);
        onStopped("ember.compute", EmberComputeService::clearAllServerState);
        onStopped("familiar.runtime", FamiliarFieldSkills::clearAllServerState);
        onStopped("life_altar.drain_warn", AkaishiAltarDrain::clearServerState);
        onStopped("magic.ancient", AncientCastRuntime::clearAllServerState);
        onStopped("magic.cast", MagicCastManager::clearAllServerState);
        onStopped("magic.scheduler", MagicScheduler::clear);
        onStopped("magic.links", MagicLinks::clear);
        onStopped("magic.projectiles", SpellProjectiles::clear);
        onStopped("magic.rework", ReworkServerSessions::clearAllServerState);
        onStopped("nether.ecology_food", CinderFeatherCrowFood::clearServerState);
        onStopped("nether.palace_music", PalaceMusicSync::clearServerState);
        onStopped("ritual.runtime", RitualRuntime::clearAllServerState);
        onStopped("sanity.settlement", SanityEnvironmentSettlement::clearAllServerState);
        onStopped("wand.runtime", WandComboTracker::clearAllServerState);
        onStopped("weapon.combat", ForgedWeaponCombat::clearAllServerState);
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
        private final Map<String, Consumer<S>> stopping = new LinkedHashMap<>();
        private final Map<String, Runnable> stopped = new LinkedHashMap<>();
        private final BiConsumer<String, Throwable> errorHandler;

        public Registry(BiConsumer<String, Throwable> errorHandler) {
            this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        }

        public synchronized void onStopping(String id, Consumer<S> hook) {
            stopping.put(requireId(id), Objects.requireNonNull(hook, "hook"));
        }

        public synchronized void onStopped(String id, Runnable hook) {
            stopped.put(requireId(id), Objects.requireNonNull(hook, "hook"));
        }

        public synchronized List<String> stoppingIds() {
            return List.copyOf(stopping.keySet());
        }

        public synchronized List<String> stoppedIds() {
            return List.copyOf(stopped.keySet());
        }

        public int runStopping(S server) {
            List<Map.Entry<String, Consumer<S>>> snapshot;
            synchronized (this) {
                snapshot = List.copyOf(stopping.entrySet());
            }
            int failures = 0;
            for (var entry : snapshot) {
                try {
                    entry.getValue().accept(server);
                } catch (RuntimeException | Error failure) {
                    failures++;
                    errorHandler.accept(entry.getKey(), failure);
                }
            }
            return failures;
        }

        public int runStopped() {
            List<Map.Entry<String, Runnable>> snapshot;
            synchronized (this) {
                snapshot = List.copyOf(stopped.entrySet());
            }
            int failures = 0;
            for (var entry : snapshot) {
                try {
                    entry.getValue().run();
                } catch (RuntimeException | Error failure) {
                    failures++;
                    errorHandler.accept(entry.getKey(), failure);
                }
            }
            return failures;
        }

        private static String requireId(String id) {
            Objects.requireNonNull(id, "id");
            String trimmed = id.trim();
            if (trimmed.isEmpty()) {
                throw new IllegalArgumentException("Lifecycle hook id must not be blank");
            }
            return trimmed;
        }
    }
}
