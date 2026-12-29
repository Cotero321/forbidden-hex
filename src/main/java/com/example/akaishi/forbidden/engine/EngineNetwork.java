package com.example.akaishi.forbidden.engine;

import dev.architectury.networking.NetworkManager;
import dev.architectury.networking.transformers.SplitPacketTransformer;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * 模组统一网络发包与 C2S 接收统计门面（纯公共代码，零客户端类引用）。
 *
 * <p>保留 Architectury 9.2.14 / Forge 47.4.10 原有缓冲区所有权与连接守卫语义，
 * 仅在发送和入站边界统一记录 {@link EngineDiagnostics} 流量与拒包指标。</p>
 */
public final class EngineNetwork {
    private EngineNetwork() {
    }

    /** 服务端向单个玩家发送 S2C 载荷，并记录出站包数与逻辑字节数。 */
    public static void sendToPlayer(ServerPlayer player, ResourceLocation channel, FriendlyByteBuf buffer) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(buffer, "buffer");
        int bytes = buffer.readableBytes();
        NetworkManager.sendToPlayer(player, channel, buffer);
        EngineDiagnostics.sent(channel, bytes);
    }

    /** 服务端向一组玩家发送 S2C 载荷，并按实际接收者人数统计出站字节数。 */
    public static void sendToPlayers(Iterable<ServerPlayer> players, ResourceLocation channel, FriendlyByteBuf buffer) {
        Objects.requireNonNull(players, "players");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(buffer, "buffer");
        Collection<ServerPlayer> recipients;
        if (players instanceof Collection<ServerPlayer> col) {
            recipients = col;
        } else {
            List<ServerPlayer> copy = new ArrayList<>();
            for (ServerPlayer player : players) {
                copy.add(player);
            }
            recipients = copy;
        }
        if (recipients.isEmpty()) {
            return;
        }
        int bytes = buffer.readableBytes();
        NetworkManager.sendToPlayers(recipients, channel, buffer);
        EngineDiagnostics.sent(channel, bytes, recipients.size());
    }

    /** 使用分片转换器向单个玩家发送大载荷 S2C 快照，并按原始逻辑字节数入账。 */
    public static void sendSplit(SplitPacketTransformer splitter, ServerPlayer player,
                                 ResourceLocation channel, byte[] payload) {
        Objects.requireNonNull(splitter, "splitter");
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(payload, "payload");
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(payload));
        splitter.outbound(NetworkManager.Side.S2C, channel, buffer,
                (side, id, part) -> NetworkManager.sendToPlayer(player, id, part));
        EngineDiagnostics.sent(channel, payload.length);
    }

    /** 使用分片转换器向多名玩家广播大载荷 S2C 快照，并按原始逻辑字节数×接收人数入账。 */
    public static void sendSplit(SplitPacketTransformer splitter, Collection<ServerPlayer> players,
                                 ResourceLocation channel, byte[] payload) {
        Objects.requireNonNull(splitter, "splitter");
        Objects.requireNonNull(players, "players");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(payload, "payload");
        if (players.isEmpty()) {
            return;
        }
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(payload));
        splitter.outbound(NetworkManager.Side.S2C, channel, buffer,
                (side, id, part) -> NetworkManager.sendToPlayers(players, id, part));
        EngineDiagnostics.sent(channel, payload.length, players.size());
    }

    /** 向所有追踪目标实体的客户端广播 S2C 载荷，并记录广播载荷字节数。 */
    public static void sendToTracking(Entity target, ResourceLocation channel, FriendlyByteBuf buffer) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(buffer, "buffer");
        int bytes = buffer.readableBytes();
        PacketDistributor.TRACKING_ENTITY.with(() -> target)
                .send(NetworkManager.toPacket(NetworkManager.Side.S2C, channel, buffer));
        EngineDiagnostics.sent(channel, bytes);
    }

    /** 客户端向服务端发送 C2S 载荷，并记录客户端出站包数与字节数。 */
    public static void sendToServer(ResourceLocation channel, FriendlyByteBuf buffer) {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(buffer, "buffer");
        int bytes = buffer.readableBytes();
        NetworkManager.sendToServer(channel, buffer);
        EngineDiagnostics.sentToServer(channel, bytes);
    }

    /** 服务端注册 C2S 接收器，在进入业务解码前自动统计入站包数与载荷字节数。 */
    public static void registerC2S(ResourceLocation channel, NetworkManager.NetworkReceiver receiver) {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(receiver, "receiver");
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, channel, (buf, context) -> {
            EngineDiagnostics.receivedC2S(channel, buf.readableBytes());
            receiver.receive(buf, context);
        });
    }

    /** 在服务端 C2S 解码或权限校验拒绝非法包时递增拒包计数。 */
    public static void rejectC2S(ResourceLocation channel, String reason) {
        EngineDiagnostics.rejectedC2S(channel, reason);
    }
}
