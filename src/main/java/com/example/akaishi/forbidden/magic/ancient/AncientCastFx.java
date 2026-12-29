package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.engine.EngineNetwork;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

public record AncientCastFx(Kind kind, Vec3 from, Vec3 to, float size, int rgb, int ticks, int instance) {
    public enum Kind { TRACE, FLASH, WARD, HEAL, REBIRTH, WARNING, FIELD, PROJECTILE, ORBIT, LINK, REVEAL, PLANE, TREASURE, EXECUTION_MARK, PRISON, CURSE, STORM, METEOR, CIRCLE, STOP }
    private static final ResourceLocation CHANNEL = new ResourceLocation("forbidden_hex", "ancient_cast_fx");

    public AncientCastFx(Kind kind, Vec3 from, Vec3 to, float size, int rgb, int ticks) {
        this(kind, from, to, size, rgb, ticks, 0);
    }

    public AncientCastFx {
        if (kind == null || !finite(from) || !finite(to) || from.distanceToSqr(to) > 128d * 128d
                || !Float.isFinite(size) || size <= 0 || size > 8 || ticks < 1 || ticks > 60 || instance < 0)
            throw new IllegalArgumentException("Invalid ancient cast visual");
    }

    public static void listen(Consumer<AncientCastFx> handler) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buffer, context) -> {
            AncientCastFx event = new AncientCastFx(buffer.readEnum(Kind.class), position(buffer),
                    position(buffer), buffer.readFloat(), buffer.readInt(), buffer.readVarInt(), buffer.readVarInt());
            context.queue(() -> handler.accept(event));
        });
    }

    public void send(ServerLevel level) {
        for (var observer : level.players()) {
            if (kind == Kind.STOP || nearest(observer.position()).distanceToSqr(observer.position()) <= 96d * 96d)
                sendTo(observer);
        }
    }

    public void sendTo(net.minecraft.server.level.ServerPlayer observer) {
        if (observer.connection == null || !observer.connection.connection.isConnected()) return;
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        buffer.writeEnum(kind);
        position(buffer, from);
        position(buffer, to);
        buffer.writeFloat(size).writeInt(rgb);
        buffer.writeVarInt(ticks).writeVarInt(instance);
        EngineNetwork.sendToPlayer(observer, CHANNEL, buffer);
    }

    public Vec3 nearest(Vec3 viewer) {
        Vec3 segment = to.subtract(from);
        double lengthSquared = segment.lengthSqr();
        if (lengthSquared < 1e-9) return to;
        return from.add(segment.scale(Math.max(0, Math.min(1, viewer.subtract(from).dot(segment) / lengthSquared))));
    }

    private static boolean finite(Vec3 position) {
        return position != null && Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z);
    }

    private static Vec3 position(FriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    private static void position(FriendlyByteBuf buffer, Vec3 position) {
        buffer.writeDouble(position.x).writeDouble(position.y).writeDouble(position.z);
    }
}
