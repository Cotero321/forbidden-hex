package com.example.akaishi.forbidden.forge.ritual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.codex.RitualDiagramBindings;
import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.example.akaishi.forbidden.forge.CodexResearchSync;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualRegistry;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.SanityState;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.architectury.networking.NetworkManager;
import dev.architectury.networking.transformers.SplitPacketTransformer;
import io.netty.buffer.Unpooled;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.event.EventNetworkChannel;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** Whole codex snapshot, built only from definitions accepted by the server's reload listener. */
public final class RitualDiagramSync {
    private static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "codex_ritual_diagrams");
    private static final String VERSION = "2";
    private static EventNetworkChannel protocol;
    private static final SplitPacketTransformer OUTBOUND = new SplitPacketTransformer();
    private static volatile SplitPacketTransformer inbound = new SplitPacketTransformer();
    private static final Map<Connection, Sent> LAST = new WeakHashMap<>();

    // Compare the actual page contents across reloads. Some parsed offerings contain
    // int[] offsets whose default record equality only compares array identities.
    private record Page(ResourceLocation id, String executionJson) {}
    private record Sent(SanityState state, long revision, float cognition, List<Page> pages) {}

    private RitualDiagramSync() {}

    public static void register() {
        // Validate all chapters before the protocol and projection bindings are registered.
        RitualDiagramBindings.all();
        // Forge negotiates this marker before the first datapack sync, even before Architectury's play handshake.
        protocol = NetworkRegistry.ChannelBuilder.named(new ResourceLocation(AkaishiMod.MOD_ID, "codex_ritual_protocol"))
                .networkProtocolVersion(() -> VERSION)
                .clientAcceptedVersions(VERSION::equals)
                .serverAcceptedVersions(VERSION::equals)
                .eventNetworkChannel();
    }

    public static void registerClient(Consumer<byte[]> receiver) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buf, context) -> {
            var session = inbound;
            session.inbound(NetworkManager.Side.S2C, CHANNEL, buf, context, (side, id, payload) -> {
                byte[] json = new byte[payload.readableBytes()];
                payload.readBytes(json);
                context.queue(() -> {
                    if (session == inbound) receiver.accept(json);
                });
            });
        });
    }

    public static void disconnectClient() {
        inbound = new SplitPacketTransformer();
    }

    public static void clearServerState() {
        LAST.clear();
    }

    public static void forget(ServerPlayer player) {
        if (player.connection != null) LAST.remove(player.connection.connection);
    }

    static void send(OnDatapackSyncEvent event) {
        var player = event.getPlayer();
        var recipients = player == null ? event.getPlayerList().getPlayers() : List.of(player);
        for (ServerPlayer reader : recipients) refresh(reader, true);
    }

    /** Runs independently of the open-book pose. Check the cheap state stamp before scanning the book. */
    public static void refresh(ServerPlayer player) {
        refresh(player, false);
    }

    private static void refresh(ServerPlayer player, boolean datapackSync) {
        if (player.connection == null || protocol == null) return;
        var connection = player.connection.connection;
        if (connection == null || !connection.isConnected()) return;
        try {
            var state = SanityServiceImpl.state(player);
            long revision = state == null ? -1 : state.codexKnowledgeRevision();
            float cog = state == null ? 0 : state.cog();
            Sent previous = LAST.get(connection);
            if (!datapackSync && previous != null && previous.state() == state
                    && previous.revision() == revision && previous.cognition() == cog) return;
            if (!connection.isMemoryConnection() && !protocol.isRemotePresent(connection)) {
                LAST.remove(connection);
                return;
            }
            var pages = RitualRegistry.all().stream().filter(def -> permitted(player, def))
                    .map(def -> new Page(def.id(), def.executionJson())).toList();
            if (previous == null || !previous.pages().equals(pages)) {
                // A revoked last page must send {}. Build and split each reader's replacement independently.
                JsonObject book = new JsonObject();
                for (var page : pages) book.add(page.id().toString(), JsonParser.parseString(page.executionJson()));
                byte[] json = book.toString().getBytes(StandardCharsets.UTF_8);
                var payload = new FriendlyByteBuf(Unpooled.wrappedBuffer(json));
                OUTBOUND.outbound(NetworkManager.Side.S2C, CHANNEL, payload,
                        (side, id, part) -> NetworkManager.sendToPlayer(player, id, part));
                EngineDiagnostics.sent(CHANNEL, json.length);
            }
            LAST.put(connection, new Sent(state, revision, cog, pages));
        } catch (RuntimeException failure) {
            LAST.remove(connection);
            EngineDiagnostics.failure("ritual", "sync", CHANNEL.toString(), "Could not send diagram snapshot", failure);
        }
    }

    private static boolean permitted(ServerPlayer player, RitualDefinition def) {
        var binding = RitualDiagramBindings.forRitual(def.id());
        return binding != null && def.unlockedBy(player)
                && CodexResearchSync.canReadStage(player, binding.chapter(), binding.minStage());
    }
}
