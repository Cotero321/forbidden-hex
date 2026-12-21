package com.example.akaishi.forbidden.action.net;

import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionInstance;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * 服务端 → 客户端单通道动作同步载荷。
 *
 * <p>仅在动作启动、切换或取消时下发一次，客户端按 {@code gameTime - startGameTime + partialTick}
 * 平滑插值，避免每 tick 轮询发包。
 */
public record EntityActionSyncS2C(
        int entityId,
        ActionChannel channel,
        @Nullable ResourceLocation actionId,
        long startGameTime,
        long elapsedTicks,
        double rate,
        int variant
) {
    public EntityActionSyncS2C {
        Objects.requireNonNull(channel, "channel");
        elapsedTicks = Math.max(0L, elapsedTicks);
        rate = ActionInstance.sanitizeRate(rate);
    }

    public static EntityActionSyncS2C fromState(int entityId, ActionChannel channel, @Nullable ActionInstance instance) {
        return fromState(entityId, channel, instance, instance == null ? 0L : instance.startGameTime());
    }

    public static EntityActionSyncS2C fromState(int entityId, ActionChannel channel,
                                                @Nullable ActionInstance instance, long serverGameTime) {
        if (instance == null) {
            return new EntityActionSyncS2C(entityId, channel, null, 0L, 0L, 1.0, 0);
        }
        long elapsed = Math.max(0L, serverGameTime - instance.startGameTime());
        return new EntityActionSyncS2C(entityId, channel, instance.spec().id(),
                instance.startGameTime(), elapsed, instance.rate(), instance.variant());
    }

    public FriendlyByteBuf encode() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(entityId);
        buf.writeEnum(channel);
        boolean active = actionId != null;
        buf.writeBoolean(active);
        if (active) {
            buf.writeResourceLocation(actionId);
            buf.writeLong(startGameTime);
            buf.writeVarLong(elapsedTicks);
            buf.writeDouble(rate);
            buf.writeVarInt(variant);
        }
        return buf;
    }

    @Nullable
    public static EntityActionSyncS2C decode(FriendlyByteBuf buf) {
        if (buf == null || buf.readableBytes() < 3) {
            return null;
        }
        int entityId = buf.readVarInt();
        int channelOrdinal = buf.readVarInt();
        ActionChannel[] channels = ActionChannel.values();
        if (channelOrdinal < 0 || channelOrdinal >= channels.length) {
            return null;
        }
        ActionChannel channel = channels[channelOrdinal];
        boolean active = buf.readBoolean();
        if (!active) {
            return new EntityActionSyncS2C(entityId, channel, null, 0L, 0L, 1.0, 0);
        }
        ResourceLocation actionId = buf.readResourceLocation();
        long startGameTime = buf.readLong();
        long elapsedTicks = Math.max(0L, buf.readVarLong());
        double rate = ActionInstance.sanitizeRate(buf.readDouble());
        int variant = buf.readVarInt();
        return new EntityActionSyncS2C(entityId, channel, actionId, startGameTime, elapsedTicks, rate, variant);
    }
}
