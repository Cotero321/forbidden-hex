package com.example.akaishi.forbidden.nether;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.nether.worldgen.PalaceProtection;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 宫城配乐的进出同步（S2C · 即时事件包，用户 2026-12-01 指定《高岭之花v1》为宫城专用曲）。
 *
 * <p>客户端拿不到结构表，因此由服务端每秒用 {@link PalaceProtection#isProtected} 判定玩家脚下
 * 是否属于已生成的宫城分块，<b>只在进出变化时</b>推一个布尔值。玩家离开下界时，所在维度的
 * tick 会把状态判为 false 并下发；断线时清掉服务端记录，客户端在 LoggingOut 时自行清空。
 *
 * <p>只决定"是否在宫城内"，播放与淡入淡出由客户端 {@code PalaceMusicHandler} 负责。
 */
public final class PalaceMusicSync {

    public static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "palace_music");

    private static final int CHECK_INTERVAL_TICKS = 20;

    /** 服务端线程独占：当前判定在宫城内的玩家 */
    private static final Set<UUID> INSIDE = new HashSet<>();

    public static void clearServerState() {
        INSIDE.clear();
    }

    /** 客户端镜像（仅客户端主线程写入） */
    private static volatile boolean clientInside;

    private PalaceMusicSync() {
    }

    /** 公共初始化：断线清理服务端记录 */
    public static void register() {
        PlayerEvent.PLAYER_QUIT.register(player -> INSIDE.remove(player.getUUID()));
    }

    /** 每个维度的 SERVER_LEVEL_POST；只在整秒检查，判定只读已加载区块 */
    public static void serverTick(ServerLevel level) {
        if (level.getGameTime() % CHECK_INTERVAL_TICKS != 0) {
            return;
        }
        boolean inEmber = level.dimension() == EmberGate.EMBER;
        for (ServerPlayer player : level.players()) {
            boolean inside = inEmber && PalaceProtection.isProtected(level, player.blockPosition());
            boolean was = INSIDE.contains(player.getUUID());
            if (inside == was) {
                continue;
            }
            if (inside) {
                INSIDE.add(player.getUUID());
            } else {
                INSIDE.remove(player.getUUID());
            }
            send(player, inside);
        }
    }

    private static void send(ServerPlayer player, boolean inside) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeBoolean(inside);
        EngineNetwork.sendToPlayer(player, CHANNEL, buf);
    }

    /** 客户端注册接收器（由客户端启动入口调用，无客户端类直接依赖） */
    public static void registerClient() {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buf, context) -> {
            boolean inside = buf.readBoolean();
            context.queue(() -> clientInside = inside);
        });
    }

    public static boolean clientInside() {
        return clientInside;
    }

    /** 客户端断线时清空镜像，避免重连后误播 */
    public static void clearClient() {
        clientInside = false;
    }
}
