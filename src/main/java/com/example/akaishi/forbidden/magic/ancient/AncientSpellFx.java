package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.engine.EngineNetworkAoi;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public record AncientSpellFx(AncientSpell spell, Phase phase, int instance, long worldTick, int casterId,
                             InteractionHand hand, Vec3 a, Vec3 b, int targetId, float p0, float p1, int flags) {
    public enum Phase { BEGIN, CHARGE, COMMIT, UPDATE, PULSE, HIT, RESIST, FAIL, END, STOP }
    public static final int OUTLET_SIGNATURE = 1 << 30;

    private static final ResourceLocation CHANNEL = new ResourceLocation("forbidden_hex", "ancient_spell_fx");
    private static final AncientSpell[] SPELLS = AncientSpell.values();
    private static final Phase[] PHASES = Phase.values();
    private static final int PAYLOAD_BYTES = 84;
    private static final AtomicInteger IDS = new AtomicInteger();
    private static Consumer<AncientSpellFx> receiver;

    public AncientSpellFx {
        Objects.requireNonNull(spell);
        Objects.requireNonNull(phase);
        Objects.requireNonNull(hand);
        if (!validGeometry(a, b, p0, p1)) throw new IllegalArgumentException("Invalid ancient spell visual");
    }

    public static int nextInstance() {
        return IDS.updateAndGet(previous -> previous == Integer.MAX_VALUE ? 1 : previous + 1);
    }

    // Meteor FIELD and FIELD_PULSE use a negative target slot for the cast ray's block face.
    // Keep -1 for an absent face and non-negative values for entity ids.
    static int meteorSurface(Direction face) {
        return -2 - face.get3DDataValue();
    }

    public Direction meteorSurface() {
        return spell == AncientSpell.METEOR && targetId <= -2 && targetId >= -7
                ? Direction.from3DDataValue(-2 - targetId) : Direction.UP;
    }

    public static void registerClientReceiver() {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buffer, context) -> {
            AncientSpellFx effect = decode(buffer);
            if (effect != null) context.queue(() -> {
                if (receiver != null) receiver.accept(effect);
            });
        });
    }

    public static void listen(Consumer<AncientSpellFx> handler) {
        if (receiver != null) throw new IllegalStateException("Ancient spell visual handler already installed");
        receiver = Objects.requireNonNull(handler);
    }

    static AncientSpellFx decode(FriendlyByteBuf buffer) {
        if (buffer.readableBytes() != PAYLOAD_BYTES) return null;
        int spellIndex = buffer.readUnsignedShort();
        int phaseIndex = buffer.readUnsignedByte();
        if (spellIndex >= SPELLS.length || phaseIndex >= PHASES.length) return null;
        int instance = buffer.readInt();
        long worldTick = buffer.readLong();
        int casterId = buffer.readInt();
        int handIndex = buffer.readUnsignedByte();
        if (handIndex > 1) return null;
        Vec3 start = readPosition(buffer);
        Vec3 end = readPosition(buffer);
        int targetId = buffer.readInt();
        float p0 = buffer.readFloat();
        float p1 = buffer.readFloat();
        int flags = buffer.readInt();
        if (!validGeometry(start, end, p0, p1)) return null;
        return new AncientSpellFx(SPELLS[spellIndex], PHASES[phaseIndex], instance, worldTick, casterId,
                handIndex == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, start, end, targetId, p0, p1, flags);
    }

    void encode(FriendlyByteBuf buffer) {
        buffer.writeShort(spell.ordinal()).writeByte(phase.ordinal()).writeInt(instance).writeLong(worldTick)
                .writeInt(casterId).writeByte(hand == InteractionHand.MAIN_HAND ? 0 : 1);
        writePosition(buffer, a);
        writePosition(buffer, b);
        buffer.writeInt(targetId).writeFloat(p0).writeFloat(p1).writeInt(flags);
    }

    public void send(ServerLevel level) {
        int culled = 0;
        for (ServerPlayer observer : level.players()) {
            if (!EngineNetworkAoi.isConnected(observer)) continue;
            if (phase == Phase.STOP || EngineNetworkAoi.isWithinSegmentRange(observer.position(), a, b, 96.0)) {
                sendTo(observer);
            } else {
                culled++;
            }
        }
        if (culled > 0) EngineDiagnostics.aoiCulled(CHANNEL, culled);
    }

    public void sendTo(ServerPlayer observer) {
        if (observer.connection == null || !observer.connection.connection.isConnected()) return;
        var buffer = new FriendlyByteBuf(Unpooled.buffer(PAYLOAD_BYTES));
        encode(buffer);
        EngineNetwork.sendToPlayer(observer, CHANNEL, buffer);
    }

    public Vec3 nearest(Vec3 viewer) {
        Vec3 segment = b.subtract(a);
        double lengthSquared = segment.lengthSqr();
        if (lengthSquared == 0) return a;
        double fraction = viewer.subtract(a).dot(segment) / lengthSquared;
        return a.add(segment.scale(Math.max(0, Math.min(1, fraction))));
    }

    private static boolean validGeometry(Vec3 start, Vec3 end, float p0, float p1) {
        return finite(start) && finite(end) && start.distanceToSqr(end) <= 128d * 128d
                && Math.abs(p0) <= 64f && Math.abs(p1) <= 64f;
    }

    private static boolean finite(Vec3 position) {
        return position != null && Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z);
    }

    private static Vec3 readPosition(FriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    private static void writePosition(FriendlyByteBuf buffer, Vec3 position) {
        buffer.writeDouble(position.x).writeDouble(position.y).writeDouble(position.z);
    }
}
