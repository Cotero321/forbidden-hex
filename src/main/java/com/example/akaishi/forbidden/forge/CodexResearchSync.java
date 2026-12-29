package com.example.akaishi.forbidden.forge;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.codex.CodexDiscovery;
import com.example.akaishi.forbidden.codex.CodexGates;
import com.example.akaishi.forbidden.codex.CodexNode;
import com.example.akaishi.forbidden.codex.CodexNodeState;
import com.example.akaishi.forbidden.codex.CodexService;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.forge.ritual.RitualDiagramSync;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** Private research snapshots, sent only to the player holding an open codex. */
public final class CodexResearchSync {
    private static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "codex_research_v8");
    private static final Map<ServerPlayer, Snapshot> LAST = new WeakHashMap<>();
    private static volatile long clientSession;

    public static void disconnectClient() {
        clientSession++;
        RitualDiagramSync.disconnectClient();
    }

    static void clearServerState() {
        LAST.clear();
    }
    private static final List<String> WORDS = ReworkWordCatalog.all().stream().map(ReworkWordCatalog.Word::id).toList();

    public record Progress(CodexNodeState state, int stage, float understood, boolean canStudy, int visibleStages,
                           boolean unread) {
        public Progress(CodexNodeState state, int stage, float understood, boolean canStudy) {
            this(state, stage, understood, canStudy, 0, false);
        }
    }
    public record Snapshot(Map<ResourceLocation, Progress> progress, Set<String> words, Set<String> materials) {}

    private CodexResearchSync() {}

    static void register() {
        CodexReadingProgress.register();
        EngineNetwork.registerC2S(CHANNEL, (buffer, context) -> {
            int bytes = buffer.readableBytes();
            if (bytes != 3 && bytes != 5) {
                EngineNetwork.rejectC2S(CHANNEL, "invalid_length");
                return;
            }
            boolean read = buffer.readBoolean();
            int index = buffer.readUnsignedByte();
            int stage = buffer.readUnsignedByte();
            // Preserve the original packet for the first 256 entries, including index 255.
            if (buffer.isReadable()) {
                if (index != 255 || buffer.readableBytes() != 2) {
                    EngineNetwork.rejectC2S(CHANNEL, "invalid_extended_index");
                    return;
                }
                index = buffer.readUnsignedShort();
                if (index <= 255) {
                    EngineNetwork.rejectC2S(CHANNEL, "non_canonical_index");
                    return;
                }
            }
            if (index >= CodexTable.all().size()) {
                EngineNetwork.rejectC2S(CHANNEL, "unknown_index");
                return;
            }
            CodexNode node = CodexTable.all().get(index);
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) {
                    if (read) {
                        acknowledgeReading(player, node, stage);
                    } else {
                        requestStudy(player, node, stage);
                    }
                }
            });
        });
    }

    public static void registerClient(Consumer<Snapshot> receiver) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buffer, context) -> {
            long session = clientSession;
            List<CodexNode> nodes = CodexTable.all();
            Map<ResourceLocation, Progress> progress = new HashMap<>();
            for (CodexNode node : nodes) {
                progress.put(node.id(), new Progress(buffer.readEnum(CodexNodeState.class),
                        buffer.readUnsignedByte(), buffer.readFloat(), buffer.readBoolean(),
                        buffer.readUnsignedByte(), buffer.readBoolean()));
            }
            Set<String> words = readSet(buffer, WORDS);
            Set<String> materials = readSet(buffer, CodexMaterials.ORDER);
            Snapshot snapshot = new Snapshot(Map.copyOf(progress), words, materials);
            context.queue(() -> {
                if (session == clientSession) receiver.accept(snapshot);
            });
        });
    }

    static Set<String> readSet(FriendlyByteBuf buffer, List<String> catalog) {
        Set<String> found = new HashSet<>();
        for (int i = 0; i < catalog.size();) {
            int bits = buffer.readUnsignedByte();
            for (int bit = 0; bit < 8 && i < catalog.size(); bit++, i++) {
                if ((bits & (1 << bit)) != 0) found.add(catalog.get(i));
            }
        }
        return Set.copyOf(found);
    }

    static void writeSet(FriendlyByteBuf buffer, List<String> catalog, Set<String> found) {
        for (int i = 0; i < catalog.size();) {
            int bits = 0;
            for (int bit = 0; bit < 8 && i < catalog.size(); bit++, i++) {
                if (found.contains(catalog.get(i))) bits |= 1 << bit;
            }
            buffer.writeByte(bits);
        }
    }

    public static void sendStudy(CodexNode node, int stage) {
        sendRequest(node, stage, false);
    }

    public static void sendRead(CodexNode node, int visibleStages) {
        sendRequest(node, visibleStages, true);
    }

    private static void sendRequest(CodexNode node, int stage, boolean read) {
        int index = CodexTable.all().indexOf(node);
        if (index >= 0 && index <= 65535 && stage >= 0 && stage <= 255 && NetworkManager.canServerReceive(CHANNEL)) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer(3));
            buffer.writeBoolean(read);
            buffer.writeByte(Math.min(index, 255));
            buffer.writeByte(stage);
            if (index > 255) buffer.writeShort(index);
            EngineNetwork.sendToServer(CHANNEL, buffer);
        }
    }

    static void opened(ServerPlayer player) {
        var state = SanityServiceImpl.state(player);
        if (state != null && state.codexKnowledgeNeedsBaseline()) {
            CodexReadingProgress.updateKnowledge(player, state);
        }
        CodexDiscovery.learnIntroduction(player);
        CodexReadingProgress.updateKnowledge(player, state);
        LAST.remove(player);
        refresh(player);
    }

    static void closed(ServerPlayer player) {
        LAST.remove(player);
    }

    static void requestStudy(ServerPlayer player, CodexNode node, int expectedStage) {
        if (com.example.akaishi.forbidden.codex.CodexTopics.get(node.id()) != null) return;
        if (!CodexReadingSync.canStudy(player)) {
            return;
        }
        var state = SanityServiceImpl.state(player);
        if (state != null && !state.hasCodexNode(node.id().toString())
                && state.codexStage(node.id().toString()) == expectedStage) {
            if (CodexReadingProgress.visibleStages(player, state, node) > 0) {
                player.displayClientMessage(CodexService.study(player, node.id()), true);
            } else {
                player.displayClientMessage(Component.translatable(node.hintKey()), true);
            }
        }
        CodexReadingProgress.updateKnowledge(player, state);
        refresh(player);
    }

    private static void acknowledgeReading(ServerPlayer player, CodexNode node, int shownStage) {
        if (shownStage <= 0 || !CodexReadingSync.canStudy(player)) return;
        Snapshot sent = LAST.get(player);
        Progress shown = sent == null ? null : sent.progress().get(node.id());
        var state = SanityServiceImpl.state(player);
        if (shown == null || shownStage > shown.visibleStages() || state == null
                || shownStage > CodexReadingProgress.visibleStages(player, state, node)) return;
        if (state.markCodexKnowledgeRead(node.id().toString(), shownStage)) {
            refresh(player);
        }
    }

    /** Same gate as the client reader. An available chapter need not be learned or marked read. */
    public static boolean canReadStage(ServerPlayer player, ResourceLocation chapter, int stage) {
        CodexNode node = CodexTable.get(chapter);
        if (node == null || stage <= 0) return false;
        // Reading only needs availability and visible stages. Study requirements can scan
        // inventory and structures and are not evaluated during closed-book updates.
        var state = SanityServiceImpl.state(player);
        return CodexGates.nodeState(state, node) != CodexNodeState.LOCKED
                && CodexReadingProgress.visibleStages(player, state, node) >= stage;
    }

    static Progress progress(ServerPlayer player, CodexNode node) {
        var state = SanityServiceImpl.state(player);
        CodexNodeState availability = CodexGates.nodeState(state, node);
        if (availability == CodexNodeState.LOCKED) {
            return new Progress(availability, 0, 0, false);
        }
        int visible = CodexReadingProgress.visibleStages(player, state, node);
        if (com.example.akaishi.forbidden.codex.CodexTopics.get(node.id()) != null) {
            if (visible == 0) return new Progress(CodexNodeState.LOCKED, 0, 0, false);
            return new Progress(availability, availability == CodexNodeState.LEARNED ? node.stageCount() : 0,
                    1, false, visible, state.hasUnreadCodexKnowledge(node.id().toString(), visible));
        }
        boolean unread = state.hasUnreadCodexKnowledge(node.id().toString(), visible);
        if (availability == CodexNodeState.LEARNED) {
            return new Progress(availability, node.stageCount(), 1, false, visible, unread);
        }
        int stage = Math.min(state.codexStage(node.id().toString()), node.stageCount());
        float understood = node.cog() <= 0 ? 1 : net.minecraft.util.Mth.clamp(state.cog() / node.cog(), 0, 1);
        boolean ready = visible > 0 && CodexGates.allSatisfied(CodexGates.evaluate(player, state, node, stage));
        return new Progress(availability, stage, understood, ready, visible, unread);
    }

    static void refresh(ServerPlayer player) {
        RitualDiagramSync.refresh(player);
        if (!NetworkManager.canPlayerReceive(player, CHANNEL)) {
            return;
        }
        Map<ResourceLocation, Progress> next = new HashMap<>();
        for (CodexNode node : CodexTable.all()) {
            next.put(node.id(), progress(player, node));
        }
        Set<String> words = new HashSet<>();
        var magic = MagicStates.state(player);
        for (String id : WORDS) {
            if (ReworkWordCatalog.isTargetWord(id) || magic != null && magic.hasWord(id)) words.add(id);
        }
        Set<String> materials = new HashSet<>();
        var sanity = SanityServiceImpl.state(player);
        if (sanity != null) {
            for (String key : CodexMaterials.ORDER) {
                if (sanity.hasCodexUnlock(CodexMaterials.savedKey(key))
                        && CodexMaterials.understands(sanity, key)) {
                    materials.add(key);
                }
            }
        }
        Snapshot snapshot = new Snapshot(next, words, materials);
        if (snapshot.equals(LAST.get(player))) {
            return;
        }
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        for (CodexNode node : CodexTable.all()) {
            Progress view = next.get(node.id());
            buffer.writeEnum(view.state());
            buffer.writeByte(view.stage());
            buffer.writeFloat(view.understood());
            buffer.writeBoolean(view.canStudy());
            buffer.writeByte(view.visibleStages());
            buffer.writeBoolean(view.unread());
        }
        writeSet(buffer, WORDS, words);
        writeSet(buffer, CodexMaterials.ORDER, materials);
        EngineNetwork.sendToPlayer(player, CHANNEL, buffer);
        LAST.put(player, snapshot);
    }
}
