package com.example.akaishi.forbidden.wand;

import com.example.akaishi.AkaishiMod;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Explicit selection protocol; the legacy zero-payload wand_socket packet is unchanged. */
public final class WandSelectionNetwork {
    private static final ResourceLocation OPEN = channel("wand_selection_open");
    private static final ResourceLocation SELECT = channel("wand_selection_select");
    private static final ResourceLocation CANCEL = channel("wand_selection_cancel");
    private static final ResourceLocation OPTIONS = channel("wand_selection_options");
    private static final ResourceLocation RESULT = channel("wand_selection_result");
    private static final int MAX_CANDIDATES = 41;
    private static Consumer<Snapshot> snapshotHandler = ignored -> { };
    private static Consumer<Result> resultHandler = ignored -> { };
    private static boolean clientRegistered;

    public record Candidate(int slot, ItemStack stack) {
        public Candidate { stack = stack.copy(); }
    }

    public record Snapshot(long requestId, long token, InteractionHand hand, ItemStack equipped, List<Candidate> candidates) {
        public Snapshot {
            equipped = equipped.copy();
            candidates = List.copyOf(candidates);
        }
    }

    public record Result(long requestId, long token, boolean success, Component message) { }

    private WandSelectionNetwork() { }

    public static void register() {
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, OPEN, (buffer, context) -> {
            long requestId = buffer.readLong();
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) {
                    Snapshot snapshot = WandSelectionService.open(player, requestId);
                    if (snapshot == null) sendResult(player,
                            WandSelectionService.result(requestId, 0, false, "no_wand"));
                    else sendOptions(player, snapshot);
                }
            });
        });
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, SELECT, (buffer, context) -> {
            long token = buffer.readLong();
            int slot = buffer.readVarInt();
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) {
                    sendResult(player, WandSelectionService.confirm(player, token, slot));
                }
            });
        });
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, CANCEL, (buffer, context) -> {
            long token = buffer.readLong();
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) WandSelectionService.cancel(player, token);
            });
        });
    }

    /** Called from client setup only; handlers execute on Architectury's client main-thread queue. */
    public static void installClientHandlers(Consumer<Snapshot> snapshots, Consumer<Result> results) {
        snapshotHandler = Objects.requireNonNull(snapshots);
        resultHandler = Objects.requireNonNull(results);
        if (clientRegistered) return;
        clientRegistered = true;
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, OPTIONS, (buffer, context) -> {
            long requestId = buffer.readLong();
            long token = buffer.readLong();
            InteractionHand hand = buffer.readEnum(InteractionHand.class);
            ItemStack equipped = buffer.readItem();
            int count = buffer.readVarInt();
            if (count < 0 || count > MAX_CANDIDATES) throw new IllegalArgumentException("Invalid wand option count");
            List<Candidate> candidates = new ArrayList<>(count);
            for (int i = 0; i < count; i++) candidates.add(new Candidate(buffer.readVarInt(), buffer.readItem()));
            Snapshot snapshot = new Snapshot(requestId, token, hand, equipped, candidates);
            context.queue(() -> snapshotHandler.accept(snapshot));
        });
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, RESULT, (buffer, context) -> {
            Result result = new Result(buffer.readLong(), buffer.readLong(), buffer.readBoolean(), buffer.readComponent());
            context.queue(() -> resultHandler.accept(result));
        });
    }

    public static void requestOptions() {
        requestOptions(0);
    }

    public static void requestOptions(long requestId) {
        FriendlyByteBuf buffer = buffer();
        buffer.writeLong(requestId);
        NetworkManager.sendToServer(OPEN, buffer);
    }

    public static void select(long token, int inventorySlot) {
        FriendlyByteBuf buffer = buffer();
        buffer.writeLong(token);
        buffer.writeVarInt(inventorySlot);
        NetworkManager.sendToServer(SELECT, buffer);
    }

    public static void cancel(long token) {
        FriendlyByteBuf buffer = buffer();
        buffer.writeLong(token);
        NetworkManager.sendToServer(CANCEL, buffer);
    }

    private static void sendOptions(ServerPlayer player, Snapshot snapshot) {
        FriendlyByteBuf buffer = buffer();
        buffer.writeLong(snapshot.requestId());
        buffer.writeLong(snapshot.token());
        buffer.writeEnum(snapshot.hand());
        buffer.writeItem(snapshot.equipped());
        buffer.writeVarInt(snapshot.candidates().size());
        for (Candidate candidate : snapshot.candidates()) {
            buffer.writeVarInt(candidate.slot());
            buffer.writeItem(candidate.stack());
        }
        NetworkManager.sendToPlayer(player, OPTIONS, buffer);
    }

    private static void sendResult(ServerPlayer player, Result result) {
        FriendlyByteBuf buffer = buffer();
        buffer.writeLong(result.requestId());
        buffer.writeLong(result.token());
        buffer.writeBoolean(result.success());
        buffer.writeComponent(result.message());
        NetworkManager.sendToPlayer(player, RESULT, buffer);
    }

    private static FriendlyByteBuf buffer() { return new FriendlyByteBuf(Unpooled.buffer()); }
    private static ResourceLocation channel(String name) { return new ResourceLocation(AkaishiMod.MOD_ID, name); }
}
