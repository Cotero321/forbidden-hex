package com.example.akaishi.forbidden.forge;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.codex.CodexDiscovery;
import com.example.akaishi.forbidden.codex.CodexGates;
import com.example.akaishi.forbidden.codex.CodexNode;
import com.example.akaishi.forbidden.codex.CodexNodeState;
import com.example.akaishi.forbidden.codex.CodexService;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** Private research snapshots, sent only to the player holding an open codex. */
public final class CodexResearchSync {
    private static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "codex_research");
    private static final Map<ServerPlayer, Map<ResourceLocation, Progress>> LAST = new WeakHashMap<>();

    public record Progress(CodexNodeState state, int stage, float understood, boolean canStudy) {}

    private CodexResearchSync() {}

    static void register() {
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, CHANNEL, (buffer, context) -> {
            if (buffer.readableBytes() != Short.BYTES) {
                return;
            }
            int index = buffer.readUnsignedByte();
            int stage = buffer.readUnsignedByte();
            if (index >= CodexTable.all().size()) {
                return;
            }
            CodexNode node = CodexTable.all().get(index);
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) {
                    requestStudy(player, node, stage);
                }
            });
        });
    }

    public static void registerClient(Consumer<Map<ResourceLocation, Progress>> receiver) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buffer, context) -> {
            List<CodexNode> nodes = CodexTable.all();
            Map<ResourceLocation, Progress> progress = new HashMap<>();
            for (CodexNode node : nodes) {
                progress.put(node.id(), new Progress(buffer.readEnum(CodexNodeState.class),
                        buffer.readUnsignedByte(), buffer.readFloat(), buffer.readBoolean()));
            }
            Map<ResourceLocation, Progress> snapshot = Map.copyOf(progress);
            context.queue(() -> receiver.accept(snapshot));
        });
    }

    public static void sendStudy(CodexNode node, int stage) {
        int index = CodexTable.all().indexOf(node);
        if (index >= 0 && index <= 255 && NetworkManager.canServerReceive(CHANNEL)) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer(Short.BYTES));
            buffer.writeByte(index);
            buffer.writeByte(stage);
            NetworkManager.sendToServer(CHANNEL, buffer);
        }
    }

    static void opened(ServerPlayer player) {
        CodexDiscovery.learnIntroduction(player);
        LAST.remove(player);
        refresh(player);
    }

    static void closed(ServerPlayer player) {
        LAST.remove(player);
    }

    static void requestStudy(ServerPlayer player, CodexNode node, int expectedStage) {
        if (!CodexReadingSync.canStudy(player)) {
            return;
        }
        var state = SanityServiceImpl.state(player);
        if (state != null && !state.hasCodexNode(node.id().toString())
                && state.codexStage(node.id().toString()) == expectedStage) {
            player.displayClientMessage(CodexService.study(player, node.id()), true);
        }
        refresh(player);
    }

    static Progress progress(ServerPlayer player, CodexNode node) {
        var state = SanityServiceImpl.state(player);
        CodexNodeState availability = CodexGates.nodeState(state, node);
        if (availability == CodexNodeState.LOCKED) {
            return new Progress(availability, 0, 0, false);
        }
        if (availability == CodexNodeState.LEARNED) {
            return new Progress(availability, node.stageCount(), 1, false);
        }
        int stage = Math.min(state.codexStage(node.id().toString()), node.stageCount());
        float understood = node.cog() <= 0 ? 1 : net.minecraft.util.Mth.clamp(state.cog() / node.cog(), 0, 1);
        boolean ready = CodexGates.allSatisfied(CodexGates.evaluate(player, state, node, stage));
        return new Progress(availability, stage, understood, ready);
    }

    static void refresh(ServerPlayer player) {
        if (!NetworkManager.canPlayerReceive(player, CHANNEL)) {
            return;
        }
        Map<ResourceLocation, Progress> next = new HashMap<>();
        for (CodexNode node : CodexTable.all()) {
            next.put(node.id(), progress(player, node));
        }
        if (next.equals(LAST.get(player))) {
            return;
        }
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        for (CodexNode node : CodexTable.all()) {
            Progress view = next.get(node.id());
            buffer.writeEnum(view.state());
            buffer.writeByte(view.stage());
            buffer.writeFloat(view.understood());
            buffer.writeBoolean(view.canStudy());
        }
        NetworkManager.sendToPlayer(player, CHANNEL, buffer);
        LAST.put(player, next);
    }
}
