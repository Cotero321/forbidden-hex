package com.example.akaishi.forbidden.cinematic.net;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.cinematic.CinematicResult;
import com.example.akaishi.forbidden.cinematic.StageAnchor;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.NetworkRegistry;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

public final class CinematicNetwork {
    private static final ResourceLocation PROTOCOL = channel("protocol");
    private static final String PROTOCOL_VERSION = "3";
    private static final ResourceLocation START = channel("start");
    private static final ResourceLocation SYNC = channel("sync");
    private static final ResourceLocation ACTORS = channel("actors");
    private static final ResourceLocation END = channel("end");
    private static final ResourceLocation SOUND = channel("sound");
    private static final ResourceLocation SKIP = channel("skip");
    private static final ResourceLocation VIEWER_FALLBACK = channel("viewer_fallback");
    private static final ResourceLocation PREVIEW_START = channel("preview_start");
    private static final ResourceLocation PREVIEW_CLOCK = channel("preview_clock");

    private CinematicNetwork() {}

    public static void registerServer(BiConsumer<ServerPlayer, CinematicSkipC2S> skip,
                                      BiConsumer<ServerPlayer, java.util.UUID> fallback) {
        // Advertise the complete cinematic packet contract on both physical sides during Forge login.
        NetworkRegistry.ChannelBuilder.named(PROTOCOL)
                .networkProtocolVersion(() -> PROTOCOL_VERSION)
                .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL_VERSION))
                .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL_VERSION))
                .eventNetworkChannel();
        EngineNetwork.registerC2S(SKIP, (buffer, context) -> {
            if (buffer.readableBytes() != 16) {
                EngineNetwork.rejectC2S(SKIP, "invalid_length");
                return;
            }
            CinematicSkipC2S packet = new CinematicSkipC2S(buffer.readUUID());
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) skip.accept(player, packet);
            });
        });
        EngineNetwork.registerC2S(VIEWER_FALLBACK, (buffer, context) -> {
            if (buffer.readableBytes() != 16) {
                EngineNetwork.rejectC2S(VIEWER_FALLBACK, "invalid_length");
                return;
            }
            var sessionId = buffer.readUUID();
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) fallback.accept(player, sessionId);
            });
        });
    }

    public static void registerClient(Consumer<CinematicStartS2C> start, Consumer<CinematicSyncS2C> sync,
                                      Consumer<CinematicActorsS2C> actors, Consumer<CinematicEndS2C> end,
                                      Consumer<CinematicStartS2C> previewStart,
                                      Consumer<CinematicPreviewClockS2C> previewClock,
                                      Consumer<CinematicSoundS2C> sound) {
        receive(START, CinematicNetwork::readStart, start);
        receive(SYNC, buf -> new CinematicSyncS2C(buf.readUUID(), buf.readVarInt()), sync);
        receive(ACTORS, buf -> new CinematicActorsS2C(buf.readUUID(),
                buf.readMap(FriendlyByteBuf::readVarInt, FriendlyByteBuf::readVarInt)), actors);
        receive(END, buf -> new CinematicEndS2C(buf.readUUID(), buf.readEnum(CinematicResult.class)), end);
        receive(SOUND, buf -> new CinematicSoundS2C(buf.readUUID(), buf.readVarInt(),
                buf.readResourceLocation(), buf.readFloat(), new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble())), sound);
        receive(PREVIEW_START, CinematicNetwork::readStart, previewStart);
        receive(PREVIEW_CLOCK, buf -> new CinematicPreviewClockS2C(
                buf.readUUID(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean()), previewClock);
    }

    public static void send(ServerPlayer viewer, CinematicStartS2C packet) {
        sendStart(viewer, START, packet);
    }

    public static boolean supportsPreview(ServerPlayer viewer) {
        return supportsClientboundPackets(viewer);
    }

    public static void sendPreviewStart(ServerPlayer viewer, CinematicStartS2C packet) {
        sendStart(viewer, PREVIEW_START, packet);
    }

    private static void sendStart(ServerPlayer viewer, ResourceLocation channel, CinematicStartS2C packet) {
        send(viewer, channel, buf -> {
            buf.writeUUID(packet.sessionId());
            buf.writeResourceLocation(packet.definitionId());
            buf.writeLong(packet.startGameTime());
            buf.writeVarInt(packet.clipTick());
            Vec3 position = packet.anchor().position();
            buf.writeDouble(position.x).writeDouble(position.y).writeDouble(position.z).writeFloat(packet.anchor().yaw()).writeBoolean(packet.anchor().throneHall());
            buf.writeMap(packet.actorIds(), FriendlyByteBuf::writeUtf, FriendlyByteBuf::writeVarInt);
            buf.writeBoolean(packet.canSkip());
            buf.writeVarInt(packet.holdTicks());
            buf.writeResourceLocation(packet.animation());
            buf.writeUtf(packet.clip());
            buf.writeVarInt(packet.durationTicks());
            buf.writeDouble(packet.stageScale());
        });
    }

    public static void send(ServerPlayer viewer, CinematicPreviewClockS2C packet) {
        send(viewer, PREVIEW_CLOCK, buf -> {
            buf.writeUUID(packet.sessionId());
            buf.writeVarInt(packet.clipTick());
            buf.writeBoolean(packet.paused());
            buf.writeBoolean(packet.seek());
        });
    }

    public static void send(ServerPlayer viewer, CinematicSyncS2C packet) {
        send(viewer, SYNC, buf -> {
            buf.writeUUID(packet.sessionId());
            buf.writeVarInt(packet.clipTick());
        });
    }

    public static void send(ServerPlayer viewer, CinematicActorsS2C packet) {
        send(viewer, ACTORS, buf -> {
            buf.writeUUID(packet.sessionId());
            buf.writeMap(packet.decoys(), FriendlyByteBuf::writeVarInt, FriendlyByteBuf::writeVarInt);
        });
    }

    public static void send(ServerPlayer viewer, CinematicEndS2C packet) {
        send(viewer, END, buf -> {
            buf.writeUUID(packet.sessionId());
            buf.writeEnum(packet.result());
        });
    }

    public static void send(ServerPlayer viewer, CinematicSoundS2C packet) {
        send(viewer, SOUND, buf -> {
            buf.writeUUID(packet.sessionId()).writeVarInt(packet.tick());
            buf.writeResourceLocation(packet.sound()).writeFloat(packet.volume());
            Vec3 origin = packet.origin();
            buf.writeDouble(origin.x).writeDouble(origin.y).writeDouble(origin.z);
        });
    }

    public static void send(CinematicSkipC2S packet) {
        if (!NetworkManager.canServerReceive(SKIP)) return;
        var buffer = new FriendlyByteBuf(Unpooled.buffer(16));
        buffer.writeUUID(packet.sessionId());
        EngineNetwork.sendToServer(SKIP, buffer);
    }

    public static void reportViewerFallback(java.util.UUID sessionId) {
        if (!NetworkManager.canServerReceive(VIEWER_FALLBACK)) return;
        var buffer = new FriendlyByteBuf(Unpooled.buffer(16));
        buffer.writeUUID(sessionId);
        EngineNetwork.sendToServer(VIEWER_FALLBACK, buffer);
    }

    private static CinematicStartS2C readStart(FriendlyByteBuf buf) {
        return new CinematicStartS2C(buf.readUUID(), buf.readResourceLocation(), buf.readLong(),
                buf.readVarInt(), new StageAnchor(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                buf.readFloat(), buf.readBoolean()), buf.readMap(FriendlyByteBuf::readUtf, FriendlyByteBuf::readVarInt),
                buf.readBoolean(), buf.readVarInt(), buf.readResourceLocation(), buf.readUtf(),
                buf.readVarInt(), buf.readDouble());
    }

    private static <T> void receive(ResourceLocation id, Function<FriendlyByteBuf, T> read, Consumer<T> callback) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, id, (buf, context) -> {
            T packet = read.apply(buf);
            context.queue(() -> callback.accept(packet));
        });
    }

    private static void send(ServerPlayer viewer, ResourceLocation id, Consumer<FriendlyByteBuf> write) {
        if (!supportsClientboundPackets(viewer)) return;
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        write.accept(buffer);
        EngineNetwork.sendToPlayer(viewer, id, buffer);
    }

    private static boolean supportsClientboundPackets(ServerPlayer viewer) {
        if (viewer.connection == null) return false;
        Connection connection = viewer.connection.connection;
        if (!connection.isConnected()) return false;

        // Architectury 9.2.14 Forge advertises its C2S table in the client sync_ids reply.
        // Forge's login data records the remote version of our cinematic protocol per connection.
        var remote = NetworkHooks.getConnectionData(connection);
        return remote != null && PROTOCOL_VERSION.equals(remote.getChannels().get(PROTOCOL));
    }

    private static ResourceLocation channel(String name) {
        return new ResourceLocation(AkaishiForbiddenMod.MOD_ID, "cinematic_" + name);
    }
}
