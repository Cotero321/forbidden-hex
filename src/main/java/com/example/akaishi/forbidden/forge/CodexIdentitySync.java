package com.example.akaishi.forbidden.forge;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.SanityState;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** The owner's material observations and research remain available with the book closed. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class CodexIdentitySync {
    private static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "codex_identity_v5");
    private static final List<String> CHAPTERS = CodexTable.all().stream().map(node -> node.id().toString()).toList();
    private static final Map<ServerPlayer, Sent> LAST = new WeakHashMap<>();

    static void clearServerState() {
        LAST.clear();
    }

    private record Sent(SanityState state, long revision, Snapshot snapshot) {}
    public record Snapshot(Set<String> encountered, Set<String> identified, Set<String> learned) {}

    private CodexIdentitySync() {}

    static Snapshot snapshot(SanityState state) {
        Set<String> encountered = new HashSet<>();
        Set<String> identified = new HashSet<>();
        for (String key : CodexMaterials.ORDER) {
            if (state.hasCodexUnlock(CodexMaterials.savedKey(key))) {
                encountered.add(key);
                if (CodexMaterials.understands(state, key)) identified.add(key);
            }
        }
        Set<String> learned = new HashSet<>();
        for (String chapter : CHAPTERS) {
            if (state.hasCodexNode(chapter)) learned.add(chapter);
        }
        return new Snapshot(Set.copyOf(encountered), Set.copyOf(identified), Set.copyOf(learned));
    }

    public static void registerClient(Consumer<Snapshot> receiver) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buffer, context) -> {
            Snapshot next = new Snapshot(CodexResearchSync.readSet(buffer, CodexMaterials.ORDER),
                    CodexResearchSync.readSet(buffer, CodexMaterials.ORDER), CodexResearchSync.readSet(buffer, CHAPTERS));
            context.queue(() -> receiver.accept(next));
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        SanityState state = SanityServiceImpl.state(player);
        if (state == null) return;
        Sent sent = LAST.get(player);
        long revision = state.codexKnowledgeRevision();
        if (sent != null && sent.state() == state && sent.revision() == revision) return;
        if (player.connection == null || !player.connection.connection.isConnected()) return;
        // The integrated client registers this receiver locally, before opening the world.
        if (!player.connection.connection.isMemoryConnection() && !NetworkManager.canPlayerReceive(player, CHANNEL)) return;
        Snapshot next = snapshot(state);
        if (sent == null || !sent.snapshot().equals(next)) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            CodexResearchSync.writeSet(buffer, CodexMaterials.ORDER, next.encountered());
            CodexResearchSync.writeSet(buffer, CodexMaterials.ORDER, next.identified());
            CodexResearchSync.writeSet(buffer, CHAPTERS, next.learned());
            EngineNetwork.sendToPlayer(player, CHANNEL, buffer);
        }
        LAST.put(player, new Sent(state, revision, next));
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) LAST.remove(player);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) LAST.remove(player);
    }
}
