package com.example.akaishi.forbidden.magic;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.state.ClientSnapshotSession;
import com.example.akaishi.forbidden.state.PlayerSnapshotSync;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** 魔力快照在施法和链接结算之后发送，独立于理智同步和即时施法状态。 */
public final class MagicSyncS2C {
    public static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "magic_state");
    public static final int MIN_SEND_INTERVAL_TICKS = 10;

    private MagicSyncS2C() {}

    public static void serverTick(ServerLevel level) {
        PlayerSnapshotSync.serverTick(level, CHANNEL, MIN_SEND_INTERVAL_TICKS,
                MagicStates::state, MagicSyncS2C::sendToPlayer);
    }

    public static void sendToPlayer(ServerPlayer player, MagicState state, long gameTime) {
        PlayerSnapshotSync.send(player, state, gameTime, CHANNEL, buf -> {
            buf.writeVarInt(state.level());
            buf.writeFloat(state.pool(MagicStates.POOL_LIFE));
            buf.writeFloat(state.pool(MagicStates.POOL_DARK));
            buf.writeFloat(state.pool(MagicStates.POOL_WHITE));
            buf.writeFloat(state.heat());
            // 热量回落后仍可能处于过载惩罚期，必须同步服务端判定。
            buf.writeBoolean(state.overloaded(gameTime));
            buf.writeUtf(state.sourceId());
        });
    }

    public static void registerClient() {
        ClientSnapshotSession.register(CHANNEL, ClientMagicData::decode, ClientMagicData::apply);
    }
}
