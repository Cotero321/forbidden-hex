package com.example.akaishi.forbidden.sanity;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.api.sanity.SyncPayloadTool;
import com.example.akaishi.forbidden.state.ClientSnapshotSession;
import com.example.akaishi.forbidden.state.PlayerSnapshotSync;
import com.example.akaishi.forbidden.unnameable.UnnameableSync;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** 理智快照在不可名状来源剪枝后发送，五个浮点值之后保留附加载荷段。 */
public final class SanitySyncS2C {
    public static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "sanity_state");
    public static final int MIN_SEND_INTERVAL_TICKS = 10;

    private SanitySyncS2C() {}

    public static void serverTick(ServerLevel level) {
        PlayerSnapshotSync.serverTick(level, CHANNEL, MIN_SEND_INTERVAL_TICKS,
                SanityServiceImpl::state, SanitySyncS2C::sendToPlayer);
    }

    public static void sendToPlayer(ServerPlayer player, SanityState state, long gameTime) {
        PlayerSnapshotSync.send(player, state, gameTime, CHANNEL, buf -> {
            buf.writeFloat(state.san());
            buf.writeFloat(state.sanc());
            buf.writeFloat(state.cog());
            buf.writeFloat(state.protection());
            buf.writeFloat(state.tempCut());
            SyncPayloadTool.write(buf, UnnameableSync.encode(state.unnameableSources().resolved()));
        });
    }

    public static void registerClient() {
        ClientSnapshotSession.register(CHANNEL, ClientSanityData::decode, ClientSanityData::apply);
    }
}
