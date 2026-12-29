package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Objects;

/**
 * 阿盖托洛丝出场演出的客户端提示（S2C · 即时事件包，2026-12-01 出场一期）。
 *
 * <p>只在 {@link AgaitolosIntroMachine#tickIntro} 的两个时间点各发一次：
 * 落地（40t，客户端震屏）与宣战（60t，客户端名字横幅）。载荷为实体 id、提示序号与发出时的 BOSS 坐标；
 * 纯表现，不参与任何结算。中途加入或丢包时客户端就不播该段，不补播。
 */
public final class AgaitolosIntroCueS2C {

    public static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "agaitolos_intro_cue");
    public static final int CUE_LAND = 0;
    public static final int CUE_BANNER = 1;
    /** 与战斗音乐半径同值：能听到开场曲的玩家才收到提示 */
    public static final double RADIUS = 64.0D;

    private AgaitolosIntroCueS2C() {
    }

    static void send(AgaitolosEntity boss, int cue) {
        if (!(boss.level() instanceof ServerLevel level)) {
            return;
        }
        for (ServerPlayer player : level.getPlayers(p -> p.distanceToSqr(boss) <= RADIUS * RADIUS)) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            buf.writeVarInt(boss.getId());
            buf.writeVarInt(cue);
            buf.writeDouble(boss.getX());
            buf.writeDouble(boss.getY());
            buf.writeDouble(boss.getZ());
            EngineNetwork.sendToPlayer(player, CHANNEL, buf);
        }
    }

    @FunctionalInterface
    public interface CueReceiver {
        void onCue(int entityId, int cue, double x, double y, double z);
    }

    /** 客户端注册接收器（由客户端启动入口注入表现回调，服务端零客户端类引用） */
    public static void registerClient(CueReceiver receiver) {
        Objects.requireNonNull(receiver, "receiver");
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buf, context) -> {
            int entityId = buf.readVarInt();
            int cue = buf.readVarInt();
            double x = buf.readDouble();
            double y = buf.readDouble();
            double z = buf.readDouble();
            context.queue(() -> receiver.onCue(entityId, cue, x, y, z));
        });
    }
}
