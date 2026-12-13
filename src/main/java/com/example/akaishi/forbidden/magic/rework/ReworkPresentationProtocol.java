package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.AkaishiMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.NetworkRegistry;

/** Optional Forge login marker for word spell visuals and the owner's wheel timing. */
public final class ReworkPresentationProtocol {
    private static final ResourceLocation ID = new ResourceLocation(AkaishiMod.MOD_ID, "word_presentation_protocol");
    private static final String VERSION = "1";

    private ReworkPresentationProtocol() {}

    public static void register() {
        NetworkRegistry.ChannelBuilder.named(ID)
                .networkProtocolVersion(() -> VERSION)
                .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
                .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
                .eventNetworkChannel();
    }

    public static boolean supported(ServerPlayer player) {
        if (player.connection == null) return false;
        var connection = player.connection.connection;
        if (!connection.isConnected()) return false;
        if (connection.isMemoryConnection()) return true;
        // Architectury's Forge sync_ids reply lists C2S ids. It cannot attest S2C handlers.
        var remote = NetworkHooks.getConnectionData(connection);
        return remote != null && VERSION.equals(remote.getChannels().get(ID));
    }
}
