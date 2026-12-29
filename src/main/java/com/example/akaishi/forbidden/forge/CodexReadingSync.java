package com.example.akaishi.forbidden.forge;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.forge.ritual.RitualDiagramSync;
import com.example.akaishi.forbidden.item.AkaishiCodexItem;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Transient presentation for tracking players. Reading progress stays with the reader. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class CodexReadingSync {
    public static final int OPEN_TICKS = 16;
    public static final int CLOSE_TICKS = 12;
    public static final int TURN_TICKS = 14;
    public static final int QUICK_TURN_TICKS = 8;

    private static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "codex_reading_pose");
    private static final Map<ServerPlayer, Reading> ACTIVE = new WeakHashMap<>();

    /** 停服后统一清理秘典阅读态、身份同步与研究快照的服务端缓存。 */
    public static void clearAllServerState() {
        ACTIVE.clear();
        CodexIdentitySync.clearServerState();
        CodexResearchSync.clearServerState();
        RitualDiagramSync.clearServerState();
    }

    public enum Action { CLOSED, OPEN, CLOSE, NEXT, PREVIOUS, NEXT_QUICK, PREVIOUS_QUICK, IDLE }

    private record Reading(Action action, long startTick) {}

    private CodexReadingSync() {}

    public static void register() {
        CodexResearchSync.register();
        RitualDiagramSync.register();
        EngineNetwork.registerC2S(CHANNEL, (buf, context) -> {
            if (buf.readableBytes() != 1) {
                EngineNetwork.rejectC2S(CHANNEL, "invalid_length");
                return;
            }
            int code = buf.readUnsignedByte();
            if (code >= Action.IDLE.ordinal()) {
                EngineNetwork.rejectC2S(CHANNEL, "invalid_action");
                return;
            }
            Action action = Action.values()[code];
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) {
                    receive(player, action);
                }
            });
        });
    }

    public static void send(Action action) {
        if (NetworkManager.canServerReceive(CHANNEL)) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer(1));
            buffer.writeByte(action.ordinal());
            EngineNetwork.sendToServer(CHANNEL, buffer);
        }
    }

    public static void registerClient(ClientPose receiver) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buf, context) -> {
            int entityId = buf.readVarInt();
            var key = buf.readUUID();
            Action action = buf.readEnum(Action.class);
            int age = buf.readUnsignedByte();
            context.queue(() -> receiver.receive(entityId, key, action, age));
        });
    }

    @FunctionalInterface
    public interface ClientPose {
        void receive(int entityId, java.util.UUID player, Action action, int age);
    }

    static void receive(ServerPlayer player, Action action) {
        long now = player.level().getGameTime();
        Reading current = ACTIVE.get(player);
        if (!canRead(player) || action == Action.CLOSED) {
            stop(player);
            return;
        }
        if (action == Action.OPEN) {
            if (current != null && current.action() != Action.CLOSE) {
                return;
            }
        } else if (current == null || current.action() == Action.CLOSE) {
            return;
        } else if (action != Action.CLOSE && now - current.startTick() < duration(current.action()) - 2) {
            return;
        }
        Reading reading = new Reading(action, now);
        ACTIVE.put(player, reading);
        broadcast(player, action);
        if (action == Action.OPEN) {
            CodexResearchSync.opened(player);
        } else if (action == Action.CLOSE) {
            CodexResearchSync.closed(player);
        }
    }

    static boolean canStudy(ServerPlayer player) {
        Reading reading = ACTIVE.get(player);
        return canRead(player) && player.containerMenu == player.inventoryMenu
                && reading != null && reading.action() != Action.CLOSE;
    }

    static void refreshKnowledgeView(ServerPlayer player) {
        if (canStudy(player)) {
            CodexResearchSync.refresh(player);
        }
    }

    private static boolean canRead(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isSleeping()
                && (player.getMainHandItem().getItem() instanceof AkaishiCodexItem
                || player.getOffhandItem().getItem() instanceof AkaishiCodexItem);
    }

    public static int duration(Action action) {
        return switch (action) {
            case OPEN -> OPEN_TICKS;
            case CLOSE -> CLOSE_TICKS;
            case NEXT, PREVIOUS -> TURN_TICKS;
            case NEXT_QUICK, PREVIOUS_QUICK -> QUICK_TURN_TICKS;
            default -> 0;
        };
    }

    private static FriendlyByteBuf packet(ServerPlayer player, Action action, int age) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        buffer.writeVarInt(player.getId());
        buffer.writeUUID(player.getUUID());
        buffer.writeEnum(action);
        buffer.writeByte(age);
        return buffer;
    }

    private static void broadcast(ServerPlayer player, Action action) {
        EngineNetwork.sendToTracking(player, CHANNEL, packet(player, action, 0));
    }

    private static void stop(ServerPlayer player) {
        CodexResearchSync.closed(player);
        if (ACTIVE.remove(player) != null) {
            broadcast(player, Action.CLOSED);
        }
    }

    @SubscribeEvent
    public static void track(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer reader) {
            Reading state = ACTIVE.get(reader);
            if (state == null || !canRead(reader)) {
                return;
            }
            long age = Math.max(0, reader.level().getGameTime() - state.startTick());
            boolean finished = age >= duration(state.action());
            if (!finished || state.action() != Action.CLOSE) {
                EngineNetwork.sendToPlayer(viewer, CHANNEL, packet(reader,
                        finished ? Action.IDLE : state.action(), finished ? 0 : (int) age));
            }
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
            RitualDiagramSync.refresh(player);
            CodexMaterials.observe(player, player.containerMenu.getCarried());
            Reading state = ACTIVE.get(player);
            if (state != null && (!canRead(player) || state.action() == Action.CLOSE
                    && player.level().getGameTime() - state.startTick() >= CLOSE_TICKS)) {
                stop(player);
            }
        }
    }

    @SubscribeEvent
    public static void leave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            RitualDiagramSync.forget(player);
            stop(player);
        }
    }

    @SubscribeEvent
    public static void changeLevel(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            stop(player);
        }
    }
}
