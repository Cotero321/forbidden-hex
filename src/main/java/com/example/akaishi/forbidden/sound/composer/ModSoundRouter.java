package com.example.akaishi.forbidden.sound.composer;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.engine.EngineNetworkAoi;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 全模组 S2C 音效编排路由：
 * 服务端将 {@link SoundCuePlan} 按有效传播距离下发至附近客户端，
 * 客户端统一交由 {@code SpellSoundHandler.INSTANCE.playPlan(...)} 执行错峰调度、同源防抖与优先级抢占。
 */
public final class ModSoundRouter {
    public static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "sound_cue_plan");
    private static final int MAX_LAYERS_PER_PACKET = 12;
    private static final Logger LOGGER = LoggerFactory.getLogger(ModSoundRouter.class);
    private static final SoundSource[] SOURCES = SoundSource.values();
    private static final SoundPriority[] PRIORITIES = SoundPriority.values();

    private ModSoundRouter() { }

    public static void registerClient(Consumer<SoundCuePlan> consumer) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buffer, context) -> {
            SoundCuePlan plan = decode(buffer);
            if (plan != null && !plan.isEmpty()) {
                context.queue(() -> consumer.accept(plan));
            }
        });
    }

    /** 将编排计划广播给处于任一层传播半径内的全部玩家（纯服务端安全；客户端侧调用自动忽略）。 */
    public static void broadcast(Level level, SoundCuePlan plan) {
        if (!(level instanceof ServerLevel server) || plan == null || plan.isEmpty()) return;
        List<SoundLayer> layers = plan.layers();
        if (layers.size() > MAX_LAYERS_PER_PACKET) {
            layers = layers.subList(0, MAX_LAYERS_PER_PACKET);
            plan = new SoundCuePlan(layers);
        }
        int culled = 0;
        for (ServerPlayer player : server.players()) {
            if (!EngineNetworkAoi.isConnected(player)) continue;
            if (shouldReceive(player.position(), layers)) {
                send(player, plan);
            } else {
                culled++;
            }
        }
        if (culled > 0) {
            EngineDiagnostics.aoiCulled(CHANNEL, culled);
        }
    }

    public static void send(ServerPlayer player, SoundCuePlan plan) {
        if (player == null || plan == null || plan.isEmpty()) return;
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            encode(buffer, plan);
            EngineNetwork.sendToPlayer(player, CHANNEL, buffer);
        } catch (RuntimeException exception) {
            if (buffer.refCnt() > 0) buffer.release();
            LOGGER.warn("Failed to send SoundCuePlan to {}", player.getGameProfile().getName(), exception);
        }
    }

    private static boolean shouldReceive(Vec3 listenerPos, List<SoundLayer> layers) {
        for (SoundLayer layer : layers) {
            if (layer.isRelativeUi()) return true;
            double maxDist = Math.max(16.0, layer.maxDistance());
            if (EngineNetworkAoi.isWithinRange(listenerPos, layer.position(), maxDist)) return true;
        }
        return false;
    }

    public static void encode(FriendlyByteBuf buffer, SoundCuePlan plan) {
        List<SoundLayer> layers = plan.layers();
        int count = Math.min(MAX_LAYERS_PER_PACKET, layers.size());
        buffer.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            SoundLayer layer = layers.get(i);
            buffer.writeResourceLocation(layer.soundId());
            buffer.writeByte(layer.source().ordinal());
            buffer.writeDouble(layer.position().x);
            buffer.writeDouble(layer.position().y);
            buffer.writeDouble(layer.position().z);
            buffer.writeFloat(layer.volume());
            buffer.writeFloat(layer.pitch());
            buffer.writeFloat(layer.pitchJitter());
            buffer.writeFloat(layer.volumeJitter());
            buffer.writeVarInt(layer.delayTicks());
            buffer.writeVarInt(layer.durationTicks());
            buffer.writeByte(layer.priority().ordinal());
            boolean hasKey = layer.coalesceKey() != null;
            buffer.writeBoolean(hasKey);
            if (hasKey) buffer.writeUtf(layer.coalesceKey(), 96);
            buffer.writeVarInt(layer.coalesceWindowTicks());
            buffer.writeFloat(layer.maxDistance());
            buffer.writeBoolean(layer.respectSpellVolume());
        }
    }

    public static SoundCuePlan decode(FriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        if (count <= 0 || count > MAX_LAYERS_PER_PACKET) return SoundCuePlan.empty();
        List<SoundLayer> layers = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ResourceLocation id = buffer.readResourceLocation();
            int srcIdx = buffer.readUnsignedByte();
            if (srcIdx >= SOURCES.length) return SoundCuePlan.empty();
            double x = buffer.readDouble();
            double y = buffer.readDouble();
            double z = buffer.readDouble();
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return SoundCuePlan.empty();
            float volume = buffer.readFloat();
            float pitch = buffer.readFloat();
            float pitchJitter = buffer.readFloat();
            float volumeJitter = buffer.readFloat();
            int delay = buffer.readVarInt();
            int duration = buffer.readVarInt();
            int prioIdx = buffer.readUnsignedByte();
            if (prioIdx >= PRIORITIES.length) return SoundCuePlan.empty();
            String coalesceKey = buffer.readBoolean() ? buffer.readUtf(96) : null;
            int coalesceWindow = buffer.readVarInt();
            float maxDistance = buffer.readFloat();
            boolean respectSpellVolume = buffer.readBoolean();
            layers.add(new SoundLayer(id, SOURCES[srcIdx], new Vec3(x, y, z), volume, pitch,
                    pitchJitter, volumeJitter, delay, duration, PRIORITIES[prioIdx],
                    coalesceKey, coalesceWindow, maxDistance, respectSpellVolume));
        }
        return new SoundCuePlan(layers);
    }
}
