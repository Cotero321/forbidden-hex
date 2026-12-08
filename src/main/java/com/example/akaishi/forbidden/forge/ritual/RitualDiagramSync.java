package com.example.akaishi.forbidden.forge.ritual;

import com.example.akaishi.AkaishiMod;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.architectury.networking.NetworkManager;
import dev.architectury.networking.transformers.SplitPacketTransformer;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.event.EventNetworkChannel;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Whole codex snapshot, built only from definitions accepted by the server's reload listener. */
public final class RitualDiagramSync {
    private static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "codex_ritual_diagrams");
    private static final String VERSION = "1";
    private static final Set<String> BOOK_RITUALS = Set.of("white_call_rain", "white_clear_rain", "white_skip_night",
            "red_summon_lightning", "ender_return_to_respawn", "summon_chimera", "ender_recall_bound",
            "ender_follow_bond", "ender_swap", "ender_mutation_feather", "red_drain_life", "red_infernal_empower",
            "red_bound_equal_wound", "red_withering_curse", "red_life_to_source");
    private static volatile byte[] snapshot = "{}".getBytes(StandardCharsets.UTF_8);
    private static EventNetworkChannel protocol;
    private static final SplitPacketTransformer SPLITTER = new SplitPacketTransformer();

    private RitualDiagramSync() {}

    public static void register() {
        // Forge negotiates this marker before the first datapack sync, even before Architectury's play handshake.
        protocol = NetworkRegistry.ChannelBuilder.named(new ResourceLocation(AkaishiMod.MOD_ID, "codex_ritual_protocol"))
                .networkProtocolVersion(() -> VERSION)
                .clientAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
                .serverAcceptedVersions(NetworkRegistry.acceptMissingOr(VERSION))
                .eventNetworkChannel();
    }

    public static void registerClient(Consumer<String> receiver) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buf, context) ->
                SPLITTER.inbound(NetworkManager.Side.S2C, CHANNEL, buf, context, (side, id, payload) -> {
                    String json = payload.toString(StandardCharsets.UTF_8);
                    context.queue(() -> receiver.accept(json));
                }));
    }

    static void replace(Set<ResourceLocation> accepted, Map<ResourceLocation, JsonElement> resources) {
        var book = new JsonObject();
        for (var id : accepted) {
            if (AkaishiMod.MOD_ID.equals(id.getNamespace()) && (BOOK_RITUALS.contains(id.getPath())
                    || com.example.akaishi.forbidden.ritual.ManuscriptRites.ids().contains(id.getPath()))) {
                book.add(id.toString(), resources.get(id));
            }
        }
        snapshot = book.toString().getBytes(StandardCharsets.UTF_8);
    }

    static void send(OnDatapackSyncEvent event) {
        var player = event.getPlayer();
        var recipients = player == null ? event.getPlayerList().getPlayers() : List.of(player);
        var readers = recipients.stream().filter(RitualDiagramSync::supports).toList();
        if (!readers.isEmpty()) {
            // Architectury 9 registers S2C receivers only on physical clients. Apply framing on both server types.
            SPLITTER.outbound(NetworkManager.Side.S2C, CHANNEL, new FriendlyByteBuf(Unpooled.wrappedBuffer(snapshot)),
                    (side, id, part) -> NetworkManager.sendToPlayers(readers, id, part));
        }
    }

    private static boolean supports(ServerPlayer player) {
        if (player.connection == null) return false;
        var connection = player.connection.connection;
        return connection.isConnected() && (connection.isMemoryConnection() || protocol.isRemotePresent(connection));
    }
}
