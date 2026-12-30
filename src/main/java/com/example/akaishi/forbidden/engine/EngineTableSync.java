package com.example.akaishi.forbidden.engine;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionCueOverrides;
import dev.architectury.networking.NetworkManager;
import dev.architectury.networking.transformers.SplitPacketTransformer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.event.EventNetworkChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 可重载引擎表的服务端重载接线、S2C 同步协议与双端会话清理（纯公共代码，零客户端引用）。
 * <ul>
 *   <li>全部出站流量经 {@link EngineNetwork#sendSplit} 统一计数与分片；</li>
 *   <li>单人内存连接直接跳过无意义的序列化，多人仅下发相对内置发生变化的双端表；</li>
 *   <li>停服（{@link #clearServerState()}）与客户端断线（{@link #clearClientState()}）统一回退内置基线。</li>
 * </ul>
 */
public final class EngineTableSync {
    public static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "engine_tables_sync");
    public static final ResourceLocation ACTION_CUES_CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "action_cues_sync");
    private static final ResourceLocation PROTOCOL_ID = new ResourceLocation(AkaishiMod.MOD_ID, "engine_tables_protocol");
    private static final String PROTOCOL_VERSION = "1";

    private static final AtomicBoolean REGISTERED = new AtomicBoolean(false);
    private static final AtomicBoolean CLIENT_REGISTERED = new AtomicBoolean(false);
    private static final SplitPacketTransformer OUTBOUND = new SplitPacketTransformer();
    private static final SplitPacketTransformer ACTION_CUES_OUTBOUND = new SplitPacketTransformer();
    private static volatile SplitPacketTransformer inbound = new SplitPacketTransformer();
    private static volatile SplitPacketTransformer actionCuesInbound = new SplitPacketTransformer();
    private static volatile EventNetworkChannel protocol;

    private EngineTableSync() {
    }

    /** 通用/服务端装配期调用：激活全部可重载表注册、声明协议版本并挂接数据包重载与同步事件。 */
    public static void register() {
        ReloadableEngineRegistry.ensureAllRegistered();
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        protocol = NetworkRegistry.ChannelBuilder.named(PROTOCOL_ID)
                .networkProtocolVersion(() -> PROTOCOL_VERSION)
                .clientAcceptedVersions(PROTOCOL_VERSION::equals)
                .serverAcceptedVersions(PROTOCOL_VERSION::equals)
                .eventNetworkChannel();
        MinecraftForge.EVENT_BUS.addListener(EngineTableSync::onAddReloadListeners);
        MinecraftForge.EVENT_BUS.addListener(EngineTableSync::onDatapackSync);
    }

    /** 客户端构造期（{@code client.network} 模块）注册 S2C 接收器。 */
    public static void registerClient() {
        ReloadableEngineRegistry.ensureAllRegistered();
        if (!CLIENT_REGISTERED.compareAndSet(false, true)) {
            return;
        }
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buf, context) -> {
            SplitPacketTransformer session = inbound;
            session.inbound(NetworkManager.Side.S2C, CHANNEL, buf, context, (side, id, payload) -> {
                byte[] bytes = new byte[payload.readableBytes()];
                payload.readBytes(bytes);
                context.queue(() -> {
                    if (session != inbound) {
                        return;
                    }
                    try {
                        ReloadableEngineRegistry.applySyncPayload(bytes);
                    } catch (RuntimeException failure) {
                        EngineDiagnostics.failure("engine.table", "sync_apply", CHANNEL.toString(),
                                failure.getMessage(), failure);
                    }
                });
            });
        });
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, ACTION_CUES_CHANNEL, (buf, context) -> {
            SplitPacketTransformer session = actionCuesInbound;
            session.inbound(NetworkManager.Side.S2C, ACTION_CUES_CHANNEL, buf, context, (side, id, payload) -> {
                byte[] bytes = new byte[payload.readableBytes()];
                payload.readBytes(bytes);
                context.queue(() -> {
                    if (session != actionCuesInbound) {
                        return;
                    }
                    try {
                        ActionCueOverrides.applySyncPayload(bytes);
                    } catch (RuntimeException failure) {
                        EngineDiagnostics.failure("action.cue", "sync_apply", ACTION_CUES_CHANNEL.toString(),
                                failure.getMessage(), failure);
                    }
                });
            });
        });
    }

    static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(EngineTableReloadListener.INSTANCE);
    }

    static void onDatapackSync(OnDatapackSyncEvent event) {
        ServerPlayer single = event.getPlayer();
        List<ServerPlayer> candidates = single == null ? event.getPlayerList().getPlayers() : List.of(single);
        if (candidates.isEmpty()) {
            return;
        }
        List<ServerPlayer> remote = new ArrayList<>(candidates.size());
        for (ServerPlayer player : candidates) {
            if (player.connection == null) continue;
            var connection = player.connection.connection;
            if (connection == null || !connection.isConnected() || connection.isMemoryConnection()) continue;
            if (protocol != null && !protocol.isRemotePresent(connection)) continue;
            remote.add(player);
        }
        if (remote.isEmpty()) {
            return;
        }
        try {
            byte[] payload = ReloadableEngineRegistry.encodeSyncPayload();
            EngineNetwork.sendSplit(OUTBOUND, remote, CHANNEL, payload);
        } catch (RuntimeException failure) {
            EngineDiagnostics.failure("engine.table", "sync_send", CHANNEL.toString(),
                    failure.getMessage(), failure);
        }
        sendActionCueSync(remote);
    }

    private static void sendActionCueSync(List<ServerPlayer> remote) {
        try {
            byte[] payload = ActionCueOverrides.encodeSyncPayload();
            EngineNetwork.sendSplit(ACTION_CUES_OUTBOUND, remote, ACTION_CUES_CHANNEL, payload);
        } catch (RuntimeException failure) {
            EngineDiagnostics.failure("action.cue", "sync_send", ACTION_CUES_CHANNEL.toString(),
                    failure.getMessage(), failure);
        }
    }

    /** 服务端停服清理：恢复全部可重载引擎表与 ActionCue 覆盖至内置基线。 */
    public static void clearServerState() {
        ReloadableEngineRegistry.resetAllToBuiltin();
        ActionCueOverrides.resetToBuiltin();
    }

    /** 客户端退档/断线清理：重置入站分片器并恢复全部可重载引擎表与 ActionCue 覆盖至内置基线。 */
    public static void clearClientState() {
        inbound = new SplitPacketTransformer();
        actionCuesInbound = new SplitPacketTransformer();
        ReloadableEngineRegistry.resetAllToBuiltin();
        ActionCueOverrides.resetToBuiltin();
    }
}
