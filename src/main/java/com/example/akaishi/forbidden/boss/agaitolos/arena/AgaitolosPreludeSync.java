package com.example.akaishi.forbidden.boss.agaitolos.arena;

import com.example.akaishi.forbidden.engine.EngineNetwork;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.NetworkRegistry;

import java.util.Objects;
import java.util.function.BiConsumer;

/** Presentation-only hint from the existing server-side royal court approach trigger. */
public final class AgaitolosPreludeSync {
    private static final ResourceLocation CHANNEL = new ResourceLocation("forbidden_hex", "agaitolos_prelude");
    private static final ResourceLocation CAPABILITY = new ResourceLocation("forbidden_hex", "agaitolos_prelude_protocol");
    private static final String VERSION = "1";

    private AgaitolosPreludeSync() {}

    public static void register() {
        NetworkRegistry.ChannelBuilder.named(CAPABILITY)
                .networkProtocolVersion(() -> VERSION)
                .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
                .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
                .eventNetworkChannel();
    }

    static void send(ServerPlayer player, ThroneHall hall) {
        if (player.connection == null || !player.connection.connection.isConnected()) return;
        var remote = NetworkHooks.getConnectionData(player.connection.connection);
        if (remote == null || !VERSION.equals(remote.getChannels().get(CAPABILITY))) return;
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        buffer.writeBlockPos(hall.entry());
        buffer.writeBlockPos(hall.entranceApproach());
        EngineNetwork.sendToPlayer(player, CHANNEL, buffer);
    }

    public static void registerClient(BiConsumer<BlockPos, BlockPos> receiver) {
        Objects.requireNonNull(receiver, "receiver");
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buffer, context) -> {
            var entry = buffer.readBlockPos();
            var approach = buffer.readBlockPos();
            context.queue(() -> receiver.accept(entry, approach));
        });
    }
}
