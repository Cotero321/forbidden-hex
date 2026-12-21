package com.example.akaishi.forbidden.action.net;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionController;
import com.example.akaishi.forbidden.action.core.ActionHost;
import com.example.akaishi.forbidden.action.core.ActionInstance;
import com.example.akaishi.forbidden.action.core.ActionRegistry;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import dev.architectury.networking.NetworkManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 动作框架 Architectury 网络通道与玩家服务端/客户端控制器管理表。
 *
 * <p>服务端在 {@code AkaishiForbiddenMod#init()} 调用 {@link #register()}，
 * 客户端在 {@code Env.CLIENT} 分支调用 {@link #registerClient()}。
 * 对未实现 {@link ActionHost} 的原版玩家，服务端通过 {@link #playerController(ServerPlayer)} 维护权威控制器，
 * 客户端收包后写入本类维护的轻量镜像表。
 */
public final class ActionNetwork {
    public static final ResourceLocation SYNC_CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "action_sync");

    private static final Map<UUID, ActionController> SERVER_PLAYERS = new ConcurrentHashMap<>();
    private static final Map<Integer, ActionController> CLIENT_MIRRORS = new ConcurrentHashMap<>();
    private static volatile Consumer<EntityActionSyncS2C> clientHook = packet -> { };
    private static boolean registered;
    private static boolean clientRegistered;

    private ActionNetwork() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
    }

    public static void registerClient() {
        if (clientRegistered) {
            return;
        }
        clientRegistered = true;
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, SYNC_CHANNEL, (buffer, context) -> {
            EntityActionSyncS2C packet = EntityActionSyncS2C.decode(buffer);
            if (packet == null) {
                return;
            }
            context.queue(() -> applyClientPacket(context.getPlayer() == null ? null : context.getPlayer().level(), packet));
        });
    }

    public static void setClientHook(@Nullable Consumer<EntityActionSyncS2C> hook) {
        clientHook = hook == null ? packet -> { } : hook;
    }

    /** 获取或创建服务端玩家的权威动作控制器（状态变化时自动向追踪玩家与自身广播）。 */
    public static ActionController playerController(ServerPlayer player) {
        return SERVER_PLAYERS.computeIfAbsent(player.getUUID(), id -> {
            ActionController ctrl = new ActionController();
            ctrl.setSyncListener((channel, instance) -> {
                if (player.level() instanceof ServerLevel level) {
                    Entity current = level.getPlayerByUUID(id);
                    broadcast(current instanceof ServerPlayer active ? active : player, channel, instance);
                }
            });
            return ctrl;
        });
    }

    /** 查询服务端实体（含 {@link ActionHost} 与已激活过的 {@link ServerPlayer}）当前的控制器；无则返回 {@code null}。 */
    @Nullable
    public static ActionController peekServerController(@Nullable Entity entity) {
        if (entity instanceof ActionHost host) {
            return host.actionController();
        }
        if (entity instanceof ServerPlayer player) {
            return SERVER_PLAYERS.get(player.getUUID());
        }
        return null;
    }

    /** 服务端玩家每 tick 推进，若所有通道与缓冲均已空闲则无需额外工作。 */
    public static void tickServerPlayer(ServerPlayer player) {
        ActionController ctrl = SERVER_PLAYERS.get(player.getUUID());
        if (ctrl != null) {
            ctrl.tick(player.serverLevel().getGameTime(), null);
        }
    }

    /** 玩家死亡、跨维度或 Clone 时清空服务端玩家活跃动作并广播取消。 */
    public static void clearServerPlayer(ServerPlayer player) {
        ActionController ctrl = SERVER_PLAYERS.get(player.getUUID());
        if (ctrl != null) {
            ctrl.clearAll();
        }
    }

    /** 玩家登出时释放服务端控制器条目。 */
    public static void removeServerPlayer(UUID playerId) {
        ActionController removed = playerId == null ? null : SERVER_PLAYERS.remove(playerId);
        if (removed != null) {
            removed.setSyncListener(null);
            removed.clearAll();
        }
    }

    /** 服务端停服时清空玩家控制器表。 */
    public static void clearAllServerPlayers() {
        SERVER_PLAYERS.clear();
    }

    /** 向所有追踪 {@code entity} 的真实联机玩家（若自身为玩家则包含自身）广播单通道状态。 */
    public static void broadcast(Entity entity, ActionChannel channel, @Nullable ActionInstance instance) {
        if (entity == null || !(entity.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        EntityActionSyncS2C packet = EntityActionSyncS2C.fromState(
                entity.getId(), channel, instance, serverLevel.getGameTime());
        ServerChunkCache chunkSource = serverLevel.getChunkSource();
        int range = entity.getType().clientTrackingRange() * 16;
        double maxDistSq = (double) range * range;
        List<ServerPlayer> chunkWatchers = chunkSource.chunkMap.getPlayers(entity.chunkPosition(), false);
        boolean sentSelf = false;
        for (ServerPlayer viewer : chunkWatchers) {
            if (viewer == entity) {
                sentSelf = true;
                sendToPlayer(viewer, packet);
            } else if (viewer.distanceToSqr(entity) <= maxDistSq) {
                sendToPlayer(viewer, packet);
            }
        }
        if (!sentSelf && entity instanceof ServerPlayer self) {
            sendToPlayer(self, packet);
        }
    }

    /** 迟到观察者（StartTracking）接入时，补发目标实体（含 ActionHost 与玩家）当前全部活跃通道快照。 */
    public static void syncAllToPlayer(ServerPlayer viewer, Entity target) {
        if (viewer == null || target == null || !(target.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        ActionController controller = peekServerController(target);
        if (controller == null) {
            return;
        }
        long now = serverLevel.getGameTime();
        controller.forEachActive(now, (channel, instance) ->
                sendToPlayer(viewer, EntityActionSyncS2C.fromState(target.getId(), channel, instance, now)));
    }

    public static void sendToPlayer(ServerPlayer player, EntityActionSyncS2C packet) {
        if (player == null || packet == null || player.connection == null
                || player.connection.connection == null || !player.connection.connection.isConnected()) {
            return;
        }
        NetworkManager.sendToPlayer(player, SYNC_CHANNEL, packet.encode());
    }

    /** 供客户端姿态/渲染层查询任意实体的动作控制器（优先实体自身 ActionHost，否则读镜像）。 */
    @Nullable
    public static ActionController clientController(Entity entity) {
        if (entity == null) {
            return null;
        }
        if (entity instanceof ActionHost host) {
            return host.actionController();
        }
        return CLIENT_MIRRORS.get(entity.getId());
    }

    /** 客户端实体离场或移除时清理其动作镜像。 */
    public static void evictClientEntity(int entityId) {
        ActionController removed = CLIENT_MIRRORS.remove(entityId);
        if (removed != null) {
            removed.clearAll();
        }
    }

    /** 客户端周期清理已过期的镜像条目，防止丢包或实体销毁后残留。 */
    public static void pruneExpiredMirrors(long clientGameTime) {
        CLIENT_MIRRORS.entrySet().removeIf(entry -> {
            ActionController controller = entry.getValue();
            controller.pruneExpired(clientGameTime);
            return !controller.isAnyBusy();
        });
    }

    /** 客户端登出或切换世界时清空镜像表。 */
    public static void clearClientMirrors() {
        CLIENT_MIRRORS.clear();
    }

    static long resolveClientStartGameTime(@Nullable Level level, EntityActionSyncS2C packet) {
        if (level == null || packet.actionId() == null) {
            return packet.startGameTime();
        }
        long localNow = level.getGameTime();
        long localElapsed = localNow - packet.startGameTime();
        if (localElapsed < 0L || Math.abs(localElapsed - packet.elapsedTicks()) > 2L) {
            return localNow - packet.elapsedTicks();
        }
        return packet.startGameTime();
    }

    static void applyClientPacket(@Nullable Level level, EntityActionSyncS2C packet) {
        ActionSpec spec = packet.actionId() == null ? null : ActionRegistry.get(packet.actionId());
        ActionController target = null;
        if (level != null) {
            Entity entity = level.getEntity(packet.entityId());
            if (entity instanceof ActionHost host) {
                target = host.actionController();
            }
        }
        if (target == null) {
            if (spec == null) {
                target = CLIENT_MIRRORS.get(packet.entityId());
            } else {
                target = CLIENT_MIRRORS.computeIfAbsent(packet.entityId(), ignored -> new ActionController());
            }
        }
        if (target != null) {
            long effectiveStart = resolveClientStartGameTime(level, packet);
            target.applyRemoteSync(packet.channel(), spec, effectiveStart, packet.rate(), packet.variant());
            if (spec == null && !target.isAnyBusy()) {
                CLIENT_MIRRORS.remove(packet.entityId(), target);
            }
        }
        clientHook.accept(packet);
    }
}
