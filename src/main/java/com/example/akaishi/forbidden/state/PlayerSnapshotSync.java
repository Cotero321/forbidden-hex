package com.example.akaishi.forbidden.state;

import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Consumer;
import java.util.function.Function;

/** 只供理智和魔力的两个原有逐维回调使用，顺序由各自的注册位置决定。 */
public final class PlayerSnapshotSync {
    private PlayerSnapshotSync() {}

    @FunctionalInterface
    public interface Sender<S> {
        void send(ServerPlayer player, S state, long gameTime);
    }

    public static <S extends SyncedPlayerState> void serverTick(ServerLevel level, ResourceLocation channel,
            int interval, Function<ServerPlayer, S> lookup, Sender<S> sender) {
        long now = level.getGameTime();
        for (ServerPlayer player : level.players()) {
            if (player.isRemoved() || player.serverLevel() != level) continue;
            try {
                S state = lookup.apply(player);
                if (state != null && state.due(now, interval)) {
                    sender.send(player, state, now);
                }
            } catch (RuntimeException error) {
                EngineDiagnostics.failure("player_state", "sync", channel.toString(),
                        "Cannot prepare or submit snapshot", error);
            }
        }
    }

    public static void send(ServerPlayer player, SyncedPlayerState state, long gameTime,
            ResourceLocation channel, Consumer<FriendlyByteBuf> encode) {
        ForbiddenPlayerState owner = ForbiddenPlayerState.of(player);
        if (player.isRemoved() || owner == null || (state != owner.sanity() && state != owner.magic())) return;
        long version = state.requestVersion();
        if (version < 0) return;
        var listener = player.connection;
        if (listener == null || listener.player != player || listener.connection == null
                || !listener.connection.isConnected()) return;
        // 单机接收器在本地安装，远端等到 Architectury 发布了对应频道再发送。
        if (!listener.connection.isMemoryConnection() && !NetworkManager.canPlayerReceive(player, channel)) return;

        FriendlyByteBuf payload = new FriendlyByteBuf(Unpooled.buffer());
        try {
            encode.accept(payload);
            int bytes = payload.readableBytes();
            byte[] snapshot = new byte[bytes];
            payload.getBytes(payload.readerIndex(), snapshot);
            if (state.alreadySent(version, snapshot)) return;

            EngineNetwork.sendToPlayer(player, channel, payload);
            state.submitted(version, gameTime, snapshot);
        } finally {
            // Forge 下 Architectury 9.2.14 将逻辑载荷复制到自己的封包中。
            payload.release();
        }
    }
}
